using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Clinics;
public interface IWorkingHoursService
{
 Task<IReadOnlyList<WorkingHourResponse>> GetAllAsync(Guid clinicId, CancellationToken ct);
 Task<IReadOnlyList<WorkingHourResponse>> ReplaceAsync(Guid clinicId, IReadOnlyList<WorkingHourRequest> request, string actorUserId, CancellationToken ct);
 Task<WorkingHourResponse?> UpdateAsync(Guid clinicId, Guid workingHourId, WorkingHourRequest request, string actorUserId, CancellationToken ct);
 Task<bool> DeleteAsync(Guid clinicId, Guid workingHourId, string actorUserId, CancellationToken ct);
}