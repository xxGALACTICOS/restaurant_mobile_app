-- Defense in depth: pending/rejected doctors cannot use doctor-owned RLS policies.
-- The API also enforces approval in service methods; this protects direct Supabase access.

drop policy if exists "doctor manages own clinic" on public."Clinics";
create policy "doctor manages own clinic" on public."Clinics" for all to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="Clinics"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive'))
with check (exists (select 1 from public."Doctors" d where d."Id"="Clinics"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor manages clinic services" on public."ClinicServices";
create policy "doctor manages clinic services" on public."ClinicServices" for all to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "read clinic services" on public."ClinicServices";
create policy "read clinic services" on public."ClinicServices" for select to authenticated
using ("IsActive" or exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicServices"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor starts clinic subscription" on public."ClinicSubscriptions";
create policy "doctor starts clinic subscription" on public."ClinicSubscriptions" for insert to authenticated
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor reads clinic subscriptions" on public."ClinicSubscriptions";
create policy "doctor reads clinic subscriptions" on public."ClinicSubscriptions" for select to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor cancels clinic subscription" on public."ClinicSubscriptions";
create policy "doctor cancels clinic subscription" on public."ClinicSubscriptions" for update to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive'))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="ClinicSubscriptions"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor reads own profile" on public."Doctors";
create policy "doctor reads own profile" on public."Doctors" for select to authenticated
using ("AuthUserId"=(select auth.uid())::text);

drop policy if exists "doctor updates own profile" on public."Doctors";
create policy "doctor updates own profile" on public."Doctors" for update to authenticated
using ("AuthUserId"=(select auth.uid())::text and "ApprovalStatus"='Approved' and "IsActive")
with check ("AuthUserId"=(select auth.uid())::text and "ApprovalStatus"='Approved' and "IsActive");

drop policy if exists "doctor creates medical records" on public."MedicalRecords";
create policy "doctor creates medical records" on public."MedicalRecords" for insert to authenticated
with check (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive")
and exists (select 1 from public."Appointments" a where a."Id"="MedicalRecords"."AppointmentId" and a."DoctorId"="MedicalRecords"."DoctorId" and a."PatientId"="MedicalRecords"."PatientId"));

drop policy if exists "doctor updates medical records" on public."MedicalRecords";
create policy "doctor updates medical records" on public."MedicalRecords" for update to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"))
with check (exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "participants read medical records" on public."MedicalRecords";
create policy "participants read medical records" on public."MedicalRecords" for select to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="MedicalRecords"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="MedicalRecords"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor reads own clinic payments" on public."Payments";
create policy "doctor reads own clinic payments" on public."Payments" for select to authenticated
using (exists (select 1 from public."ClinicSubscriptions" s join public."Clinics" c on c."Id"=s."ClinicId" join public."Doctors" d on d."Id"=c."DoctorId" where s."Id"="Payments"."ClinicSubscriptionId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor manages own prescription items" on public."PrescriptionItems";
create policy "doctor manages own prescription items" on public."PrescriptionItems" for all to authenticated
using (exists (select 1 from public."Prescriptions" p join public."Doctors" d on d."Id"=p."DoctorId" where p."Id"="PrescriptionItems"."PrescriptionId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"))
with check (exists (select 1 from public."Prescriptions" p join public."Doctors" d on d."Id"=p."DoctorId" where p."Id"="PrescriptionItems"."PrescriptionId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor manages prescriptions" on public."Prescriptions";
create policy "doctor manages prescriptions" on public."Prescriptions" for all to authenticated
using (exists (select 1 from public."Doctors" d where d."Id"="Prescriptions"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"))
with check (exists (select 1 from public."Doctors" d where d."Id"="Prescriptions"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "doctor manages working hours" on public."WorkingHours";
create policy "doctor manages working hours" on public."WorkingHours" for all to authenticated
using (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="WorkingHours"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive'))
with check (exists (select 1 from public."Clinics" c join public."Doctors" d on d."Id"=c."DoctorId" where c."Id"="WorkingHours"."ClinicId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "participants read appointments" on public."Appointments";
create policy "participants read appointments" on public."Appointments" for select to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));

drop policy if exists "participants update appointment" on public."Appointments";
create policy "participants update appointment" on public."Appointments" for update to authenticated
using (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"))
with check (exists (select 1 from public."Patients" p where p."Id"="Appointments"."PatientId" and p."AuthUserId"=(select auth.uid())::text)
or exists (select 1 from public."Doctors" d where d."Id"="Appointments"."DoctorId" and d."AuthUserId"=(select auth.uid())::text and d."ApprovalStatus"='Approved' and d."IsActive"));
