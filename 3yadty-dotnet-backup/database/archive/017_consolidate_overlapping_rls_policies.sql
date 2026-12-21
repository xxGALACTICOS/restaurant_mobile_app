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
