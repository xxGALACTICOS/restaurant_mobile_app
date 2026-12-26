-- Local PostgreSQL ONLY (never run on Staging): minimal Auth/Storage stubs for migration tests.
create schema if not exists auth;
create or replace function auth.uid() returns uuid language sql stable as
$$ select nullif(current_setting('test.uid',true),'')::uuid $$;
do $$ begin create role anon; create role authenticated; exception when duplicate_object then null; end $$;
grant usage on schema public to anon, authenticated;
grant usage on schema auth to authenticated;
create table if not exists public.profiles(id uuid primary key, role text not null, full_name text not null, phone text not null);
create table if not exists public.clinics(id bigint primary key, owner_id uuid not null, name text not null default 'عيادة', doctor_name text not null default 'طبيب', specialty text not null default 'عام', phone text not null default '01000000000', address text not null default 'عنوان', area text not null default '', price numeric not null default 100, created_at timestamptz default now());
create table if not exists public.clinic_patients(id uuid primary key default gen_random_uuid(), clinic_id bigint not null,
  patient_profile_id uuid, full_name text not null, phone text, email text, created_at timestamptz default now(),
  unique(clinic_id,id), unique(clinic_id,patient_profile_id));
create table if not exists public.clinic_settings(clinic_id bigint primary key, is_open boolean not null default true,
  temporary_closure boolean not null default false, daily_limit int not null default 25,
  average_visit_minutes int not null default 10, break_start time, break_end time,
  holidays date[] not null default '{}');
create table if not exists public.working_hours(clinic_id bigint, weekday smallint, enabled boolean not null default true,
  start_time time not null, end_time time not null, pause_start time, pause_end time, primary key(clinic_id,weekday));
create table if not exists public.appointments(id uuid primary key default gen_random_uuid(), reference text not null unique default gen_random_uuid()::text,
  clinic_id bigint not null, patient_profile_id uuid, clinic_patient_id uuid, patient_name text not null, phone text,
  appointment_date date not null, period_id text not null, scheduled_time time, queue_number int not null check(queue_number>0),
  source text not null, status text not null default 'pending', category text not null default 'consultation',
  notes text not null default '', created_at timestamptz not null default now(), started_at timestamptz,
  completed_at timestamptz, visit_price numeric(10,2) not null default 0,
  unique(clinic_id,appointment_date,queue_number),
  constraint appointments_status_check check (status in ('pending','confirmed','checked_in','in_progress','completed','skipped','cancelled','no_show')),
  check (completed_at is null or (started_at is not null and completed_at>=started_at)));
create unique index if not exists appointments_one_in_progress on public.appointments(clinic_id) where status='in_progress';
create table if not exists public.account_notifications(
  id uuid primary key default gen_random_uuid(), recipient_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null default '', title text not null default '', message text not null default '',
  is_read boolean not null default false, created_at timestamptz not null default now());
grant select on public.appointments, public.clinics, public.profiles to authenticated;
alter table public.appointments enable row level security;
create policy appointments_test_baseline_read on public.appointments
  for select to authenticated using (true);
-- Simulated baseline notification function: it notifies both linked accounts on update.
create or replace function public.notify_booking_change() returns trigger language plpgsql security definer set search_path='' as $$
declare v_owner uuid;
begin
  if tg_op <> 'UPDATE' then return new; end if;
  select owner_id into v_owner from public.clinics where id=new.clinic_id;
  if new.patient_profile_id is not null then
    insert into public.account_notifications(recipient_id,kind,title,message)
      values(new.patient_profile_id,'baseline','base','ref '||new.reference);
  end if;
  if v_owner is not null and not exists(select 1 from public.account_notifications
      where recipient_id=v_owner and kind='baseline' and message='ref '||new.reference) then
    insert into public.account_notifications(recipient_id,kind,title,message)
      values(v_owner,'baseline','base','ref '||new.reference);
  end if;
  return new;
end $$;
drop trigger if exists booking_notification on public.appointments;
create trigger booking_notification after insert or update of status, queue_number on public.appointments
  for each row execute function public.notify_booking_change();
