namespace ClinicPlatform.Application.DTOs;

public sealed record MedicalRecordResponse(Guid Id, Guid ClinicId, Guid AppointmentId, Guid DoctorId, Guid PatientId, string Diagnosis, string? Symptoms, string? Notes, string? TreatmentPlan, DateTimeOffset CreatedAt);
public sealed record CreateMedicalRecordRequest(Guid AppointmentId, string Diagnosis, string? Symptoms, string? Notes, string? TreatmentPlan);
public sealed record UpdateMedicalRecordRequest(string Diagnosis, string? Symptoms, string? Notes, string? TreatmentPlan);
