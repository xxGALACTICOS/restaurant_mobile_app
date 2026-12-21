namespace ClinicPlatform.Domain.Entities;

public sealed class ClinicBookingPeriod : BaseEntity
{
    public Guid ClinicId { get; set; }
    public Clinic Clinic { get; set; } = null!;
    public DayOfWeek DayOfWeek { get; set; }
    public string Name { get; set; } = string.Empty;
    public TimeOnly StartsAt { get; set; }
    public TimeOnly EndsAt { get; set; }
    public int Capacity { get; set; }
    public bool IsActive { get; set; } = true;
}
