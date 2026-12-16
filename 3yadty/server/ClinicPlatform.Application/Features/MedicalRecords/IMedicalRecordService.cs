using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.MedicalRecords;
public interface IMedicalRecordService
{
 Task<PagedResponse<MedicalRecordResponse>> GetPatientRecordsAsync(Guid patientId, string actorUserId, PagedRequest query, CancellationToken ct);
 Task<MedicalRecordResponse?> GetByIdAsync(Guid recordId, string actorUserId, CancellationToken ct);
 Task<MedicalRecordResponse> CreateAsync(CreateMedicalRecordRequest request, string doctorUserId, CancellationToken ct);
 Task<MedicalRecordResponse?> UpdateAsync(Guid recordId, UpdateMedicalRecordRequest request, string doctorUserId, CancellationToken ct);
}