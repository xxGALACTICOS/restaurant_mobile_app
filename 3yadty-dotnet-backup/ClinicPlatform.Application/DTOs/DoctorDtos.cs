namespace ClinicPlatform.Application.DTOs;

public sealed record DoctorResponse(Guid Id, string FullName, string Specialty, string? PhoneNumber, string? Bio, Guid? ClinicId);
public sealed record UpdateDoctorRequest(string FullName, string Specialty, string? PhoneNumber, string? Bio);
