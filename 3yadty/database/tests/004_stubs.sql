create schema auth;
create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('test.uid',true),'')::uuid $$;
do $$ begin create role anon; create role authenticated; exception when duplicate_object then null; end $$;
create table public.profiles(id uuid primary key, role text not null, full_name text not null, phone text not null);
create table public.clinics(id bigint primary key, owner_id uuid not null, price numeric not null default 100);
create table public.clinic_patients(id uuid primary key default gen_random_uuid(), clinic_id bigint not null,
  patient_profile_id uuid, full_name text not null, phone text, created_at timestamptz default now(), unique(clinic_id,id), unique(clinic_id,patient_profile_id));
create table public.clinic_settings(clinic_id bigint primary key, is_open boolean not null default true, temporary_closure boolean not null default false,
  daily_limit int not null default 25, average_visit_minutes int not null default 10, break_start time, break_end time);
create table public.working_hours(clinic_id bigint, weekday smallint, enabled boolean not null default true, start_time time not null, end_time time not null, primary key(clinic_id,weekday));
create table public.appointments(id uuid primary key default gen_random_uuid(), reference text not null unique default gen_random_uuid()::text,
  clinic_id bigint not null, patient_profile_id uuid, clinic_patient_id uuid, patient_name text not null, phone text, appointment_date date not null,
  period_id text not null, scheduled_time time, queue_number int not null check(queue_number>0), source text not null, status text not null default 'pending',
  category text not null default 'consultation', notes text not null default '', created_at timestamptz not null default now(), started_at timestamptz,
  completed_at timestamptz, visit_price numeric(10,2) not null default 0, unique(clinic_id,appointment_date,queue_number),
  constraint appointments_status_check check (status in ('pending','confirmed','checked_in','in_progress','completed','skipped','cancelled')),
  check (completed_at is null or (started_at is not null and completed_at>=started_at)));
create unique index appointments_one_in_progress on public.appointments(clinic_id) where status='in_progress';
