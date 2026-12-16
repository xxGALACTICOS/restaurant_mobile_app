using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Auth;

namespace ClinicPlatform.API.Controllers;

[ApiController, Route("api/auth")]
public class AuthController(IAuthService service) : ControllerBase
{
    [AllowAnonymous, EnableRateLimiting("auth"), HttpPost("register")]
    public async Task<IActionResult> Register(RegisterRequest request, CancellationToken ct)
        => Ok(await service.RegisterAsync(request, ct));

    [AllowAnonymous, EnableRateLimiting("auth"), HttpPost("login")]
    public async Task<IActionResult> Login(LoginRequest request, CancellationToken ct)
        => Ok(await service.LoginAsync(request, ct));

    [AllowAnonymous, EnableRateLimiting("auth"), HttpPost("forgot-password")]
    public async Task<IActionResult> ForgotPassword(ForgotPasswordRequest request, CancellationToken ct)
    {
        await service.ForgotPasswordAsync(request, ct);
        return Accepted(new { message = "If the account exists, a password reset email will be sent." });
    }

    [AllowAnonymous, EnableRateLimiting("auth"), HttpPost("verify-recovery-code")]
    public async Task<IActionResult> VerifyRecoveryCode(VerifyPasswordRecoveryRequest request, CancellationToken ct)
        => Ok(await service.VerifyPasswordRecoveryAsync(request, ct));

    [HttpPost("reset-password")]
    public async Task<IActionResult> ResetPassword(ResetPasswordRequest request, CancellationToken ct)
    {
        await service.ResetPasswordAsync(UserId(), request, ct);
        return NoContent();
    }

    [AllowAnonymous, EnableRateLimiting("auth"), HttpPost("refresh")]
    public async Task<IActionResult> RefreshToken(RefreshTokenRequest request, CancellationToken ct)
        => Ok(await service.RefreshTokenAsync(request, ct));

    [HttpPost("logout")]
    public async Task<IActionResult> Logout(CancellationToken ct)
    {
        await service.LogoutAsync(UserId(), ct);
        return NoContent();
    }

    [HttpGet("me")]
    public async Task<IActionResult> GetCurrentUser(CancellationToken ct)
        => Ok(await service.GetCurrentUserAsync(UserId(), ct));

    [HttpPatch("me")]
    public async Task<IActionResult> UpdateCurrentUser(UpdateProfileRequest request, CancellationToken ct)
        => Ok(await service.UpdateCurrentUserAsync(UserId(), request, ct));

    [EnableRateLimiting("auth"), HttpPost("change-password")]
    public async Task<IActionResult> ChangePassword(ChangePasswordRequest request, CancellationToken ct)
    {
        await service.ChangePasswordAsync(UserId(), request, ct);
        return NoContent();
    }

    private string UserId() => User.FindFirstValue("sub")
        ?? User.FindFirstValue(ClaimTypes.NameIdentifier)
        ?? throw new UnauthorizedAccessException();
}

