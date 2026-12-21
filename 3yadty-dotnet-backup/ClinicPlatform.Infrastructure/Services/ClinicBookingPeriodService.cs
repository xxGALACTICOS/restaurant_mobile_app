using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Clinics;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class ClinicBookingPeriodService(ClinicPlatformDbContext db) : IClinicBookingPeriodService
{
    private async Task Own(Guid clinicId, string doctorUserId, CancellationToken ct)
    {
        var doctor = await db.Doctors.SingleOrDefaultAsync(
            x => x.AuthUserId == doctorUserId && x.IsActive, ct)
            ?? throw new UnauthorizedAccessException("An active doctor account is required.");
        if (!await db.Clinics.AnyAsync(
            x => x.Id == clinicId && x.DoctorId == doctor.Id && x.IsActive, ct))
            throw new UnauthorizedAccessException("You can only manage booking periods for your own active clinic.");
    }

    private static void Validate(BookingPeriodRequest request)
    {
        if ((int)request.DayOfWeek is < 0 or > 6)
            throw new ArgumentException("Day of week must be between 0 and 6.");
        if (string.IsNullOrWhiteSpace(request.Name) || request.Name.Trim().Length > 50)
            throw new ArgumentException("Period name is required and must not exceed 50 characters.");
        if (request.StartsAt >= request.EndsAt)
            throw new ArgumentException("Period start time must be earlier than its end time.");
        if (request.Capacity is < 1 or > 500)
            throw new ArgumentException("Period capacity must be between 1 and 500.");
    }

    private async Task ValidateSchedule(
        Guid clinicId, BookingPeriodRequest request, Guid? excludeId, CancellationToken ct)
    {
        var hours = await db.WorkingHours.SingleOrDefaultAsync(
            x => x.ClinicId == clinicId && x.DayOfWeek == request.DayOfWeek, ct);
        if (hours is null || hours.IsClosed ||
            request.StartsAt < hours.OpensAt || request.EndsAt > hours.ClosesAt)
            throw new InvalidOperationException("The booking period must be inside the clinic working hours for that weekday.");

        var overlaps = await db.ClinicBookingPeriods.AnyAsync(x =>
            x.ClinicId == clinicId &&
            x.DayOfWeek == request.DayOfWeek &&
            x.IsActive &&
            x.Id != excludeId &&
            x.StartsAt < request.EndsAt &&
            x.EndsAt > request.StartsAt, ct);
        if (request.IsActive && overlaps)
            throw new InvalidOperationException("Active booking periods cannot overlap.");
    }

    private static BookingPeriodResponse Map(ClinicBookingPeriod period) => new(
        period.Id, period.ClinicId, period.DayOfWeek, period.Name,
        period.StartsAt, period.EndsAt, period.Capacity, period.IsActive);

    public async Task<IReadOnlyList<BookingPeriodResponse>> GetAllAsync(
        Guid clinicId, DayOfWeek? dayOfWeek, CancellationToken ct)
    {
        var query = db.ClinicBookingPeriods.AsNoTracking().Where(x => x.ClinicId == clinicId);
        if (dayOfWeek.HasValue)
            query = query.Where(x => x.DayOfWeek == dayOfWeek.Value);
        var rows = await query.OrderBy(x => x.DayOfWeek).ThenBy(x => x.StartsAt).ToListAsync(ct);
        return rows.Select(Map).ToList();

    }

    public async Task<BookingPeriodResponse> CreateAsync(
        Guid clinicId, BookingPeriodRequest request, string doctorUserId, CancellationToken ct)
    {
        await Own(clinicId, doctorUserId, ct);
        Validate(request);
        await ValidateSchedule(clinicId, request, null, ct);

        var period = new ClinicBookingPeriod
        {
            ClinicId = clinicId,
            DayOfWeek = request.DayOfWeek,
            Name = request.Name.Trim(),
            StartsAt = request.StartsAt,
            EndsAt = request.EndsAt,
            Capacity = request.Capacity,
            IsActive = request.IsActive
        };
        db.ClinicBookingPeriods.Add(period);
        await db.SaveChangesAsync(ct);
        return Map(period);
    }

    public async Task<BookingPeriodResponse?> UpdateAsync(
        Guid clinicId, Guid periodId, BookingPeriodRequest request,
        string doctorUserId, CancellationToken ct)
    {
        await Own(clinicId, doctorUserId, ct);
        Validate(request);
        var period = await db.ClinicBookingPeriods.SingleOrDefaultAsync(
            x => x.Id == periodId && x.ClinicId == clinicId, ct);
        if (period is null) return null;

        await ValidateSchedule(clinicId, request, periodId, ct);
        var booked = await db.Appointments.CountAsync(a =>
            a.BookingPeriodId == period.Id &&
            a.Status != "Cancelled" && a.Status != "Canceled" &&
            a.Status != "Rejected" && a.Status != "Completed" &&
            a.Status != "NoShow", ct);
        if (request.Capacity < booked)
            throw new InvalidOperationException("Capacity cannot be lower than the number of existing active bookings.");

        period.DayOfWeek = request.DayOfWeek;
        period.Name = request.Name.Trim();
        period.StartsAt = request.StartsAt;
        period.EndsAt = request.EndsAt;
        period.Capacity = request.Capacity;
        period.IsActive = request.IsActive;
        period.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Map(period);
    }

    public async Task<bool> DeleteAsync(
        Guid clinicId, Guid periodId, string doctorUserId, CancellationToken ct)
    {
        await Own(clinicId, doctorUserId, ct);
        var period = await db.ClinicBookingPeriods.SingleOrDefaultAsync(
            x => x.Id == periodId && x.ClinicId == clinicId, ct);
        if (period is null) return false;
        if (await db.Appointments.AnyAsync(a => a.BookingPeriodId == periodId, ct))
            throw new InvalidOperationException("This period has appointment history. Deactivate it instead of deleting it.");
        db.ClinicBookingPeriods.Remove(period);
        await db.SaveChangesAsync(ct);
        return true;
    }
}


