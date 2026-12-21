namespace ClinicPlatform.Application.DTOs;

public sealed record CheckoutRequest(Guid SubscriptionPlanId, string SuccessUrl, string CancelUrl);
public sealed record CheckoutResponse(string CheckoutUrl, string ProviderSessionId);
public sealed record PaymentResponse(Guid Id, Guid ClinicSubscriptionId, decimal Amount, string Currency, string Status, string? PaymentProvider, DateTimeOffset? PaidAt);
