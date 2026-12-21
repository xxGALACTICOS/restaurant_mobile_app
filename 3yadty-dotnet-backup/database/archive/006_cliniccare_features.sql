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
