namespace ClinicPlatform.Application.DTOs;

public sealed record RegisterRequest(string Email, string Password, string FullName, string AccountType, string? PhoneNumber, string Specialty = "General Practice", string? ClinicName = null, string? ClinicAddress = null, string? ClinicPhoneNumber = null, string? ClinicEmail = null, decimal? StartingPrice = null, double? Latitude = null, double? Longitude = null);
public sealed record LoginRequest(string? Email, string Password, string? PhoneNumber = null, string? Phone = null);
public sealed record RefreshTokenRequest(string RefreshToken);
public sealed record AuthResponse(string AccessToken, string RefreshToken, DateTimeOffset ExpiresAt, string UserId, string AccountType);
public sealed record UserProfileResponse(string UserId, string Email, string FullName, string AccountType, string? PhoneNumber);
public sealed record UpdateProfileRequest(string FullName, string? PhoneNumber);
public sealed record ChangePasswordRequest(string CurrentPassword, string NewPassword);
public sealed record ForgotPasswordRequest(string Email);
public sealed record VerifyPasswordRecoveryRequest(string Email, string Token);
public sealed record ResetPasswordRequest(string NewPassword);

public sealed record RegisterResponse(string UserId, string AccountType, bool EmailConfirmationRequired);


