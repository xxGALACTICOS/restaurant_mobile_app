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
