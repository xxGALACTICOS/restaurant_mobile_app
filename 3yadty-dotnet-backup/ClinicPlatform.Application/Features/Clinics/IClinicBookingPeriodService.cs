using ClinicPlatform.Application.DTOs;

namespace ClinicPlatform.Application.Features.Clinics;

public interface IClinicBookingPeriodService
{
    Task<IReadOnlyList<BookingPeriodResponse>> GetAllAsync(Guid clinicId, DayOfWeek? dayOfWeek, CancellationToken ct);
    Task<BookingPeriodResponse> CreateAsync(Guid clinicId, BookingPeriodRequest request, string doctorUserId, CancellationToken ct);
    Task<BookingPeriodResponse?> UpdateAsync(Guid clinicId, Guid periodId, BookingPeriodRequest request, string doctorUserId, CancellationToken ct);
    Task<bool> DeleteAsync(Guid clinicId, Guid periodId, string doctorUserId, CancellationToken ct);
}
