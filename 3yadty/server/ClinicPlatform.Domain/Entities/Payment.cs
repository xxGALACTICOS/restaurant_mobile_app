namespace ClinicPlatform.Domain.Entities;

public class Payment : BaseEntity
{
    public Guid ClinicSubscriptionId { get; set; }
    public ClinicSubscription ClinicSubscription { get; set; } = null!;

    public decimal Amount { get; set; }
    public string Currency { get; set; } = "EGP";
    public string Status { get; set; } = "Pending";
    public string? PaymentProvider { get; set; }
    public string? ProviderTransactionId { get; set; }
    public DateTimeOffset? PaidAt { get; set; }
}
