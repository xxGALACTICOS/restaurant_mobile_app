using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Doctors;
public interface IDoctorService
{
 Task<PagedResponse<DoctorResponse>> SearchAsync(PagedRequest query, CancellationToken ct);
 Task<DoctorResponse?> GetByIdAsync(Guid id, CancellationToken ct);
 Task<DoctorResponse> GetMineAsync(string userId, CancellationToken ct);
 Task<DoctorResponse> UpdateMineAsync(string userId, UpdateDoctorRequest request, CancellationToken ct);
 Task<PagedResponse<AppointmentResponse>> GetMyAppointmentsAsync(string userId, PagedRequest query, CancellationToken ct);
 Task<PagedResponse<PatientResponse>> GetMyPatientsAsync(string userId, PagedRequest query, CancellationToken ct);
}