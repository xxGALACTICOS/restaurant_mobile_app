using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace ClinicPlatform.Infrastructure.Notifications;

public sealed class AppointmentReminderBackgroundService(
    IServiceScopeFactory scopeFactory,
    ILogger<AppointmentReminderBackgroundService> logger) : BackgroundService
{
    private static readonly TimeSpan[] ReminderOffsets =
    [
        TimeSpan.FromHours(24),
        TimeSpan.FromHours(1)
    ];

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        try
        {
            await Task.Delay(TimeSpan.FromSeconds(20), stoppingToken);
            while (!stoppingToken.IsCancellationRequested)
            {
                await DispatchDueReminders(stoppingToken);
                await Task.Delay(TimeSpan.FromMinutes(5), stoppingToken);
            }
        }
        catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
        {
        }
    }

    private async Task DispatchDueReminders(CancellationToken ct)
    {
        foreach (var offset in ReminderOffsets)
        {
            var now = DateTimeOffset.UtcNow;
            var lower = now + offset - TimeSpan.FromMinutes(2.5);
            var upper = now + offset + TimeSpan.FromMinutes(2.5);
            var reminderType = offset == TimeSpan.FromHours(24)
                ? "AppointmentReminder24h"
                : "AppointmentReminder1h";

            try
            {
                using var scope = scopeFactory.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<ClinicPlatformDbContext>();
                var sender = scope.ServiceProvider.GetRequiredService<
                    ClinicPlatform.Application.Features.Notifications.IPushNotificationSender>();

                var due = await db.Appointments.AsNoTracking()
                    .Where(a => a.Status == "Confirmed" &&
                                a.StartsAt > now &&
                                a.StartsAt > lower &&
                                a.StartsAt <= upper &&
                                !a.Patient.AuthUserId.StartsWith("guest:"))
                    .Select(a => new
                    {
                        a.Id,
                        a.StartsAt,
                        PatientAuthUserId = a.Patient.AuthUserId,
                        ClinicName = a.Clinic.Name
                    })
                    .ToListAsync(ct);

                foreach (var appointment in due)
                {
                    var message = $"موعدك في {appointment.ClinicName} بتاريخ {appointment.StartsAt:yyyy-MM-dd HH:mm} (رقم الحجز {appointment.Id}).";
                    var alreadySent = await db.Notifications.AnyAsync(n =>
                        n.RecipientAuthUserId == appointment.PatientAuthUserId &&
                        n.Type == reminderType &&
                        n.Message == message, ct);
                    if (alreadySent) continue;

                    var notification = new Notification
                    {
                        RecipientAuthUserId = appointment.PatientAuthUserId,
                        Title = offset == TimeSpan.FromHours(24)
                            ? "تذكير بموعدك غدًا"
                            : "تذكير بموعدك بعد ساعة",
                        Message = message,
                        Type = reminderType
                    };

                    db.Notifications.Add(notification);
                    await db.SaveChangesAsync(ct);

                    await sender.SendAsync(
                        appointment.PatientAuthUserId,
                        notification.Title,
                        notification.Message,
                        ct,
                        new Dictionary<string, string>
                        {
                            ["appointmentId"] = appointment.Id.ToString(),
                            ["notificationType"] = reminderType
                        });
                }
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested)
            {
                throw;
            }
            catch (Exception ex)
            {
                logger.LogError(ex, "Appointment reminder dispatch failed for reminder type {ReminderType}.", reminderType);
            }
        }
    }
}
