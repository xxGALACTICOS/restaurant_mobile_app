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
        [property:JsonPropertyName("email")] string? Email);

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
        var hasClinicDetails = !string.IsNullOrWhiteSpace(request.ClinicName) || !string.IsNullOrWhiteSpace(request.ClinicAddress) ||
            request.StartingPrice.HasValue || request.Latitude.HasValue || request.Longitude.HasValue ||
            !string.IsNullOrWhiteSpace(request.ClinicPhoneNumber) || !string.IsNullOrWhiteSpace(request.ClinicEmail);
        if (hasClinicDetails && !isDoctor) throw new ArgumentException("Clinic details can only be supplied for a doctor account.");
        if (hasClinicDetails)
        {
            if (string.IsNullOrWhiteSpace(request.ClinicName) || request.ClinicName.Trim().Length > 150 ||
                string.IsNullOrWhiteSpace(request.ClinicAddress) || request.ClinicAddress.Trim().Length > 300 ||
                request.StartingPrice is null or < 0 or > 1000000)
                throw new ArgumentException("Clinic name, address, and a valid starting consultation price are required.");
            if (request.Latitude.HasValue != request.Longitude.HasValue ||
                request.Latitude is < -90 or > 90 || request.Longitude is < -180 or > 180)
                throw new ArgumentException("Provide a valid latitude and longitude together.");
            if (!string.IsNullOrWhiteSpace(request.ClinicEmail) &&
                !new EmailAddressAttribute().IsValid(request.ClinicEmail))
                throw new ArgumentException("A valid clinic email address is required.");
        }

        // Supabase returns either a Session containing a nested user, or a bare User when email confirmation is required.
        var emailRedirect = configuration["Supabase:EmailConfirmationRedirectUrl"];
        var signupPath = string.IsNullOrWhiteSpace(emailRedirect)
            ? "signup"
            : "signup?redirect_to=" + Uri.EscapeDataString(emailRedirect);
        var signup = await Send<JsonElement>(HttpMethod.Post, signupPath,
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
            var doctor = new Doctor {
                AuthUserId = authUserId, FullName = request.FullName,
                PhoneNumber = request.PhoneNumber, Specialty = request.Specialty.Trim(),
                IsActive = true
            };
            db.Doctors.Add(doctor);
            if (hasClinicDetails)
            {
                var clinic = new Clinic {
                    Name = request.ClinicName!.Trim(), Address = request.ClinicAddress!.Trim(),
                    PhoneNumber = request.ClinicPhoneNumber ?? request.PhoneNumber,
                    Email = request.ClinicEmail ?? request.Email,
                    Latitude = request.Latitude, Longitude = request.Longitude,
                    Doctor = doctor
                };
                clinic.Services.Add(new ClinicService {
                    Name = "كشف", Description = "سعر الكشف الأساسي",
                    Price = request.StartingPrice!.Value, DurationMinutes = 30, IsActive = true
                });
                db.Clinics.Add(clinic);
            }
        }
        await db.SaveChangesAsync(ct);

        var needsConfirmation = !signup.TryGetProperty("access_token", out var accessNode) ||
            string.IsNullOrWhiteSpace(accessNode.GetString());
        return new RegisterResponse(authUserId, isPatient ? "Patient" : "Doctor", needsConfirmation);
    }
    private static string ValidatePhoneForPasswordLogin(string phone)
    {
        var normalized = phone.Trim().Replace(" ", "").Replace("-", "").Replace("(", "").Replace(")", "");
        if (normalized.Length is < 9 or > 16 || normalized[0] != '+' ||
            normalized.Skip(1).Any(c => !char.IsAsciiDigit(c)) || normalized[1] == '0')
            throw new ArgumentException("Phone login requires an international E.164 number, for example +201012345678.");
        return normalized;
    }

    public async Task<AuthResponse> LoginAsync(LoginRequest request, CancellationToken ct)
    {
        var email = request.Email?.Trim();
        var phoneInput = string.IsNullOrWhiteSpace(request.PhoneNumber) ? request.Phone : request.PhoneNumber;
        var hasEmail = !string.IsNullOrWhiteSpace(email);
        var hasPhone = !string.IsNullOrWhiteSpace(phoneInput);

        if (hasEmail == hasPhone)
            throw new ArgumentException("Provide either Email or PhoneNumber, not both.");

        object credentials;
        if (hasEmail)
        {
            ValidateCredentials(email, request.Password, enforceMinimumLength: false);
            credentials = new { email, password = request.Password };
        }
        else
        {
            var phone = ValidatePhoneForPasswordLogin(phoneInput!);
            if (string.IsNullOrWhiteSpace(request.Password) || request.Password.Length > 128)
                throw new ArgumentException("Password is required.");
            credentials = new { phone, password = request.Password };
        }

        var session = await Send<Session>(HttpMethod.Post, "token?grant_type=password",
            credentials, null, ct);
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
        return await GetCurrentUserAsync(userId, ct);
    }

    public async Task ForgotPasswordAsync(ForgotPasswordRequest request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(request.Email) || request.Email.Length > 254 ||
            !new EmailAddressAttribute().IsValid(request.Email))
            throw new ArgumentException("A valid email address is required.");

        var redirect = configuration["Supabase:PasswordResetRedirectUrl"];
        var path = string.IsNullOrWhiteSpace(redirect)
            ? "recover"
            : "recover?redirect_to=" + Uri.EscapeDataString(redirect);
        await Send<JsonElement>(HttpMethod.Post, path, new { email = request.Email.Trim() }, null, ct);
    }

    public async Task<AuthResponse> VerifyPasswordRecoveryAsync(VerifyPasswordRecoveryRequest request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(request.Email) || request.Email.Length > 254 ||
            !new EmailAddressAttribute().IsValid(request.Email))
            throw new ArgumentException("A valid email address is required.");
        if (string.IsNullOrWhiteSpace(request.Token) || request.Token.Length > 32)
            throw new ArgumentException("A valid recovery code is required.");
        var session = await Send<Session>(HttpMethod.Post, "verify",
            new { email = request.Email.Trim(), token = request.Token.Trim(), type = "recovery" }, null, ct);
        var role = await ResolveAccountTypeAsync(session.User, ct);
        return ToResponse(session, role);
    }

    public async Task ResetPasswordAsync(string userId, ResetPasswordRequest request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(AccessToken)) throw new UnauthorizedAccessException();
        if (string.IsNullOrWhiteSpace(request.NewPassword) || request.NewPassword.Length < 8 || request.NewPassword.Length > 128)
            throw new ArgumentException("New password must contain between 8 and 128 characters.");
        await Send<JsonElement>(HttpMethod.Put, "user", new { password = request.NewPassword }, AccessToken, ct);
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


