namespace ClinicPlatform.Domain.Entities;

public class Prescription : BaseEntity
{
    public Guid MedicalRecordId { get; set; }
    public MedicalRecord MedicalRecord { get; set; } = null!;

    public Guid DoctorId { get; set; }
    public Doctor Doctor { get; set; } = null!;

    public Guid PatientId { get; set; }
    public Patient Patient { get; set; } = null!;

    public DateTimeOffset IssuedAt { get; set; } = DateTimeOffset.UtcNow;
    public string? Notes { get; set; }
    public bool IsActive { get; set; } = true;

    public ICollection<PrescriptionItem> Items { get; set; } = new List<PrescriptionItem>();
}
