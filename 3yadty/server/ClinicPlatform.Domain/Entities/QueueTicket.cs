namespace ClinicPlatform.Domain.Entities;

public class QueueTicket : BaseEntity
{
    public Guid ClinicId { get; set; }
    public Clinic Clinic { get; set; } = null!;
    public Guid AppointmentId { get; set; }
    public Appointment Appointment { get; set; } = null!;
    public int TicketNumber { get; set; }
    public DateOnly QueueDate { get; set; }
    public string Status { get; set; } = "Waiting";
    public DateTimeOffset? CheckedInAt { get; set; }
    public DateTimeOffset? CalledAt { get; set; }
    public DateTimeOffset? StartedAt { get; set; }
    public DateTimeOffset? CompletedAt { get; set; }
    public int EstimatedWaitMinutes { get; set; }
}
