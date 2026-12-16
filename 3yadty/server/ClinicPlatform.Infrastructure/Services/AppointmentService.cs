using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Appointments;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class AppointmentService(ClinicPlatformDbContext db, IPushNotificationSender pushSender) : IAppointmentService
{
    private static readonly TimeZoneInfo ClinicTimeZone = TimeZoneInfo.FindSystemTimeZoneById(
        OperatingSystem.IsWindows() ? "Egypt Standard Time" : "Africa/Cairo");

    private static AppointmentResponse Map(Appointment a) => new(a.Id,a.ClinicId,a.DoctorId,a.PatientId,a.ClinicServiceId,a.StartsAt,a.EndsAt,a.Status,a.PatientNotes);
    private Notification AddNotification(string recipient,string title,string message,string type) { var n=new Notification { RecipientAuthUserId=recipient,Title=title,Message=message,Type=type }; db.Notifications.Add(n); return n; }
    private async Task<(Patient? Patient, Doctor? Doctor)> Actor(string id, CancellationToken ct) =>
        (await db.Patients.SingleOrDefaultAsync(x=>x.AuthUserId==id,ct),
         await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==id&&x.IsActive,ct));
    private static bool Active(string status) => !new[]{"Cancelled","Canceled","Rejected","Completed","NoShow"}.Contains(status,StringComparer.OrdinalIgnoreCase);
    private async Task ValidateSlot(Guid clinicId, DateTimeOffset start, DateTimeOffset end, Guid? exclude, CancellationToken ct)
    {
        var clinic=await db.Clinics.SingleOrDefaultAsync(x=>x.Id==clinicId && x.IsActive,ct)
            ?? throw new KeyNotFoundException("Clinic not found or inactive.");
        var local=TimeZoneInfo.ConvertTime(start,ClinicTimeZone);
        var localEnd=TimeZoneInfo.ConvertTime(end,ClinicTimeZone);
        if(local.Date!=localEnd.Date) throw new ArgumentException("Appointments must finish on the same clinic-local day.");
        var hours=await db.WorkingHours.SingleOrDefaultAsync(x=>x.ClinicId==clinicId && x.DayOfWeek==local.DayOfWeek,ct);
        if(hours is null || hours.IsClosed || TimeOnly.FromDateTime(local.DateTime)<hours.OpensAt || TimeOnly.FromDateTime(localEnd.DateTime)>hours.ClosesAt)
            throw new InvalidOperationException("The requested time is outside clinic working hours.");
        var overlap=await db.Appointments.AnyAsync(x=>x.DoctorId==clinic.DoctorId && x.Id!=exclude &&
            x.StartsAt<end && x.EndsAt>start && Active(x.Status),ct);
        if(overlap) throw new InvalidOperationException("The selected time is no longer available.");
    }

    public async Task<IReadOnlyList<AvailableSlotResponse>> GetAvailableSlotsAsync(AvailableSlotsRequest r,CancellationToken ct)
    {
        var clinic=await db.Clinics.SingleOrDefaultAsync(x=>x.Id==r.ClinicId && x.IsActive,ct) ?? throw new KeyNotFoundException("Clinic not found.");
        var hours=await db.WorkingHours.SingleOrDefaultAsync(x=>x.ClinicId==r.ClinicId && x.DayOfWeek==r.Date.DayOfWeek,ct);
        if(hours is null || hours.IsClosed) return Array.Empty<AvailableSlotResponse>();
        var duration=r.DurationMinutes ?? 30;
        if(r.ServiceId is Guid sid) duration=await db.ClinicServices.Where(x=>x.Id==sid && x.ClinicId==r.ClinicId && x.IsActive).Select(x=>x.DurationMinutes).SingleOrDefaultAsync(ct);
        if(duration<=0 || duration>480) throw new ArgumentException("A valid service duration is required.");
        var localToday=TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow,ClinicTimeZone).Date;
        if(r.Date.ToDateTime(TimeOnly.MinValue)<localToday) return Array.Empty<AvailableSlotResponse>();
        var localStart=r.Date.ToDateTime(hours.OpensAt);
        var localEnd=r.Date.ToDateTime(hours.ClosesAt);
        var tz=ClinicTimeZone;
        var slots=new List<AvailableSlotResponse>();
        for(var t=localStart;t.AddMinutes(duration)<=localEnd;t=t.AddMinutes(duration))
        {
            var start=new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(t,tz),TimeSpan.Zero);
            var end=start.AddMinutes(duration);
            if(start<=DateTimeOffset.UtcNow) continue;
            if(!await db.Appointments.AnyAsync(x=>x.DoctorId==clinic.DoctorId && x.StartsAt<end && x.EndsAt>start && Active(x.Status),ct))
                slots.Add(new(start,end));
        }
        return slots;
    }

    public async Task<AppointmentResponse> CreateAsync(CreateAppointmentRequest r,string patientUserId,CancellationToken ct)
    {
        var patient=await db.Patients.SingleOrDefaultAsync(x=>x.AuthUserId==patientUserId,ct) ?? throw new UnauthorizedAccessException("Only a patient can book appointments.");
        var clinic=await db.Clinics.SingleOrDefaultAsync(x=>x.Id==r.ClinicId && x.IsActive,ct) ?? throw new KeyNotFoundException("Clinic not found.");
        var duration=30;
        if(r.ClinicServiceId is Guid serviceId)
        {
            var service=await db.ClinicServices.SingleOrDefaultAsync(x=>x.Id==serviceId && x.ClinicId==clinic.Id && x.IsActive,ct) ?? throw new ArgumentException("Invalid clinic service.");
            duration=service.DurationMinutes;
        }
        var start=r.StartsAt.ToUniversalTime();
        var end=start.AddMinutes(duration);
        if(start<=DateTimeOffset.UtcNow) throw new ArgumentException("Appointment must be in the future.");
        await ValidateSlot(clinic.Id,start,end,null,ct);
        var a=new Appointment{ClinicId=clinic.Id,DoctorId=clinic.DoctorId,PatientId=patient.Id,ClinicServiceId=r.ClinicServiceId,StartsAt=start,EndsAt=end,PatientNotes=r.PatientNotes,Status="Pending"};
        var queueDate=DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(start,ClinicTimeZone).DateTime);
        var lastTicket=await db.QueueTickets.Where(q=>q.ClinicId==clinic.Id&&q.QueueDate==queueDate)
            .Select(q=>(int?)q.TicketNumber).MaxAsync(ct)??0;
        var ahead=await db.QueueTickets.CountAsync(q=>q.ClinicId==clinic.Id&&q.QueueDate==queueDate&&
            (q.Status=="Booked"||q.Status=="Waiting"||q.Status=="Called"||q.Status=="InConsultation"),ct);
        var ticket=new QueueTicket{ClinicId=clinic.Id,AppointmentId=a.Id,TicketNumber=lastTicket+1,QueueDate=queueDate,
            Status="Booked",CheckedInAt=null,EstimatedWaitMinutes=ahead*15};
        db.Appointments.Add(a);
        db.QueueTickets.Add(ticket);
        var doctorAuthId=await db.Doctors.Where(x=>x.Id==clinic.DoctorId).Select(x=>x.AuthUserId).SingleAsync(ct);
        var notification=AddNotification(doctorAuthId,"طلب حجز جديد",$"لديك طلب حجز جديد من {patient.FullName}.","Appointment");
        try { await db.SaveChangesAsync(ct); }
        catch(DbUpdateException ex) when(ex.InnerException is PostgresException { SqlState:"23P01" })
        { throw new InvalidOperationException("The appointment overlaps another booking. Please choose another time."); }
        await pushSender.SendAsync(doctorAuthId,notification.Title,notification.Message,ct);
        return Map(a) with { QueueTicketNumber=ticket.TicketNumber, EstimatedWaitMinutes=ticket.EstimatedWaitMinutes };
    }

    public async Task<PagedResponse<AppointmentResponse>> SearchAsync(PagedRequest q,string actorUserId,CancellationToken ct)
    {
        var (p,d)=await Actor(actorUserId,ct);
        var query=db.Appointments.AsNoTracking().AsQueryable();
        if(p is not null) query=query.Where(x=>x.PatientId==p.Id);
        else if(d is not null) query=query.Where(x=>x.DoctorId==d.Id);
        else throw new UnauthorizedAccessException();
        if(!string.IsNullOrWhiteSpace(q.Search)) query=query.Where(x=>x.Status.Contains(q.Search));
        var total=await query.CountAsync(ct); var page=Math.Max(1,q.Page); var size=Math.Clamp(q.PageSize,1,100);
        var rows=await query.OrderByDescending(x=>x.StartsAt).Skip((page-1)*size).Take(size).ToListAsync(ct);
        return new(rows.Select(Map).ToList(),total,page,size);
    }
    public async Task<AppointmentResponse?> GetByIdAsync(Guid id,string actorUserId,CancellationToken ct)
    {
        var (p,d)=await Actor(actorUserId,ct);
        var a=await db.Appointments.AsNoTracking().SingleOrDefaultAsync(x=>x.Id==id && (p!=null?x.PatientId==p.Id:d!=null&&x.DoctorId==d.Id),ct);
        return a is null?null:Map(a);
    }
    public async Task<AppointmentResponse?> RescheduleAsync(Guid id,RescheduleAppointmentRequest r,string actorUserId,CancellationToken ct)
    {
        var (p,d)=await Actor(actorUserId,ct);
        var a=await db.Appointments.SingleOrDefaultAsync(x=>x.Id==id && p!=null && x.PatientId==p.Id && x.Status=="Pending",ct);
        if(a is null) return null;
        var duration=(int)(a.EndsAt-a.StartsAt).TotalMinutes; var start=r.StartsAt.ToUniversalTime(); var end=start.AddMinutes(duration);
        if (start <= DateTimeOffset.UtcNow) throw new ArgumentException("Appointment must be rescheduled to a future time.");
        await ValidateSlot(a.ClinicId,start,end,a.Id,ct);
        var oldTicket=await db.QueueTickets.SingleOrDefaultAsync(q=>q.AppointmentId==a.Id,ct);
        a.StartsAt=start;a.EndsAt=end;a.UpdatedAt=DateTimeOffset.UtcNow;
        var queueDate=DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(start,ClinicTimeZone).DateTime);
        var lastTicket=await db.QueueTickets.Where(q=>q.ClinicId==a.ClinicId&&q.QueueDate==queueDate).Select(q=>(int?)q.TicketNumber).MaxAsync(ct)??0;
        var ahead=await db.QueueTickets.CountAsync(q=>q.ClinicId==a.ClinicId&&q.QueueDate==queueDate&&(q.Status=="Booked"||q.Status=="Waiting"||q.Status=="Called"||q.Status=="InConsultation"),ct);
        var newTicket=oldTicket ?? new QueueTicket{ClinicId=a.ClinicId,AppointmentId=a.Id};
        newTicket.ClinicId=a.ClinicId;newTicket.TicketNumber=lastTicket+1;newTicket.QueueDate=queueDate;
        newTicket.Status="Booked";newTicket.CheckedInAt=null;newTicket.CalledAt=null;newTicket.StartedAt=null;newTicket.CompletedAt=null;
        newTicket.EstimatedWaitMinutes=ahead*15;newTicket.UpdatedAt=DateTimeOffset.UtcNow;
        if(oldTicket is null)db.QueueTickets.Add(newTicket);
        var doctorAuthId=await db.Doctors.Where(x=>x.Id==a.DoctorId).Select(x=>x.AuthUserId).SingleAsync(ct);
        var notification=AddNotification(doctorAuthId,"طلب تغيير موعد",$"تم اقتراح موعد جديد للحجز رقم {a.Id}.","Appointment");
        try{await db.SaveChangesAsync(ct);}catch(DbUpdateException ex) when(ex.InnerException is PostgresException{SqlState:"23P01"}){throw new InvalidOperationException("The selected time overlaps another appointment.");}
        await pushSender.SendAsync(doctorAuthId,notification.Title,notification.Message,ct);
        return Map(a) with { QueueTicketNumber=newTicket.TicketNumber, EstimatedWaitMinutes=newTicket.EstimatedWaitMinutes };
    }
    public async Task<AppointmentResponse?> CancelAsync(Guid id,string actorUserId,CancellationToken ct)
    {
        var (p,d)=await Actor(actorUserId,ct);
        var a=await db.Appointments.SingleOrDefaultAsync(x=>x.Id==id && ((p!=null&&x.PatientId==p.Id)||(d!=null&&x.DoctorId==d.Id)),ct);
        if(a is null)return null;if(!Active(a.Status))return Map(a);
        a.Status="Cancelled";a.UpdatedAt=DateTimeOffset.UtcNow;
        var queueTicket=await db.QueueTickets.SingleOrDefaultAsync(q=>q.AppointmentId==a.Id,ct);
        if(queueTicket is not null){queueTicket.Status="Cancelled";queueTicket.UpdatedAt=DateTimeOffset.UtcNow;}
        var recipient=p is not null
            ? await db.Doctors.Where(x=>x.Id==a.DoctorId).Select(x=>x.AuthUserId).SingleAsync(ct)
            : await db.Patients.Where(x=>x.Id==a.PatientId).Select(x=>x.AuthUserId).SingleAsync(ct);
        var notification=AddNotification(recipient,"تم إلغاء الموعد",$"تم إلغاء الحجز رقم {a.Id}.","Appointment");
        await db.SaveChangesAsync(ct);
        await pushSender.SendAsync(recipient,notification.Title,notification.Message,ct);
        return Map(a);
    }
    public async Task<AppointmentResponse?> UpdateStatusAsync(Guid id,UpdateAppointmentStatusRequest r,string actorUserId,CancellationToken ct)
    {
        var d=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==actorUserId&&x.IsActive,ct)??throw new UnauthorizedAccessException("Only the assigned active doctor can update appointment status.");
        var a=await db.Appointments.SingleOrDefaultAsync(x=>x.Id==id&&x.DoctorId==d.Id,ct);if(a is null)return null;
        var allowed=new[]{"Confirmed","Completed","Rejected","Cancelled"};
        if(!allowed.Contains(r.Status,StringComparer.OrdinalIgnoreCase))throw new ArgumentException("Invalid appointment status.");
        var requested=allowed.Single(x=>x.Equals(r.Status,StringComparison.OrdinalIgnoreCase));
        var canTransition=a.Status switch
        {
            "Pending" => requested is "Confirmed" or "Rejected" or "Cancelled",
            "Confirmed" => requested is "Completed" or "Cancelled",
            _ => false
        };
        if(!canTransition)throw new InvalidOperationException($"Cannot change appointment from {a.Status} to {requested}.");
        a.Status=requested;a.CancellationReason=r.CancellationReason;a.UpdatedAt=DateTimeOffset.UtcNow;
        var queueTicket=await db.QueueTickets.SingleOrDefaultAsync(q=>q.AppointmentId==a.Id,ct);
        if(queueTicket is not null)
        {
            if(requested is "Cancelled" or "Rejected") queueTicket.Status="Cancelled";
            else if(requested=="Completed"){queueTicket.Status="Completed";queueTicket.CompletedAt=DateTimeOffset.UtcNow;}
            queueTicket.UpdatedAt=DateTimeOffset.UtcNow;
        }
        var patientAuthId=await db.Patients.Where(x=>x.Id==a.PatientId).Select(x=>x.AuthUserId).SingleAsync(ct);
        var notification=AddNotification(patientAuthId,"تحديث حالة الموعد",$"تم تحديث حالة حجزك إلى: {a.Status}.","Appointment");
        await db.SaveChangesAsync(ct);
        await pushSender.SendAsync(patientAuthId,notification.Title,notification.Message,ct);
        return Map(a);
    }
}

