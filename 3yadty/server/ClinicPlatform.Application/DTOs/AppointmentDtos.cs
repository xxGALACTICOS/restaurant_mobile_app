namespace ClinicPlatform.Application.DTOs;

public sealed record AppointmentResponse(Guid Id, Guid ClinicId, Guid DoctorId, Guid PatientId, Guid? ClinicServiceId, DateTimeOffset StartsAt, DateTimeOffset EndsAt, string Status, string? PatientNotes, int? QueueTicketNumber = null, int? EstimatedWaitMinutes = null);
public sealed record CreateAppointmentRequest(Guid ClinicId, Guid? ClinicServiceId, DateTimeOffset StartsAt, string? PatientNotes);
public sealed record AvailableSlotsRequest(Guid ClinicId, Guid? ServiceId, DateOnly Date, int? DurationMinutes);
public sealed record AvailableSlotResponse(DateTimeOffset StartsAt, DateTimeOffset EndsAt);
public sealed record RescheduleAppointmentRequest(DateTimeOffset StartsAt);
public sealed record UpdateAppointmentStatusRequest(string Status, string? CancellationReason);
