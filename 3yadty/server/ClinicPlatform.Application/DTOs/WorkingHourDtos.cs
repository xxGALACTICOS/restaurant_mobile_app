namespace ClinicPlatform.Application.DTOs;
public sealed record WorkingHourResponse(Guid Id, Guid ClinicId, DayOfWeek DayOfWeek, TimeOnly OpensAt, TimeOnly ClosesAt, bool IsClosed);
public sealed record WorkingHourRequest(DayOfWeek DayOfWeek, TimeOnly OpensAt, TimeOnly ClosesAt, bool IsClosed);
