namespace ClinicPlatform.Domain.Entities;

public class Appointment : BaseEntity
{
    public Guid ClinicId { get; set; }
    public Clinic Clinic { get; set; } = null!;

    public Guid DoctorId { get; set; }
    public Doctor Doctor { get; set; } = null!;

    public Guid PatientId { get; set; }
    public Patient Patient { get; set; } = null!;

    public Guid? ClinicServiceId { get; set; }
    public Guid? BookingPeriodId { get; set; }
    public ClinicBookingPeriod? BookingPeriod { get; set; }
    public ClinicService? ClinicService { get; set; }

    public DateTimeOffset StartsAt { get; set; }
    public DateTimeOffset EndsAt { get; set; }
    public string Status { get; set; } = "Pending";
    public string BookingSource { get; set; } = "Online";
    public string? PatientNotes { get; set; }
    public string? CancellationReason { get; set; }
}
