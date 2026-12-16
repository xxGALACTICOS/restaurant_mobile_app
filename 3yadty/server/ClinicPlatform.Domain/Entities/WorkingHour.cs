namespace ClinicPlatform.Domain.Entities;

public class WorkingHour : BaseEntity
{
    public Guid ClinicId { get; set; }
    public Clinic Clinic { get; set; } = null!;

    // System.DayOfWeek: Sunday = 0 through Saturday = 6.
    public DayOfWeek DayOfWeek { get; set; }
    public TimeOnly OpensAt { get; set; }
    public TimeOnly ClosesAt { get; set; }
    public bool IsClosed { get; set; }
}
