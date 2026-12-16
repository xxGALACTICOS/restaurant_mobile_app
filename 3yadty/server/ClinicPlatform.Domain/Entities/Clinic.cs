namespace ClinicPlatform.Domain.Entities;

public class Clinic : BaseEntity
{
    public string Name { get; set; } = string.Empty;
    public string? Description { get; set; }
    public string Address { get; set; } = string.Empty;
    public string? PhoneNumber { get; set; }
    public string? Email { get; set; }
    public string? ImageUrl { get; set; }
    public double? Latitude { get; set; }
    public double? Longitude { get; set; }
    public bool IsActive { get; set; } = true;

    // Each clinic is assigned one doctor.
    public Guid DoctorId { get; set; }
    public Doctor Doctor { get; set; } = null!;

    public ICollection<ClinicService> Services { get; set; } = new List<ClinicService>();
    public ICollection<WorkingHour> WorkingHours { get; set; } = new List<WorkingHour>();
    public ICollection<Appointment> Appointments { get; set; } = new List<Appointment>();
}
