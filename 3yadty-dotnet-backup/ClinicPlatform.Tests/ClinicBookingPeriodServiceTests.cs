using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Tests;

public sealed class ClinicBookingPeriodServiceTests
{
    private static async Task<(ClinicPlatformDbContext Db, ClinicBookingPeriodService Service, Guid ClinicId, string DoctorUserId)>
        CreateContextAsync()
    {
        var options = new DbContextOptionsBuilder<ClinicPlatformDbContext>()
            .UseInMemoryDatabase(Guid.NewGuid().ToString("N"))
            .Options;
        var db = new ClinicPlatformDbContext(options);

        var doctor = new Doctor
        {
            AuthUserId = "doctor-user-1",
            FullName = "Test Doctor",
            Specialty = "General",
            IsActive = true
        };
        var clinic = new Clinic
        {
            Name = "Test Clinic",
            Address = "Cairo",
            Doctor = doctor,
            DoctorId = doctor.Id,
            IsActive = true
        };

        db.Doctors.Add(doctor);
        db.Clinics.Add(clinic);
        db.WorkingHours.Add(new WorkingHour
        {
            ClinicId = clinic.Id,
            DayOfWeek = DayOfWeek.Monday,
            OpensAt = new TimeOnly(9, 0),
            ClosesAt = new TimeOnly(17, 0),
            IsClosed = false
        });
        await db.SaveChangesAsync();

        return (db, new ClinicBookingPeriodService(db), clinic.Id, doctor.AuthUserId);
    }

    [Fact]
    public async Task CreateAsync_CreatesPeriodInsideWorkingHours()
    {
        var (db, service, clinicId, doctorUserId) = await CreateContextAsync();
        await using (db)
        {
            var result = await service.CreateAsync(
                clinicId,
                new BookingPeriodRequest(DayOfWeek.Monday, "Morning",
                    new TimeOnly(9, 0), new TimeOnly(12, 0), 12),
                doctorUserId,
                CancellationToken.None);

            Assert.NotEqual(Guid.Empty, result.Id);
            Assert.Equal(12, result.Capacity);
            Assert.True(result.IsActive);
            Assert.Equal("Morning", result.Name);
        }
    }

    [Fact]
    public async Task CreateAsync_RejectsOverlappingActivePeriods()
    {
        var (db, service, clinicId, doctorUserId) = await CreateContextAsync();
        await using (db)
        {
            await service.CreateAsync(
                clinicId,
                new BookingPeriodRequest(DayOfWeek.Monday, "Morning",
                    new TimeOnly(9, 0), new TimeOnly(12, 0), 12),
                doctorUserId,
                CancellationToken.None);

            await Assert.ThrowsAsync<InvalidOperationException>(() =>
                service.CreateAsync(
                    clinicId,
                    new BookingPeriodRequest(DayOfWeek.Monday, "Midday",
                        new TimeOnly(11, 30), new TimeOnly(14, 0), 10),
                    doctorUserId,
                    CancellationToken.None));
        }
    }

    [Fact]
    public async Task CreateAsync_RejectsPeriodOutsideWorkingHours()
    {
        var (db, service, clinicId, doctorUserId) = await CreateContextAsync();
        await using (db)
        {
            await Assert.ThrowsAsync<InvalidOperationException>(() =>
                service.CreateAsync(
                    clinicId,
                    new BookingPeriodRequest(DayOfWeek.Monday, "Early",
                        new TimeOnly(8, 0), new TimeOnly(10, 0), 5),
                    doctorUserId,
                    CancellationToken.None));
        }
    }

    [Fact]
    public async Task UpdateAsync_CannotReduceCapacityBelowExistingActiveBookings()
    {
        var (db, service, clinicId, doctorUserId) = await CreateContextAsync();
        await using (db)
        {
            var period = await service.CreateAsync(
                clinicId,
                new BookingPeriodRequest(DayOfWeek.Monday, "Morning",
                    new TimeOnly(9, 0), new TimeOnly(12, 0), 3),
                doctorUserId,
                CancellationToken.None);

            var patients = new[]
            {
                new Patient { AuthUserId = "patient-1", FullName = "Patient One" },
                new Patient { AuthUserId = "patient-2", FullName = "Patient Two" }
            };
            db.Patients.AddRange(patients);
            var doctor = await db.Doctors.SingleAsync(x => x.AuthUserId == doctorUserId);
            db.Appointments.AddRange(
                new Appointment
                {
                    ClinicId = clinicId,
                    DoctorId = doctor.Id,
                    PatientId = patients[0].Id,
                    BookingPeriodId = period.Id,
                    StartsAt = new DateTimeOffset(2026, 12, 21, 7, 0, 0, TimeSpan.Zero),
                    EndsAt = new DateTimeOffset(2026, 12, 21, 7, 30, 0, TimeSpan.Zero),
                    Status = "Confirmed"
                },
                new Appointment
                {
                    ClinicId = clinicId,
                    DoctorId = doctor.Id,
                    PatientId = patients[1].Id,
                    BookingPeriodId = period.Id,
                    StartsAt = new DateTimeOffset(2026, 12, 21, 7, 30, 0, TimeSpan.Zero),
                    EndsAt = new DateTimeOffset(2026, 12, 21, 8, 0, 0, TimeSpan.Zero),
                    Status = "Confirmed"
                });
            await db.SaveChangesAsync();

            await Assert.ThrowsAsync<InvalidOperationException>(() =>
                service.UpdateAsync(
                    clinicId,
                    period.Id,
                    new BookingPeriodRequest(DayOfWeek.Monday, "Morning",
                        new TimeOnly(9, 0), new TimeOnly(12, 0), 1),
                    doctorUserId,
                    CancellationToken.None));
        }
    }
}
