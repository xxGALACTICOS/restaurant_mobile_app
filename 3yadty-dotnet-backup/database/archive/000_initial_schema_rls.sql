-- 3yadty initial Supabase PostgreSQL schema.
-- Applied to project juxfxsmcsmsqiwnltdjx on 2026-12-16.
create schema if not exists extensions;
create extension if not exists btree_gist with schema extensions;

create table if not exists public."Doctors" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "AuthUserId" text not null unique, "FullName" text not null, "PhoneNumber" text,
 "Specialty" text not null, "LicenseNumber" text, "Bio" text, "IsActive" boolean not null default true
);
create table if not exists public."Patients" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "AuthUserId" text not null unique, "FullName" text not null, "DateOfBirth" date,
 "Gender" text, "PhoneNumber" text, "Email" text, "Address" text
);
create table if not exists public."Clinics" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "Name" text not null, "Description" text, "Address" text not null, "PhoneNumber" text,
 "Email" text, "IsActive" boolean not null default true, "DoctorId" uuid not null unique references public."Doctors"("Id") on delete restrict
);
create table if not exists public."ClinicServices" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicId" uuid not null references public."Clinics"("Id") on delete cascade,
 "Name" text not null, "Description" text, "Price" numeric(12,2) not null, "DurationMinutes" integer not null, "IsActive" boolean not null default true,
 constraint "CK_ClinicService_Duration" check ("DurationMinutes" > 0), constraint "CK_ClinicService_Price" check ("Price" >= 0)
);
create table if not exists public."WorkingHours" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicId" uuid not null references public."Clinics"("Id") on delete cascade,
 "DayOfWeek" integer not null check ("DayOfWeek" between 0 and 6),
 "OpensAt" time not null, "ClosesAt" time not null, "IsClosed" boolean not null default false,
 constraint "CK_WorkingHours_Range" check ("IsClosed" or "OpensAt" < "ClosesAt"),
 constraint "UX_WorkingHours_Clinic_Day" unique ("ClinicId","DayOfWeek")
);
create table if not exists public."Appointments" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
 "DoctorId" uuid not null references public."Doctors"("Id") on delete restrict,
 "PatientId" uuid not null references public."Patients"("Id") on delete restrict,
 "ClinicServiceId" uuid references public."ClinicServices"("Id") on delete restrict,
 "StartsAt" timestamptz not null, "EndsAt" timestamptz not null,
 "Status" text not null default 'Pending', "PatientNotes" text, "CancellationReason" text,
 constraint "CK_Appointment_ValidTime" check ("StartsAt" < "EndsAt")
);
create table if not exists public."MedicalRecords" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
 "AppointmentId" uuid not null unique references public."Appointments"("Id") on delete restrict,
 "DoctorId" uuid not null references public."Doctors"("Id") on delete restrict,
 "PatientId" uuid not null references public."Patients"("Id") on delete restrict,
 "Diagnosis" text not null, "Symptoms" text, "Notes" text, "TreatmentPlan" text
);
create table if not exists public."Prescriptions" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "MedicalRecordId" uuid not null references public."MedicalRecords"("Id") on delete restrict,
 "DoctorId" uuid not null references public."Doctors"("Id") on delete restrict,
 "PatientId" uuid not null references public."Patients"("Id") on delete restrict,
 "IssuedAt" timestamptz not null default now(), "Notes" text, "IsActive" boolean not null default true
);
create table if not exists public."PrescriptionItems" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "PrescriptionId" uuid not null references public."Prescriptions"("Id") on delete cascade,
 "MedicationName" text not null, "Dosage" text, "Frequency" text, "Duration" text, "Instructions" text
);
create table if not exists public."SubscriptionPlans" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "Name" text not null, "Description" text, "Price" numeric(12,2) not null,
 "Currency" text not null default 'EGP', "DurationInDays" integer not null, "IsActive" boolean not null default true,
 constraint "CK_SubscriptionPlan_Price" check ("Price" >= 0), constraint "CK_SubscriptionPlan_Duration" check ("DurationInDays" > 0)
);
create table if not exists public."ClinicSubscriptions" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
 "SubscriptionPlanId" uuid not null references public."SubscriptionPlans"("Id") on delete restrict,
 "StartsAt" timestamptz not null, "EndsAt" timestamptz not null,
 "Status" text not null default 'Pending', "AutoRenew" boolean not null default false,
 constraint "CK_ClinicSubscription_Range" check ("StartsAt" < "EndsAt")
);
create table if not exists public."Payments" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "ClinicSubscriptionId" uuid not null references public."ClinicSubscriptions"("Id") on delete restrict,
 "Amount" numeric(12,2) not null, "Currency" text not null default 'EGP', "Status" text not null default 'Pending',
 "PaymentProvider" text, "ProviderTransactionId" text, "PaidAt" timestamptz,
 constraint "CK_Payment_Amount" check ("Amount" >= 0)
);
create table if not exists public."Notifications" (
 "Id" uuid primary key, "CreatedAt" timestamptz not null default now(), "UpdatedAt" timestamptz,
 "RecipientAuthUserId" text not null, "Title" text not null, "Message" text not null,
 "Type" text not null, "IsRead" boolean not null default false, "ReadAt" timestamptz
);

create index if not exists "IX_Appointments_Doctor_StartsAt" on public."Appointments" ("DoctorId","StartsAt");
create index if not exists "IX_Appointments_Patient_StartsAt" on public."Appointments" ("PatientId","StartsAt");
create index if not exists "IX_Notifications_Recipient_IsRead" on public."Notifications" ("RecipientAuthUserId","IsRead");

alter table public."Appointments" add constraint "EX_Appointment_Doctor_NoOverlap"
 exclude using gist ("DoctorId" with =, tstzrange("StartsAt","EndsAt",'[)') with &&)
 where ("Status" not in ('Cancelled','Canceled','Rejected'));

-- RLS is enabled and public Data API roles receive no table privileges.
-- The Android client must call the ASP.NET API; it must not query these tables directly.
do $$
declare t text;
begin
 foreach t in array array['Doctors','Patients','Clinics','ClinicServices','WorkingHours','Appointments','MedicalRecords','Prescriptions','PrescriptionItems','SubscriptionPlans','ClinicSubscriptions','Payments','Notifications']
 loop
  execute format('alter table public.%I enable row level security', t);
  execute format('revoke all on table public.%I from anon, authenticated', t);
 end loop;
end $$;
