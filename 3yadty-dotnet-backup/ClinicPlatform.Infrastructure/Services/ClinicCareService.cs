using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Application.Features.Appointments;
using ClinicPlatform.Application.Features.Notifications;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Npgsql;

namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    private readonly ClinicPlatformDbContext db;
    private readonly IHttpClientFactory clients;
    private readonly IConfiguration config;
    private readonly IQueueNotifier notifier;
    private readonly IPushNotificationSender pushSender;
    private readonly IAppointmentService appointmentService;

    public ClinicCareService(ClinicPlatformDbContext db, IHttpClientFactory clients, IConfiguration config, IQueueNotifier notifier, IPushNotificationSender pushSender, IAppointmentService appointmentService)
    {
        this.db = db;
        this.clients = clients;
        this.config = config;
        this.notifier = notifier;
        this.pushSender = pushSender;
        this.appointmentService = appointmentService;
    }

    private static readonly TimeZoneInfo Cairo = TimeZoneInfo.FindSystemTimeZoneById(
        OperatingSystem.IsWindows() ? "Egypt Standard Time" : "Africa/Cairo");
    private static DateOnly Today => DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow, Cairo).DateTime);
    private static (DateTimeOffset Start, DateTimeOffset End) DayRange(DateOnly date)
    {
        var startLocal = date.ToDateTime(TimeOnly.MinValue);
        var endLocal = date.AddDays(1).ToDateTime(TimeOnly.MinValue);
        return (new(TimeZoneInfo.ConvertTimeToUtc(startLocal, Cairo), TimeSpan.Zero),
                new(TimeZoneInfo.ConvertTimeToUtc(endLocal, Cairo), TimeSpan.Zero));
    }
    private async Task<Doctor> Doctor(string uid, CancellationToken ct) =>
        await db.Doctors.SingleOrDefaultAsync(x => x.AuthUserId == uid && x.IsActive, ct)
        ?? throw new UnauthorizedAccessException("Active doctor profile not found.");
    private async Task<Clinic> OwnedClinic(string uid, CancellationToken ct)
    {
        var doctor = await Doctor(uid, ct);
        return await db.Clinics.SingleOrDefaultAsync(x => x.DoctorId == doctor.Id && x.IsActive, ct)
            ?? throw new KeyNotFoundException("Create and activate your clinic profile first.");
    }
    private async Task<Patient> Patient(string uid, CancellationToken ct) =>
        await db.Patients.SingleOrDefaultAsync(x => x.AuthUserId == uid, ct)
        ?? throw new UnauthorizedAccessException("Patient profile not found.");
    private static string Group(Guid clinicId) => $"clinic-queue:{clinicId}";
    private static QueueTicketResponse QueueMap(QueueTicket q) =>
        new(q.Id, q.AppointmentId, q.ClinicId, q.TicketNumber, q.QueueDate, q.Status,
            q.CheckedInAt, q.EstimatedWaitMinutes, q.CalledAt, q.StartedAt, q.CompletedAt,
            q.Appointment.Patient.FullName, q.Appointment.Patient.PhoneNumber,
            q.Appointment.StartsAt, q.Appointment.ClinicService?.Name);
    private static PatientQueueStatusResponse PatientQueueMap(QueueTicket q, int patientsAhead = 0, int? currentQueueNumber = null) =>
        new(q.Id, q.AppointmentId, q.ClinicId, q.TicketNumber, q.QueueDate, q.Status,
            q.CheckedInAt, q.EstimatedWaitMinutes, q.CalledAt, q.StartedAt, q.CompletedAt, patientsAhead, currentQueueNumber, q.UpdatedAt);

    private Task<int> PatientsAhead(QueueTicket ticket, CancellationToken ct) =>
        db.QueueTickets.CountAsync(q => q.ClinicId == ticket.ClinicId &&
            q.QueueDate == ticket.QueueDate && q.TicketNumber < ticket.TicketNumber &&
            (q.Status == "Booked" || q.Status == "Waiting" ||
             q.Status == "Called" || q.Status == "InConsultation"), ct);

    private async Task RecalculateQueueEstimates(Guid clinicId, DateOnly date, CancellationToken ct)
    {
        var now = DateTimeOffset.UtcNow;
        var cutoff = date.AddDays(-30);
        var completed = await db.QueueTickets.AsNoTracking()
            .Where(q => q.ClinicId == clinicId && q.QueueDate >= cutoff &&
                q.Status == "Completed" && q.StartedAt != null && q.CompletedAt != null)
            .Select(q => new { q.StartedAt, q.CompletedAt })
            .ToListAsync(ct);

        var averageMinutes = completed.Count == 0
            ? 15d
            : Math.Clamp(completed.Average(q =>
                (q.CompletedAt!.Value - q.StartedAt!.Value).TotalMinutes), 5d, 120d);

        var activeStartedAt = await db.QueueTickets
            .Where(q => q.ClinicId == clinicId && q.QueueDate == date &&
                q.Status == "InConsultation")
            .OrderBy(q => q.TicketNumber)
            .Select(q => q.StartedAt)
            .FirstOrDefaultAsync(ct);

        var remainingMinutes = activeStartedAt.HasValue
            ? Math.Max(0d, averageMinutes - (now - activeStartedAt.Value).TotalMinutes)
            : 0d;

        var pending = await db.QueueTickets
            .Where(q => q.ClinicId == clinicId && q.QueueDate == date &&
                (q.Status == "Booked" || q.Status == "Waiting" || q.Status == "Called"))
            .OrderBy(q => q.TicketNumber)
            .ToListAsync(ct);

        for (var index = 0; index < pending.Count; index++)
        {
            pending[index].EstimatedWaitMinutes =
                (int)Math.Ceiling(remainingMinutes + index * averageMinutes);
            pending[index].UpdatedAt = now;
        }

        await db.SaveChangesAsync(ct);
    }

    private async Task SaveQueueTicketAsync(Guid clinicId, DateOnly date, QueueTicket ticket, CancellationToken ct)
    {
        for(var attempt=0;attempt<3;attempt++)
        {
            if(attempt>0)
            {
                var last=await db.QueueTickets.Where(q=>q.ClinicId==clinicId&&q.QueueDate==date)
                    .Select(q=>(int?)q.TicketNumber).MaxAsync(ct)??0;
                ticket.TicketNumber=last+1;
            }

            try
            {
                await db.SaveChangesAsync(ct);
                return;
            }
            catch(DbUpdateException ex) when(ex.InnerException is PostgresException
                { SqlState:"23505", ConstraintName:"UQ_QueueTickets_Clinic_Date_Number" } && attempt<2)
            {
                // Another check-in reserved the same number; retry with the latest maximum.
            }
        }

        throw new InvalidOperationException("The queue changed while checking in. Please retry.");
    }

    private static ClinicReviewResponse ReviewMap(ClinicReview r) =>
        new(r.Id, r.ClinicId, r.AppointmentId, r.Patient.FullName, r.Rating, r.Comment, r.CreatedAt);
    private static ClinicExpenseResponse ExpenseMap(ClinicExpense e) =>
        new(e.Id, e.Title, e.Category, e.Amount, e.ExpenseDate, e.Notes);
    private static double Distance(double lat1, double lon1, double lat2, double lon2)
    {
        const double radius = 6371;
        var dLat = (lat2-lat1) * Math.PI / 180;
        var dLon = (lon2-lon1) * Math.PI / 180;
        var a = Math.Pow(Math.Sin(dLat/2),2) + Math.Cos(lat1*Math.PI/180)*Math.Cos(lat2*Math.PI/180)*Math.Pow(Math.Sin(dLon/2),2);
        return radius * 2 * Math.Atan2(Math.Sqrt(a), Math.Sqrt(1-a));
    }
    private async Task Notify(
        string authUserId, string title, string message, string type,
        CancellationToken ct, Guid? appointmentId = null)
    {
        db.Notifications.Add(new Notification
        {
            RecipientAuthUserId = authUserId,
            Title = title,
            Message = message,
            Type = type
        });
        await db.SaveChangesAsync(ct);

        IReadOnlyDictionary<string, string>? data = appointmentId.HasValue
            ? new Dictionary<string, string>
            {
                ["appointmentId"] = appointmentId.Value.ToString(),
                ["notificationType"] = "queue_update"
            }
            : null;
        await pushSender.SendAsync(authUserId, title, message, ct, data);
    }
}
