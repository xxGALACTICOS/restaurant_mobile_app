-- Staging only, after 001_patient_booking_v2.sql. Existing appointments are never moved by a schedule change.
begin;
alter table public.clinic_settings add column if not exists holidays date[] not null default '{}';
do $migration$
begin
 if not exists(select from information_schema.columns where table_schema='public' and table_name='working_hours' and column_name='pause_start') then
   alter table public.working_hours add column pause_start time, add column pause_end time,
     add constraint valid_daily_pause check (
       (pause_start is null and pause_end is null) or
       (pause_start is not null and pause_end is not null and start_time<=pause_start and pause_start<pause_end and pause_end<=end_time));
   -- Intersect the old weekly break with each shift, including shortened days.
   update public.working_hours h set pause_start=greatest(h.start_time,s.break_start),
     pause_end=least(h.end_time,s.break_end)
   from public.clinic_settings s where h.clinic_id=s.clinic_id
     and s.break_start<h.end_time and s.break_end>h.start_time;
 end if;
end $migration$;

create or replace function public.save_week_v3(p_hours jsonb,p_closed boolean,p_limit integer,
 p_minutes integer,p_holidays date[],p_confirm boolean default false)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 cid bigint;
 today date := (now() at time zone 'Africa/Cairo')::date;
 affected integer;
 days_off date[];
begin
 select id into cid from public.clinics where owner_id=auth.uid() for update;
 if not found then raise exception 'Clinic required'; end if;
 if p_closed is null or p_limit is null or p_limit not between 1 and 1000 or p_minutes is null or p_minutes not between 1 and 1440
    or p_holidays is null or jsonb_typeof(p_hours) is distinct from 'array' or jsonb_array_length(p_hours)<>7 then
   raise exception 'Invalid schedule';
 end if;
 select coalesce(array_agg(distinct d order by d),'{}') into days_off from unnest(p_holidays) d where d>=today;
 if (select count(distinct weekday) from jsonb_to_recordset(p_hours) as x(weekday int))<>7 or
    exists(select from jsonb_to_recordset(p_hours) as x(weekday int,enabled boolean,start_time time,end_time time,pause_start time,pause_end time)
     where weekday not between 0 and 6 or enabled is null or start_time is null or end_time is null
       or start_time>=end_time or (pause_start is null)<>(pause_end is null)
       or pause_start>=pause_end or pause_start<start_time or pause_end>end_time
       or (enabled and pause_start=start_time and pause_end=end_time)) then raise exception 'Invalid schedule';
 end if;

 select count(*) into affected from public.appointments a
 join jsonb_to_recordset(p_hours) as x(weekday int,enabled boolean,start_time time,end_time time,pause_start time,pause_end time)
   on x.weekday=(extract(dow from a.appointment_date)::int+1)%7
 left join public.working_hours h on h.clinic_id=cid and h.weekday=x.weekday
 left join public.clinic_settings s on s.clinic_id=cid
 where a.clinic_id=cid and a.appointment_date>=today and a.status in ('pending','confirmed','checked_in','in_progress')
 and (row(h.enabled,h.start_time,h.end_time,h.pause_start,h.pause_end)
       is distinct from row(x.enabled,x.start_time,x.end_time,x.pause_start,x.pause_end)
   or (a.appointment_date=any(days_off) and not a.appointment_date=any(coalesce(s.holidays,'{}')))
   or (p_closed and not coalesce(s.temporary_closure,false))
   or p_limit<coalesce(s.daily_limit,25));
 if affected>0 and p_confirm is not true then return jsonb_build_object('affected',affected,'saved',false); end if;

 insert into public.working_hours(clinic_id,weekday,enabled,start_time,end_time,pause_start,pause_end)
 select cid,weekday,enabled,start_time,end_time,pause_start,pause_end
 from jsonb_to_recordset(p_hours) as x(weekday smallint,enabled boolean,start_time time,end_time time,pause_start time,pause_end time)
 on conflict(clinic_id,weekday) do update set enabled=excluded.enabled,start_time=excluded.start_time,
   end_time=excluded.end_time,pause_start=excluded.pause_start,pause_end=excluded.pause_end;
 insert into public.clinic_settings(clinic_id,temporary_closure,daily_limit,average_visit_minutes,holidays)
 values(cid,p_closed,p_limit,p_minutes,days_off)
 on conflict(clinic_id) do update set temporary_closure=excluded.temporary_closure,
   daily_limit=excluded.daily_limit,average_visit_minutes=excluded.average_visit_minutes,holidays=excluded.holidays;
 return jsonb_build_object('affected',affected,'saved',true);
end $$;


create or replace function public.booking_windows_v3(p_clinic_id bigint,p_edit uuid default null)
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
      count(*) filter (where a.id is distinct from p_edit and a.status <> 'cancelled') as used,
      count(*) filter (where a.id is distinct from p_edit and a.status in ('pending','confirmed','checked_in','in_progress')) as waiting,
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
    (h.start_time, least(h.end_time,coalesce(h.pause_start,h.end_time))),
    (greatest(h.start_time,coalesce(h.pause_end,h.end_time)),h.end_time)
  ) w(lo,hi)
  where ((p_edit is null and not coalesce(c.booked,false) and exists(select 1 from public.profiles where id=auth.uid() and role='patient'))
    or exists(select 1 from public.clinics where id=p_clinic_id and owner_id=auth.uid()))
    and not (d.day=any(s.holidays))
    and s.is_open and not s.temporary_closure
    and coalesce(c.used,0)<s.daily_limit
    and w.lo<w.hi and d.day+w.hi>d.local_now
  order by d.day,w.lo
