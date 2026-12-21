-- 3yadty database baseline
-- Recreates the current application schema on a NEW, EMPTY Supabase project.
-- Do not run this against an existing database: it is a bootstrap snapshot, not an upgrade script.
-- Existing Supabase migration history is intentionally preserved.

-- ===== Consolidated from 000_initial_schema_rls.sql =====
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

-- ===== Consolidated from 005_remove_admin_approval.sql =====
-- Remove the retired Admin approval workflow. Doctors become active at registration.
-- Keep RLS ownership checks and IsActive as an account-level safety switch.
-- Defense in depth: doctor-owned RLS policies are restricted to active doctor accounts.
-- The API also enforces approval in service methods; this protects direct Supabase access.

drop policy if exists "doctor manages own clinic" on public."Clinics";
create policy "doctor manages own clinic" on public."Clinics" for all to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="Clinics"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Doctors" d where d."Id"="Clinics"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor manages clinic services" on public."ClinicServices";
create policy "doctor manages clinic services" on public."ClinicServices" for all to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "read clinic services" on public."ClinicServices";
create policy "read clinic services" on public."ClinicServices" for select to authenticated
using ("IsActive" or exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor starts clinic subscription" on public."ClinicSubscriptions";
create policy "doctor starts clinic subscription" on public."ClinicSubscriptions" for insert to authenticated
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor reads clinic subscriptions" on public."ClinicSubscriptions";
create policy "doctor reads clinic subscriptions" on public."ClinicSubscriptions" for select to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor cancels clinic subscription" on public."ClinicSubscriptions";
create policy "doctor cancels clinic subscription" on public."ClinicSubscriptions" for update to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor reads own profile" on public."Doctors";
create policy "doctor reads own profile" on public."Doctors" for select to authenticated
using ("AuthUserId"=(select auth.uid())::text);

drop policy if exists "doctor updates own profile" on public."Doctors";
create policy "doctor updates own profile" on public."Doctors" for update to authenticated
using ("AuthUserId"=(select auth.uid())::text and "IsActive")
with check ("AuthUserId"=(select auth.uid())::text and "IsActive");

drop policy if exists "doctor creates medical records" on public."MedicalRecords";
create policy "doctor creates medical records" on public."MedicalRecords" for insert to authenticated
with check (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive")
and exists (select 1 from public."Appointments" a where a."Id"="MedicalRecords"."AppointmentId" and a."DoctorId"="MedicalRecords"."DoctorId" and a."PatientId"="MedicalRecords"."PatientId"));

drop policy if exists "doctor updates medical records" on public."MedicalRecords";
create policy "doctor updates medical records" on public."MedicalRecords" for update to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "participants read medical records" on public."MedicalRecords";
create policy "participants read medical records" on public."MedicalRecords" for select to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="MedicalRecords"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor reads own clinic payments" on public."Payments";
create policy "doctor reads own clinic payments" on public."Payments" for select to authenticated
using (exists (select 1 from public."ClinicSubscriptions" s join public."Clinics" c on c."Id"=s."ClinicId" join public."Doctors" d on d."Id"=c."DoctorId" where s."Id"="Payments"."ClinicSubscriptionId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor manages own prescription items" on public."PrescriptionItems";
create policy "doctor manages own prescription items" on public."PrescriptionItems" for all to authenticated
using (exists (select 1 from public."Prescriptions" p join public."Doctors" d on d."Id"=p."DoctorId" where p."Id"="PrescriptionItems"."PrescriptionId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Prescriptions" p join public."Doctors" d on d."Id"=p."DoctorId" where p."Id"="PrescriptionItems"."PrescriptionId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor manages prescriptions" on public."Prescriptions";
create policy "doctor manages prescriptions" on public."Prescriptions" for all to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="Prescriptions"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Doctors" d where d."Id"="Prescriptions"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "doctor manages working hours" on public."WorkingHours";
create policy "doctor manages working hours" on public."WorkingHours" for all to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="WorkingHours"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="WorkingHours"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "participants read appointments" on public."Appointments";
create policy "participants read appointments" on public."Appointments" for select to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

drop policy if exists "participants update appointment" on public."Appointments";
create policy "participants update appointment" on public."Appointments" for update to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"))
with check (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive"));

alter table public."Doctors" alter column "IsActive" set default true;
update public."Doctors" set "IsActive" = true;
alter table public."Doctors" drop constraint if exists "CK_Doctors_ApprovalStatus";
alter table public."Doctors" drop column if exists "ApprovalStatus";
alter table public."Doctors" drop column if exists "RejectionReason";

-- ===== Consolidated from 006_cliniccare_features.sql =====
-- ClinicCare backend feature expansion
alter table public."Clinics" add column if not exists "Latitude" double precision;
alter table public."Clinics" add column if not exists "Longitude" double precision;

create table if not exists public."QueueTickets" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
  "AppointmentId" uuid not null unique references public."Appointments"("Id") on delete restrict,
  "TicketNumber" integer not null check ("TicketNumber" > 0),
  "QueueDate" date not null,
  "Status" text not null default 'Waiting' check ("Status" in ('Waiting','Called','InConsultation','Completed','NoShow')),
  "CheckedInAt" timestamptz not null default now(),
  "CalledAt" timestamptz,
  "StartedAt" timestamptz,
  "CompletedAt" timestamptz,
  "EstimatedWaitMinutes" integer not null default 0 check ("EstimatedWaitMinutes" >= 0),
  constraint "UQ_QueueTickets_Clinic_Date_Number" unique ("ClinicId","QueueDate","TicketNumber")
);
create index if not exists "IX_QueueTickets_Clinic_Date_Status" on public."QueueTickets" ("ClinicId","QueueDate","Status");

create table if not exists public."ClinicReviews" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
  "AppointmentId" uuid not null unique references public."Appointments"("Id") on delete restrict,
  "PatientId" uuid not null references public."Patients"("Id") on delete restrict,
  "Rating" integer not null check ("Rating" between 1 and 5),
  "Comment" varchar(2000),
  "IsVisible" boolean not null default true
);
create index if not exists "IX_ClinicReviews_Clinic_Created" on public."ClinicReviews" ("ClinicId","CreatedAt" desc);

create table if not exists public."FavoriteClinics" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "PatientId" uuid not null references public."Patients"("Id") on delete cascade,
  "ClinicId" uuid not null references public."Clinics"("Id") on delete cascade,
  constraint "UQ_FavoriteClinics_Patient_Clinic" unique ("PatientId","ClinicId")
);

create table if not exists public."ClinicExpenses" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "ClinicId" uuid not null references public."Clinics"("Id") on delete cascade,
  "Title" varchar(120) not null,
  "Category" varchar(80),
  "Amount" numeric(12,2) not null check ("Amount" > 0),
  "ExpenseDate" date not null,
  "Notes" varchar(2000)
);
create index if not exists "IX_ClinicExpenses_Clinic_Date" on public."ClinicExpenses" ("ClinicId","ExpenseDate");

create table if not exists public."AiConversations" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "OwnerAuthUserId" text not null,
  "Title" varchar(100)
);
create index if not exists "IX_AiConversations_Owner_Created" on public."AiConversations" ("OwnerAuthUserId","CreatedAt" desc);

create table if not exists public."AiMessages" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "ConversationId" uuid not null references public."AiConversations"("Id") on delete cascade,
  "Role" varchar(20) not null check ("Role" in ('user','assistant')),
  "Content" text not null
);
create index if not exists "IX_AiMessages_Conversation_Created" on public."AiMessages" ("ConversationId","CreatedAt");

