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
