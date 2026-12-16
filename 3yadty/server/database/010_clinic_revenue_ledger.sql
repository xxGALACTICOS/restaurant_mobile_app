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
