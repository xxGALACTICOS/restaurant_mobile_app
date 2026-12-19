-- Starter Supabase schema + Row Level Security (RLS) policies for 3yadty Agent.
-- Paste into the Supabase SQL Editor when creating your project, and adapt to your exact needs.

create table if not exists public.clinics (
    id uuid primary key default gen_random_uuid(),
    name text not null,
    address text,
    phone text,
    working_hours text,
    created_at timestamptz not null default now()
);

create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    role text not null check (role in ('patient', 'nurse', 'doctor')),
    clinic_id uuid references public.clinics(id),
    full_name text not null,
    date_of_birth date,
    phone text,
    allergies text,
    created_at timestamptz not null default now()
);

create table if not exists public.doctors (
    id uuid primary key references public.profiles(id) on delete cascade,
    clinic_id uuid references public.clinics(id),
    full_name text not null,
    specialty text not null,
    is_available boolean not null default true,
    consultation_fee numeric(10, 2),
    bio text
);

create table if not exists public.appointments (
    id uuid primary key default gen_random_uuid(),
    clinic_id uuid not null references public.clinics(id),
    patient_id uuid not null references public.profiles(id),
    doctor_id uuid not null references public.profiles(id),
    scheduled_at timestamptz not null,
    status text not null default 'scheduled'
        check (status in ('scheduled', 'checked_in', 'completed', 'cancelled')),
    reason text,
    notes text,
    created_at timestamptz not null default now()
);

create table if not exists public.prescriptions (
    id uuid primary key default gen_random_uuid(),
    clinic_id uuid not null references public.clinics(id),
    patient_id uuid not null references public.profiles(id),
    doctor_id uuid not null references public.profiles(id),
    medication_name text not null,
    dosage text not null,
    frequency text not null,
    duration text,
    instructions text,
    prescribed_at timestamptz not null default now()
);

create table if not exists public.lab_results (
    id uuid primary key default gen_random_uuid(),
    clinic_id uuid not null references public.clinics(id),
    patient_id uuid not null references public.profiles(id),
    doctor_id uuid not null references public.profiles(id),
    test_name text not null,
    result_value text,
    unit text,
    reference_range text,
    is_abnormal boolean not null default false,
    status text not null default 'pending' check (status in ('pending', 'completed')),
    reported_at timestamptz not null default now()
);

create table if not exists public.clinic_queue (
    id uuid primary key default gen_random_uuid(),
    clinic_id uuid not null references public.clinics(id),
    appointment_id uuid references public.appointments(id) on delete set null,
    patient_id uuid not null references public.profiles(id),
    doctor_id uuid references public.profiles(id),
    queue_number int not null,
    status text not null default 'waiting'
        check (status in ('waiting', 'in_triage', 'with_doctor', 'done')),
    priority text not null default 'normal' check (priority in ('normal', 'urgent')),
    checked_in_at timestamptz not null default now()
);

create table if not exists public.patient_vitals (
    id uuid primary key default gen_random_uuid(),
    clinic_id uuid references public.clinics(id),
    appointment_id uuid references public.appointments(id) on delete set null,
    patient_id uuid not null references public.profiles(id),
    recorded_by uuid not null references public.profiles(id),
    blood_pressure text,
    heart_rate int,
    temperature_c numeric(4, 1),
    oxygen_saturation int,
    weight_kg numeric(5, 1),
    notes text,
    recorded_at timestamptz not null default now()
);

create table if not exists public.doctor_feedbacks (
    id uuid primary key default gen_random_uuid(),
    doctor_id uuid not null references public.doctors(id) on delete cascade,
    patient_id uuid not null references public.profiles(id) on delete cascade,
    appointment_id uuid references public.appointments(id) on delete set null,
    rating int not null check (rating between 1 and 5),
    comment text,
    created_at timestamptz not null default now()
);

-- Enable Row Level Security on every table
alter table public.clinics enable row level security;
alter table public.profiles enable row level security;
alter table public.doctors enable row level security;
alter table public.appointments enable row level security;
alter table public.prescriptions enable row level security;
alter table public.lab_results enable row level security;
alter table public.clinic_queue enable row level security;
alter table public.patient_vitals enable row level security;
alter table public.doctor_feedbacks enable row level security;

-- Helper functions reading the logged-in user's role & clinic from profiles
create or replace function public.current_user_role()
returns text language sql stable security definer as $$
    select role from public.profiles where id = auth.uid();
