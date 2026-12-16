namespace ClinicPlatform.Application.DTOs;

public sealed record SubscriptionPlanResponse(Guid Id, string Name, string? Description, decimal Price, string Currency, int DurationInDays, bool IsActive);
public sealed record CreateSubscriptionPlanRequest(string Name, string? Description, decimal Price, string Currency, int DurationInDays);
public sealed record UpdateSubscriptionPlanRequest(string Name, string? Description, decimal Price, string Currency, int DurationInDays, bool IsActive);
public sealed record ClinicSubscriptionResponse(Guid Id, Guid ClinicId, Guid SubscriptionPlanId, DateTimeOffset StartsAt, DateTimeOffset EndsAt, string Status, bool AutoRenew);
public sealed record SubscribeClinicRequest(Guid SubscriptionPlanId, bool AutoRenew);
