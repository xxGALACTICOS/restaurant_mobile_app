using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Prescriptions;
public interface IPrescriptionService
{
 Task<PagedResponse<PrescriptionResponse>> GetPatientPrescriptionsAsync(Guid patientId, string actorUserId, PagedRequest query, CancellationToken ct);
 Task<PrescriptionResponse?> GetByIdAsync(Guid id, string actorUserId, CancellationToken ct);
 Task<PrescriptionResponse> CreateAsync(CreatePrescriptionRequest request, string doctorUserId, CancellationToken ct);
 Task<PrescriptionResponse?> UpdateAsync(Guid id, UpdatePrescriptionRequest request, string doctorUserId, CancellationToken ct);
 Task<bool> DeactivateAsync(Guid id, string doctorUserId, CancellationToken ct);
}