namespace ClinicPlatform.Domain.Entities;

public class ClinicSubscription : BaseEntity
{
    public Guid ClinicId { get; set; }
    public Clinic Clinic { get; set; } = null!;

    public Guid SubscriptionPlanId { get; set; }
    public SubscriptionPlan SubscriptionPlan { get; set; } = null!;

    public DateTimeOffset StartsAt { get; set; }
    public DateTimeOffset EndsAt { get; set; }
    public string Status { get; set; } = "Pending";
    public bool AutoRenew { get; set; }

    public ICollection<Payment> Payments { get; set; } = new List<Payment>();
}
