using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Npgsql;
namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    // Clinic finance
    public async Task<ClinicExpenseResponse> AddExpense(string uid,CreateClinicExpenseRequest r,CancellationToken ct)
    {
        if(string.IsNullOrWhiteSpace(r.Title)||r.Title.Length>120||r.Amount<=0||r.Amount>100000000) throw new ArgumentException("Enter a valid expense title and positive amount.");
        var clinic=await OwnedClinic(uid,ct);
        var e=new ClinicExpense{ClinicId=clinic.Id,Title=r.Title.Trim(),Category=r.Category?.Trim(),Amount=r.Amount,ExpenseDate=r.ExpenseDate,Notes=r.Notes?.Trim()};
        db.ClinicExpenses.Add(e);await db.SaveChangesAsync(ct);return ExpenseMap(e);
    }
    public async Task<PagedResponse<ClinicExpenseResponse>> Expenses(string uid,DateOnly? from,DateOnly? to,PagedRequest q,CancellationToken ct)
    {
        var clinic=await OwnedClinic(uid,ct);var query=db.ClinicExpenses.AsNoTracking().Where(e=>e.ClinicId==clinic.Id);
        if(from.HasValue) query=query.Where(e=>e.ExpenseDate>=from);
        if(to.HasValue) query=query.Where(e=>e.ExpenseDate<=to);
        var total=await query.CountAsync(ct);var page=Math.Max(1,q.Page);var size=Math.Clamp(q.PageSize,1,100);
        var rows=await query.OrderByDescending(e=>e.ExpenseDate).Skip((page-1)*size).Take(size).ToListAsync(ct);
        return new(rows.Select(ExpenseMap).ToList(),total,page,size);
    }
    public async Task<ClinicExpenseResponse?> UpdateExpense(string uid,Guid id,UpdateClinicExpenseRequest r,CancellationToken ct)
    {
        if(string.IsNullOrWhiteSpace(r.Title)||r.Title.Length>120||r.Amount<=0||r.Amount>100000000)
            throw new ArgumentException("Enter a valid expense title and positive amount.");
        var clinic=await OwnedClinic(uid,ct);
        var e=await db.ClinicExpenses.SingleOrDefaultAsync(x=>x.Id==id&&x.ClinicId==clinic.Id,ct);
        if(e is null)return null;
        e.Title=r.Title.Trim();e.Category=r.Category?.Trim();e.Amount=r.Amount;e.ExpenseDate=r.ExpenseDate;e.Notes=r.Notes?.Trim();e.UpdatedAt=DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);return ExpenseMap(e);
    }
    public async Task<bool> DeleteExpense(string uid,Guid id,CancellationToken ct)
    {
        var clinic=await OwnedClinic(uid,ct);var e=await db.ClinicExpenses.SingleOrDefaultAsync(x=>x.Id==id&&x.ClinicId==clinic.Id,ct);
        if(e is null)return false;db.ClinicExpenses.Remove(e);await db.SaveChangesAsync(ct);return true;
    }
    public async Task<FinanceSummaryResponse> Finance(string uid,DateOnly from,DateOnly to,CancellationToken ct)
    {
        if(to<from || to.DayNumber-from.DayNumber>366) throw new ArgumentException("Choose a date range of up to 12 months.");
        var clinic=await OwnedClinic(uid,ct);var (start,_)=DayRange(from);var (_,end)=DayRange(to);
        var appointments=await db.Appointments.Where(a=>a.ClinicId==clinic.Id&&a.Status=="Completed"&&a.StartsAt>=start&&a.StartsAt<end).CountAsync(ct);
        var transactions=await db.ClinicRevenueTransactions.AsNoTracking().Where(t=>t.ClinicId==clinic.Id&&t.RecordedAt>=start&&t.RecordedAt<end).ToListAsync(ct);
        var expenses=await db.ClinicExpenses.Where(e=>e.ClinicId==clinic.Id&&e.ExpenseDate>=from&&e.ExpenseDate<=to).ToListAsync(ct);
        var revenue=transactions.Sum(t=>t.Type=="Collection"?t.Amount:-t.Amount);var cost=expenses.Sum(e=>e.Amount);
        var daily=new List<DailyFinanceResponse>();
        for(var date=from;date<=to;date=date.AddDays(1))
        {
            var (ds,de)=DayRange(date);
            var dayRevenue=transactions.Where(t=>t.RecordedAt>=ds&&t.RecordedAt<de).Sum(t=>t.Type=="Collection"?t.Amount:-t.Amount);
            var dayCost=expenses.Where(e=>e.ExpenseDate==date).Sum(e=>e.Amount);
            daily.Add(new(date,dayRevenue,dayCost,dayRevenue-dayCost));
        }
        return new(from,to,revenue,cost,revenue-cost,appointments,daily);
    }

    public async Task<ClinicAnalyticsResponse> Analytics(string uid, DateOnly from, DateOnly to, CancellationToken ct)
    {
        if(to<from||to.DayNumber-from.DayNumber>366)
            throw new ArgumentException("Choose a date range of up to 12 months.");

        var clinic=await OwnedClinic(uid,ct);
        var (start,_)=DayRange(from);
        var (_,end)=DayRange(to);

        var appointments=await db.Appointments.AsNoTracking()
            .Where(a=>a.ClinicId==clinic.Id&&a.StartsAt>=start&&a.StartsAt<end)
            .Select(a=>new {a.PatientId,a.StartsAt,a.Status,a.BookingSource})
            .ToListAsync(ct);

        var tickets=await db.QueueTickets.AsNoTracking()
            .Where(q=>q.ClinicId==clinic.Id&&q.QueueDate>=from&&q.QueueDate<=to)
            .Select(q=>new {q.CheckedInAt,q.StartedAt,q.CompletedAt})
            .ToListAsync(ct);

        var waits=tickets.Where(q=>q.CheckedInAt.HasValue&&q.StartedAt.HasValue&&q.StartedAt>=q.CheckedInAt)
            .Select(q=>(q.StartedAt!.Value-q.CheckedInAt!.Value).TotalMinutes)
            .Where(x=>x>=0&&x<=24*60).ToList();
        var durations=tickets.Where(q=>q.StartedAt.HasValue&&q.CompletedAt.HasValue&&q.CompletedAt>=q.StartedAt)
            .Select(q=>(q.CompletedAt!.Value-q.StartedAt!.Value).TotalMinutes)
            .Where(x=>x>0&&x<=8*60).ToList();

        var peakHours=appointments
            .GroupBy(a=>TimeZoneInfo.ConvertTime(a.StartsAt,Cairo).Hour)
            .Select(g=>new PeakHourResponse(g.Key,g.Count()))
            .OrderByDescending(x=>x.AppointmentCount)
            .ThenBy(x=>x.Hour)
            .Take(5).ToList();

        var transactions=await db.ClinicRevenueTransactions.AsNoTracking()
            .Where(t=>t.ClinicId==clinic.Id&&t.RecordedAt>=start&&t.RecordedAt<end)
            .ToListAsync(ct);
        var expenses=await db.ClinicExpenses.AsNoTracking()
            .Where(e=>e.ClinicId==clinic.Id&&e.ExpenseDate>=from&&e.ExpenseDate<=to)
            .ToListAsync(ct);

        var uniquePatientIds = appointments.Select(a => a.PatientId).Distinct().ToList();
        var patientsWithPriorVisits = uniquePatientIds.Count == 0 ? 0 : await db.Appointments.AsNoTracking()
            .Where(a => a.ClinicId == clinic.Id && a.StartsAt < start && uniquePatientIds.Contains(a.PatientId))
            .Select(a => a.PatientId).Distinct().CountAsync(ct);
        var newPatients = uniquePatientIds.Count - patientsWithPriorVisits;
        var returningPatients = patientsWithPriorVisits;
        var revenue=transactions.Sum(t=>t.Type=="Collection"?t.Amount:-t.Amount);
        var expenseTotal=expenses.Sum(e=>e.Amount);

        return new ClinicAnalyticsResponse(
            from,to,
            appointments.Count,
            appointments.Count(a=>a.Status=="Completed"),
            appointments.Count(a=>a.Status is "Cancelled" or "Rejected"),
            appointments.Count(a=>a.Status=="NoShow"),
            appointments.Count(a=>a.BookingSource=="Online"),
            appointments.Count(a=>a.BookingSource=="Manual"),
            appointments.Select(a=>a.PatientId).Distinct().Count(),
            waits.Count==0?0:Math.Round(waits.Average(),1),
            durations.Count==0?0:Math.Round(durations.Average(),1),
            peakHours,revenue,expenseTotal,revenue-expenseTotal,newPatients,returningPatients);
    }

    // Actual cash-flow ledger. Refunds are immutable reversal entries rather than edits/deletes.
    private static RevenueTransactionResponse RevenueMap(ClinicRevenueTransaction t) =>
        new(t.Id,t.ClinicId,t.AppointmentId,t.Amount,t.Currency,t.Type,t.PaymentMethod,t.Reference,t.Notes,t.RecordedAt);

    public async Task<RevenueTransactionResponse> RecordRevenue(string uid,CreateRevenueTransactionRequest r,CancellationToken ct)
    {
        if(r.Amount<=0||r.Amount>100000000) throw new ArgumentException("Amount must be greater than zero and within the supported limit.");
        var type=r.Type?.Trim();
        var method=r.PaymentMethod?.Trim();
        var currency=r.Currency?.Trim().ToUpperInvariant();
        if(type is not ("Collection" or "Refund")) throw new ArgumentException("Type must be Collection or Refund.");
        if(method is not ("Cash" or "Card" or "BankTransfer" or "Wallet" or "Other")) throw new ArgumentException("Unsupported payment method.");
        if(currency is null||currency.Length!=3||currency.Any(c=>!char.IsAsciiLetter(c))) throw new ArgumentException("Currency must be a three-letter ISO code.");
        if(type=="Refund"&&!r.AppointmentId.HasValue) throw new ArgumentException("Refunds must be linked to an appointment.");
        var clinic=await OwnedClinic(uid,ct);
        Appointment? appointment=null;
        if(r.AppointmentId.HasValue)
        {
            appointment=await db.Appointments.Include(a=>a.ClinicService)
                .SingleOrDefaultAsync(a=>a.Id==r.AppointmentId.Value&&a.ClinicId==clinic.Id,ct)
                ??throw new KeyNotFoundException("Appointment not found in your clinic.");
            if(appointment.Status is "Cancelled" or "Rejected" or "NoShow") throw new InvalidOperationException("Cannot record revenue for a cancelled, rejected, or no-show appointment.");
            var previous=await db.ClinicRevenueTransactions.Where(t=>t.AppointmentId==appointment.Id).ToListAsync(ct);
            var collected=previous.Where(t=>t.Type=="Collection").Sum(t=>t.Amount);
            var refunded=previous.Where(t=>t.Type=="Refund").Sum(t=>t.Amount);
            if(type=="Collection"&&appointment.ClinicService is not null&&collected-refunded+r.Amount>appointment.ClinicService.Price)
                throw new InvalidOperationException("The recorded collections cannot exceed the appointment service price.");
            if(type=="Refund"&&r.Amount>collected-refunded)
                throw new InvalidOperationException("Refund amount cannot exceed the net amount already collected.");
        }
        var entry=new ClinicRevenueTransaction
        {
            ClinicId=clinic.Id,AppointmentId=r.AppointmentId,Amount=r.Amount,Currency=currency,
            Type=type,PaymentMethod=method,Reference=string.IsNullOrWhiteSpace(r.Reference)?null:r.Reference.Trim(),
            Notes=string.IsNullOrWhiteSpace(r.Notes)?null:r.Notes.Trim(),RecordedAt=DateTimeOffset.UtcNow
        };
        db.ClinicRevenueTransactions.Add(entry);
        await db.SaveChangesAsync(ct);
        return RevenueMap(entry);
    }

    public async Task<PagedResponse<RevenueTransactionResponse>> RevenueTransactions(string uid,DateOnly? from,DateOnly? to,PagedRequest q,CancellationToken ct)
    {
        if(from.HasValue&&to.HasValue&&to<from) throw new ArgumentException("End date cannot be earlier than start date.");
        var clinic=await OwnedClinic(uid,ct);
        var query=db.ClinicRevenueTransactions.AsNoTracking().Where(t=>t.ClinicId==clinic.Id);
        if(from.HasValue){var (start,_)=DayRange(from.Value);query=query.Where(t=>t.RecordedAt>=start);}
        if(to.HasValue){var (_,end)=DayRange(to.Value);query=query.Where(t=>t.RecordedAt<end);}
        var total=await query.CountAsync(ct);var page=Math.Max(1,q.Page);var size=Math.Clamp(q.PageSize,1,100);
        var rows=await query.OrderByDescending(t=>t.RecordedAt).Skip((page-1)*size).Take(size).ToListAsync(ct);
        return new(rows.Select(RevenueMap).ToList(),total,page,size);
    }

}
