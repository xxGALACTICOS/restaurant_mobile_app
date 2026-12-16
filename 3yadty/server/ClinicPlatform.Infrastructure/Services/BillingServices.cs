using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Subscriptions;
using ClinicPlatform.Application.Features.Payments;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class SubscriptionService(ClinicPlatformDbContext db) : ISubscriptionService
{
    private static SubscriptionPlanResponse Map(SubscriptionPlan p)=>new(p.Id,p.Name,p.Description,p.Price,p.Currency,p.DurationInDays,p.IsActive);
    private static ClinicSubscriptionResponse Map(ClinicSubscription s)=>new(s.Id,s.ClinicId,s.SubscriptionPlanId,s.StartsAt,s.EndsAt,s.Status,s.AutoRenew);
    private async Task<Clinic> OwnedClinic(string uid,CancellationToken ct){var d=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==uid&&x.IsActive,ct)??throw new UnauthorizedAccessException("An active doctor account is required.");return await db.Clinics.SingleOrDefaultAsync(x=>x.DoctorId==d.Id,ct)??throw new KeyNotFoundException("Doctor clinic not found.");}
    public async Task<IReadOnlyList<SubscriptionPlanResponse>> GetPlansAsync(CancellationToken ct)=>await db.SubscriptionPlans.AsNoTracking().Where(x=>x.IsActive).OrderBy(x=>x.Price).Select(x=>new SubscriptionPlanResponse(x.Id,x.Name,x.Description,x.Price,x.Currency,x.DurationInDays,x.IsActive)).ToListAsync(ct);
    public async Task<SubscriptionPlanResponse?> GetPlanAsync(Guid id,CancellationToken ct){var x=await db.SubscriptionPlans.AsNoTracking().SingleOrDefaultAsync(x=>x.Id==id&&x.IsActive,ct);return x is null?null:Map(x);}
    public async Task<SubscriptionPlanResponse> CreatePlanAsync(CreateSubscriptionPlanRequest r,CancellationToken ct){if(r.Price<0||r.DurationInDays<1)throw new ArgumentException("Invalid plan price or duration.");var x=new SubscriptionPlan{Name=r.Name.Trim(),Description=r.Description,Price=r.Price,Currency=r.Currency.Trim().ToUpperInvariant(),DurationInDays=r.DurationInDays};db.SubscriptionPlans.Add(x);await db.SaveChangesAsync(ct);return Map(x);}
    public async Task<SubscriptionPlanResponse?> UpdatePlanAsync(Guid id,UpdateSubscriptionPlanRequest r,CancellationToken ct){if(r.Price<0||r.DurationInDays<1)throw new ArgumentException("Invalid plan price or duration.");var x=await db.SubscriptionPlans.SingleOrDefaultAsync(x=>x.Id==id,ct);if(x is null)return null;x.Name=r.Name.Trim();x.Description=r.Description;x.Price=r.Price;x.Currency=r.Currency.Trim().ToUpperInvariant();x.DurationInDays=r.DurationInDays;x.IsActive=r.IsActive;x.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return Map(x);}
    public async Task<ClinicSubscriptionResponse?> GetCurrentClinicSubscriptionAsync(string actorUserId,CancellationToken ct){var c=await OwnedClinic(actorUserId,ct);var x=await db.ClinicSubscriptions.AsNoTracking().Where(x=>x.ClinicId==c.Id&&x.Status=="Active"&&x.EndsAt>DateTimeOffset.UtcNow).OrderByDescending(x=>x.EndsAt).FirstOrDefaultAsync(ct);return x is null?null:Map(x);}
    public async Task<ClinicSubscriptionResponse> SubscribeClinicAsync(SubscribeClinicRequest r,string actorUserId,CancellationToken ct){var c=await OwnedClinic(actorUserId,ct);var plan=await db.SubscriptionPlans.SingleOrDefaultAsync(x=>x.Id==r.SubscriptionPlanId&&x.IsActive,ct)??throw new KeyNotFoundException("Active subscription plan not found.");if(await db.ClinicSubscriptions.AnyAsync(x=>x.ClinicId==c.Id&&x.Status=="Active"&&x.EndsAt>DateTimeOffset.UtcNow,ct))throw new InvalidOperationException("Clinic already has an active subscription.");var now=DateTimeOffset.UtcNow;var s=new ClinicSubscription{ClinicId=c.Id,SubscriptionPlanId=plan.Id,StartsAt=now,EndsAt=now.AddDays(plan.DurationInDays),Status="PendingPayment",AutoRenew=r.AutoRenew};db.ClinicSubscriptions.Add(s);await db.SaveChangesAsync(ct);return Map(s);}
    public async Task<bool> CancelClinicSubscriptionAsync(string actorUserId,CancellationToken ct){var c=await OwnedClinic(actorUserId,ct);var s=await db.ClinicSubscriptions.Where(x=>x.ClinicId==c.Id&&x.Status=="Active"&&x.EndsAt>DateTimeOffset.UtcNow).OrderByDescending(x=>x.EndsAt).FirstOrDefaultAsync(ct);if(s is null)return false;s.AutoRenew=false;s.Status="Cancelled";s.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return true;}
}

