using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Appointments;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class AppointmentService(ClinicPlatformDbContext db, IPushNotificationSender pushSender, IQueueNotifier notifier) : IAppointmentService
{
    private static readonly TimeZoneInfo ClinicTimeZone = TimeZoneInfo.FindSystemTimeZoneById(
        OperatingSystem.IsWindows() ? "Egypt Standard Time" : "Africa/Cairo");

    private static AppointmentResponse Map(Appointment a) => new(a.Id,a.ClinicId,a.DoctorId,a.PatientId,a.ClinicServiceId,a.StartsAt,a.EndsAt,a.Status,a.PatientNotes,BookingSource:a.BookingSource,BookingPeriodId:a.BookingPeriodId);
    private Notification AddNotification(string recipient,string title,string message,string type) { var n=new Notification { RecipientAuthUserId=recipient,Title=title,Message=message,Type=type }; db.Notifications.Add(n); return n; }
    private async Task<(Patient? Patient, Doctor? Doctor)> Actor(string id, CancellationToken ct) =>
        (await db.Patients.SingleOrDefaultAsync(x=>x.AuthUserId==id,ct),
         await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==id&&x.IsActive,ct));
    private static bool Active(string status) => !new[]{"Cancelled","Canceled","Rejected","Completed","NoShow"}.Contains(status,StringComparer.OrdinalIgnoreCase);

    private async Task SaveBookingAsync(Guid clinicId, DateOnly queueDate, QueueTicket ticket, CancellationToken ct)
    {
        for(var attempt=0;attempt<3;attempt++)
        {
            if(attempt>0)
            {
                var last=await db.QueueTickets.Where(q=>q.ClinicId==clinicId&&q.QueueDate==queueDate)
                    .Select(q=>(int?)q.TicketNumber).MaxAsync(ct)??0;
                ticket.TicketNumber=last+1;
            }

            try
            {
                await db.SaveChangesAsync(ct);
                return;
            }
            catch(DbUpdateException ex) when(ex.InnerException is PostgresException
                { SqlState:"23505", ConstraintName:"UQ_QueueTickets_Clinic_Date_Number" } && attempt<2)
            {
                // A concurrent booking claimed this number; retry with the latest maximum.
            }
            catch(DbUpdateException ex) when(ex.InnerException is PostgresException { SqlState:"23P01" })
            {
                throw new InvalidOperationException("The appointment overlaps another booking. Please choose another time.");
            }
        }

        throw new InvalidOperationException("The queue changed while saving. Please retry the booking.");
    }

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
            x.StartsAt<end && x.EndsAt>start &&
            x.Status != "Cancelled" && x.Status != "Canceled" && x.Status != "Rejected" &&
            x.Status != "Completed" && x.Status != "NoShow",ct);
        if(overlap) throw new InvalidOperationException("The selected time is no longer available.");
    }

    private async Task ValidateAndLockPeriodAsync(
        Guid clinicId, Guid periodId, DateTimeOffset start, DateTimeOffset end,
        Guid? excludeAppointmentId, CancellationToken ct)
    {
        var localStart = TimeZoneInfo.ConvertTime(start, ClinicTimeZone);
        var localEnd = TimeZoneInfo.ConvertTime(end, ClinicTimeZone);
        if (localStart.Date != localEnd.Date)
            throw new ArgumentException("Appointments must finish on the same clinic-local day.");

        var period = await db.ClinicBookingPeriods.SingleOrDefaultAsync(p =>
            p.Id == periodId && p.ClinicId == clinicId && p.IsActive &&
            p.DayOfWeek == localStart.DayOfWeek, ct)
            ?? throw new ArgumentException("The selected booking period is not active for this weekday.");

        var startTime = TimeOnly.FromDateTime(localStart.DateTime);
        var endTime = TimeOnly.FromDateTime(localEnd.DateTime);
        if (startTime < period.StartsAt || endTime > period.EndsAt)
            throw new InvalidOperationException("The appointment time must be inside the selected booking period.");

        var date = DateOnly.FromDateTime(localStart.DateTime);
        var lockKey = $"{clinicId:N}:{date:yyyyMMdd}:{periodId:N}";
        await db.Database.ExecuteSqlInterpolatedAsync(
            $"SELECT pg_advisory_xact_lock(hashtextextended({lockKey}, 0))", ct);

        var localDayStart = date.ToDateTime(TimeOnly.MinValue);
        var localDayEnd = date.AddDays(1).ToDateTime(TimeOnly.MinValue);
        var utcDayStart = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(localDayStart, ClinicTimeZone), TimeSpan.Zero);
        var utcDayEnd = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(localDayEnd, ClinicTimeZone), TimeSpan.Zero);

        var booked = await db.Appointments.CountAsync(a =>
            a.BookingPeriodId == periodId &&
            a.Id != excludeAppointmentId &&
            a.StartsAt >= utcDayStart && a.StartsAt < utcDayEnd &&
            a.Status != "Cancelled" && a.Status != "Canceled" &&
            a.Status != "Rejected" && a.Status != "Completed" &&
            a.Status != "NoShow", ct);
        if (booked >= period.Capacity)
            throw new InvalidOperationException("The selected booking period has reached its capacity.");
    }
    private async Task<Guid?> ResolveBookingPeriodIdAsync(
        Guid clinicId, DateTimeOffset start, DateTimeOffset end,
        Guid? requestedPeriodId, CancellationToken ct)
    {
        if (requestedPeriodId.HasValue) return requestedPeriodId;

        var localStart = TimeZoneInfo.ConvertTime(start, ClinicTimeZone);
        var localEnd = TimeZoneInfo.ConvertTime(end, ClinicTimeZone);
        var periods = await db.ClinicBookingPeriods.Where(p =>
            p.ClinicId == clinicId && p.DayOfWeek == localStart.DayOfWeek && p.IsActive).ToListAsync(ct);
        if (periods.Count == 0) return null;

        var startTime = TimeOnly.FromDateTime(localStart.DateTime);
        var endTime = TimeOnly.FromDateTime(localEnd.DateTime);
        var matches = periods.Where(p => startTime >= p.StartsAt && endTime <= p.EndsAt).ToList();
        if (matches.Count != 1)
            throw new InvalidOperationException("Select a configured booking period for this appointment time.");
        return matches[0].Id;
    }
    private async Task<DateTimeOffset> ResolvePeriodStartAsync(
        Guid clinicId, Guid? serviceId, Guid? periodId, DateOnly? date,
        int durationMinutes, CancellationToken ct)
    {
        if (!periodId.HasValue || !date.HasValue)
            throw new ArgumentException("Provide StartsAt, or provide both Date and BookingPeriodId.");

        var slots = await GetAvailableSlotsAsync(
            new AvailableSlotsRequest(clinicId, serviceId, date.Value, durationMinutes, periodId), ct);
        return slots.FirstOrDefault()?.StartsAt
            ?? throw new InvalidOperationException("The selected booking period has no remaining capacity or available slots.");
    }
    public async Task<IReadOnlyList<AvailableSlotResponse>> GetAvailableSlotsAsync(AvailableSlotsRequest r, CancellationToken ct)
    {
        var clinic = await db.Clinics.SingleOrDefaultAsync(x => x.Id == r.ClinicId && x.IsActive, ct)
            ?? throw new KeyNotFoundException("Clinic not found.");
        var duration = r.DurationMinutes ?? 30;
        if (r.ServiceId is Guid serviceId)
            duration = await db.ClinicServices
                .Where(x => x.Id == serviceId && x.ClinicId == r.ClinicId && x.IsActive)
                .Select(x => x.DurationMinutes).SingleOrDefaultAsync(ct);
        if (duration <= 0 || duration > 480)
            throw new ArgumentException("A valid service duration is required.");

        var localToday = TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow, ClinicTimeZone).Date;
        if (r.Date.ToDateTime(TimeOnly.MinValue) < localToday)
            return Array.Empty<AvailableSlotResponse>();

        var periodsQuery = db.ClinicBookingPeriods.AsNoTracking()
            .Where(p => p.ClinicId == r.ClinicId && p.DayOfWeek == r.Date.DayOfWeek && p.IsActive);
        if (r.BookingPeriodId.HasValue)
            periodsQuery = periodsQuery.Where(p => p.Id == r.BookingPeriodId.Value);
        var periods = await periodsQuery.OrderBy(p => p.StartsAt).ToListAsync(ct);
        if (r.BookingPeriodId.HasValue && periods.Count == 0)
            throw new KeyNotFoundException("Booking period not found or inactive.");

        var slots = new List<AvailableSlotResponse>();
        if (periods.Count > 0)
        {
            var localDayStart = r.Date.ToDateTime(TimeOnly.MinValue);
            var localDayEnd = r.Date.AddDays(1).ToDateTime(TimeOnly.MinValue);
            var utcDayStart = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(localDayStart, ClinicTimeZone), TimeSpan.Zero);
            var utcDayEnd = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(localDayEnd, ClinicTimeZone), TimeSpan.Zero);

            foreach (var period in periods)
            {
                var booked = await db.Appointments.CountAsync(a =>
                    a.BookingPeriodId == period.Id &&
                    a.StartsAt >= utcDayStart && a.StartsAt < utcDayEnd &&
                    a.Status != "Cancelled" && a.Status != "Canceled" &&
                    a.Status != "Rejected" && a.Status != "Completed" &&
                    a.Status != "NoShow", ct);
                var remaining = Math.Max(0, period.Capacity - booked);
                if (remaining == 0) continue;

                var localStart = r.Date.ToDateTime(period.StartsAt);
                var localEnd = r.Date.ToDateTime(period.EndsAt);
                var added = 0;
                for (var time = localStart; time.AddMinutes(duration) <= localEnd && added < remaining; time = time.AddMinutes(duration))
                {
                    var start = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(time, ClinicTimeZone), TimeSpan.Zero);
                    var end = start.AddMinutes(duration);
                    if (start <= DateTimeOffset.UtcNow) continue;

                    var overlaps = await db.Appointments.AnyAsync(a =>
                        a.DoctorId == clinic.DoctorId && a.StartsAt < end && a.EndsAt > start &&
                        a.Status != "Cancelled" && a.Status != "Canceled" &&
                        a.Status != "Rejected" && a.Status != "Completed" &&
                        a.Status != "NoShow", ct);
                    if (overlaps) continue;

                    slots.Add(new AvailableSlotResponse(start, end, period.Id, period.Name, remaining));
                    added++;
                }
            }
            return slots;
        }

        if (r.BookingPeriodId.HasValue)
            return Array.Empty<AvailableSlotResponse>();
        var hours = await db.WorkingHours.SingleOrDefaultAsync(
            x => x.ClinicId == r.ClinicId && x.DayOfWeek == r.Date.DayOfWeek, ct);
        if (hours is null || hours.IsClosed)
            return Array.Empty<AvailableSlotResponse>();

        var fallbackStart = r.Date.ToDateTime(hours.OpensAt);
        var fallbackEnd = r.Date.ToDateTime(hours.ClosesAt);
        for (var time = fallbackStart; time.AddMinutes(duration) <= fallbackEnd; time = time.AddMinutes(duration))
        {
            var start = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(time, ClinicTimeZone), TimeSpan.Zero);
            var end = start.AddMinutes(duration);
            if (start <= DateTimeOffset.UtcNow) continue;
            var overlaps = await db.Appointments.AnyAsync(a =>
                a.DoctorId == clinic.DoctorId && a.StartsAt < end && a.EndsAt > start &&
                a.Status != "Cancelled" && a.Status != "Canceled" &&
                a.Status != "Rejected" && a.Status != "Completed" &&
                a.Status != "NoShow", ct);
            if (!overlaps) slots.Add(new AvailableSlotResponse(start, end));
        }
        return slots;
    }
    public async Task<AppointmentResponse> CreateAsync(CreateAppointmentRequest r, string patientUserId, CancellationToken ct)
    {
        var patient = await db.Patients.SingleOrDefaultAsync(x => x.AuthUserId == patientUserId, ct)
            ?? throw new UnauthorizedAccessException("Only a patient can book appointments.");
        var clinic = await db.Clinics.SingleOrDefaultAsync(x => x.Id == r.ClinicId && x.IsActive, ct)
            ?? throw new KeyNotFoundException("Clinic not found.");

        var duration = 30;
        if (r.ClinicServiceId is Guid serviceId)
        {
            var service = await db.ClinicServices.SingleOrDefaultAsync(
                x => x.Id == serviceId && x.ClinicId == clinic.Id && x.IsActive, ct)
                ?? throw new ArgumentException("Invalid clinic service.");
            duration = service.DurationMinutes;
        }

        var start = r.StartsAt.HasValue ? r.StartsAt.Value.ToUniversalTime() : await ResolvePeriodStartAsync(clinic.Id, r.ClinicServiceId, r.BookingPeriodId, r.Date, duration, ct);
        var end = start.AddMinutes(duration);
        if (start <= DateTimeOffset.UtcNow)
            throw new ArgumentException("Appointment must be in the future.");
        await ValidateSlot(clinic.Id, start, end, null, ct);
        var bookingPeriodId = await ResolveBookingPeriodIdAsync(clinic.Id, start, end, r.BookingPeriodId, ct);

        await using var periodTransaction = bookingPeriodId.HasValue
            ? await db.Database.BeginTransactionAsync(ct)
            : null;
        if (bookingPeriodId.HasValue)
            await ValidateAndLockPeriodAsync(clinic.Id, bookingPeriodId.Value, start, end, null, ct);

        var appointment = new Appointment
        {
            ClinicId = clinic.Id,
            DoctorId = clinic.DoctorId,
            PatientId = patient.Id,
            ClinicServiceId = r.ClinicServiceId,
            BookingPeriodId = bookingPeriodId,
            StartsAt = start,
            EndsAt = end,
            PatientNotes = r.PatientNotes,
            Status = "Pending"
        };
        var queueDate = DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(start, ClinicTimeZone).DateTime);
        var lastTicket = await db.QueueTickets.Where(q => q.ClinicId == clinic.Id && q.QueueDate == queueDate)
            .Select(q => (int?)q.TicketNumber).MaxAsync(ct) ?? 0;
        var ahead = await db.QueueTickets.CountAsync(q =>
            q.ClinicId == clinic.Id && q.QueueDate == queueDate &&
            (q.Status == "Booked" || q.Status == "Waiting" || q.Status == "Called" || q.Status == "InConsultation"), ct);
        var ticket = new QueueTicket
        {
            ClinicId = clinic.Id,
            Appointment = appointment,
            TicketNumber = lastTicket + 1,
            QueueDate = queueDate,
            Status = "Booked",
            CheckedInAt = null,
            EstimatedWaitMinutes = ahead * 15
        };
        db.Appointments.Add(appointment);
        db.QueueTickets.Add(ticket);

        var doctorAuthId = await db.Doctors.Where(x => x.Id == clinic.DoctorId)
            .Select(x => x.AuthUserId).SingleAsync(ct);
        var notification = AddNotification(doctorAuthId, "طلب حجز جديد",
            $"لديك طلب حجز جديد من {patient.FullName}.", "Appointment");

        await SaveBookingAsync(clinic.Id, queueDate, ticket, ct);
        if (periodTransaction is not null)
            await periodTransaction.CommitAsync(ct);

        await pushSender.SendAsync(doctorAuthId, notification.Title, notification.Message, ct,
            new Dictionary<string, string>
            {
                ["appointmentId"] = appointment.Id.ToString(),
                ["notificationType"] = "appointment_created"
            });
        await notifier.PublishAsync(clinic.Id, ticket.TicketNumber, ticket.Status, ct);
        return Map(appointment) with
        {
            QueueTicketNumber = ticket.TicketNumber,
            EstimatedWaitMinutes = ticket.EstimatedWaitMinutes
        };
    }
    public async Task<AppointmentResponse> CreateManualAsync(
        CreateManualAppointmentRequest r, string doctorUserId, CancellationToken ct)
    {
        var doctor=await db.Doctors.SingleOrDefaultAsync(x=>x.AuthUserId==doctorUserId&&x.IsActive,ct)
            ??throw new UnauthorizedAccessException("Only an active doctor can create a manual booking.");
        var clinic=await db.Clinics.SingleOrDefaultAsync(x=>x.Id==r.ClinicId&&x.DoctorId==doctor.Id&&x.IsActive,ct)
            ??throw new UnauthorizedAccessException("You can only book appointments in your own active clinic.");

        Patient patient;
        if(r.PatientId.HasValue)
        {
            patient=await db.Patients.SingleOrDefaultAsync(x=>x.Id==r.PatientId.Value,ct)
                ??throw new KeyNotFoundException("Registered patient not found.");
        }
        else
        {
            var name=r.PatientName?.Trim();
            var phone=r.PatientPhone?.Trim();
            var email=string.IsNullOrWhiteSpace(r.PatientEmail)?null:r.PatientEmail.Trim();
            if(string.IsNullOrWhiteSpace(name)||name.Length>120)
                throw new ArgumentException("A guest patient's full name is required.");
            if(string.IsNullOrWhiteSpace(phone)||phone.Length>30||phone.Count(char.IsAsciiDigit)<7)
                throw new ArgumentException("A valid guest patient phone number is required.");
            if(email is not null&&!new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(email))
                throw new ArgumentException("A valid guest patient email address is required.");

            var matches=await db.Patients.Where(x=>x.PhoneNumber==phone||(email!=null&&x.Email==email))
                .Take(2).ToListAsync(ct);
            if(matches.Count>1)
                throw new InvalidOperationException("The supplied contact details match more than one patient. Select the registered patient explicitly.");
            var matchedPatient=matches.SingleOrDefault();
            if(matchedPatient is null)
            {
                patient=new Patient
                {
                    AuthUserId="guest:"+Guid.NewGuid().ToString("N"),
                    FullName=name,
                    PhoneNumber=phone,
                    Email=email
                };
                db.Patients.Add(patient);
            }
            else
            {
                patient=matchedPatient;
            }
        }

        var duration=30;
        if(r.ClinicServiceId is Guid serviceId)
        {
            var service=await db.ClinicServices.SingleOrDefaultAsync(x=>x.Id==serviceId&&x.ClinicId==clinic.Id&&x.IsActive,ct)
                ??throw new ArgumentException("Invalid clinic service.");
            duration=service.DurationMinutes;
        }

        var start=r.StartsAt.HasValue?r.StartsAt.Value.ToUniversalTime():await ResolvePeriodStartAsync(clinic.Id,r.ClinicServiceId,r.BookingPeriodId,r.Date,duration,ct);
        var end=start.AddMinutes(duration);
        if(start<=DateTimeOffset.UtcNow) throw new ArgumentException("Appointment must be in the future.");
        await ValidateSlot(clinic.Id,start,end,null,ct);
        var bookingPeriodId = await ResolveBookingPeriodIdAsync(clinic.Id,start,end,r.BookingPeriodId,ct);
        await using var periodTransaction = bookingPeriodId.HasValue
            ? await db.Database.BeginTransactionAsync(ct)
            : null;
        if (bookingPeriodId.HasValue)
            await ValidateAndLockPeriodAsync(clinic.Id, bookingPeriodId.Value, start, end, null, ct);

        var appointment=new Appointment
        {
            ClinicId=clinic.Id,DoctorId=doctor.Id,PatientId=patient.Id,
            ClinicServiceId=r.ClinicServiceId,BookingPeriodId=bookingPeriodId,StartsAt=start,EndsAt=end,
            PatientNotes=r.PatientNotes,Status="Confirmed",BookingSource="Manual"
        };
        var queueDate=DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(start,ClinicTimeZone).DateTime);
        var lastTicket=await db.QueueTickets.Where(q=>q.ClinicId==clinic.Id&&q.QueueDate==queueDate)
            .Select(q=>(int?)q.TicketNumber).MaxAsync(ct)??0;
        var ahead=await db.QueueTickets.CountAsync(q=>q.ClinicId==clinic.Id&&q.QueueDate==queueDate&&
            (q.Status=="Booked"||q.Status=="Waiting"||q.Status=="Called"||q.Status=="InConsultation"),ct);
        var ticket=new QueueTicket
        {
            ClinicId=clinic.Id,Appointment=appointment,TicketNumber=lastTicket+1,
            QueueDate=queueDate,Status="Booked",CheckedInAt=null,EstimatedWaitMinutes=ahead*15
        };
        db.Appointments.Add(appointment);
        db.QueueTickets.Add(ticket);

        Notification? notification=null;
        if(!patient.AuthUserId.StartsWith("guest:",StringComparison.Ordinal))
            notification=AddNotification(patient.AuthUserId,"تم إنشاء حجز لك",
                $"تم تسجيل حجزك في {clinic.Name} - رقم الدور {ticket.TicketNumber}.","Appointment");

        await SaveBookingAsync(clinic.Id,queueDate,ticket,ct);
        if (periodTransaction is not null)
            await periodTransaction.CommitAsync(ct);
        if(notification is not null)
            await pushSender.SendAsync(patient.AuthUserId,notification.Title,notification.Message,ct,new Dictionary<string,string> { ["appointmentId"]=appointment.Id.ToString(), ["notificationType"]="appointment_created" });
        await notifier.PublishAsync(clinic.Id,ticket.TicketNumber,ticket.Status,ct);

        return Map(appointment) with
        {
            QueueTicketNumber=ticket.TicketNumber,
            EstimatedWaitMinutes=ticket.EstimatedWaitMinutes
        };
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
        var targetPeriodId = await ResolveBookingPeriodIdAsync(a.ClinicId,start,end,r.BookingPeriodId ?? a.BookingPeriodId,ct);
        await using var periodTransaction = targetPeriodId.HasValue
            ? await db.Database.BeginTransactionAsync(ct)
            : null;
        if (targetPeriodId.HasValue)
            await ValidateAndLockPeriodAsync(a.ClinicId,targetPeriodId.Value,start,end,a.Id,ct);
        var oldTicket=await db.QueueTickets.SingleOrDefaultAsync(q=>q.AppointmentId==a.Id,ct);
        a.StartsAt=start;a.EndsAt=end;a.BookingPeriodId=targetPeriodId;a.UpdatedAt=DateTimeOffset.UtcNow;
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
        await SaveBookingAsync(a.ClinicId,queueDate,newTicket,ct);
        if (periodTransaction is not null)
            await periodTransaction.CommitAsync(ct);
        await pushSender.SendAsync(doctorAuthId,notification.Title,notification.Message,ct,new Dictionary<string,string> { ["appointmentId"]=a.Id.ToString(), ["notificationType"]="appointment_rescheduled" });
        await notifier.PublishAsync(a.ClinicId,newTicket.TicketNumber,newTicket.Status,ct);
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
        await pushSender.SendAsync(recipient,notification.Title,notification.Message,ct,new Dictionary<string,string> { ["appointmentId"]=a.Id.ToString(), ["notificationType"]="appointment_cancelled" });
        if(queueTicket is not null)
            await notifier.PublishAsync(a.ClinicId,queueTicket.TicketNumber,queueTicket.Status,ct);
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
        await pushSender.SendAsync(patientAuthId,notification.Title,notification.Message,ct,new Dictionary<string,string> { ["appointmentId"]=a.Id.ToString(), ["notificationType"]="appointment_status_updated" });
        if(queueTicket is not null)
            await notifier.PublishAsync(a.ClinicId,queueTicket.TicketNumber,queueTicket.Status,ct);
        return Map(a);
    }
}
