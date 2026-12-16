namespace ClinicPlatform.Domain.Entities;

public class SubscriptionPlan : BaseEntity
{
    public string Name { get; set; } = string.Empty;
    public string? Description { get; set; }
    public decimal Price { get; set; }
    public string Currency { get; set; } = "EGP";
    public int DurationInDays { get; set; }
    public bool IsActive { get; set; } = true;

    public ICollection<ClinicSubscription> ClinicSubscriptions { get; set; } = new List<ClinicSubscription>();
}
