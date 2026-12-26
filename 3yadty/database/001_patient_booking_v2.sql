-- 3yadty staging | Patient booking, additive migration after baseline.
-- One daily queue. Slots represent visit windows, not reserved clock times.
begin;

create or replace function public.patient_booking_slots_v2(p_clinic_id bigint)
returns table (visit_date date, window_id text, next_number integer, wait_minutes integer)
language sql stable security definer set search_path = ''
as $$
  with clock as (
    select statement_timestamp() at time zone 'Africa/Cairo' as local_now
  ), days as (
    select local_now, local_now::date + n as day
    from clock cross join generate_series(0,90) n
  ), counts as (
    select a.appointment_date as day, max(a.queue_number) as last_number,
      count(*) filter (where a.status <> 'cancelled') as used,
      count(*) filter (where a.status in ('pending','confirmed','checked_in','in_progress')) as waiting,
      bool_or(a.patient_profile_id=auth.uid() and a.status not in ('cancelled','completed','skipped')) as booked
    from public.appointments a cross join clock
    where a.clinic_id=p_clinic_id and a.appointment_date between local_now::date and local_now::date+90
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
    (h.start_time, least(h.end_time,coalesce(s.break_start,h.end_time))),
    (greatest(h.start_time,coalesce(s.break_end,h.end_time)),h.end_time)
  ) w(lo,hi)
  where exists(select 1 from public.profiles where id=auth.uid() and role='patient')
    and s.is_open and not s.temporary_closure
    and coalesce(c.used,0)<s.daily_limit and not coalesce(c.booked,false)
    and w.lo<w.hi and d.day+w.hi>d.local_now
  order by d.day,w.lo
$$;

create or replace function public.book_patient_window_v2(
  p_clinic_id bigint, p_date date, p_window text, p_name text, p_notes text
) returns public.appointments
language plpgsql security definer set search_path = ''
as $$
declare
  patient public.profiles%rowtype;
  clinic public.clinics%rowtype;
  patient_id uuid;
  result public.appointments%rowtype;
  number_to_assign integer;
begin
  select * into patient from public.profiles where id=auth.uid() and role='patient';
  if not found then raise exception 'Patient account required'; end if;
  if p_name is null or length(btrim(p_name)) not between 3 and 150 or length(coalesce(p_notes,''))>1000 then
    raise exception 'Invalid booking details';
  end if;
  -- Use the same lock as manual bookings and schedule updates.
  select * into clinic from public.clinics where id=p_clinic_id for update;
  if not found then raise exception 'Window unavailable'; end if;
  perform 1 from public.clinic_settings where clinic_id=p_clinic_id for share;
  perform 1 from public.working_hours where clinic_id=p_clinic_id and weekday=(extract(dow from p_date)::int+1)%7 for share;
  if exists(select from public.appointments where clinic_id=p_clinic_id and appointment_date=p_date
    and patient_profile_id=patient.id and status not in ('cancelled','completed','skipped')) then
    raise exception 'Existing booking';
  end if;
  select next_number into number_to_assign from public.patient_booking_slots_v2(p_clinic_id)
    where visit_date=p_date and window_id=p_window;
  if not found or p_date+split_part(p_window,'-',2)::time <= (clock_timestamp() at time zone 'Africa/Cairo') then
    raise exception 'Window unavailable';
  end if;
  insert into public.clinic_patients(clinic_id,patient_profile_id,full_name,phone)
    values(p_clinic_id,patient.id,patient.full_name,patient.phone)
    on conflict(clinic_id,patient_profile_id) do update set full_name=excluded.full_name,phone=excluded.phone
    returning id into patient_id;
  insert into public.appointments(clinic_id,patient_profile_id,clinic_patient_id,patient_name,phone,
    appointment_date,period_id,scheduled_time,queue_number,source,status,notes,visit_price)
    values(p_clinic_id,patient.id,patient_id,btrim(p_name),patient.phone,p_date,p_window,
      split_part(p_window,'-',1)::time,number_to_assign,'online','pending',coalesce(p_notes,''),clinic.price)
    returning * into result;
  return result;
end;
$$;

revoke all on function public.patient_booking_slots_v2(bigint),
  public.book_patient_window_v2(bigint,date,text,text,text) from public,anon;
grant execute on function public.patient_booking_slots_v2(bigint),
  public.book_patient_window_v2(bigint,date,text,text,text) to authenticated;
commit;
