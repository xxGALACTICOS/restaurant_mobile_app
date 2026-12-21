using System.Net;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.AspNetCore.Http;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.Logging.Abstractions;

namespace ClinicPlatform.Tests;

public sealed class ExternalIntegrationContractTests
{
    private static ClinicPlatformDbContext CreateDb()
    {
        var options = new DbContextOptionsBuilder<ClinicPlatformDbContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString("N"))
            .Options;
        return new ClinicPlatformDbContext(options);
    }

    private static IConfiguration SupabaseConfig() => new ConfigurationBuilder()
        .AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Supabase:Url"] = "https://project-ref.supabase.co",
            ["Supabase:PublishableKey"] = "sb_publishable_test",
            ["Supabase:EmailConfirmationRedirectUrl"] = "https://app.example.test/auth/confirm"
        }).Build();

    [Fact]
    public async Task RegisterAsync_CreatesPatientProfileAndRequiresEmailConfirmationWhenNoSessionReturned()
    {
        await using var db = CreateDb();
        var handler = new RecordingHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent(
                """{"id":"user-100","email":"patient@example.com","email_confirmed_at":null}""",
                Encoding.UTF8, "application/json")
        });
        var service = new SupabaseAuthService(
            new RecordingClientFactory(handler), SupabaseConfig(),
            new HttpContextAccessor(), db);

        var result = await service.RegisterAsync(
            new RegisterRequest("patient@example.com", "StrongPass123!", "Test Patient",
                "Patient", "+201000000001"),
            CancellationToken.None);

        Assert.Equal("user-100", result.UserId);
        Assert.Equal("Patient", result.AccountType);
        Assert.True(result.EmailConfirmationRequired);
        Assert.True(await db.Patients.AnyAsync(x =>
            x.AuthUserId == "user-100" && x.Email == "patient@example.com"));
        Assert.Contains("/auth/v1/signup", handler.Requests.Single().Uri!.ToString());
        Assert.Contains("redirect_to=", handler.Requests.Single().Uri!.Query);
    }

    [Fact]
    public async Task LoginAsync_NormalizesE164PhoneAndResolvesPatientRole()
    {
        await using var db = CreateDb();
        db.Patients.Add(new Patient
        {
            AuthUserId = "user-200",
            FullName = "Phone Patient",
            PhoneNumber = "+201012345678"
        });
        await db.SaveChangesAsync();

        var handler = new RecordingHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent(
                """{"access_token":"access","refresh_token":"refresh","expires_in":3600,"user":{"id":"user-200","email":"phone@example.com"}}""",
                Encoding.UTF8, "application/json")
        });
        var service = new SupabaseAuthService(
            new RecordingClientFactory(handler), SupabaseConfig(),
            new HttpContextAccessor(), db);

        var result = await service.LoginAsync(
            new LoginRequest(null, "Password123!", "+20 101-234-5678"),
            CancellationToken.None);

        Assert.Equal("Patient", result.AccountType);
        Assert.Equal("access", result.AccessToken);
        using var body = JsonDocument.Parse(handler.Requests.Single().Body!);
        Assert.Equal("+201012345678", body.RootElement.GetProperty("phone").GetString());
    }

    [Fact]
    public async Task UploadAsync_SendsAuthenticatedImageToOwnerScopedSupabaseObject()
    {
        var handler = new RecordingHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent("{}", Encoding.UTF8, "application/json")
        });
        var context = new DefaultHttpContext();
        context.Request.Headers.Authorization = "Bearer user-access-token";
        var config = SupabaseConfig();
        var service = new SupabaseImageStorageService(
            new RecordingClientFactory(handler), new HttpContextAccessor { HttpContext = context }, config);
        var jpeg = new byte[] { 0xFF, 0xD8, 0xFF, 0xE0, 0, 0, 0, 0 };

        await using var stream = new MemoryStream(jpeg);
        var url = await service.UploadAsync("patient-images", "user-300", stream,
            "profile.jpg", "image/jpeg", jpeg.Length, CancellationToken.None);

        Assert.StartsWith("https://project-ref.supabase.co/storage/v1/object/public/patient-images/user-300/", url);
        var request = handler.Requests.Single();
        Assert.Equal("Bearer", request.AuthorizationScheme);
        Assert.Equal("user-access-token", request.AuthorizationParameter);
        Assert.Equal("sb_publishable_test", request.ApiKey);
        Assert.Contains("/patient-images/user-300/", request.Uri!.AbsolutePath);
    }

    [Fact]
    public async Task FcmSender_IncludesDataPayloadAndUsesV1Api()
    {
        await using var db = CreateDb();
        db.PushDevices.Add(new PushDevice
        {
            AuthUserId = "user-400",
            Token = "device-token-400",
            Platform = "Android"
        });
        await db.SaveChangesAsync();

        using var rsa = System.Security.Cryptography.RSA.Create(2048);
        var serviceAccount = JsonSerializer.Serialize(new
        {
            project_id = "clinic-test-project",
            client_email = "firebase-test@clinic-test-project.iam.gserviceaccount.com",
            private_key = rsa.ExportPkcs8PrivateKeyPem(),
            token_uri = "https://oauth2.googleapis.com/token"
        });
        var config = new ConfigurationBuilder()
            .AddInMemoryCollection(new Dictionary<string, string?>
            {
                ["Push:FirebaseServiceAccountJson"] = serviceAccount
            }).Build();

        var handler = new RecordingHandler(request =>
        {
            if (request.RequestUri!.Host == "oauth2.googleapis.com")
                return new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = new StringContent(
                        """{"access_token":"firebase-test-token","expires_in":3600}""",
                        Encoding.UTF8, "application/json")
                };
            return new HttpResponseMessage(HttpStatusCode.OK)
            {
                Content = new StringContent("""{"name":"projects/clinic-test-project/messages/1"}""",
                    Encoding.UTF8, "application/json")
            };
        });
        var sender = new ClinicPlatform.Infrastructure.Notifications.FcmPushNotificationSender(
            db, new RecordingClientFactory(handler), config,
            NullLogger<ClinicPlatform.Infrastructure.Notifications.FcmPushNotificationSender>.Instance);

        await sender.SendAsync("user-400", "Appointment", "Reminder",
            CancellationToken.None,
            new Dictionary<string, string>
            {
                ["appointmentId"] = "appointment-1",
                ["notificationType"] = "reminder"
            });

        Assert.Equal(2, handler.Requests.Count);
        var fcmRequest = handler.Requests.Single(x => x.Uri!.Host == "fcm.googleapis.com");
        Assert.Contains("/v1/projects/clinic-test-project/messages:send", fcmRequest.Uri!.AbsolutePath);
        using var payload = JsonDocument.Parse(fcmRequest.Body!);
        var message = payload.RootElement.GetProperty("message");
        Assert.Equal("device-token-400", message.GetProperty("token").GetString());
        Assert.Equal("appointment-1", message.GetProperty("data").GetProperty("appointmentId").GetString());
        Assert.Equal("reminder", message.GetProperty("data").GetProperty("notificationType").GetString());
    }


    [Fact]
    public async Task RefreshTokenAsync_ExchangesRefreshTokenAndResolvesRole()
    {
        await using var db = CreateDb();
        db.Patients.Add(new Patient { AuthUserId = "user-500", FullName = "Refresh Patient" });
        await db.SaveChangesAsync();
        var handler = new RecordingHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent(
                """{"access_token":"new-access","refresh_token":"new-refresh","expires_in":1800,"user":{"id":"user-500","email":"refresh@example.com"}}""",
                Encoding.UTF8, "application/json")
        });
        var service = new SupabaseAuthService(
            new RecordingClientFactory(handler), SupabaseConfig(),
            new HttpContextAccessor(), db);

        var result = await service.RefreshTokenAsync(
            new RefreshTokenRequest("old-refresh-token"), CancellationToken.None);

        Assert.Equal("new-access", result.AccessToken);
        Assert.Equal("Patient", result.AccountType);
        Assert.Contains("grant_type=refresh_token", handler.Requests.Single().Uri!.Query);
        using var body = JsonDocument.Parse(handler.Requests.Single().Body!);
        Assert.Equal("old-refresh-token", body.RootElement.GetProperty("refresh_token").GetString());
    }

    [Fact]
    public async Task PasswordRecovery_RequestsEmailAndExchangesRecoveryCode()
    {
        await using var db = CreateDb();
        db.Patients.Add(new Patient { AuthUserId = "user-600", FullName = "Recovery Patient" });
        await db.SaveChangesAsync();
        var responses = new Queue<HttpResponseMessage>(
        [
            new(HttpStatusCode.OK) { Content = new StringContent("{}", Encoding.UTF8, "application/json") },
            new(HttpStatusCode.OK)
            {
                Content = new StringContent(
                    """{"access_token":"recovery-access","refresh_token":"recovery-refresh","expires_in":1800,"user":{"id":"user-600","email":"recovery@example.com"}}""",
                    Encoding.UTF8, "application/json")
            }
        ]);
        var handler = new RecordingHandler(_ => responses.Dequeue());
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Supabase:Url"] = "https://project-ref.supabase.co",
            ["Supabase:PublishableKey"] = "sb_publishable_test",
            ["Supabase:EmailConfirmationRedirectUrl"] = "https://app.example.test/auth/confirm",
            ["Supabase:PasswordResetRedirectUrl"] = "https://app.example.test/password-reset"
        }).Build();
        var service = new SupabaseAuthService(
            new RecordingClientFactory(handler), config, new HttpContextAccessor(), db);

        await service.ForgotPasswordAsync(
            new ForgotPasswordRequest("recovery@example.com"), CancellationToken.None);
        var session = await service.VerifyPasswordRecoveryAsync(
            new VerifyPasswordRecoveryRequest("recovery@example.com", "123456"), CancellationToken.None);

        Assert.Equal("recovery-access", session.AccessToken);
        Assert.Contains("recover", handler.Requests[0].Uri!.PathAndQuery);
        Assert.Contains("redirect_to=", handler.Requests[0].Uri!.Query);
        Assert.EndsWith("/verify", handler.Requests[1].Uri!.AbsolutePath);
        using var verifyBody = JsonDocument.Parse(handler.Requests[1].Body!);
        Assert.Equal("recovery", verifyBody.RootElement.GetProperty("type").GetString());
        Assert.Equal("123456", verifyBody.RootElement.GetProperty("token").GetString());
    }

    [Fact]
    public async Task ResetPasswordAsync_UsesAuthenticatedSupabaseSession()
    {
        await using var db = CreateDb();
        var handler = new RecordingHandler(_ => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent("{}", Encoding.UTF8, "application/json")
        });
        var context = new DefaultHttpContext();
        context.Request.Headers.Authorization = "Bearer existing-access-token";
        var service = new SupabaseAuthService(
            new RecordingClientFactory(handler), SupabaseConfig(),
            new HttpContextAccessor { HttpContext = context }, db);

        await service.ResetPasswordAsync(
            "user-700", new ResetPasswordRequest("NewSecurePass123!"), CancellationToken.None);

        var request = handler.Requests.Single();
        Assert.Equal(HttpMethod.Put, request.Method);
        Assert.EndsWith("/auth/v1/user", request.Uri!.AbsolutePath);
        Assert.Equal("Bearer", request.AuthorizationScheme);
        Assert.Equal("existing-access-token", request.AuthorizationParameter);
        using var body = JsonDocument.Parse(request.Body!);
        Assert.Equal("NewSecurePass123!", body.RootElement.GetProperty("password").GetString());
    }

    private sealed class RecordingClientFactory(HttpMessageHandler handler) : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new(handler, disposeHandler: false);
    }

    private sealed record RecordedRequest(HttpMethod Method, Uri? Uri, string? AuthorizationScheme, string? AuthorizationParameter, string? ApiKey, string? Body);

    private sealed class RecordingHandler(
        Func<HttpRequestMessage, HttpResponseMessage> responder) : HttpMessageHandler
    {
        public List<RecordedRequest> Requests { get; } = [];

        protected override async Task<HttpResponseMessage> SendAsync(
            HttpRequestMessage request, CancellationToken cancellationToken)
        {
            Requests.Add(new RecordedRequest(request.Method, request.RequestUri,
                request.Headers.Authorization?.Scheme,
                request.Headers.Authorization?.Parameter,
                request.Headers.TryGetValues("apikey", out var keys) ? keys.Single() : null,
                request.Content is null ? null : await request.Content.ReadAsStringAsync(cancellationToken)));
            return responder(request);
        }
    }
}