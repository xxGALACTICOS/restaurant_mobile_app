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
