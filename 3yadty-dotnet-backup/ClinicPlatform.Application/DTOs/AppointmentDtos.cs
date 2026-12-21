namespace ClinicPlatform.Application.DTOs;

public sealed record AppointmentResponse(
    Guid Id,
    Guid ClinicId,
    Guid DoctorId,
    Guid PatientId,
    Guid? ClinicServiceId,
    DateTimeOffset StartsAt,
    DateTimeOffset EndsAt,
    string Status,
    string? PatientNotes,
    int? QueueTicketNumber = null,
    int? EstimatedWaitMinutes = null,
    string BookingSource = "Online",
    Guid? BookingPeriodId = null);

public sealed record CreateAppointmentRequest(
    Guid ClinicId,
    Guid? ClinicServiceId,
    DateTimeOffset? StartsAt,
    string? PatientNotes,
    Guid? BookingPeriodId = null,
    DateOnly? Date = null);

public sealed record CreateManualAppointmentRequest(
    Guid ClinicId,
    Guid? PatientId,
    string? PatientName,
    string? PatientPhone,
    string? PatientEmail,
    Guid? ClinicServiceId,
    DateTimeOffset? StartsAt,
    string? PatientNotes,
    Guid? BookingPeriodId = null,
    DateOnly? Date = null);

public sealed record AvailableSlotsRequest(
    Guid ClinicId,
    Guid? ServiceId,
    DateOnly Date,
    int? DurationMinutes,
    Guid? BookingPeriodId = null);

public sealed record AvailableSlotResponse(
    DateTimeOffset StartsAt,
    DateTimeOffset EndsAt,
    Guid? BookingPeriodId = null,
    string? PeriodName = null,
    int? RemainingCapacity = null);

public sealed record RescheduleAppointmentRequest(DateTimeOffset StartsAt, Guid? BookingPeriodId = null);
public sealed record UpdateAppointmentStatusRequest(string Status, string? CancellationReason);
