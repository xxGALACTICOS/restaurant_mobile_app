namespace ClinicPlatform.Application.DTOs;

public sealed record ClinicServiceResponse(Guid Id, Guid ClinicId, string Name, string? Description, decimal Price, int DurationMinutes, bool IsActive);
public sealed record CreateClinicServiceRequest(string Name, string? Description, decimal Price, int DurationMinutes);
public sealed record UpdateClinicServiceRequest(string Name, string? Description, decimal Price, int DurationMinutes);
