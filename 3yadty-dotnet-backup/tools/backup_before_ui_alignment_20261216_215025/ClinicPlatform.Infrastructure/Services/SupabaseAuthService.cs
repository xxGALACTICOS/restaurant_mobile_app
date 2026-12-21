using System.Net.Http.Headers;
using System.Security.Authentication;
using System.ComponentModel.DataAnnotations;
using System.Net.Http.Json;
using System.Text.Json;
using System.Text.Json.Serialization;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Auth;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.AspNetCore.Http;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class SupabaseAuthService(
    IHttpClientFactory clients,
    IConfiguration configuration,
    IHttpContextAccessor httpContext,
    ClinicPlatformDbContext db) : IAuthService
{
    private HttpClient CreateClient()
    {
        var url = configuration["Supabase:Url"]?.TrimEnd('/');
        var key = configuration["Supabase:PublishableKey"];
        if (string.IsNullOrWhiteSpace(url) || string.IsNullOrWhiteSpace(key))
            throw new InvalidOperationException("Supabase is not configured. Set Supabase__Url and Supabase__PublishableKey.");
        var client = clients.CreateClient("SupabaseAuth");
        client.BaseAddress = new Uri(url + "/auth/v1/");
        client.DefaultRequestHeaders.Remove("apikey");
        client.DefaultRequestHeaders.Add("apikey", key);
        return client;
    }

    private string? AccessToken => httpContext.HttpContext?.Request.Headers.Authorization
        .ToString().Replace("Bearer ", "", StringComparison.OrdinalIgnoreCase);

    private async Task<T> Send<T>(HttpMethod method, string path, object? body, string? token, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(method, path);
        if (body is not null) request.Content = JsonContent.Create(body);
        if (!string.IsNullOrWhiteSpace(token))
            request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        using var response = await CreateClient().SendAsync(request, ct);
        var json = await response.Content.ReadAsStringAsync(ct);
        if (!response.IsSuccessStatusCode)
        {
            if ((path.StartsWith("token?", StringComparison.OrdinalIgnoreCase) &&
                 response.StatusCode is System.Net.HttpStatusCode.BadRequest or System.Net.HttpStatusCode.Unauthorized) ||
                response.StatusCode == System.Net.HttpStatusCode.Unauthorized)
                throw new AuthenticationException("Authentication failed. Check your credentials and account status.");

            if (path.Equals("signup", StringComparison.OrdinalIgnoreCase) &&
                response.StatusCode == System.Net.HttpStatusCode.BadRequest)
                throw new ArgumentException("Supabase rejected the registration details. Check the email and password requirements.");

            throw new HttpRequestException("Supabase Auth request failed.", null, response.StatusCode);
        }
        if (typeof(T) == typeof(JsonElement))
            return (T)(object)JsonDocument.Parse(string.IsNullOrWhiteSpace(json) ? "{}" : json).RootElement.Clone();
        return JsonSerializer.Deserialize<T>(json, new JsonSerializerOptions { PropertyNameCaseInsensitive = true })
            ?? throw new InvalidOperationException("Supabase Auth returned an empty response.");
    }

    private sealed record AuthUser([property:JsonPropertyName("id")] string Id,
        [property:JsonPropertyName("email")] string? Email,
        [property:JsonPropertyName("app_metadata")] JsonElement AppMetadata);

    private static bool IsAdmin(AuthUser user) =>
        user.AppMetadata.ValueKind == JsonValueKind.Object &&
        user.AppMetadata.TryGetProperty("app_role", out var role) &&
        role.ValueKind == JsonValueKind.String &&
        string.Equals(role.GetString(), "admin", StringComparison.OrdinalIgnoreCase);

    private static void ValidateCredentials(string? email, string? password, bool enforceMinimumLength)
    {
        if (string.IsNullOrWhiteSpace(email) || email.Length > 254 ||
            !new EmailAddressAttribute().IsValid(email))
            throw new ArgumentException("A valid email address is required.");

        if (string.IsNullOrWhiteSpace(password) || password.Length > 128 ||
            (enforceMinimumLength && password.Length < 8))
            throw new ArgumentException(enforceMinimumLength
                ? "Password must contain between 8 and 128 characters."
                : "Password is required.");
    }

    private async Task<string> ResolveAccountTypeAsync(AuthUser user, CancellationToken ct)
    {
        if (IsAdmin(user)) return "Admin";
        if (await db.Patients.AnyAsync(x => x.AuthUserId == user.Id, ct)) return "Patient";
        if (await db.Doctors.AnyAsync(x => x.AuthUserId == user.Id, ct)) return "Doctor";
        throw new UnauthorizedAccessException("No application profile is provisioned for this account.");
    }
    private sealed record Session([property:JsonPropertyName("access_token")] string AccessToken,
        [property:JsonPropertyName("refresh_token")] string RefreshToken,
        [property:JsonPropertyName("expires_in")] int ExpiresIn,
        [property:JsonPropertyName("user")] AuthUser User);

    private AuthResponse ToResponse(Session s, string role) =>
        new(s.AccessToken, s.RefreshToken, DateTimeOffset.UtcNow.AddSeconds(s.ExpiresIn), s.User.Id, role);

    public async Task<RegisterResponse> RegisterAsync(RegisterRequest request, CancellationToken ct)
    {
        var isPatient = string.Equals(request.AccountType, "Patient", StringComparison.OrdinalIgnoreCase);
        var isDoctor = string.Equals(request.AccountType, "Doctor", StringComparison.OrdinalIgnoreCase);
        if (!isPatient && !isDoctor)
            throw new ArgumentException("AccountType must be Patient or Doctor.");
        ValidateCredentials(request.Email, request.Password, enforceMinimumLength: true);
        if (string.IsNullOrWhiteSpace(request.FullName) || request.FullName.Trim().Length > 120)
            throw new ArgumentException("Full name is required and must not exceed 120 characters.");
        if (isDoctor && (string.IsNullOrWhiteSpace(request.Specialty) || request.Specialty.Trim().Length > 100))
            throw new ArgumentException("Doctor specialty is required and must not exceed 100 characters.");

        // Supabase returns either a Session containing a nested user, or a bare User when email confirmation is required.
        var signup = await Send<JsonElement>(HttpMethod.Post, "signup",
            new { email = request.Email, password = request.Password,
                  data = new { full_name = request.FullName, phone_number = request.PhoneNumber } }, null, ct);
        var userNode = signup.TryGetProperty("user", out var nestedUser) ? nestedUser : signup;
        var authUserId = userNode.TryGetProperty("id", out var idNode) ? idNode.GetString() : null;
        if (string.IsNullOrWhiteSpace(authUserId))
            throw new InvalidOperationException("Supabase Auth did not return a valid user id.");

        if (isPatient)
        {
            db.Patients.Add(new Patient {
                AuthUserId = authUserId, FullName = request.FullName,
                Email = request.Email, PhoneNumber = request.PhoneNumber
            });
        }
        else
        {
            db.Doctors.Add(new Doctor {
                AuthUserId = authUserId, FullName = request.FullName,
                PhoneNumber = request.PhoneNumber, Specialty = request.Specialty.Trim(),
                IsActive = false, ApprovalStatus = "Pending"
            });
        }
        await db.SaveChangesAsync(ct);

        var needsConfirmation = !signup.TryGetProperty("access_token", out var accessNode) ||
            string.IsNullOrWhiteSpace(accessNode.GetString());
        return new RegisterResponse(authUserId, isPatient ? "Patient" : "Doctor",
            needsConfirmation, isDoctor ? "Pending" : null);
    }
    public async Task<AuthResponse> LoginAsync(LoginRequest request, CancellationToken ct)
    {
        ValidateCredentials(request.Email, request.Password, enforceMinimumLength: false);
        var session = await Send<Session>(HttpMethod.Post, "token?grant_type=password",
            new { email = request.Email, password = request.Password }, null, ct);
        var role = await ResolveAccountTypeAsync(session.User, ct);
        return ToResponse(session, role);
    }

    public async Task<AuthResponse> RefreshTokenAsync(RefreshTokenRequest request, CancellationToken ct)
    {
        var session = await Send<Session>(HttpMethod.Post, "token?grant_type=refresh_token",
            new { refresh_token = request.RefreshToken }, null, ct);
        var role = await ResolveAccountTypeAsync(session.User, ct);
        return ToResponse(session, role);
    }

    public async Task LogoutAsync(string userId, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(AccessToken)) throw new UnauthorizedAccessException();
        await Send<JsonElement>(HttpMethod.Post, "logout", null, AccessToken, ct);
    }

    public async Task<UserProfileResponse> GetCurrentUserAsync(string userId, CancellationToken ct)
    {
        var user = await Send<AuthUser>(HttpMethod.Get, "user", null, AccessToken, ct);
        var patient = await db.Patients.SingleOrDefaultAsync(x => x.AuthUserId == userId, ct);
        if (patient is not null) return new(userId, user.Email ?? patient.Email ?? "", patient.FullName, "Patient", patient.PhoneNumber);
        var doctor = await db.Doctors.SingleOrDefaultAsync(x => x.AuthUserId == userId, ct);
        if (doctor is not null)
            return new(userId, user.Email ?? "", doctor.FullName, "Doctor", doctor.PhoneNumber);
        if (IsAdmin(user))
            return new(userId, user.Email ?? "", "Administrator", "Admin", null);
        throw new UnauthorizedAccessException();
    }

    public async Task<UserProfileResponse> UpdateCurrentUserAsync(string userId, UpdateProfileRequest request, CancellationToken ct)
    {
        await Send<JsonElement>(HttpMethod.Put, "user",
            new { data = new { full_name = request.FullName, phone_number = request.PhoneNumber } }, AccessToken, ct);
        var patient = await db.Patients.SingleOrDefaultAsync(x => x.AuthUserId == userId, ct);
        if (patient is not null) {
            patient.FullName = request.FullName; patient.PhoneNumber = request.PhoneNumber;
            await db.SaveChangesAsync(ct);
            return new(userId, patient.Email ?? "", patient.FullName, "Patient", patient.PhoneNumber);
        }
        var doctor = await db.Doctors.SingleOrDefaultAsync(x => x.AuthUserId == userId, ct)
            ?? throw new UnauthorizedAccessException();
        doctor.FullName = request.FullName; doctor.PhoneNumber = request.PhoneNumber;
        await db.SaveChangesAsync(ct);
        return new(userId, "", doctor.FullName, "Doctor", doctor.PhoneNumber);
    }

    public async Task<DoctorApprovalStatusResponse> GetDoctorApprovalStatusAsync(string userId, CancellationToken ct)
    {
        var doctor = await db.Doctors.AsNoTracking().SingleOrDefaultAsync(x => x.AuthUserId == userId, ct)
            ?? throw new UnauthorizedAccessException("Doctor profile not found.");
        return new DoctorApprovalStatusResponse(doctor.ApprovalStatus,
            doctor.ApprovalStatus == "Approved" && doctor.IsActive, doctor.RejectionReason);
    }
    public async Task ChangePasswordAsync(string userId, ChangePasswordRequest request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(request.NewPassword) || request.NewPassword.Length < 8 || request.NewPassword.Length > 128)
            throw new ArgumentException("New password must contain between 8 and 128 characters.");
        var profile = await GetCurrentUserAsync(userId, ct);
        ValidateCredentials(profile.Email, request.CurrentPassword, enforceMinimumLength: false);
        await Send<Session>(HttpMethod.Post, "token?grant_type=password",
            new { email = profile.Email, password = request.CurrentPassword }, null, ct);
        await Send<JsonElement>(HttpMethod.Put, "user", new { password = request.NewPassword }, AccessToken, ct);
    }
}


