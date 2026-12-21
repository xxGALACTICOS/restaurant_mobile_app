namespace ClinicPlatform.Application.DTOs;

public sealed record ClinicResponse(Guid Id, string Name, string Address, string? Description, string? PhoneNumber, string? Email, bool IsActive, Guid DoctorId, string? ImageUrl = null);
public sealed record CreateClinicRequest(string Name, string Address, Guid DoctorId, string? Description, string? PhoneNumber, string? Email);
public sealed record UpdateClinicRequest(string Name, string Address, string? Description, string? PhoneNumber, string? Email);
public sealed record UpdateStatusRequest(bool IsActive);
