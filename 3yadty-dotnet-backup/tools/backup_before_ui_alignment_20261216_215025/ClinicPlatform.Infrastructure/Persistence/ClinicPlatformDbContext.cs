using ClinicPlatform.Domain.Entities;
using Microsoft.EntityFrameworkCore;
namespace ClinicPlatform.Infrastructure.Persistence;
public sealed class ClinicPlatformDbContext(DbContextOptions<ClinicPlatformDbContext> options) : DbContext(options)
{
    public DbSet<Clinic> Clinics => Set<Clinic>();
    public DbSet<Doctor> Doctors => Set<Doctor>();
    public DbSet<Patient> Patients => Set<Patient>();
    public DbSet<ClinicService> ClinicServices => Set<ClinicService>();
    public DbSet<WorkingHour> WorkingHours => Set<WorkingHour>();
    public DbSet<Appointment> Appointments => Set<Appointment>();
    public DbSet<MedicalRecord> MedicalRecords => Set<MedicalRecord>();
    public DbSet<Prescription> Prescriptions => Set<Prescription>();
    public DbSet<PrescriptionItem> PrescriptionItems => Set<PrescriptionItem>();
    public DbSet<SubscriptionPlan> SubscriptionPlans => Set<SubscriptionPlan>();
    public DbSet<ClinicSubscription> ClinicSubscriptions => Set<ClinicSubscription>();
    public DbSet<Payment> Payments => Set<Payment>();
    public DbSet<Notification> Notifications => Set<Notification>();

    protected override void OnModelCreating(ModelBuilder b)
    {
        base.OnModelCreating(b);
        foreach (var type in b.Model.GetEntityTypes().Where(x => typeof(BaseEntity).IsAssignableFrom(x.ClrType)))
        {
            b.Entity(type.ClrType).HasKey(nameof(BaseEntity.Id));
            b.Entity(type.ClrType).Property(nameof(BaseEntity.CreatedAt)).IsRequired();
        }
        b.Entity<Doctor>().HasIndex(x => x.AuthUserId).IsUnique();
        b.Entity<Doctor>().Property(x => x.ApprovalStatus).HasMaxLength(20).IsRequired();
        b.Entity<Patient>().HasIndex(x => x.AuthUserId).IsUnique();
        b.Entity<Clinic>().HasIndex(x => x.DoctorId).IsUnique();
        b.Entity<Clinic>().HasOne(x => x.Doctor).WithOne(x => x.Clinic).HasForeignKey<Clinic>(x => x.DoctorId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Clinic).WithMany(x => x.Appointments).HasForeignKey(x => x.ClinicId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Doctor).WithMany(x => x.Appointments).HasForeignKey(x => x.DoctorId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Patient).WithMany(x => x.Appointments).HasForeignKey(x => x.PatientId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().ToTable(t => t.HasCheckConstraint("CK_Appointment_ValidTime", "\"StartsAt\" < \"EndsAt\""));
        b.Entity<ClinicService>().Property(x => x.Price).HasPrecision(12,2);
        b.Entity<SubscriptionPlan>().Property(x => x.Price).HasPrecision(12,2);
        b.Entity<Payment>().Property(x => x.Amount).HasPrecision(12,2);
        b.Entity<WorkingHour>().HasIndex(x => new { x.ClinicId, x.DayOfWeek }).IsUnique();
        b.Entity<Notification>().HasIndex(x => new { x.RecipientAuthUserId, x.IsRead });
        b.Entity<MedicalRecord>().HasIndex(x => x.AppointmentId).IsUnique();
        b.Entity<Prescription>().HasMany(x => x.Items).WithOne(x => x.Prescription).HasForeignKey(x => x.PrescriptionId).OnDelete(DeleteBehavior.Cascade);
        b.Entity<ClinicSubscription>().HasOne(x => x.Clinic).WithMany().HasForeignKey(x => x.ClinicId);
    }
}
