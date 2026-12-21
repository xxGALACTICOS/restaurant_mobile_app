using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Auth;
public interface IAuthService
{
 Task<RegisterResponse> RegisterAsync(RegisterRequest request, CancellationToken ct);
 Task<AuthResponse> LoginAsync(LoginRequest request, CancellationToken ct);
 Task<AuthResponse> RefreshTokenAsync(RefreshTokenRequest request, CancellationToken ct);
 Task LogoutAsync(string userId, CancellationToken ct);
 Task<UserProfileResponse> GetCurrentUserAsync(string userId, CancellationToken ct);
 Task<UserProfileResponse> UpdateCurrentUserAsync(string userId, UpdateProfileRequest request, CancellationToken ct);
 Task ChangePasswordAsync(string userId, ChangePasswordRequest request, CancellationToken ct);
 Task<DoctorApprovalStatusResponse> GetDoctorApprovalStatusAsync(string userId, CancellationToken ct);
}

