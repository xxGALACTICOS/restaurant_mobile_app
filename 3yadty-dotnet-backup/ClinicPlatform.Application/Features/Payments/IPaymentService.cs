using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Payments;
public interface IPaymentService
{
 Task<CheckoutResponse> CreateCheckoutAsync(CheckoutRequest request, string actorUserId, CancellationToken ct);
 Task<PagedResponse<PaymentResponse>> GetClinicPaymentsAsync(string actorUserId, PagedRequest query, CancellationToken ct);
 Task<PaymentResponse?> GetByIdAsync(Guid id, string actorUserId, CancellationToken ct);
 Task HandleWebhookAsync(string provider, string signature, string payload, CancellationToken ct);
}