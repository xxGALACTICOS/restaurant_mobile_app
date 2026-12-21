using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Net.Http.Json;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.Logging;

namespace ClinicPlatform.Infrastructure.Notifications;

public sealed class FcmPushNotificationSender(
    ClinicPlatformDbContext db,
    IHttpClientFactory clients,
    IConfiguration config,
    ILogger<FcmPushNotificationSender> logger) : IPushNotificationSender
{
    private static readonly SemaphoreSlim TokenLock = new(1, 1);
    private static string? cachedToken;
    private static DateTimeOffset tokenExpiresAt = DateTimeOffset.MinValue;

    public async Task SendAsync(
        string userId,
        string title,
        string body,
        CancellationToken ct,
        IReadOnlyDictionary<string, string>? data = null)
    {
        var serviceAccountJson = config["Push:FirebaseServiceAccountJson"];
        if (string.IsNullOrWhiteSpace(serviceAccountJson)) return;

        try
        {
            var devices = await db.PushDevices
                .Where(x => x.AuthUserId == userId && x.IsActive)
                .ToListAsync(ct);
            if (devices.Count == 0) return;

            using var account = JsonDocument.Parse(serviceAccountJson);
            var root = account.RootElement;
            var projectId = root.GetProperty("project_id").GetString();
            if (string.IsNullOrWhiteSpace(projectId))
                throw new InvalidOperationException("Firebase service account is missing project_id.");

            var accessToken = await GetAccessToken(root, ct);
            var http = clients.CreateClient("FirebasePush");
            foreach (var device in devices)
            {
                try
                {
                    using var request = new HttpRequestMessage(
                        HttpMethod.Post,
                        $"https://fcm.googleapis.com/v1/projects/{Uri.EscapeDataString(projectId)}/messages:send");
                    request.Headers.Authorization =
                        new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", accessToken);

                    var message = new Dictionary<string, object?>
                    {
                        ["token"] = device.Token,
                        ["notification"] = new { title, body }
                    };
                    if (data is { Count: > 0 })
                        message["data"] = data;

                    request.Content = JsonContent.Create(new { message });
                    using var response = await http.SendAsync(request, ct);
                    if (response.IsSuccessStatusCode) continue;

                    var error = await response.Content.ReadAsStringAsync(ct);
                    if (response.StatusCode == System.Net.HttpStatusCode.NotFound ||
                        error.Contains("UNREGISTERED", StringComparison.OrdinalIgnoreCase))
                    {
                        device.IsActive = false;
                        device.UpdatedAt = DateTimeOffset.UtcNow;
                    }
                    else
                    {
                        logger.LogWarning(
                            "FCM delivery failed for a registered device. Status: {StatusCode}",
                            (int)response.StatusCode);
                    }
                }
                catch (Exception ex) when (ex is not OperationCanceledException)
                {
                    logger.LogWarning(ex, "FCM delivery failed for a registered device.");
                }
            }

            if (devices.Any(x => !x.IsActive))
                await db.SaveChangesAsync(ct);
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            logger.LogWarning(ex,
                "Push notification delivery is unavailable; the in-app notification remains saved.");
        }
    }

    private async Task<string> GetAccessToken(JsonElement account, CancellationToken ct)
    {
        if (!string.IsNullOrWhiteSpace(cachedToken) &&
            tokenExpiresAt > DateTimeOffset.UtcNow.AddMinutes(1))
            return cachedToken!;

        await TokenLock.WaitAsync(ct);
        try
        {
            if (!string.IsNullOrWhiteSpace(cachedToken) &&
                tokenExpiresAt > DateTimeOffset.UtcNow.AddMinutes(1))
                return cachedToken!;

            var email = account.GetProperty("client_email").GetString()
                ?? throw new InvalidOperationException("Firebase service account is missing client_email.");
            var privateKey = account.GetProperty("private_key").GetString()
                ?? throw new InvalidOperationException("Firebase service account is missing private_key.");
            var tokenUri = account.TryGetProperty("token_uri", out var uri)
                ? uri.GetString()
                : "https://oauth2.googleapis.com/token";

            if (!Uri.TryCreate(tokenUri, UriKind.Absolute, out var tokenEndpoint) ||
                tokenEndpoint.Scheme != "https")
                throw new InvalidOperationException("Invalid Firebase OAuth token endpoint.");

            var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            var header = Base64Url(JsonSerializer.SerializeToUtf8Bytes(new { alg = "RS256", typ = "JWT" }));
            var claims = Base64Url(JsonSerializer.SerializeToUtf8Bytes(new
            {
                iss = email,
                scope = "https://www.googleapis.com/auth/firebase.messaging",
                aud = tokenUri,
                iat = now,
                exp = now + 3600
            }));
            var unsigned = $"{header}.{claims}";

            using var rsa = RSA.Create();
            rsa.ImportFromPem(privateKey);
            var signature = rsa.SignData(
                Encoding.UTF8.GetBytes(unsigned),
                HashAlgorithmName.SHA256,
                RSASignaturePadding.Pkcs1);
            var assertion = $"{unsigned}.{Base64Url(signature)}";

            var http = clients.CreateClient("FirebasePush");
            using var response = await http.PostAsync(tokenEndpoint,
                new FormUrlEncodedContent(new Dictionary<string, string>
                {
                    ["grant_type"] = "urn:ietf:params:oauth:grant-type:jwt-bearer",
                    ["assertion"] = assertion
                }), ct);

            if (!response.IsSuccessStatusCode)
                throw new InvalidOperationException("Firebase OAuth token exchange failed.");

            using var tokenDoc = JsonDocument.Parse(await response.Content.ReadAsStringAsync(ct));
            cachedToken = tokenDoc.RootElement.GetProperty("access_token").GetString();
            var expires = tokenDoc.RootElement.TryGetProperty("expires_in", out var exp)
                ? exp.GetInt32()
                : 3600;

            if (string.IsNullOrWhiteSpace(cachedToken))
                throw new InvalidOperationException("Firebase returned an empty access token.");

            tokenExpiresAt = DateTimeOffset.UtcNow.AddSeconds(Math.Max(60, expires - 60));
            return cachedToken!;
        }
        finally
        {
            TokenLock.Release();
        }
    }

    private static string Base64Url(byte[] bytes) =>
        Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
}
