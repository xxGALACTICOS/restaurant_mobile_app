ALTER TABLE public."QueueTickets" ALTER COLUMN "CheckedInAt" DROP NOT NULL;
CREATE INDEX IF NOT EXISTS "IX_QueueTickets_ClinicId_QueueDate_Status" ON public."QueueTickets" ("ClinicId", "QueueDate", "Status");
