-- Staging, after 002. Seven Cairo calendar days including today.
-- Existing appointments and clinic-side manual scheduling are unchanged.
begin;
create or replace function public.booking_windows_v3(p_clinic_id bigint,p_edit uuid default null)
returns table (visit_date date, window_id text, next_number integer, wait_minutes integer)
language sql stable security definer set search_path = ''
as $$
  with clock as (
    select statement_timestamp() at time zone 'Africa/Cairo' as local_now,
      case when exists(select from public.clinics where id=p_clinic_id and owner_id=auth.uid())
           then 90 else 6 end as horizon
  ), days as (
    select local_now, local_now::date + n as day
    from clock cross join generate_series(0,horizon) n
  ), counts as (
    select a.appointment_date as day, max(a.queue_number) as last_number,
      count(*) filter (where a.id is distinct from p_edit and a.status <> 'cancelled') as used,
      count(*) filter (where a.id is distinct from p_edit and a.status in ('pending','confirmed','checked_in','in_progress')) as waiting,
      bool_or(a.patient_profile_id=auth.uid() and a.status not in ('cancelled','completed','skipped')) as booked
    from public.appointments a cross join clock
    where a.clinic_id=p_clinic_id and a.appointment_date between local_now::date and local_now::date+horizon
    group by a.appointment_date
  )
  select d.day, to_char(w.lo,'HH24:MI') || '-' || to_char(w.hi,'HH24:MI'),
    coalesce(c.last_number,0)+1, (coalesce(c.waiting,0)*s.average_visit_minutes)::integer
  from days d
  join public.clinic_settings s on s.clinic_id=p_clinic_id
  join public.working_hours h on h.clinic_id=s.clinic_id
    and h.weekday=(extract(dow from d.day)::int+1)%7 and h.enabled
  left join counts c on c.day=d.day
  cross join lateral (values
    (h.start_time, least(h.end_time,coalesce(h.pause_start,h.end_time))),
    (greatest(h.start_time,coalesce(h.pause_end,h.end_time)),h.end_time)
  ) w(lo,hi)
  where ((d.day<=d.local_now::date+6 and p_edit is null and not coalesce(c.booked,false) and exists(select 1 from public.profiles where id=auth.uid() and role='patient'))
    or exists(select 1 from public.clinics where id=p_clinic_id and owner_id=auth.uid()))
    and not (d.day=any(s.holidays))
    and s.is_open and not s.temporary_closure
    and coalesce(c.used,0)<s.daily_limit
    and w.lo<w.hi and d.day+w.hi>d.local_now
  order by d.day,w.lo
$$;

-- Also enforce the horizon on older online creation paths.
create or replace function public.check_online_booking_week()
returns trigger language plpgsql set search_path = '' as $$
declare
  today date := (statement_timestamp() at time zone 'Africa/Cairo')::date;
begin
  if new.appointment_date not between today and today + 6 then
    raise exception 'Window unavailable';
  end if;
  return new;
end $$;
revoke all on function public.check_online_booking_week() from public, anon, authenticated;
create or replace trigger online_booking_week before insert on public.appointments
for each row when (new.source = 'online') execute function public.check_online_booking_week();
commit;
