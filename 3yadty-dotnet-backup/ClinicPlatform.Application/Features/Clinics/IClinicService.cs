using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Clinics;
public interface IClinicService
{
 Task<PagedResponse<ClinicResponse>> SearchAsync(PagedRequest query, CancellationToken ct);
 Task<ClinicResponse?> GetByIdAsync(Guid id, CancellationToken ct);
 Task<ClinicResponse> CreateAsync(CreateClinicRequest request, string actorUserId, CancellationToken ct);
 Task<ClinicResponse?> UpdateAsync(Guid id, UpdateClinicRequest request, string actorUserId, CancellationToken ct);
 Task<ClinicResponse?> SetStatusAsync(Guid id, bool isActive, string actorUserId, CancellationToken ct);
 Task<DoctorResponse?> GetDoctorAsync(Guid clinicId, CancellationToken ct);
 Task<IReadOnlyList<ClinicServiceResponse>> GetServicesAsync(Guid clinicId, CancellationToken ct);
 Task<IReadOnlyList<WorkingHourResponse>> GetWorkingHoursAsync(Guid clinicId, CancellationToken ct);
}