/// <summary>
/// Provider-neutral checkout adapter. The configured gateway must accept the documented JSON
/// contract and return checkout_url + session_id. Webhooks use HMAC-SHA256 over the raw body.
/// </summary>
public sealed class PaymentService(ClinicPlatformDbContext db, IHttpClientFactory clients, IConfiguration config) : IPaymentService
{
    private static PaymentResponse Map(Payment p)=>new(p.Id,p.ClinicSubscriptionId,p.Amount,p.Currency,p.Status,p.PaymentProvider,p.PaidAt);
    private async Task<Clinic> OwnedClinic(string uid,CancellationToken ct)
    {
        var d=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==uid&&x.IsActive,ct)??throw new UnauthorizedAccessException("An active doctor account is required.");
        return await db.Clinics.SingleOrDefaultAsync(x=>x.DoctorId==d.Id,ct)??throw new KeyNotFoundException("Doctor clinic not found.");
    }
    private static void ValidateReturnUrl(string value,string field)
    {
        if(!Uri.TryCreate(value,UriKind.Absolute,out var uri) || (uri.Scheme!="https" && !(uri.Scheme=="http" && (uri.Host=="localhost" || uri.Host=="127.0.0.1"))))
            throw new ArgumentException($"{field} must be an HTTPS URL (localhost is allowed for development).");
    }
    public async Task<CheckoutResponse> CreateCheckoutAsync(CheckoutRequest r,string actorUserId,CancellationToken ct)
    {
        ValidateReturnUrl(r.SuccessUrl,nameof(r.SuccessUrl));ValidateReturnUrl(r.CancelUrl,nameof(r.CancelUrl));
        var provider=config["Payments:Provider"];
        var endpoint=config["Payments:CheckoutEndpoint"];
        var apiKey=config["Payments:ApiKey"];
        if(string.IsNullOrWhiteSpace(provider)||string.IsNullOrWhiteSpace(endpoint)||string.IsNullOrWhiteSpace(apiKey))
            throw new InvalidOperationException("PAYMENT_PROVIDER_NOT_CONFIGURED");
        if(!Uri.TryCreate(endpoint,UriKind.Absolute,out var endpointUri)||endpointUri.Scheme!="https")
            throw new InvalidOperationException("Payment checkout endpoint must be a valid HTTPS URL.");
        var clinic=await OwnedClinic(actorUserId,ct);
        var plan=await db.SubscriptionPlans.SingleOrDefaultAsync(x=>x.Id==r.SubscriptionPlanId&&x.IsActive,ct)
            ??throw new KeyNotFoundException("Active subscription plan not found.");
        if(await db.ClinicSubscriptions.AnyAsync(x=>x.ClinicId==clinic.Id&&x.Status=="Active"&&x.EndsAt>DateTimeOffset.UtcNow,ct))
            throw new InvalidOperationException("Clinic already has an active subscription.");
        if(await db.ClinicSubscriptions.AnyAsync(x=>x.ClinicId==clinic.Id&&x.Status=="PendingPayment",ct))
            throw new InvalidOperationException("A subscription checkout is already pending for this clinic.");
        var now=DateTimeOffset.UtcNow;
        var subscription=new ClinicSubscription{ClinicId=clinic.Id,SubscriptionPlanId=plan.Id,StartsAt=now,EndsAt=now.AddDays(plan.DurationInDays),Status="PendingPayment",AutoRenew=false};
        db.ClinicSubscriptions.Add(subscription);
        var payment=new Payment{ClinicSubscription=subscription,Amount=plan.Price,Currency=plan.Currency,Status="Pending",PaymentProvider=provider};
        db.Payments.Add(payment);
        await db.SaveChangesAsync(ct);
        try
        {
            var http=clients.CreateClient("PaymentGateway");
            using var request=new HttpRequestMessage(HttpMethod.Post,endpointUri);
            request.Headers.Authorization=new AuthenticationHeaderValue("Bearer",apiKey);
            request.Headers.Add("Idempotency-Key",payment.Id.ToString("N"));
            request.Content=JsonContent.Create(new
            {
                reference=payment.Id.ToString(),
                amount=payment.Amount,
                currency=payment.Currency,
                description=$"Clinic subscription: {plan.Name}",
                success_url=r.SuccessUrl,
                cancel_url=r.CancelUrl,
                metadata=new { payment_id=payment.Id,subscription_id=subscription.Id,clinic_id=clinic.Id }
            });
            using var response=await http.SendAsync(request,ct);
            if(!response.IsSuccessStatusCode) throw new InvalidOperationException("The configured payment provider rejected the checkout request.");
            using var doc=JsonDocument.Parse(await response.Content.ReadAsStringAsync(ct));
            var root=doc.RootElement;
            var checkoutUrl=root.TryGetProperty("checkout_url",out var cu)?cu.GetString():null;
            var sessionId=root.TryGetProperty("session_id",out var si)?si.GetString():null;
            if(string.IsNullOrWhiteSpace(checkoutUrl)||string.IsNullOrWhiteSpace(sessionId)||
                !Uri.TryCreate(checkoutUrl,UriKind.Absolute,out var checkoutUri)||checkoutUri.Scheme!="https")
                throw new InvalidOperationException("Payment provider response did not contain a valid HTTPS checkout_url and session_id.");
            payment.ProviderTransactionId=sessionId;
            await db.SaveChangesAsync(ct);
            return new(checkoutUrl,sessionId);
        }
        catch
        {
            payment.Status="CheckoutFailed";payment.UpdatedAt=DateTimeOffset.UtcNow;
            subscription.Status="PaymentFailed";subscription.UpdatedAt=DateTimeOffset.UtcNow;
            await db.SaveChangesAsync(CancellationToken.None);
            throw;
        }
    }
    public async Task<PagedResponse<PaymentResponse>> GetClinicPaymentsAsync(string actorUserId,PagedRequest q,CancellationToken ct)
    {
        var clinic=await OwnedClinic(actorUserId,ct);var x=db.Payments.AsNoTracking().Where(p=>p.ClinicSubscription.ClinicId==clinic.Id);
        var total=await x.CountAsync(ct);var page=Math.Max(1,q.Page);var size=Math.Clamp(q.PageSize,1,100);
        var rows=await x.OrderByDescending(p=>p.CreatedAt).Skip((page-1)*size).Take(size).ToListAsync(ct);
        return new(rows.Select(Map).ToList(),total,page,size);
    }
    public async Task<PaymentResponse?> GetByIdAsync(Guid id,string actorUserId,CancellationToken ct)
    {
        var clinic=await OwnedClinic(actorUserId,ct);var p=await db.Payments.AsNoTracking().SingleOrDefaultAsync(x=>x.Id==id&&x.ClinicSubscription.ClinicId==clinic.Id,ct);
        return p is null?null:Map(p);
    }
    public async Task HandleWebhookAsync(string provider,string signature,string payload,CancellationToken ct)
    {
        var configuredProvider=config["Payments:Provider"];
        var secret=config["Payments:WebhookSecret"];
        if(string.IsNullOrWhiteSpace(configuredProvider)||!string.Equals(provider,configuredProvider,StringComparison.OrdinalIgnoreCase))
            throw new UnauthorizedAccessException("Unknown payment provider.");
        if(string.IsNullOrWhiteSpace(secret)) throw new InvalidOperationException("Payment webhook secret is not configured.");
        var supplied=signature.StartsWith("sha256=",StringComparison.OrdinalIgnoreCase)?signature[7..]:signature;
        byte[] suppliedBytes,expectedBytes;
        try{suppliedBytes=Convert.FromHexString(supplied);}catch{throw new UnauthorizedAccessException("Invalid webhook signature.");}
        expectedBytes=HMACSHA256.HashData(Encoding.UTF8.GetBytes(secret),Encoding.UTF8.GetBytes(payload));
        if(suppliedBytes.Length!=expectedBytes.Length||!CryptographicOperations.FixedTimeEquals(suppliedBytes,expectedBytes))
            throw new UnauthorizedAccessException("Invalid webhook signature.");
        using var doc=JsonDocument.Parse(payload);
        var root=doc.RootElement;
        var paymentIdText=root.TryGetProperty("payment_id",out var pid)?pid.GetString():null;
        var transactionId=root.TryGetProperty("provider_transaction_id",out var tid)?tid.GetString():null;
        var status=root.TryGetProperty("status",out var st)?st.GetString()?.ToLowerInvariant():null;
        if(!Guid.TryParse(paymentIdText,out var paymentId)||string.IsNullOrWhiteSpace(status))
            throw new ArgumentException("Webhook must include payment_id and status.");
        var payment=await db.Payments.Include(x=>x.ClinicSubscription).ThenInclude(x=>x.SubscriptionPlan)
            .SingleOrDefaultAsync(x=>x.Id==paymentId&&x.PaymentProvider==configuredProvider,ct)
            ??throw new KeyNotFoundException("Payment reference not found.");
        if(payment.Status=="Paid") return;
        if(root.TryGetProperty("amount",out var amountElement)&&amountElement.TryGetDecimal(out var amount)&&amount!=payment.Amount)
            throw new InvalidOperationException("Webhook amount does not match the recorded payment.");
        if(root.TryGetProperty("currency",out var currencyElement)&&!string.Equals(currencyElement.GetString(),payment.Currency,StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("Webhook currency does not match the recorded payment.");
        if(!string.IsNullOrWhiteSpace(transactionId))
        {
            if(await db.Payments.AnyAsync(x=>x.Id!=payment.Id&&x.PaymentProvider==configuredProvider&&x.ProviderTransactionId==transactionId,ct))
                throw new InvalidOperationException("Provider transaction has already been used.");
            payment.ProviderTransactionId=transactionId;
        }
        if(status is "paid" or "succeeded" or "success" or "completed")
        {
            payment.Status="Paid";payment.PaidAt=DateTimeOffset.UtcNow;
            var subscription=payment.ClinicSubscription;
            subscription.Status="Active";subscription.StartsAt=DateTimeOffset.UtcNow;
            subscription.EndsAt=subscription.StartsAt.AddDays(subscription.SubscriptionPlan.DurationInDays);
        }
        else if(status is "failed" or "cancelled" or "canceled" or "declined")
        {
            payment.Status="Failed";payment.ClinicSubscription.Status="PaymentFailed";
        }
        else throw new ArgumentException("Unsupported payment webhook status.");
        payment.UpdatedAt=DateTimeOffset.UtcNow;payment.ClinicSubscription.UpdatedAt=DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
    }
}
