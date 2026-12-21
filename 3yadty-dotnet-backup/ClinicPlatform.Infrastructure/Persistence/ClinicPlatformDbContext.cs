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
    public DbSet<ClinicBookingPeriod> ClinicBookingPeriods => Set<ClinicBookingPeriod>();
    public DbSet<Appointment> Appointments => Set<Appointment>();
    public DbSet<MedicalRecord> MedicalRecords => Set<MedicalRecord>();
    public DbSet<Prescription> Prescriptions => Set<Prescription>();
    public DbSet<PrescriptionItem> PrescriptionItems => Set<PrescriptionItem>();
    public DbSet<SubscriptionPlan> SubscriptionPlans => Set<SubscriptionPlan>();
    public DbSet<ClinicSubscription> ClinicSubscriptions => Set<ClinicSubscription>();
    public DbSet<Payment> Payments => Set<Payment>();
    public DbSet<Notification> Notifications => Set<Notification>();
    public DbSet<PushDevice> PushDevices => Set<PushDevice>();
    public DbSet<QueueTicket> QueueTickets => Set<QueueTicket>();
    public DbSet<ClinicReview> ClinicReviews => Set<ClinicReview>();
    public DbSet<FavoriteClinic> FavoriteClinics => Set<FavoriteClinic>();
    public DbSet<ClinicExpense> ClinicExpenses => Set<ClinicExpense>();
    public DbSet<ClinicRevenueTransaction> ClinicRevenueTransactions => Set<ClinicRevenueTransaction>();
    public DbSet<AiConversation> AiConversations => Set<AiConversation>();
    public DbSet<AiMessage> AiMessages => Set<AiMessage>();

    protected override void OnModelCreating(ModelBuilder b)
    {
        base.OnModelCreating(b);
        foreach (var type in b.Model.GetEntityTypes().Where(x => typeof(BaseEntity).IsAssignableFrom(x.ClrType)))
        {
            b.Entity(type.ClrType).HasKey(nameof(BaseEntity.Id));
            b.Entity(type.ClrType).Property(nameof(BaseEntity.CreatedAt)).IsRequired();
        }
        b.Entity<Doctor>().HasIndex(x => x.AuthUserId).IsUnique();
        b.Entity<Patient>().HasIndex(x => x.AuthUserId).IsUnique();
        b.Entity<Clinic>().HasIndex(x => x.DoctorId).IsUnique();
        b.Entity<Clinic>().HasOne(x => x.Doctor).WithOne(x => x.Clinic).HasForeignKey<Clinic>(x => x.DoctorId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Clinic).WithMany(x => x.Appointments).HasForeignKey(x => x.ClinicId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Doctor).WithMany(x => x.Appointments).HasForeignKey(x => x.DoctorId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.Patient).WithMany(x => x.Appointments).HasForeignKey(x => x.PatientId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<Appointment>().HasOne(x => x.BookingPeriod).WithMany().HasForeignKey(x => x.BookingPeriodId).OnDelete(DeleteBehavior.SetNull);
        b.Entity<Appointment>().HasIndex(x => x.BookingPeriodId);
        b.Entity<Appointment>().ToTable(t => t.HasCheckConstraint("CK_Appointment_ValidTime", "\"StartsAt\" < \"EndsAt\""));
        b.Entity<ClinicService>().Property(x => x.Price).HasPrecision(12,2);
        b.Entity<SubscriptionPlan>().Property(x => x.Price).HasPrecision(12,2);
        b.Entity<Payment>().Property(x => x.Amount).HasPrecision(12,2);
        b.Entity<WorkingHour>().HasIndex(x => new { x.ClinicId, x.DayOfWeek }).IsUnique();
        b.Entity<ClinicBookingPeriod>().HasIndex(x => new { x.ClinicId, x.DayOfWeek, x.Name }).IsUnique();
        b.Entity<ClinicBookingPeriod>().HasIndex(x => new { x.ClinicId, x.DayOfWeek, x.IsActive });
        b.Entity<ClinicBookingPeriod>().HasOne(x => x.Clinic).WithMany().HasForeignKey(x => x.ClinicId).OnDelete(DeleteBehavior.Cascade);
        b.Entity<ClinicBookingPeriod>().ToTable(t =>
        {
            t.HasCheckConstraint("CK_ClinicBookingPeriods_ValidTime", "\"StartsAt\" < \"EndsAt\"");
            t.HasCheckConstraint("CK_ClinicBookingPeriods_Capacity", "\"Capacity\" between 1 and 500");
        });
        b.Entity<Notification>().HasIndex(x => new { x.RecipientAuthUserId, x.IsRead });
        b.Entity<PushDevice>().HasIndex(x => x.Token).IsUnique();
        b.Entity<PushDevice>().HasIndex(x => new { x.AuthUserId, x.IsActive });
        b.Entity<MedicalRecord>().HasIndex(x => x.AppointmentId).IsUnique();
        b.Entity<Prescription>().HasMany(x => x.Items).WithOne(x => x.Prescription).HasForeignKey(x => x.PrescriptionId).OnDelete(DeleteBehavior.Cascade);
        b.Entity<ClinicSubscription>().HasOne(x => x.Clinic).WithMany().HasForeignKey(x => x.ClinicId);
        b.Entity<QueueTicket>().HasIndex(x => x.AppointmentId).IsUnique();
        b.Entity<QueueTicket>().HasIndex(x => new { x.ClinicId, x.QueueDate, x.TicketNumber }).IsUnique();
        b.Entity<QueueTicket>().HasOne(x => x.Appointment).WithOne().HasForeignKey<QueueTicket>(x => x.AppointmentId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<ClinicReview>().HasIndex(x => x.AppointmentId).IsUnique();
        b.Entity<ClinicReview>().ToTable(t => t.HasCheckConstraint("CK_ClinicReview_Rating", "\"Rating\" between 1 and 5"));
        b.Entity<FavoriteClinic>().HasIndex(x => new { x.PatientId, x.ClinicId }).IsUnique();
        b.Entity<ClinicExpense>().Property(x => x.Amount).HasPrecision(12,2);
        b.Entity<ClinicRevenueTransaction>().Property(x => x.Amount).HasPrecision(12,2);
        b.Entity<ClinicRevenueTransaction>().HasOne(x => x.Clinic).WithMany().HasForeignKey(x => x.ClinicId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<ClinicRevenueTransaction>().HasOne(x => x.Appointment).WithMany().HasForeignKey(x => x.AppointmentId).OnDelete(DeleteBehavior.Restrict);
        b.Entity<ClinicRevenueTransaction>().HasIndex(x => new { x.ClinicId, x.RecordedAt });
        b.Entity<AiConversation>().HasIndex(x => new { x.OwnerAuthUserId, x.PendingActionExpiresAt });
        b.Entity<AiMessage>().HasOne(x => x.Conversation).WithMany(x => x.Messages).HasForeignKey(x => x.ConversationId).OnDelete(DeleteBehavior.Cascade);
        b.Entity<Clinic>().ToTable(t =>
        {
            t.HasCheckConstraint("CK_Clinics_Latitude_Range", "\"Latitude\" is null or (\"Latitude\" between -90 and 90)");
            t.HasCheckConstraint("CK_Clinics_Longitude_Range", "\"Longitude\" is null or (\"Longitude\" between -180 and 180)");
        });
    }
}
