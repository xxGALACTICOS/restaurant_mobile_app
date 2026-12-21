using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Patients;
public interface IPatientService
{
 Task<PatientResponse> GetMineAsync(string userId, CancellationToken ct);
 Task<PatientResponse> UpdateMineAsync(string userId, UpdatePatientRequest request, CancellationToken ct);
 Task<PatientResponse> UpdateImageAsync(string userId, string imageUrl, CancellationToken ct);
 Task<PagedResponse<AppointmentResponse>> GetMyAppointmentsAsync(string userId, PagedRequest query, CancellationToken ct);
 Task<PagedResponse<MedicalRecordResponse>> GetMyMedicalRecordsAsync(string userId, PagedRequest query, CancellationToken ct);
 Task<PagedResponse<PrescriptionResponse>> GetMyPrescriptionsAsync(string userId, PagedRequest query, CancellationToken ct);
 Task<PatientResponse?> GetForDoctorAsync(Guid patientId, string doctorUserId, CancellationToken ct);
}