$$;

create or replace function public.patient_booking_slots_v2(p_clinic_id bigint)
returns table (visit_date date, window_id text, next_number integer, wait_minutes integer)
language sql stable security definer set search_path='' as $$
 select * from public.booking_windows_v3(p_clinic_id,null)
 where exists(select from public.profiles where id=auth.uid() and role='patient')
$$;

create or replace function public.save_clinic_visit_v3(
 p_date date,p_window text,p_name text,p_phone text,p_price numeric,p_notes text,p_edit uuid default null,p_patient uuid default null
) returns public.appointments language plpgsql security definer set search_path='' as $$
declare
 cid bigint;
 rec public.appointments%rowtype;
 patient public.clinic_patients%rowtype;
 num integer;
begin
 select id into cid from public.clinics where owner_id=auth.uid() for update;
 if not found then raise exception 'Clinic required'; end if;
 if p_date is null or p_window is null or p_name is null or length(trim(p_name)) not between 3 and 150
   or p_phone is null or p_phone !~ '^01[0125][0-9]{8}$' or p_price is null or p_price<0 or p_price>99999999.99
   or length(coalesce(p_notes,''))>1000 then raise exception 'Invalid manual booking'; end if;
 if p_edit is not null then
   select * into rec from public.appointments where id=p_edit and clinic_id=cid for update;
   if not found or rec.status not in ('pending','confirmed') then raise exception 'Visit cannot be edited'; end if;
 end if;
 perform 1 from public.clinic_settings where clinic_id=cid for share;
 perform 1 from public.working_hours where clinic_id=cid and weekday=(extract(dow from p_date)::int+1)%7 for share;
 select next_number into num from public.booking_windows_v3(cid,p_edit) where visit_date=p_date and window_id=p_window;
 if not found then raise exception 'Window unavailable'; end if;
 if p_date+split_part(p_window,'-',2)::time <= (clock_timestamp() at time zone 'Africa/Cairo') then
   raise exception 'Window unavailable';
 end if;
 if p_patient is not null then
   select * into patient from public.clinic_patients where clinic_id=cid and id=p_patient
     and phone=p_phone and full_name=btrim(p_name);
   if not found or (rec.patient_profile_id is not null and patient.id is distinct from rec.clinic_patient_id) then
     raise exception 'Check patient selection';
   end if;
 elsif rec.patient_profile_id is not null or (rec.phone=p_phone and rec.patient_name=btrim(p_name)) then
   select * into patient from public.clinic_patients where clinic_id=cid and id=rec.clinic_patient_id;
 else
   select * into patient from public.clinic_patients where clinic_id=cid and phone=p_phone and full_name=btrim(p_name)
     and patient_profile_id is null order by created_at limit 1;
   if patient.id is null and exists(select from public.clinic_patients where clinic_id=cid
     and phone=p_phone and full_name=btrim(p_name) and patient_profile_id is not null) then
     raise exception 'Check patient selection';
   end if;
 end if;
 if exists(select from public.appointments a where a.clinic_id=cid and a.id is distinct from p_edit
   and a.appointment_date=p_date and a.status not in ('cancelled','completed','skipped')
   and (a.clinic_patient_id=patient.id or a.patient_profile_id=coalesce(rec.patient_profile_id,patient.patient_profile_id)
     or (a.phone=p_phone and a.patient_name=btrim(p_name)))) then raise exception 'Existing booking'; end if;
 if patient.id is null then
   insert into public.clinic_patients(clinic_id,full_name,phone) values(cid,btrim(p_name),p_phone) returning * into patient;
 end if;
 if p_edit is null then
   insert into public.appointments(clinic_id,clinic_patient_id,patient_profile_id,patient_name,phone,visit_price,notes,
     appointment_date,period_id,scheduled_time,queue_number,source,status)
   values(cid,patient.id,patient.patient_profile_id,btrim(p_name),p_phone,p_price,coalesce(p_notes,''),p_date,p_window,
     split_part(p_window,'-',1)::time,num,'manual','pending') returning * into rec;
 else
   update public.appointments set clinic_patient_id=patient.id,patient_profile_id=coalesce(rec.patient_profile_id,patient.patient_profile_id),
     patient_name=btrim(p_name),phone=p_phone,visit_price=p_price,notes=coalesce(p_notes,''),
     queue_number=case when appointment_date=p_date then queue_number else num end,appointment_date=p_date,
     period_id=p_window,scheduled_time=split_part(p_window,'-',1)::time
   where id=p_edit and clinic_id=cid returning * into rec;
 end if;
 return rec;
end $$;

revoke all on function public.save_week_v3(jsonb,boolean,integer,integer,date[],boolean),
 public.booking_windows_v3(bigint,uuid),public.save_clinic_visit_v3(date,text,text,text,numeric,text,uuid,uuid),
 public.patient_booking_slots_v2(bigint) from public,anon;
grant execute on function public.save_week_v3(jsonb,boolean,integer,integer,date[],boolean),
 public.booking_windows_v3(bigint,uuid),public.save_clinic_visit_v3(date,text,text,text,numeric,text,uuid,uuid),
 public.patient_booking_slots_v2(bigint) to authenticated;
commit;
