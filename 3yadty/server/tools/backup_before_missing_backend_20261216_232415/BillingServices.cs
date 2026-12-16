using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Subscriptions;
using ClinicPlatform.Application.Features.Payments;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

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

public sealed class PaymentService(ClinicPlatformDbContext db) : IPaymentService
{
    private static PaymentResponse Map(Payment p)=>new(p.Id,p.ClinicSubscriptionId,p.Amount,p.Currency,p.Status,p.PaymentProvider,p.PaidAt);
    private async Task<Guid> ClinicId(string uid,CancellationToken ct){var d=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==uid&&x.IsActive,ct)??throw new UnauthorizedAccessException("An active doctor account is required.");return await db.Clinics.Where(x=>x.DoctorId==d.Id).Select(x=>x.Id).SingleOrDefaultAsync(ct);}
    public Task<CheckoutResponse> CreateCheckoutAsync(CheckoutRequest r,string actorUserId,CancellationToken ct)=>throw new NotSupportedException("No payment gateway is configured. Checkout is disabled until a provider and webhook signature verification are configured.");
    public async Task<PagedResponse<PaymentResponse>> GetClinicPaymentsAsync(string actorUserId,PagedRequest q,CancellationToken ct){var cid=await ClinicId(actorUserId,ct);var x=db.Payments.AsNoTracking().Where(p=>p.ClinicSubscription.ClinicId==cid);var total=await x.CountAsync(ct);var pg=Math.Max(1,q.Page);var sz=Math.Clamp(q.PageSize,1,100);var rows=await x.OrderByDescending(p=>p.CreatedAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(Map).ToList(),total,pg,sz);}
    public async Task<PaymentResponse?> GetByIdAsync(Guid id,string actorUserId,CancellationToken ct){var cid=await ClinicId(actorUserId,ct);var p=await db.Payments.AsNoTracking().SingleOrDefaultAsync(x=>x.Id==id&&x.ClinicSubscription.ClinicId==cid,ct);return p is null?null:Map(p);}
    public Task HandleWebhookAsync(string provider,string signature,string payload,CancellationToken ct)=>throw new NotSupportedException("Payment webhooks are disabled until a provider-specific HMAC signature verifier is configured.");
}
