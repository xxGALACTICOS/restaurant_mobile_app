namespace ClinicPlatform.Application.DTOs;

public sealed record RegisterRequest(string Email, string Password, string FullName, string AccountType, string? PhoneNumber, string Specialty = "General Practice");
public sealed record LoginRequest(string Email, string Password);
public sealed record RefreshTokenRequest(string RefreshToken);
public sealed record AuthResponse(string AccessToken, string RefreshToken, DateTimeOffset ExpiresAt, string UserId, string AccountType);
public sealed record UserProfileResponse(string UserId, string Email, string FullName, string AccountType, string? PhoneNumber);
public sealed record UpdateProfileRequest(string FullName, string? PhoneNumber);
public sealed record ChangePasswordRequest(string CurrentPassword, string NewPassword);

public sealed record DoctorApprovalStatusResponse(string Status, bool CanUseManagementFeatures, string? RejectionReason);
public sealed record RegisterResponse(string UserId, string AccountType, bool EmailConfirmationRequired, string? ApprovalStatus);


