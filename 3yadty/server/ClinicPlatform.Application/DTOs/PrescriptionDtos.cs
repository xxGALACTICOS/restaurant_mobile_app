namespace ClinicPlatform.Application.DTOs;

public sealed record PrescriptionItemRequest(string MedicationName, string? Dosage, string? Frequency, string? Duration, string? Instructions);
public sealed record PrescriptionItemResponse(Guid Id, string MedicationName, string? Dosage, string? Frequency, string? Duration, string? Instructions);
public sealed record PrescriptionResponse(Guid Id, Guid MedicalRecordId, Guid DoctorId, Guid PatientId, DateTimeOffset IssuedAt, string? Notes, bool IsActive, IReadOnlyList<PrescriptionItemResponse> Items);
public sealed record CreatePrescriptionRequest(Guid MedicalRecordId, string? Notes, IReadOnlyList<PrescriptionItemRequest> Items);
public sealed record UpdatePrescriptionRequest(string? Notes, IReadOnlyList<PrescriptionItemRequest> Items);