$$;

create or replace function public.current_user_clinic_id()
returns uuid language sql stable security definer as $$
    select clinic_id from public.profiles where id = auth.uid();
$$;

-- Clinics & Doctors directory: readable by any authenticated user
create policy "clinics_read_authenticated" on public.clinics
    for select to authenticated using (true);

create policy "doctors_read_authenticated" on public.doctors
    for select to authenticated using (true);

-- Doctor feedbacks: readable by authenticated users; patients can insert their own
create policy "doctor_feedbacks_read_authenticated" on public.doctor_feedbacks
    for select to authenticated using (true);

create policy "doctor_feedbacks_insert_patient" on public.doctor_feedbacks
    for insert to authenticated with check (
        patient_id = auth.uid()
        and public.current_user_role() = 'patient'
    );

-- Profiles: own row, or nurses/doctors in same clinic
create policy "profiles_select_scoped" on public.profiles
    for select to authenticated using (
        id = auth.uid()
        or (
            public.current_user_role() in ('nurse', 'doctor')
            and clinic_id = public.current_user_clinic_id()
        )
    );

-- Appointments: SELECT / INSERT / UPDATE scoped by role
create policy "appointments_select_scoped" on public.appointments
    for select to authenticated using (
        patient_id = auth.uid()
        or doctor_id = auth.uid()
        or (
            public.current_user_role() = 'nurse'
            and clinic_id = public.current_user_clinic_id()
        )
    );

create policy "appointments_insert_scoped" on public.appointments
    for insert to authenticated with check (
        (public.current_user_role() = 'patient' and patient_id = auth.uid())
        or (
            public.current_user_role() = 'nurse'
            and clinic_id = public.current_user_clinic_id()
        )
    );

create policy "appointments_update_scoped" on public.appointments
    for update to authenticated using (
        (public.current_user_role() = 'patient' and patient_id = auth.uid())
        or (public.current_user_role() = 'doctor' and doctor_id = auth.uid())
        or (
            public.current_user_role() = 'nurse'
            and clinic_id = public.current_user_clinic_id()
        )
    );

-- Prescriptions: patient reads own; doctors read & create
create policy "prescriptions_select_scoped" on public.prescriptions
    for select to authenticated using (
        patient_id = auth.uid()
        or doctor_id = auth.uid()
        or (
            public.current_user_role() = 'doctor'
            and clinic_id = public.current_user_clinic_id()
        )
    );

create policy "prescriptions_insert_doctor" on public.prescriptions
    for insert to authenticated with check (
        public.current_user_role() = 'doctor'
        and doctor_id = auth.uid()
    );

-- Lab results: patient reads own; doctors read & order
create policy "lab_results_select_scoped" on public.lab_results
    for select to authenticated using (
        patient_id = auth.uid()
        or doctor_id = auth.uid()
        or (
            public.current_user_role() = 'doctor'
            and clinic_id = public.current_user_clinic_id()
        )
    );

create policy "lab_results_insert_doctor" on public.lab_results
    for insert to authenticated with check (
        public.current_user_role() = 'doctor'
        and doctor_id = auth.uid()
    );

-- Clinic queue: staff read; nurses insert & update (check-in, reorder, status)
create policy "clinic_queue_select_staff" on public.clinic_queue
    for select to authenticated using (
        public.current_user_role() in ('nurse', 'doctor')
        and clinic_id = public.current_user_clinic_id()
    );

create policy "clinic_queue_insert_nurse" on public.clinic_queue
    for insert to authenticated with check (
        public.current_user_role() = 'nurse'
        and clinic_id = public.current_user_clinic_id()
    );

create policy "clinic_queue_update_nurse" on public.clinic_queue
    for update to authenticated using (
        public.current_user_role() = 'nurse'
        and clinic_id = public.current_user_clinic_id()
    );

-- Patient vitals: patient reads own; staff read; nurses record
create policy "patient_vitals_select_scoped" on public.patient_vitals
    for select to authenticated using (
        patient_id = auth.uid()
        or (
            public.current_user_role() in ('nurse', 'doctor')
            and clinic_id = public.current_user_clinic_id()
        )
    );

create policy "patient_vitals_insert_nurse" on public.patient_vitals
    for insert to authenticated with check (
        public.current_user_role() = 'nurse'
        and recorded_by = auth.uid()
        and clinic_id = public.current_user_clinic_id()
    );
