using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Tests;

public sealed class PaymentWebhookTests
{
    [Fact]
    public async Task HandleWebhookAsync_ActivatesSubscriptionOnlyAfterValidSignedPaidEvent()
    {
        await using var db = new ClinicPlatformDbContext(
            new DbContextOptionsBuilder<ClinicPlatformDbContext>()
                .UseInMemoryDatabase(Guid.NewGuid().ToString("N")).Options);

        var doctor = new Doctor
        {
            AuthUserId = "payment-doctor",
            FullName = "Payment Doctor",
            Specialty = "General",
            IsActive = true
        };
        var clinic = new Clinic
        {
            Name = "Payment Clinic",
            Address = "Cairo",
            Doctor = doctor,
            DoctorId = doctor.Id,
            IsActive = true
        };
        var plan = new SubscriptionPlan
        {
            Name = "Monthly",
            Price = 199,
            Currency = "EGP",
            DurationInDays = 30,
            IsActive = true
        };
        var subscription = new ClinicSubscription
        {
            Clinic = clinic,
            ClinicId = clinic.Id,
            SubscriptionPlan = plan,
            SubscriptionPlanId = plan.Id,
            StartsAt = DateTimeOffset.UtcNow,
            EndsAt = DateTimeOffset.UtcNow.AddDays(30),
            Status = "PendingPayment"
        };
        var payment = new Payment
        {
            ClinicSubscription = subscription,
            ClinicSubscriptionId = subscription.Id,
            Amount = 199,
            Currency = "EGP",
            Status = "Pending",
            PaymentProvider = "TestGateway"
        };
        db.Doctors.Add(doctor);
        db.Clinics.Add(clinic);
        db.SubscriptionPlans.Add(plan);
        db.ClinicSubscriptions.Add(subscription);
        db.Payments.Add(payment);
        await db.SaveChangesAsync();

        const string webhookSecret = "test-webhook-secret-only";
        var payload = JsonSerializer.Serialize(new
        {
            payment_id = payment.Id.ToString(),
            provider_transaction_id = "test-transaction-001",
            status = "paid",
            amount = 199m,
            currency = "EGP"
        });
        var signature = Convert.ToHexString(HMACSHA256.HashData(
            Encoding.UTF8.GetBytes(webhookSecret), Encoding.UTF8.GetBytes(payload)));
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Payments:Provider"] = "TestGateway",
            ["Payments:WebhookSecret"] = webhookSecret
        }).Build();
        var service = new PaymentService(db, new NoopHttpClientFactory(), config);

        await service.HandleWebhookAsync("TestGateway", signature, payload, CancellationToken.None);

        var savedPayment = await db.Payments.SingleAsync(x => x.Id == payment.Id);
        var savedSubscription = await db.ClinicSubscriptions.SingleAsync(x => x.Id == subscription.Id);
        Assert.Equal("Paid", savedPayment.Status);
        Assert.Equal("test-transaction-001", savedPayment.ProviderTransactionId);
        Assert.NotNull(savedPayment.PaidAt);
        Assert.Equal("Active", savedSubscription.Status);
        Assert.True(savedSubscription.EndsAt > savedSubscription.StartsAt);
    }

    [Fact]
    public async Task HandleWebhookAsync_RejectsInvalidSignatureWithoutChangingPayment()
    {
        await using var db = new ClinicPlatformDbContext(
            new DbContextOptionsBuilder<ClinicPlatformDbContext>()
                .UseInMemoryDatabase(Guid.NewGuid().ToString("N")).Options);
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Payments:Provider"] = "TestGateway",
            ["Payments:WebhookSecret"] = "another-test-secret"
        }).Build();
        var service = new PaymentService(db, new NoopHttpClientFactory(), config);

        await Assert.ThrowsAsync<UnauthorizedAccessException>(() =>
            service.HandleWebhookAsync("TestGateway", "invalid", "{}", CancellationToken.None));
        Assert.Empty(await db.Payments.ToListAsync());
    }

    private sealed class NoopHttpClientFactory : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new();
    }
}