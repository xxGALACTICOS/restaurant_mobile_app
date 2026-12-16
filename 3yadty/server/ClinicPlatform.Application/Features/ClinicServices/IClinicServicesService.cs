using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Clinics;
public interface IClinicServicesService
{
 Task<IReadOnlyList<ClinicServiceResponse>> GetAllAsync(Guid clinicId, CancellationToken ct);
 Task<ClinicServiceResponse?> GetByIdAsync(Guid clinicId, Guid serviceId, CancellationToken ct);
 Task<ClinicServiceResponse> CreateAsync(Guid clinicId, CreateClinicServiceRequest request, string actorUserId, CancellationToken ct);
 Task<ClinicServiceResponse?> UpdateAsync(Guid clinicId, Guid serviceId, UpdateClinicServiceRequest request, string actorUserId, CancellationToken ct);
 Task<ClinicServiceResponse?> SetStatusAsync(Guid clinicId, Guid serviceId, bool isActive, string actorUserId, CancellationToken ct);
 Task<bool> DeleteAsync(Guid clinicId, Guid serviceId, string actorUserId, CancellationToken ct);
}