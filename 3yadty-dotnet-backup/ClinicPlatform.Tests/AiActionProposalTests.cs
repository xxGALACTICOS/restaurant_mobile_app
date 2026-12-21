using System.Net;
using System.Text;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Appointments;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Tests;

public sealed class AiActionProposalTests
{
    [Fact]
    public async Task PatientAi_BookingToolCreatesExpiringProposalWithoutCreatingAppointment()
    {
        var options = new DbContextOptionsBuilder<ClinicPlatformDbContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString("N")).Options;
        await using var db = new ClinicPlatformDbContext(options);
        var doctor = new Doctor
        {
            AuthUserId = "doctor-ai-1",
            FullName = "Doctor AI",
            Specialty = "General",
            IsActive = true
        };
        var clinic = new Clinic
        {
            Name = "AI Test Clinic",
            Address = "Cairo",
            Doctor = doctor,
            DoctorId = doctor.Id,
            IsActive = true
        };
        db.Doctors.Add(doctor);
        db.Clinics.Add(clinic);
        db.Patients.Add(new Patient
        {
            AuthUserId = "patient-ai-1",
            FullName = "Patient AI"
        });
        await db.SaveChangesAsync();

        var toolArguments = JsonSerializer.Serialize(new
        {
            clinicId = clinic.Id,
            startsAt = "2027-01-04T08:00:00Z"
        });
        var firstResponse = JsonSerializer.Serialize(new
        {
            choices = new[]
            {
                new
                {
                    message = new
                    {
                        role = "assistant",
                        tool_calls = new[]
                        {
                            new
                            {
                                id = "call_1",
                                type = "function",
                                function = new { name = "propose_booking", arguments = toolArguments }
                            }
                        }
                    }
                }
            }
        });
        var responseBodies = new Queue<string>(
        [
            firstResponse,
            """{"choices":[{"message":{"role":"assistant","content":"I prepared the booking. Please confirm it before I book."}}]}"""
        ]);
        var handler = new AiResponseHandler(() => new HttpResponseMessage(HttpStatusCode.OK)
        {
            Content = new StringContent(responseBodies.Dequeue(), Encoding.UTF8, "application/json")
        });
        var appointments = new AppointmentServiceSpy();
        var config = new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            ["Ai:BaseUrl"] = "https://ai.example.test/v1",
            ["Ai:ApiKey"] = "test-key",
            ["Ai:Model"] = "test-model"
        }).Build();

        var service = new ClinicCareService(
            db,
            new AiHttpClientFactory(handler),
            config,
            new QueueNotifierSpy(),
            new PushSenderSpy(),
            appointments);

        var conversation = await service.StartAi(
            "patient-ai-1", "Please book an appointment", "Patient", CancellationToken.None);

        Assert.NotNull(conversation.PendingActionJson);
        Assert.NotNull(conversation.PendingActionExpiresAt);
        Assert.True(conversation.PendingActionExpiresAt > DateTimeOffset.UtcNow);
        Assert.Contains("PatientBooking", conversation.PendingActionJson);
        Assert.Equal(0, await db.Appointments.CountAsync());
        Assert.Equal(0, appointments.CreateCalls);
    }

    private sealed class AiHttpClientFactory(HttpMessageHandler handler) : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new(handler, disposeHandler: false);
    }

    private sealed class AiResponseHandler(Func<HttpResponseMessage> responseFactory) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(
            HttpRequestMessage request, CancellationToken cancellationToken)
            => Task.FromResult(responseFactory());
    }

    private sealed class QueueNotifierSpy : IQueueNotifier
    {
        public Task PublishAsync(Guid clinicId, int ticketNumber, string status, CancellationToken ct)
            => Task.CompletedTask;
    }

    private sealed class PushSenderSpy : IPushNotificationSender
    {
        public Task SendAsync(string userId, string title, string body, CancellationToken ct,
            IReadOnlyDictionary<string, string>? data = null) => Task.CompletedTask;
    }

    private sealed class AppointmentServiceSpy : IAppointmentService
    {
        public int CreateCalls { get; private set; }
        public Task<IReadOnlyList<AvailableSlotResponse>> GetAvailableSlotsAsync(AvailableSlotsRequest request, CancellationToken ct)
            => Task.FromResult<IReadOnlyList<AvailableSlotResponse>>([]);
        public Task<AppointmentResponse> CreateAsync(CreateAppointmentRequest request, string patientUserId, CancellationToken ct)
        {
            CreateCalls++;
            throw new InvalidOperationException("Booking must not execute before explicit confirmation.");
        }
        public Task<AppointmentResponse> CreateManualAsync(CreateManualAppointmentRequest request, string doctorUserId, CancellationToken ct)
            => throw new InvalidOperationException("Manual booking must not execute before explicit confirmation.");
        public Task<PagedResponse<AppointmentResponse>> SearchAsync(PagedRequest query, string actorUserId, CancellationToken ct)
            => throw new NotSupportedException();
        public Task<AppointmentResponse?> GetByIdAsync(Guid id, string actorUserId, CancellationToken ct)
            => throw new NotSupportedException();
        public Task<AppointmentResponse?> RescheduleAsync(Guid id, RescheduleAppointmentRequest request, string actorUserId, CancellationToken ct)
            => throw new NotSupportedException();
        public Task<AppointmentResponse?> CancelAsync(Guid id, string actorUserId, CancellationToken ct)
            => throw new NotSupportedException();
        public Task<AppointmentResponse?> UpdateStatusAsync(Guid id, UpdateAppointmentStatusRequest request, string actorUserId, CancellationToken ct)
            => throw new NotSupportedException();
    }
}