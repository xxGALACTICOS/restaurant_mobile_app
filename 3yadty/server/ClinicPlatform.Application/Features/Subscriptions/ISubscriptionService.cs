using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Subscriptions;
public interface ISubscriptionService
{
 Task<IReadOnlyList<SubscriptionPlanResponse>> GetPlansAsync(CancellationToken ct);
 Task<SubscriptionPlanResponse?> GetPlanAsync(Guid id, CancellationToken ct);
 Task<SubscriptionPlanResponse> CreatePlanAsync(CreateSubscriptionPlanRequest request, CancellationToken ct);
 Task<SubscriptionPlanResponse?> UpdatePlanAsync(Guid id, UpdateSubscriptionPlanRequest request, CancellationToken ct);
 Task<ClinicSubscriptionResponse?> GetCurrentClinicSubscriptionAsync(string actorUserId, CancellationToken ct);
 Task<ClinicSubscriptionResponse> SubscribeClinicAsync(SubscribeClinicRequest request, string actorUserId, CancellationToken ct);
 Task<bool> CancelClinicSubscriptionAsync(string actorUserId, CancellationToken ct);
}