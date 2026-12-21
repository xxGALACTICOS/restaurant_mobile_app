namespace ClinicPlatform.Application.DTOs;

public sealed record PatientResponse(
    Guid Id,
    string FullName,
    DateOnly? DateOfBirth,
    string? Gender,
    string? PhoneNumber,
    string? Email,
    string? Address,
    string? ImageUrl = null);

public sealed record UpdatePatientRequest(
    string FullName,
    DateOnly? DateOfBirth,
    string? Gender,
    string? PhoneNumber,
    string? Address);
