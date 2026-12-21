namespace ClinicPlatform.Domain.Entities;

public class Doctor : BaseEntity
{
    // ID supplied by Supabase Auth; authentication credentials stay outside this entity.
    public string AuthUserId { get; set; } = string.Empty;
    public string FullName { get; set; } = string.Empty;
    public string? PhoneNumber { get; set; }
    public string Specialty { get; set; } = string.Empty;
    public string? LicenseNumber { get; set; }
    public string? Bio { get; set; }
    public bool IsActive { get; set; } = false;
    public string ApprovalStatus { get; set; } = "Pending";
    public string? RejectionReason { get; set; }

    public Clinic? Clinic { get; set; }
    public ICollection<Appointment> Appointments { get; set; } = new List<Appointment>();
    public ICollection<MedicalRecord> MedicalRecords { get; set; } = new List<MedicalRecord>();
    public ICollection<Prescription> Prescriptions { get; set; } = new List<Prescription>();
}

