CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE "Appointments"
ADD CONSTRAINT "EX_Appointment_Doctor_NoOverlap"
EXCLUDE USING gist
(
    "DoctorId" WITH =,
    tstzrange("StartsAt", "EndsAt", '[)') WITH &&
)
WHERE ("Status" NOT IN ('Cancelled', 'Canceled', 'Rejected'));
