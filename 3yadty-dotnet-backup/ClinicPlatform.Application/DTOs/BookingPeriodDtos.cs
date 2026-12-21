namespace ClinicPlatform.Application.DTOs;

public sealed record BookingPeriodRequest(
    DayOfWeek DayOfWeek,
    string Name,
    TimeOnly StartsAt,
    TimeOnly EndsAt,
    int Capacity,
    bool IsActive = true);

public sealed record BookingPeriodResponse(
    Guid Id,
    Guid ClinicId,
    DayOfWeek DayOfWeek,
    string Name,
    TimeOnly StartsAt,
    TimeOnly EndsAt,
    int Capacity,
    bool IsActive);
