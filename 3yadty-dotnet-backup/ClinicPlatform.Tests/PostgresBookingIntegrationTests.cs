using System.Net.Http;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Npgsql;

namespace ClinicPlatform.Tests;

// Runs against a dedicated, temporary PostgreSQL schema when CLINIC_TEST_CONNECTION_STRING is supplied.
public sealed class PostgresBookingIntegrationTests
{
    [Fact]
    public async Task PostgreSql_BookingPeriodsAiConfirmationManualBookingAndQueueWorkTogether()
    {
        var connectionString = Environment.GetEnvironmentVariable("CLINIC_TEST_CONNECTION_STRING");
        var schema = Environment.GetEnvironmentVariable("CLINIC_TEST_SCHEMA");
        if (string.IsNullOrWhiteSpace(connectionString) || string.IsNullOrWhiteSpace(schema))
            return;

        var builder = new NpgsqlConnectionStringBuilder(connectionString) { SearchPath = schema };
        var options = new DbContextOptionsBuilder<ClinicPlatformDbContext>()
            .UseNpgsql(builder.ConnectionString).Options;
        await using var db = new ClinicPlatformDbContext(options);
        await db.Database.ExecuteSqlRawAsync(db.Database.GenerateCreateScript());

        var doctor = new Doctor
        {
            AuthUserId = "integration-doctor",
            FullName = "Integration Doctor",
            Specialty = "General",
            IsActive = true
        };
        var clinic = new Clinic
        {
            Name = "Integration Clinic",
            Address = "Cairo",
            Doctor = doctor,
            DoctorId = doctor.Id,
            IsActive = true
        };
        var patient = new Patient
        {
            AuthUserId = "integration-patient",
            FullName = "Integration Patient"
        };
        var date = DateOnly.FromDateTime(DateTime.UtcNow.AddDays(14));
        db.Doctors.Add(doctor);
        db.Clinics.Add(clinic);
        db.Patients.Add(patient);
        db.WorkingHours.Add(new WorkingHour
        {
            ClinicId = clinic.Id,
            DayOfWeek = date.DayOfWeek,
            OpensAt = new TimeOnly(9, 0),
            ClosesAt = new TimeOnly(17, 0),
            IsClosed = false
        });
        await db.SaveChangesAsync();

        var periodService = new ClinicBookingPeriodService(db);
        var period = await periodService.CreateAsync(
            clinic.Id,
            new BookingPeriodRequest(date.DayOfWeek, "Integration Period",
                new TimeOnly(9, 0), new TimeOnly(11, 0), 3),
            doctor.AuthUserId,
            CancellationToken.None);

        var appointmentService = new AppointmentService(
            db, new PushSenderSpy(), new QueueNotifierSpy());
        var slots = await appointmentService.GetAvailableSlotsAsync(
            new AvailableSlotsRequest(clinic.Id, null, date, 30, period.Id),
            CancellationToken.None);
        Assert.NotEmpty(slots);

        var firstBooking = await appointmentService.CreateAsync(
            new CreateAppointmentRequest(clinic.Id, null, null, "integration test", period.Id, date),
            patient.AuthUserId,
            CancellationToken.None);
        Assert.NotNull(firstBooking.QueueTicketNumber);

        var patientConversation = new AiConversation
        {
            OwnerAuthUserId = patient.AuthUserId,
            AssistantType = "Patient",
            Title = "Patient booking proposal",
            PendingActionJson = JsonSerializer.Serialize(new
            {
                type = "PatientBooking",
                clinicId = clinic.Id,
                clinicServiceId = (Guid?)null,
                startsAt = (DateTimeOffset?)null,
                bookingPeriodId = period.Id,
                date,
                patientNotes = "confirmed by patient"
            }),
            PendingActionExpiresAt = DateTimeOffset.UtcNow.AddMinutes(5)
        };
        db.AiConversations.Add(patientConversation);
        await db.SaveChangesAsync();

        var careService = new ClinicCareService(
            db,
            new NoopHttpClientFactory(),
            new ConfigurationBuilder().Build(),
            new QueueNotifierSpy(),
            new PushSenderSpy(),
            appointmentService);

        var patientConfirmation = await careService.ConfirmAiAction(
            patient.AuthUserId, patientConversation.Id, "Patient", CancellationToken.None);
        Assert.Null(patientConfirmation.PendingActionJson);
        Assert.Equal(2, await db.Appointments.CountAsync());
        await Assert.ThrowsAsync<InvalidOperationException>(() =>
            careService.ConfirmAiAction(
                patient.AuthUserId, patientConversation.Id, "Patient", CancellationToken.None));

        var clinicConversation = new AiConversation
        {
            OwnerAuthUserId = doctor.AuthUserId,
            AssistantType = "Clinic",
            Title = "Manual booking proposal",
            PendingActionJson = JsonSerializer.Serialize(new
            {
                type = "ClinicManualBooking",
                clinicId = clinic.Id,
                patientName = "Walk-in Patient",
                patientPhone = "01012345678",
                patientEmail = (string?)null,
                clinicServiceId = (Guid?)null,
                startsAt = (DateTimeOffset?)null,
                bookingPeriodId = period.Id,
                date,
                patientNotes = "manual booking confirmed"
            }),
            PendingActionExpiresAt = DateTimeOffset.UtcNow.AddMinutes(5)
        };
        db.AiConversations.Add(clinicConversation);
        await db.SaveChangesAsync();

        var clinicConfirmation = await careService.ConfirmAiAction(
            doctor.AuthUserId, clinicConversation.Id, "Clinic", CancellationToken.None);
        Assert.Null(clinicConfirmation.PendingActionJson);
        Assert.Equal(3, await db.Appointments.CountAsync());
        Assert.Equal(1, await db.Appointments.CountAsync(x => x.BookingSource == "Manual"));
        Assert.Equal(3, await db.QueueTickets.CountAsync());

        var rejectionConversation = new AiConversation
        {
            OwnerAuthUserId = patient.AuthUserId,
            AssistantType = "Patient",
            Title = "Cancellation proposal",
            PendingActionJson = JsonSerializer.Serialize(new
            {
                type = "PatientCancel",
                appointmentId = firstBooking.Id
            }),
            PendingActionExpiresAt = DateTimeOffset.UtcNow.AddMinutes(5)
        };
        db.AiConversations.Add(rejectionConversation);
        await db.SaveChangesAsync();

        var rejected = await careService.RejectAiAction(
            patient.AuthUserId, rejectionConversation.Id, "Patient", CancellationToken.None);
        Assert.Null(rejected.PendingActionJson);
        Assert.Equal("Pending",
            await db.Appointments.Where(x => x.Id == firstBooking.Id).Select(x => x.Status).SingleAsync());

        var remaining = await appointmentService.GetAvailableSlotsAsync(
            new AvailableSlotsRequest(clinic.Id, null, date, 30, period.Id),
            CancellationToken.None);
        Assert.Empty(remaining);
        await Assert.ThrowsAsync<InvalidOperationException>(() =>
            appointmentService.CreateAsync(
                new CreateAppointmentRequest(clinic.Id, null, null, "capacity exceeded", period.Id, date),
                patient.AuthUserId,
                CancellationToken.None));
    }

    private sealed class NoopHttpClientFactory : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new();
    }

    private sealed class PushSenderSpy : IPushNotificationSender
    {
        public Task SendAsync(string userId, string title, string body, CancellationToken ct,
            IReadOnlyDictionary<string, string>? data = null) => Task.CompletedTask;
    }

    private sealed class QueueNotifierSpy : IQueueNotifier
    {
        public Task PublishAsync(Guid clinicId, int ticketNumber, string status, CancellationToken ct)
            => Task.CompletedTask;
    }
}