alter table public."QueueTickets" enable row level security;
alter table public."ClinicReviews" enable row level security;
alter table public."FavoriteClinics" enable row level security;
alter table public."ClinicExpenses" enable row level security;
alter table public."AiConversations" enable row level security;
alter table public."AiMessages" enable row level security;

drop policy if exists "queue_ticket_patient_or_clinic_doctor_read" on public."QueueTickets";
create policy "queue_ticket_patient_or_clinic_doctor_read" on public."QueueTickets" for select to authenticated using (
  exists(select 1 from public."Appointments" a join public."Patients" p on p."Id"=a."PatientId" where a."Id"="QueueTickets"."AppointmentId" and p."AuthUserId"=(select auth.uid())::text)
  or exists(select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="QueueTickets"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive")
);
drop policy if exists "clinic_reviews_public_read" on public."ClinicReviews";
create policy "clinic_reviews_public_read" on public."ClinicReviews" for select to authenticated using ("IsVisible"=true);
drop policy if exists "clinic_reviews_patient_insert" on public."ClinicReviews";
create policy "clinic_reviews_patient_insert" on public."ClinicReviews" for insert to authenticated with check (
  exists(select 1 from public."Appointments" a join public."Patients" p on p."Id"=a."PatientId" where a."Id"=public."ClinicReviews"."AppointmentId" and a."ClinicId"=public."ClinicReviews"."ClinicId" and a."Status"='Completed' and p."Id"=public."ClinicReviews"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
);
do $$
begin
  if not exists (select 1 from pg_constraint where conname='CK_Clinics_Latitude_Range') then
    alter table public."Clinics" add constraint "CK_Clinics_Latitude_Range" check ("Latitude" is null or "Latitude" between -90 and 90);
  end if;
  if not exists (select 1 from pg_constraint where conname='CK_Clinics_Longitude_Range') then
    alter table public."Clinics" add constraint "CK_Clinics_Longitude_Range" check ("Longitude" is null or "Longitude" between -180 and 180);
  end if;
end $$;
drop policy if exists "favorite_clinics_owner_all" on public."FavoriteClinics";
create policy "favorite_clinics_owner_all" on public."FavoriteClinics" for all to authenticated using (
  exists(select 1 from public."Patients" p where p."Id"="PatientId" and p."AuthUserId"=(select auth.uid())::text)
) with check (
  exists(select 1 from public."Patients" p where p."Id"="PatientId" and p."AuthUserId"=(select auth.uid())::text)
);
drop policy if exists "clinic_expenses_owner_all" on public."ClinicExpenses";
create policy "clinic_expenses_owner_all" on public."ClinicExpenses" for all to authenticated using (
  exists(select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive")
) with check (
  exists(select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."IsActive")
);
drop policy if exists "ai_conversations_owner_all" on public."AiConversations";
create policy "ai_conversations_owner_all" on public."AiConversations" for all to authenticated using ("OwnerAuthUserId"=(select auth.uid())::text) with check ("OwnerAuthUserId"=(select auth.uid())::text);
drop policy if exists "ai_messages_owner_all" on public."AiMessages";
create policy "ai_messages_owner_all" on public."AiMessages" for all to authenticated using (
  exists(select 1 from public."AiConversations" c where c."Id"="ConversationId" and c."OwnerAuthUserId"=(select auth.uid())::text)
) with check (
  exists(select 1 from public."AiConversations" c where c."Id"="ConversationId" and c."OwnerAuthUserId"=(select auth.uid())::text)
);

-- The Admin role has been retired; subscription plans are read-only through the application.
drop policy if exists "admins manage subscription plans" on public."SubscriptionPlans";

-- ===== Consolidated from 007_queue_reservations.sql =====
ALTER TABLE public."QueueTickets" ALTER COLUMN "CheckedInAt" DROP NOT NULL;
CREATE INDEX IF NOT EXISTS "IX_QueueTickets_ClinicId_QueueDate_Status" ON public."QueueTickets" ("ClinicId", "QueueDate", "Status");

-- ===== Consolidated from 008_clinic_images.sql =====
ALTER TABLE public."Clinics" ADD COLUMN IF NOT EXISTS "ImageUrl" text;

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('clinic-images', 'clinic-images', true, 5242880, ARRAY['image/jpeg','image/png','image/webp'])
ON CONFLICT (id) DO UPDATE
SET public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS "clinic_images_insert_owner" ON storage.objects;
DROP POLICY IF EXISTS "clinic_images_update_owner" ON storage.objects;
DROP POLICY IF EXISTS "clinic_images_delete_owner" ON storage.objects;

CREATE POLICY "clinic_images_insert_owner"
ON storage.objects FOR INSERT TO authenticated
WITH CHECK (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "clinic_images_update_owner"
ON storage.objects FOR UPDATE TO authenticated
USING (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text)
WITH CHECK (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "clinic_images_delete_owner"
ON storage.objects FOR DELETE TO authenticated
USING (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

-- ===== Consolidated from 009_remove_duplicate_queue_index.sql =====
-- Removes a duplicate queue index; IX_QueueTickets_ClinicId_QueueDate_Status is retained.
DROP INDEX IF EXISTS public."IX_QueueTickets_Clinic_Date_Status";

-- ===== Consolidated from 010_clinic_revenue_ledger.sql =====
create table if not exists public."ClinicRevenueTransactions" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "ClinicId" uuid not null references public."Clinics"("Id") on delete restrict,
  "AppointmentId" uuid null references public."Appointments"("Id") on delete restrict,
  "Amount" numeric(12,2) not null check ("Amount" > 0),
  "Currency" varchar(3) not null default 'EGP',
  "Type" varchar(20) not null check ("Type" in ('Collection','Refund')),
  "PaymentMethod" varchar(30) not null check ("PaymentMethod" in ('Cash','Card','BankTransfer','Wallet','Other')),
  "Reference" varchar(120),
  "Notes" varchar(1000),
  "RecordedAt" timestamptz not null default now()
);
create index if not exists "IX_ClinicRevenueTransactions_Clinic_RecordedAt"
  on public."ClinicRevenueTransactions" ("ClinicId","RecordedAt" desc);
create index if not exists "IX_ClinicRevenueTransactions_Appointment"
  on public."ClinicRevenueTransactions" ("AppointmentId") where "AppointmentId" is not null;

alter table public."ClinicRevenueTransactions" enable row level security;
drop policy if exists "clinic_revenue_owner_read" on public."ClinicRevenueTransactions";
create policy "clinic_revenue_owner_read" on public."ClinicRevenueTransactions"
  for select to authenticated using (
    exists (
      select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId"
      where c."Id"="ClinicRevenueTransactions"."ClinicId"
        and d."AuthUserId"=(select auth.uid())::text and d."IsActive"
    )
  );
drop policy if exists "clinic_revenue_owner_insert" on public."ClinicRevenueTransactions";
create policy "clinic_revenue_owner_insert" on public."ClinicRevenueTransactions"
  for insert to authenticated with check (
    exists (
      select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId"
      where c."Id"="ClinicRevenueTransactions"."ClinicId"
        and d."AuthUserId"=(select auth.uid())::text and d."IsActive"
    )
    and (
      "AppointmentId" is null or exists (
        select 1 from public."Appointments" a
        where a."Id"="ClinicRevenueTransactions"."AppointmentId"
          and a."ClinicId"="ClinicRevenueTransactions"."ClinicId"
      )
    )
  );

-- ===== Consolidated from 011_push_devices.sql =====
create table if not exists public."PushDevices" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "AuthUserId" text not null,
  "Token" text not null unique,
  "Platform" varchar(10) not null check ("Platform" in ('Android','iOS')),
  "DeviceId" varchar(200),
  "IsActive" boolean not null default true,
  "LastSeenAt" timestamptz not null default now()
);
create index if not exists "IX_PushDevices_User_Active"
  on public."PushDevices" ("AuthUserId","IsActive");
alter table public."PushDevices" enable row level security;
drop policy if exists "push_devices_owner_read" on public."PushDevices";
create policy "push_devices_owner_read" on public."PushDevices"
  for select to authenticated using ("AuthUserId"=(select auth.uid())::text);
drop policy if exists "push_devices_owner_insert" on public."PushDevices";
create policy "push_devices_owner_insert" on public."PushDevices"
  for insert to authenticated with check ("AuthUserId"=(select auth.uid())::text);
drop policy if exists "push_devices_owner_update" on public."PushDevices";
create policy "push_devices_owner_update" on public."PushDevices"
  for update to authenticated using ("AuthUserId"=(select auth.uid())::text)
  with check ("AuthUserId"=(select auth.uid())::text);

-- ===== Consolidated from 012_foreign_key_indexes.sql =====
create index if not exists "IX_Appointments_ClinicId" on public."Appointments" ("ClinicId");
create index if not exists "IX_Appointments_ClinicServiceId" on public."Appointments" ("ClinicServiceId");
create index if not exists "IX_ClinicReviews_PatientId" on public."ClinicReviews" ("PatientId");
create index if not exists "IX_ClinicServices_ClinicId" on public."ClinicServices" ("ClinicId");
create index if not exists "IX_ClinicSubscriptions_ClinicId" on public."ClinicSubscriptions" ("ClinicId");
create index if not exists "IX_ClinicSubscriptions_SubscriptionPlanId" on public."ClinicSubscriptions" ("SubscriptionPlanId");
create index if not exists "IX_FavoriteClinics_ClinicId" on public."FavoriteClinics" ("ClinicId");
create index if not exists "IX_MedicalRecords_ClinicId" on public."MedicalRecords" ("ClinicId");
create index if not exists "IX_MedicalRecords_DoctorId" on public."MedicalRecords" ("DoctorId");
create index if not exists "IX_MedicalRecords_PatientId" on public."MedicalRecords" ("PatientId");
create index if not exists "IX_Payments_ClinicSubscriptionId" on public."Payments" ("ClinicSubscriptionId");
create index if not exists "IX_PrescriptionItems_PrescriptionId" on public."PrescriptionItems" ("PrescriptionId");
create index if not exists "IX_Prescriptions_DoctorId" on public."Prescriptions" ("DoctorId");
create index if not exists "IX_Prescriptions_MedicalRecordId" on public."Prescriptions" ("MedicalRecordId");
create index if not exists "IX_Prescriptions_PatientId" on public."Prescriptions" ("PatientId");

-- ===== Consolidated from 013_patient_images_storage.sql =====
-- Patient profile image storage. Objects are uploaded with the patient's Supabase access token.
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('patient-images', 'patient-images', true, 5242880, ARRAY['image/jpeg','image/png','image/webp'])
ON CONFLICT (id) DO UPDATE
SET public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS "patient_images_insert_owner" ON storage.objects;
DROP POLICY IF EXISTS "patient_images_update_owner" ON storage.objects;
DROP POLICY IF EXISTS "patient_images_delete_owner" ON storage.objects;

CREATE POLICY "patient_images_insert_owner"
ON storage.objects FOR INSERT TO authenticated
WITH CHECK (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "patient_images_update_owner"
ON storage.objects FOR UPDATE TO authenticated
USING (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text)
WITH CHECK (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "patient_images_delete_owner"
ON storage.objects FOR DELETE TO authenticated
USING (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

ALTER TABLE public."Patients"
ADD COLUMN IF NOT EXISTS "ImageUrl" text;

-- ===== Consolidated from 014_clinic_booking_periods.sql =====
CREATE TABLE IF NOT EXISTS public."ClinicBookingPeriods" (
    "Id" uuid PRIMARY KEY,
    "CreatedAt" timestamptz NOT NULL DEFAULT now(),
    "UpdatedAt" timestamptz NULL,
    "ClinicId" uuid NOT NULL REFERENCES public."Clinics"("Id") ON DELETE CASCADE,
    "DayOfWeek" integer NOT NULL CHECK ("DayOfWeek" BETWEEN 0 AND 6),
    "Name" varchar(50) NOT NULL,
    "StartsAt" time NOT NULL,
    "EndsAt" time NOT NULL,
    "Capacity" integer NOT NULL CHECK ("Capacity" BETWEEN 1 AND 500),
    "IsActive" boolean NOT NULL DEFAULT true,
    CONSTRAINT "CK_ClinicBookingPeriods_ValidTime" CHECK ("StartsAt" < "EndsAt"),
    CONSTRAINT "UQ_ClinicBookingPeriods_Clinic_Day_Name" UNIQUE ("ClinicId", "DayOfWeek", "Name")
);

ALTER TABLE public."Appointments"
    ADD COLUMN IF NOT EXISTS "BookingPeriodId" uuid NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conname = 'FK_Appointments_ClinicBookingPeriods_BookingPeriodId'
    ) THEN
        ALTER TABLE public."Appointments"
            ADD CONSTRAINT "FK_Appointments_ClinicBookingPeriods_BookingPeriodId"
            FOREIGN KEY ("BookingPeriodId")
            REFERENCES public."ClinicBookingPeriods"("Id")
            ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS "IX_Appointments_BookingPeriodId"
    ON public."Appointments" ("BookingPeriodId");

CREATE INDEX IF NOT EXISTS "IX_ClinicBookingPeriods_Clinic_Day_Active"
    ON public."ClinicBookingPeriods" ("ClinicId", "DayOfWeek", "IsActive");

ALTER TABLE public."ClinicBookingPeriods" ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "clinic_booking_periods_read_active" ON public."ClinicBookingPeriods";
CREATE POLICY "clinic_booking_periods_read_active"
ON public."ClinicBookingPeriods" FOR SELECT TO anon, authenticated
USING ("IsActive" = true);

DROP POLICY IF EXISTS "clinic_booking_periods_owner_manage" ON public."ClinicBookingPeriods";
CREATE POLICY "clinic_booking_periods_owner_manage"
ON public."ClinicBookingPeriods" FOR ALL TO authenticated
USING (
    EXISTS (
        SELECT 1
        FROM public."Clinics" c
        JOIN public."Doctors" d ON d."Id" = c."DoctorId"
        WHERE c."Id" = "ClinicId"
          AND d."AuthUserId" = auth.uid()::text
    )
)
WITH CHECK (
    EXISTS (
        SELECT 1
        FROM public."Clinics" c
        JOIN public."Doctors" d ON d."Id" = c."DoctorId"
        WHERE c."Id" = "ClinicId"
          AND d."AuthUserId" = auth.uid()::text
    )
);

-- ===== Consolidated from 015_separate_patient_clinic_ai.sql =====
ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "AssistantType" text NOT NULL DEFAULT 'Patient';

ALTER TABLE public."AiConversations"
    DROP CONSTRAINT IF EXISTS "CK_AiConversations_AssistantType";

ALTER TABLE public."AiConversations"
    ADD CONSTRAINT "CK_AiConversations_AssistantType"
    CHECK ("AssistantType" IN ('Patient', 'Clinic'));

CREATE INDEX IF NOT EXISTS "IX_AiConversations_Owner_Assistant_Created"
    ON public."AiConversations" ("OwnerAuthUserId", "AssistantType", "CreatedAt" DESC);

-- ===== Consolidated from 016_ai_action_confirmation.sql =====
ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "PendingActionJson" text NULL;

ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "PendingActionExpiresAt" timestamptz NULL;

CREATE INDEX IF NOT EXISTS "IX_AiConversations_Owner_PendingActionExpiresAt"
    ON public."AiConversations" ("OwnerAuthUserId", "PendingActionExpiresAt")
    WHERE "PendingActionJson" IS NOT NULL;

-- ===== Policies from the original ownership RLS migrations =====
CREATE POLICY "patient reads own profile"
ON public."Patients" FOR SELECT TO authenticated
USING ("AuthUserId" = (SELECT auth.uid())::text);

CREATE POLICY "patient updates own profile"
ON public."Patients" FOR UPDATE TO authenticated
USING ("AuthUserId" = (SELECT auth.uid())::text)
WITH CHECK ("AuthUserId" = (SELECT auth.uid())::text);

CREATE POLICY "patient books own appointment"
ON public."Appointments" FOR INSERT TO authenticated
WITH CHECK (
    EXISTS (
        SELECT 1 FROM public."Patients" p
        WHERE p."Id" = "Appointments"."PatientId"
          AND p."AuthUserId" = (SELECT auth.uid())::text
    )
    AND EXISTS (
        SELECT 1 FROM public."Clinics" c
        WHERE c."Id" = "Appointments"."ClinicId"
          AND c."DoctorId" = "Appointments"."DoctorId"
          AND c."IsActive"
    )
);

CREATE POLICY "user deletes own notifications"
ON public."Notifications" FOR DELETE TO authenticated
USING ("RecipientAuthUserId" = (SELECT auth.uid())::text);

CREATE POLICY "user reads own notifications"
ON public."Notifications" FOR SELECT TO authenticated
USING ("RecipientAuthUserId" = (SELECT auth.uid())::text);

CREATE POLICY "user updates own notifications"
ON public."Notifications" FOR UPDATE TO authenticated
USING ("RecipientAuthUserId" = (SELECT auth.uid())::text)
WITH CHECK ("RecipientAuthUserId" = (SELECT auth.uid())::text);

CREATE POLICY "read active subscription plans"
ON public."SubscriptionPlans" FOR SELECT TO authenticated
USING ("IsActive");

-- ===== Consolidated from supabase/migrations/20261219113817_queue_ticket_status_lifecycle.sql =====
-- Align the database queue status constraint with the backend queue lifecycle.
-- The API creates Booked tickets before check-in and marks cancelled tickets as Cancelled.
DO $migration$
DECLARE
    constraint_record record;
BEGIN
    FOR constraint_record IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public."QueueTickets"'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%"Status"%'
    LOOP
        EXECUTE format(
            'ALTER TABLE public."QueueTickets" DROP CONSTRAINT %I',
            constraint_record.conname
        );
    END LOOP;

    ALTER TABLE public."QueueTickets"
        ADD CONSTRAINT "CK_QueueTickets_Status"
        CHECK ("Status" IN (
            'Booked',
            'Waiting',
            'Called',
            'InConsultation',
            'Completed',
            'NoShow',
            'Cancelled'
        ));
END
$migration$;

-- Protect the one-active-consultation invariant even under concurrent requests.
CREATE UNIQUE INDEX IF NOT EXISTS "UX_QueueTickets_OneActiveConsultationPerClinic"
    ON public."QueueTickets" ("ClinicId", "QueueDate")
    WHERE "Status" = 'InConsultation';

-- ===== Consolidated from supabase/migrations/20261219113820_manual_appointment_booking.sql =====
-- Distinguish patient-created online bookings from bookings entered by clinic staff.
ALTER TABLE public."Appointments"
    ADD COLUMN IF NOT EXISTS "BookingSource" text NOT NULL DEFAULT 'Online';

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'public."Appointments"'::regclass
          AND conname = 'CK_Appointments_BookingSource'
    ) THEN
        ALTER TABLE public."Appointments"
            ADD CONSTRAINT "CK_Appointments_BookingSource"
            CHECK ("BookingSource" IN ('Online', 'Manual'));
    END IF;
END
$migration$;

-- ===== Consolidated from supabase/migrations/20261219114000_one_active_consultation_per_clinic.sql =====
-- An active consultation is unique to a clinic, not only to a queue date.
DROP INDEX IF EXISTS public."UX_QueueTickets_OneActiveConsultationPerClinic";

CREATE UNIQUE INDEX "UX_QueueTickets_OneActiveConsultationPerClinic"
    ON public."QueueTickets" ("ClinicId")
    WHERE "Status" = 'InConsultation';

-- ===== Final RLS policy state =====
-- Applied to Supabase project juxfxsmcsmsqiwnltdjx as migration
-- consolidate_overlapping_rls_policies.
-- Replaces overlapping permissive ALL + SELECT policies with one SELECT policy
-- and separate owner-only write policies. Effective read/write ownership is preserved.

DROP POLICY IF EXISTS "clinic_booking_periods_owner_manage" ON public."ClinicBookingPeriods";
DROP POLICY IF EXISTS "clinic_booking_periods_read_active" ON public."ClinicBookingPeriods";
CREATE POLICY "clinic_booking_periods_read" ON public."ClinicBookingPeriods" FOR SELECT TO anon, authenticated
USING ("IsActive" OR EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicBookingPeriods"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text));
CREATE POLICY "clinic_booking_periods_owner_insert" ON public."ClinicBookingPeriods" FOR INSERT TO authenticated
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicBookingPeriods"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text));
CREATE POLICY "clinic_booking_periods_owner_update" ON public."ClinicBookingPeriods" FOR UPDATE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicBookingPeriods"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text))
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicBookingPeriods"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text));
CREATE POLICY "clinic_booking_periods_owner_delete" ON public."ClinicBookingPeriods" FOR DELETE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicBookingPeriods"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text));

DROP POLICY IF EXISTS "doctor manages clinic services" ON public."ClinicServices";
DROP POLICY IF EXISTS "read clinic services" ON public."ClinicServices";
CREATE POLICY "clinic_services_read" ON public."ClinicServices" FOR SELECT TO authenticated
USING ("IsActive" OR EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicServices"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "clinic_services_owner_insert" ON public."ClinicServices" FOR INSERT TO authenticated
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicServices"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "clinic_services_owner_update" ON public."ClinicServices" FOR UPDATE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicServices"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"))
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicServices"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "clinic_services_owner_delete" ON public."ClinicServices" FOR DELETE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="ClinicServices"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));

DROP POLICY IF EXISTS "doctor manages prescriptions" ON public."Prescriptions";
DROP POLICY IF EXISTS "participants read prescriptions" ON public."Prescriptions";
CREATE POLICY "prescriptions_participant_read" ON public."Prescriptions" FOR SELECT TO authenticated
USING (
 EXISTS (SELECT 1 FROM public."Patients" p WHERE p."Id"="Prescriptions"."PatientId" AND p."AuthUserId"=(SELECT auth.uid())::text)
 OR EXISTS (SELECT 1 FROM public."Doctors" d WHERE d."Id"="Prescriptions"."DoctorId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive")
);
CREATE POLICY "prescriptions_doctor_insert" ON public."Prescriptions" FOR INSERT TO authenticated
WITH CHECK (EXISTS (SELECT 1 FROM public."Doctors" d WHERE d."Id"="Prescriptions"."DoctorId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "prescriptions_doctor_update" ON public."Prescriptions" FOR UPDATE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Doctors" d WHERE d."Id"="Prescriptions"."DoctorId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"))
WITH CHECK (EXISTS (SELECT 1 FROM public."Doctors" d WHERE d."Id"="Prescriptions"."DoctorId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "prescriptions_doctor_delete" ON public."Prescriptions" FOR DELETE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Doctors" d WHERE d."Id"="Prescriptions"."DoctorId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));

DROP POLICY IF EXISTS "doctor manages own prescription items" ON public."PrescriptionItems";
DROP POLICY IF EXISTS "read items for own prescriptions" ON public."PrescriptionItems";
CREATE POLICY "prescription_items_participant_read" ON public."PrescriptionItems" FOR SELECT TO authenticated
USING (
 EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Patients" pa ON pa."Id"=p."PatientId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND pa."AuthUserId"=(SELECT auth.uid())::text)
 OR EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Doctors" d ON d."Id"=p."DoctorId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive")
);
CREATE POLICY "prescription_items_doctor_insert" ON public."PrescriptionItems" FOR INSERT TO authenticated
WITH CHECK (EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Doctors" d ON d."Id"=p."DoctorId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "prescription_items_doctor_update" ON public."PrescriptionItems" FOR UPDATE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Doctors" d ON d."Id"=p."DoctorId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"))
WITH CHECK (EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Doctors" d ON d."Id"=p."DoctorId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "prescription_items_doctor_delete" ON public."PrescriptionItems" FOR DELETE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Prescriptions" p JOIN public."Doctors" d ON d."Id"=p."DoctorId" WHERE p."Id"="PrescriptionItems"."PrescriptionId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));

DROP POLICY IF EXISTS "doctor manages working hours" ON public."WorkingHours";
DROP POLICY IF EXISTS "read clinic working hours" ON public."WorkingHours";
CREATE POLICY "working_hours_read" ON public."WorkingHours" FOR SELECT TO authenticated USING (true);
CREATE POLICY "working_hours_owner_insert" ON public."WorkingHours" FOR INSERT TO authenticated
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="WorkingHours"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "working_hours_owner_update" ON public."WorkingHours" FOR UPDATE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="WorkingHours"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"))
WITH CHECK (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="WorkingHours"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
CREATE POLICY "working_hours_owner_delete" ON public."WorkingHours" FOR DELETE TO authenticated
USING (EXISTS (SELECT 1 FROM public."Clinics" c JOIN public."Doctors" d ON d."Id"=c."DoctorId" WHERE c."Id"="WorkingHours"."ClinicId" AND d."AuthUserId"=(SELECT auth.uid())::text AND d."IsActive"));
