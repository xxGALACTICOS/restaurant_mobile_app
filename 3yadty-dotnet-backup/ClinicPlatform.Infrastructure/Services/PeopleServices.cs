using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Patients;
using ClinicPlatform.Application.Features.Doctors;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class PatientService(ClinicPlatformDbContext db) : IPatientService
{
    private async Task<Patient> Mine(string uid,CancellationToken ct)=>await db.Patients.SingleOrDefaultAsync(x=>x.AuthUserId==uid,ct)??throw new UnauthorizedAccessException("Patient profile not found.");
    private static PatientResponse Map(Patient p)=>new(p.Id,p.FullName,p.DateOfBirth,p.Gender,p.PhoneNumber,p.Email,p.Address,p.ImageUrl);
    private static AppointmentResponse Map(Appointment a)=>new(a.Id,a.ClinicId,a.DoctorId,a.PatientId,a.ClinicServiceId,a.StartsAt,a.EndsAt,a.Status,a.PatientNotes);
    private static MedicalRecordResponse Map(MedicalRecord r)=>new(r.Id,r.ClinicId,r.AppointmentId,r.DoctorId,r.PatientId,r.Diagnosis,r.Symptoms,r.Notes,r.TreatmentPlan,r.CreatedAt);
    private static PrescriptionResponse Map(Prescription p)=>new(p.Id,p.MedicalRecordId,p.DoctorId,p.PatientId,p.IssuedAt,p.Notes,p.IsActive,p.Items.Select(i=>new PrescriptionItemResponse(i.Id,i.MedicationName,i.Dosage,i.Frequency,i.Duration,i.Instructions)).ToList());
    private static (int page,int size) Paging(PagedRequest q)=>(Math.Max(1,q.Page),Math.Clamp(q.PageSize,1,100));
    public async Task<PatientResponse> GetMineAsync(string userId,CancellationToken ct)=>Map(await Mine(userId,ct));
    public async Task<PatientResponse> UpdateMineAsync(string userId,UpdatePatientRequest r,CancellationToken ct){var p=await Mine(userId,ct);p.FullName=r.FullName.Trim();p.DateOfBirth=r.DateOfBirth;p.Gender=r.Gender;p.PhoneNumber=r.PhoneNumber;p.Address=r.Address;p.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return Map(p);}
    public async Task<PatientResponse> UpdateImageAsync(string userId,string imageUrl,CancellationToken ct){var p=await Mine(userId,ct);p.ImageUrl=imageUrl;p.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return Map(p);}
    public async Task<PagedResponse<AppointmentResponse>> GetMyAppointmentsAsync(string userId,PagedRequest q,CancellationToken ct){var p=await Mine(userId,ct);var x=db.Appointments.AsNoTracking().Where(a=>a.PatientId==p.Id);var total=await x.CountAsync(ct);var(pg,sz)=Paging(q);var rows=await x.OrderByDescending(a=>a.StartsAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(Map).ToList(),total,pg,sz);}
    public async Task<PagedResponse<MedicalRecordResponse>> GetMyMedicalRecordsAsync(string userId,PagedRequest q,CancellationToken ct){var p=await Mine(userId,ct);var x=db.MedicalRecords.AsNoTracking().Where(a=>a.PatientId==p.Id);var total=await x.CountAsync(ct);var(pg,sz)=Paging(q);var rows=await x.OrderByDescending(a=>a.CreatedAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(Map).ToList(),total,pg,sz);}
    public async Task<PagedResponse<PrescriptionResponse>> GetMyPrescriptionsAsync(string userId,PagedRequest q,CancellationToken ct){var p=await Mine(userId,ct);var x=db.Prescriptions.AsNoTracking().Include(a=>a.Items).Where(a=>a.PatientId==p.Id);var total=await x.CountAsync(ct);var(pg,sz)=Paging(q);var rows=await x.OrderByDescending(a=>a.IssuedAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(Map).ToList(),total,pg,sz);}
    public async Task<PatientResponse?> GetForDoctorAsync(Guid patientId,string doctorUserId,CancellationToken ct){var d=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==doctorUserId&&x.IsActive,ct)??throw new UnauthorizedAccessException("An active doctor account is required.");var allowed=await db.Appointments.AnyAsync(a=>a.PatientId==patientId&&a.DoctorId==d.Id,ct);if(!allowed)throw new UnauthorizedAccessException("This patient has no appointment with the doctor.");var p=await db.Patients.AsNoTracking().SingleOrDefaultAsync(x=>x.Id==patientId,ct);return p is null?null:Map(p);}
}

