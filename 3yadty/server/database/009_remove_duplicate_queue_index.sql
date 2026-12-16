-- Removes a duplicate queue index; IX_QueueTickets_ClinicId_QueueDate_Status is retained.
DROP INDEX IF EXISTS public."IX_QueueTickets_Clinic_Date_Status";
