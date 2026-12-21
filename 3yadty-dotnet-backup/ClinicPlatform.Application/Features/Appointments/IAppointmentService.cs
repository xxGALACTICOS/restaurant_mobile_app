using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Appointments;
public interface IAppointmentService
{
 Task<IReadOnlyList<AvailableSlotResponse>> GetAvailableSlotsAsync(AvailableSlotsRequest request, CancellationToken ct);
 Task<AppointmentResponse> CreateAsync(CreateAppointmentRequest request, string patientUserId, CancellationToken ct);
 Task<AppointmentResponse> CreateManualAsync(CreateManualAppointmentRequest request, string doctorUserId, CancellationToken ct);
 Task<PagedResponse<AppointmentResponse>> SearchAsync(PagedRequest query, string actorUserId, CancellationToken ct);
 Task<AppointmentResponse?> GetByIdAsync(Guid id, string actorUserId, CancellationToken ct);
 Task<AppointmentResponse?> RescheduleAsync(Guid id, RescheduleAppointmentRequest request, string actorUserId, CancellationToken ct);
 Task<AppointmentResponse?> CancelAsync(Guid id, string actorUserId, CancellationToken ct);
 Task<AppointmentResponse?> UpdateStatusAsync(Guid id, UpdateAppointmentStatusRequest request, string actorUserId, CancellationToken ct);
}