public sealed class DoctorProfileService(ClinicPlatformDbContext db) : IDoctorService
{
    private static DoctorResponse Map(Doctor d)=>new(d.Id,d.FullName,d.Specialty,d.PhoneNumber,d.Bio,d.Clinic==null?null:d.Clinic.Id);
    private async Task<Doctor> Mine(string uid,CancellationToken ct)=>await db.Doctors.Include(x=>x.Clinic).SingleOrDefaultAsync(x=>x.AuthUserId==uid&&x.IsActive,ct)??throw new UnauthorizedAccessException("An active doctor account is required to use management features.");
    private static AppointmentResponse MapA(Appointment a)=>new(a.Id,a.ClinicId,a.DoctorId,a.PatientId,a.ClinicServiceId,a.StartsAt,a.EndsAt,a.Status,a.PatientNotes);
    private static PatientResponse MapP(Patient p)=>new(p.Id,p.FullName,p.DateOfBirth,p.Gender,p.PhoneNumber,p.Email,p.Address,p.ImageUrl);
    public async Task<PagedResponse<DoctorResponse>> SearchAsync(PagedRequest q,CancellationToken ct){var x=db.Doctors.AsNoTracking().Include(d=>d.Clinic).Where(d=>d.IsActive);if(!string.IsNullOrWhiteSpace(q.Search))x=x.Where(d=>d.FullName.Contains(q.Search)||d.Specialty.Contains(q.Search));var total=await x.CountAsync(ct);var pg=Math.Max(1,q.Page);var sz=Math.Clamp(q.PageSize,1,100);var rows=await x.OrderBy(d=>d.FullName).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(Map).ToList(),total,pg,sz);}
    public async Task<DoctorResponse?> GetByIdAsync(Guid id,CancellationToken ct){var d=await db.Doctors.AsNoTracking().Include(x=>x.Clinic).SingleOrDefaultAsync(x=>x.Id==id&&x.IsActive,ct);return d is null?null:Map(d);}
    public async Task<DoctorResponse> GetMineAsync(string userId,CancellationToken ct)=>Map(await Mine(userId,ct));
    public async Task<DoctorResponse> UpdateMineAsync(string userId,UpdateDoctorRequest r,CancellationToken ct){var d=await Mine(userId,ct);d.FullName=r.FullName.Trim();d.Specialty=r.Specialty.Trim();d.PhoneNumber=r.PhoneNumber;d.Bio=r.Bio;d.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return Map(d);}
    public async Task<PagedResponse<AppointmentResponse>> GetMyAppointmentsAsync(string userId,PagedRequest q,CancellationToken ct){var d=await Mine(userId,ct);var x=db.Appointments.AsNoTracking().Where(a=>a.DoctorId==d.Id);var total=await x.CountAsync(ct);var pg=Math.Max(1,q.Page);var sz=Math.Clamp(q.PageSize,1,100);var rows=await x.OrderByDescending(a=>a.StartsAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(MapA).ToList(),total,pg,sz);}
    public async Task<PagedResponse<PatientResponse>> GetMyPatientsAsync(string userId,PagedRequest q,CancellationToken ct){var d=await Mine(userId,ct);var ids=db.Appointments.Where(a=>a.DoctorId==d.Id).Select(a=>a.PatientId).Distinct();var x=db.Patients.AsNoTracking().Where(p=>ids.Contains(p.Id));if(!string.IsNullOrWhiteSpace(q.Search))x=x.Where(p=>p.FullName.Contains(q.Search));var total=await x.CountAsync(ct);var pg=Math.Max(1,q.Page);var sz=Math.Clamp(q.PageSize,1,100);var rows=await x.OrderBy(p=>p.FullName).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);return new(rows.Select(MapP).ToList(),total,pg,sz);}
}
