-- An active consultation is unique to a clinic, not only to a queue date.
DROP INDEX IF EXISTS public."UX_QueueTickets_OneActiveConsultationPerClinic";

CREATE UNIQUE INDEX "UX_QueueTickets_OneActiveConsultationPerClinic"
    ON public."QueueTickets" ("ClinicId")
    WHERE "Status" = 'InConsultation';
