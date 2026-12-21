using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Npgsql;
namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    // Doctor dashboard
    public async Task<DoctorDashboardResponse> Dashboard(string uid, DateOnly? requestedDate, CancellationToken ct)
    {
        var clinic = await OwnedClinic(uid, ct);
        var date = requestedDate ?? Today;
        var (from,to) = DayRange(date);
        var appointments = db.Appointments.Where(a => a.ClinicId == clinic.Id && a.StartsAt >= from && a.StartsAt < to);
        var rows = await appointments.Include(a => a.ClinicService).ToListAsync(ct);
        var queue = await db.QueueTickets.CountAsync(q => q.ClinicId == clinic.Id && q.QueueDate == date && q.Status == "Waiting", ct);
        var revenue = await db.ClinicRevenueTransactions
            .Where(t => t.ClinicId == clinic.Id && t.RecordedAt >= from && t.RecordedAt < to)
            .SumAsync(t => t.Type == "Collection" ? t.Amount : -t.Amount, ct);
        var expenses = await db.ClinicExpenses.Where(e => e.ClinicId == clinic.Id && e.ExpenseDate == date).SumAsync(e => (decimal?)e.Amount, ct) ?? 0m;
        var totalPatients = await db.Appointments.Where(a => a.ClinicId == clinic.Id).Select(a => a.PatientId).Distinct().CountAsync(ct);
        var newPatientsToday = await db.Appointments.Where(a => a.ClinicId == clinic.Id)
            .GroupBy(a => a.PatientId).Select(g => g.Min(a => a.StartsAt))
            .CountAsync(firstVisit => firstVisit >= from && firstVisit < to, ct);
        return new(clinic.Id,date,rows.Count,rows.Count(a=>a.Status is "Pending" or "Confirmed"),rows.Count(a=>a.Status=="Completed"),
            rows.Count(a=>a.Status is "Cancelled" or "Rejected" or "NoShow"),queue,revenue,expenses,revenue-expenses,totalPatients,newPatientsToday);
    }

    // Queue lifecycle
    public async Task<PatientQueueStatusResponse> CheckIn(string uid, QueueCheckInRequest request, CancellationToken ct)
    {
        var patient = await Patient(uid, ct);
        var appointment = await db.Appointments.Include(a=>a.Patient).Include(a=>a.ClinicService).SingleOrDefaultAsync(a=>a.Id==request.AppointmentId && a.PatientId==patient.Id,ct)
            ?? throw new KeyNotFoundException("Appointment not found.");
        if (appointment.Status != "Confirmed") throw new InvalidOperationException("Only confirmed appointments can check in.");
        if (appointment.EndsAt <= DateTimeOffset.UtcNow) throw new InvalidOperationException("The appointment time has already passed.");
        var localStart = TimeZoneInfo.ConvertTime(appointment.StartsAt, Cairo).Date;
        if (localStart != TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow,Cairo).Date)
            throw new InvalidOperationException("Check-in is available on the appointment date.");
        var existing = await db.QueueTickets.Include(q=>q.Appointment).ThenInclude(a=>a.Patient).Include(q=>q.Appointment).ThenInclude(a=>a.ClinicService).SingleOrDefaultAsync(q=>q.AppointmentId==appointment.Id,ct);
        if (existing is not null)
        {
            if(existing.Status!="Booked") return PatientQueueMap(existing,await PatientsAhead(existing,ct));
            existing.Status="Waiting";existing.CheckedInAt=DateTimeOffset.UtcNow;
            existing.UpdatedAt=DateTimeOffset.UtcNow;
            await db.SaveChangesAsync(ct);
            await RecalculateQueueEstimates(appointment.ClinicId, Today, ct);
            var patientsAhead=await PatientsAhead(existing,ct);
            await notifier.PublishAsync(appointment.ClinicId,existing.TicketNumber,existing.Status,ct);
            var owner=await db.Doctors.SingleAsync(d=>d.Id==appointment.DoctorId,ct);
            await Notify(owner.AuthUserId,"مريض وصل العيادة",$"تم تسجيل حضور المريض {patient.FullName} - رقم الدور {existing.TicketNumber}.","Queue",ct,appointment.Id);
            return PatientQueueMap(existing,patientsAhead);
        }
        var date = Today;
        var max = await db.QueueTickets.Where(q=>q.ClinicId==appointment.ClinicId && q.QueueDate==date).Select(q=>(int?)q.TicketNumber).MaxAsync(ct) ?? 0;
        var ticket = new QueueTicket { ClinicId=appointment.ClinicId, AppointmentId=appointment.Id, TicketNumber=max+1, QueueDate=date };
        db.QueueTickets.Add(ticket);
        await SaveQueueTicketAsync(appointment.ClinicId,date,ticket,ct);
        await RecalculateQueueEstimates(appointment.ClinicId,date,ct);
        await notifier.PublishAsync(appointment.ClinicId,ticket.TicketNumber,ticket.Status,ct);
        var doctor = await db.Doctors.SingleAsync(d=>d.Id==appointment.DoctorId,ct);
        await Notify(doctor.AuthUserId,"مريض وصل العيادة",$"تم تسجيل حضور المريض {patient.FullName} - رقم الدور {ticket.TicketNumber}.","Queue",ct,appointment.Id);
        var persistedTicket=await db.QueueTickets.Include(q=>q.Appointment).ThenInclude(a=>a.Patient)
            .Include(q=>q.Appointment).ThenInclude(a=>a.ClinicService).SingleAsync(q=>q.Id==ticket.Id,ct);
        return PatientQueueMap(persistedTicket,await PatientsAhead(persistedTicket,ct));
    }
    public async Task<PatientQueueStatusResponse?> PatientTicket(string uid, Guid appointmentId, CancellationToken ct)
    {
        var p=await Patient(uid,ct);
        var q=await db.QueueTickets.AsNoTracking().Include(x=>x.Appointment).ThenInclude(a=>a.Patient)
            .SingleOrDefaultAsync(x=>x.AppointmentId==appointmentId && x.Appointment.PatientId==p.Id,ct);
        if (q is null) return null;
        var currentQueueNumber = await db.QueueTickets.AsNoTracking()
            .Where(x => x.ClinicId == q.ClinicId && x.QueueDate == q.QueueDate && (x.Status == "Called" || x.Status == "InConsultation"))
            .OrderBy(x => x.TicketNumber).Select(x => (int?)x.TicketNumber).FirstOrDefaultAsync(ct);
        return PatientQueueMap(q, await PatientsAhead(q, ct), currentQueueNumber);
    }
    public async Task<QueueBoardResponse> QueueBoard(string uid, DateOnly? requestedDate, CancellationToken ct)
    {
        var clinic=await OwnedClinic(uid,ct);var date=requestedDate??Today;
        var rows=await db.QueueTickets.AsNoTracking().Include(q=>q.Appointment).ThenInclude(a=>a.Patient).Include(q=>q.Appointment).ThenInclude(a=>a.ClinicService)
            .Where(q=>q.ClinicId==clinic.Id && q.QueueDate==date).OrderBy(q=>q.TicketNumber).ToListAsync(ct);
        var current=rows.FirstOrDefault(q=>q.Status is "Called" or "InConsultation")?.TicketNumber;
        return new(clinic.Id,date,rows.Count(q=>q.Status=="Waiting"),current,rows.Select(QueueMap).ToList());
    }
    private async Task<QueueTicketResponse> QueueAction(string uid, Guid ticketId, string action, CancellationToken ct)
    {
        var clinic=await OwnedClinic(uid,ct);
        var q=await db.QueueTickets.Include(x=>x.Appointment).ThenInclude(a=>a.Patient).Include(x=>x.Appointment).ThenInclude(a=>a.ClinicService)
            .SingleOrDefaultAsync(x=>x.Id==ticketId && x.ClinicId==clinic.Id,ct) ?? throw new KeyNotFoundException("Queue ticket not found.");
        var now=DateTimeOffset.UtcNow;
        switch(action)
        {
            case "call":
                if(q.Status!="Waiting") throw new InvalidOperationException("Only waiting tickets can be called.");
                q.Status="Called";q.CalledAt=now;break;
            case "recall":
                if(q.Status!="Called") throw new InvalidOperationException("Only a called ticket can be recalled.");
                q.CalledAt=now;break;
            case "start":
                if(q.Status!="Called") throw new InvalidOperationException("Call the patient before starting the consultation.");
                q.Status="InConsultation";q.StartedAt=now;break;
            case "complete":
                if(q.Status!="InConsultation") throw new InvalidOperationException("Only an active consultation can be completed.");
                q.Status="Completed";q.CompletedAt=now;
                q.Appointment.Status="Completed";break;
            case "no-show":
                if(q.Status is not ("Waiting" or "Called")) throw new InvalidOperationException("This ticket cannot be marked as no-show.");
                q.Status="NoShow";q.Appointment.Status="NoShow";break;
            default: throw new ArgumentException("Unsupported queue action.");
        }
        q.UpdatedAt=now;
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException ex) when (ex.InnerException is PostgresException
            { SqlState: "23505", ConstraintName: "UX_QueueTickets_OneActiveConsultationPerClinic" })
        {
            throw new InvalidOperationException("Another patient is already in consultation at this clinic.");
        }

        await RecalculateQueueEstimates(clinic.Id,q.QueueDate,ct);
        await notifier.PublishAsync(clinic.Id,q.TicketNumber,q.Status,ct);
        await Notify(q.Appointment.Patient.AuthUserId,"تحديث دورك",$"رقم دورك {q.TicketNumber}: {q.Status}.","Queue",ct,q.AppointmentId);
        return QueueMap(q);
    }
    public Task<QueueTicketResponse> CallNext(string uid,CancellationToken ct) => NextWaiting(uid,ct);
    private async Task<QueueTicketResponse> NextWaiting(string uid,CancellationToken ct)
    {
        var clinic=await OwnedClinic(uid,ct);
        var next=await db.QueueTickets.Where(q=>q.ClinicId==clinic.Id && q.QueueDate==Today && q.Status=="Waiting")
            .OrderBy(q=>q.TicketNumber).Select(q=>q.Id).FirstOrDefaultAsync(ct);
        if(next==Guid.Empty) throw new InvalidOperationException("There are no waiting patients.");
        return await QueueAction(uid,next,"call",ct);
    }
    public Task<QueueTicketResponse> QueueCommand(string uid,Guid id,string action,CancellationToken ct) => QueueAction(uid,id,action,ct);


}
