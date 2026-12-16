using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Application.Features.Notifications;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class ClinicCareService(
    ClinicPlatformDbContext db,
    IHttpClientFactory clients,
    IConfiguration config,
    IQueueNotifier notifier, IPushNotificationSender pushSender)
{
    private static readonly TimeZoneInfo Cairo = TimeZoneInfo.FindSystemTimeZoneById(
        OperatingSystem.IsWindows() ? "Egypt Standard Time" : "Africa/Cairo");
    private static DateOnly Today => DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow, Cairo).DateTime);
    private static (DateTimeOffset Start, DateTimeOffset End) DayRange(DateOnly date)
    {
        var startLocal = date.ToDateTime(TimeOnly.MinValue);
        var endLocal = date.AddDays(1).ToDateTime(TimeOnly.MinValue);
        return (new(TimeZoneInfo.ConvertTimeToUtc(startLocal, Cairo), TimeSpan.Zero),
                new(TimeZoneInfo.ConvertTimeToUtc(endLocal, Cairo), TimeSpan.Zero));
    }
    private async Task<Doctor> Doctor(string uid, CancellationToken ct) =>
        await db.Doctors.SingleOrDefaultAsync(x => x.AuthUserId == uid && x.IsActive, ct)
        ?? throw new UnauthorizedAccessException("Active doctor profile not found.");
    private async Task<Clinic> OwnedClinic(string uid, CancellationToken ct)
    {
        var doctor = await Doctor(uid, ct);
        return await db.Clinics.SingleOrDefaultAsync(x => x.DoctorId == doctor.Id && x.IsActive, ct)
            ?? throw new KeyNotFoundException("Create and activate your clinic profile first.");
    }
    private async Task<Patient> Patient(string uid, CancellationToken ct) =>
        await db.Patients.SingleOrDefaultAsync(x => x.AuthUserId == uid, ct)
        ?? throw new UnauthorizedAccessException("Patient profile not found.");
    private static string Group(Guid clinicId) => $"clinic-queue:{clinicId}";
    private static QueueTicketResponse QueueMap(QueueTicket q) =>
        new(q.Id, q.AppointmentId, q.ClinicId, q.TicketNumber, q.QueueDate, q.Status,
            q.CheckedInAt, q.EstimatedWaitMinutes, q.CalledAt, q.StartedAt, q.CompletedAt,
            q.Appointment.Patient.FullName, q.Appointment.Patient.PhoneNumber,
            q.Appointment.StartsAt, q.Appointment.ClinicService?.Name);
    private static PatientQueueStatusResponse PatientQueueMap(QueueTicket q) =>
        new(q.Id, q.AppointmentId, q.ClinicId, q.TicketNumber, q.QueueDate, q.Status,
            q.CheckedInAt, q.EstimatedWaitMinutes, q.CalledAt, q.StartedAt, q.CompletedAt);
    private static ClinicReviewResponse ReviewMap(ClinicReview r) =>
        new(r.Id, r.ClinicId, r.AppointmentId, r.Patient.FullName, r.Rating, r.Comment, r.CreatedAt);
    private static ClinicExpenseResponse ExpenseMap(ClinicExpense e) =>
        new(e.Id, e.Title, e.Category, e.Amount, e.ExpenseDate, e.Notes);
    private static double Distance(double lat1, double lon1, double lat2, double lon2)
    {
        const double radius = 6371;
        var dLat = (lat2-lat1) * Math.PI / 180;
        var dLon = (lon2-lon1) * Math.PI / 180;
        var a = Math.Pow(Math.Sin(dLat/2),2) + Math.Cos(lat1*Math.PI/180)*Math.Cos(lat2*Math.PI/180)*Math.Pow(Math.Sin(dLon/2),2);
        return radius * 2 * Math.Atan2(Math.Sqrt(a), Math.Sqrt(1-a));
    }
    private async Task Notify(string authUserId, string title, string message, string type, CancellationToken ct)
    {
        db.Notifications.Add(new Notification { RecipientAuthUserId=authUserId, Title=title, Message=message, Type=type });
        await db.SaveChangesAsync(ct);
        await pushSender.SendAsync(authUserId,title,message,ct);
    }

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
            if(existing.Status!="Booked") return PatientQueueMap(existing);
            existing.Status="Waiting";existing.CheckedInAt=DateTimeOffset.UtcNow;
            var waitingAhead=await db.QueueTickets.CountAsync(q=>q.ClinicId==appointment.ClinicId&&q.QueueDate==Today&&q.Status=="Waiting"&&q.TicketNumber<existing.TicketNumber,ct);
            existing.EstimatedWaitMinutes=waitingAhead*15;existing.UpdatedAt=DateTimeOffset.UtcNow;
            await db.SaveChangesAsync(ct);
            await notifier.PublishAsync(appointment.ClinicId,existing.TicketNumber,existing.Status,ct);
            var owner=await db.Doctors.SingleAsync(d=>d.Id==appointment.DoctorId,ct);
            await Notify(owner.AuthUserId,"مريض وصل العيادة",$"تم تسجيل حضور المريض {patient.FullName} - رقم الدور {existing.TicketNumber}.","Queue",ct);
            return PatientQueueMap(existing);
        }
        var date = Today;
        var max = await db.QueueTickets.Where(q=>q.ClinicId==appointment.ClinicId && q.QueueDate==date).Select(q=>(int?)q.TicketNumber).MaxAsync(ct) ?? 0;
        var waiting = await db.QueueTickets.CountAsync(q=>q.ClinicId==appointment.ClinicId && q.QueueDate==date && q.Status=="Waiting",ct);
        var ticket = new QueueTicket { ClinicId=appointment.ClinicId, AppointmentId=appointment.Id, TicketNumber=max+1, QueueDate=date, EstimatedWaitMinutes=waiting*15 };
        db.QueueTickets.Add(ticket);
        await db.SaveChangesAsync(ct);
        await notifier.PublishAsync(appointment.ClinicId,ticket.TicketNumber,ticket.Status,ct);
        var doctor = await db.Doctors.SingleAsync(d=>d.Id==appointment.DoctorId,ct);
        await Notify(doctor.AuthUserId,"مريض وصل العيادة",$"تم تسجيل حضور المريض {patient.FullName} - رقم الدور {ticket.TicketNumber}.","Queue",ct);
        return PatientQueueMap(await db.QueueTickets.Include(q=>q.Appointment).ThenInclude(a=>a.Patient).Include(q=>q.Appointment).ThenInclude(a=>a.ClinicService).SingleAsync(q=>q.Id==ticket.Id,ct));
    }
    public async Task<PatientQueueStatusResponse?> PatientTicket(string uid, Guid appointmentId, CancellationToken ct)
    {
        var p=await Patient(uid,ct);
        var q=await db.QueueTickets.AsNoTracking().Include(x=>x.Appointment).ThenInclude(a=>a.Patient)
            .SingleOrDefaultAsync(x=>x.AppointmentId==appointmentId && x.Appointment.PatientId==p.Id,ct);
        return q is null?null:PatientQueueMap(q);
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
        q.UpdatedAt=now;await db.SaveChangesAsync(ct);
        await notifier.PublishAsync(clinic.Id,q.TicketNumber,q.Status,ct);
        await Notify(q.Appointment.Patient.AuthUserId,"تحديث دورك",$"رقم دورك {q.TicketNumber}: {q.Status}.","Queue",ct);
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

    // Reviews and favorites
    public async Task<ClinicReviewResponse> AddReview(string uid,CreateReviewRequest r,CancellationToken ct)
    {
        if(r.Rating is <1 or >5) throw new ArgumentException("Rating must be between 1 and 5.");
        var patient=await Patient(uid,ct);
        var appt=await db.Appointments.SingleOrDefaultAsync(a=>a.Id==r.AppointmentId && a.PatientId==patient.Id && a.Status=="Completed",ct)
            ?? throw new InvalidOperationException("A review is allowed only after a completed appointment.");
        if(await db.ClinicReviews.AnyAsync(x=>x.AppointmentId==appt.Id,ct)) throw new InvalidOperationException("This appointment has already been reviewed.");
        var review=new ClinicReview{ClinicId=appt.ClinicId,AppointmentId=appt.Id,PatientId=patient.Id,Rating=r.Rating,Comment=string.IsNullOrWhiteSpace(r.Comment)?null:r.Comment.Trim()};
        db.ClinicReviews.Add(review);await db.SaveChangesAsync(ct);
        return ReviewMap(await db.ClinicReviews.Include(x=>x.Patient).SingleAsync(x=>x.Id==review.Id,ct));
    }
    public async Task<PagedResponse<ClinicReviewResponse>> Reviews(Guid clinicId,PagedRequest q,CancellationToken ct)
    {
        var query=db.ClinicReviews.AsNoTracking().Include(x=>x.Patient).Where(x=>x.ClinicId==clinicId && x.IsVisible);
        var total=await query.CountAsync(ct);var page=Math.Max(1,q.Page);var size=Math.Clamp(q.PageSize,1,100);
        var rows=await query.OrderByDescending(x=>x.CreatedAt).Skip((page-1)*size).Take(size).ToListAsync(ct);
        return new(rows.Select(ReviewMap).ToList(),total,page,size);
    }
    public async Task<ClinicRatingResponse> Rating(Guid clinicId,CancellationToken ct)
    {
        var q=db.ClinicReviews.Where(x=>x.ClinicId==clinicId && x.IsVisible);
        return new(await q.Select(x=>(double?)x.Rating).AverageAsync(ct)??0,await q.CountAsync(ct));
    }
    public async Task<bool> Favorite(string uid,Guid clinicId,bool add,CancellationToken ct)
    {
        var p=await Patient(uid,ct);
        if(!await db.Clinics.AnyAsync(c=>c.Id==clinicId && c.IsActive,ct)) throw new KeyNotFoundException("Clinic not found.");
        var row=await db.FavoriteClinics.SingleOrDefaultAsync(x=>x.PatientId==p.Id && x.ClinicId==clinicId,ct);
        if(add && row is null) db.FavoriteClinics.Add(new FavoriteClinic{PatientId=p.Id,ClinicId=clinicId});
        if(!add && row is not null) db.FavoriteClinics.Remove(row);
        await db.SaveChangesAsync(ct);return add;
    }
    public async Task<IReadOnlyList<FavoriteClinicResponse>> Favorites(string uid,CancellationToken ct)
    {
        var p=await Patient(uid,ct);
        return await db.FavoriteClinics.AsNoTracking().Where(f=>f.PatientId==p.Id).Select(f=>new FavoriteClinicResponse(
            f.ClinicId,f.Clinic.Name,f.Clinic.Address,f.Clinic.Latitude,f.Clinic.Longitude,
            db.ClinicReviews.Where(r=>r.ClinicId==f.ClinicId && r.IsVisible).Select(r=>(double?)r.Rating).Average(),f.Clinic.ImageUrl)).ToListAsync(ct);
    }

    // Clinic geolocation and discovery
    public async Task UpdateLocation(string uid,UpdateClinicLocationRequest r,CancellationToken ct)
    {
        if(r.Latitude is <-90 or >90 || r.Longitude is <-180 or >180) throw new ArgumentException("Invalid latitude or longitude.");
        var c=await OwnedClinic(uid,ct);c.Latitude=r.Latitude;c.Longitude=r.Longitude;c.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);
    }
    public async Task UpdateClinicImage(string uid,UpdateClinicImageRequest r,CancellationToken ct)
    {
        var doctor=await Doctor(uid,ct);
        var clinic=await db.Clinics.SingleOrDefaultAsync(c=>c.DoctorId==doctor.Id&&c.IsActive,ct)
            ?? throw new KeyNotFoundException("Create and activate your clinic profile first.");
        var storageBase=config["Supabase:Url"];
        if(!Uri.TryCreate(storageBase,UriKind.Absolute,out var baseUri) ||
            !Uri.TryCreate(r.ImageUrl,UriKind.Absolute,out var imageUri) || imageUri.Scheme!="https" ||
            !string.Equals(imageUri.Host,baseUri.Host,StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Clinic image must be uploaded to this project's Supabase Storage.");
        var expectedPrefix=$"/storage/v1/object/public/clinic-images/{doctor.AuthUserId}/";
        if(!imageUri.AbsolutePath.StartsWith(expectedPrefix,StringComparison.Ordinal))
            throw new ArgumentException("Clinic image must be stored in your own clinic-images folder.");
        clinic.ImageUrl=imageUri.ToString();clinic.UpdatedAt=DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
    }

    public async Task<ClinicDiscoveryResponse> Discover(ClinicDiscoveryRequest r,CancellationToken ct)
    {
        if((r.Latitude is null)!=(r.Longitude is null)) throw new ArgumentException("Latitude and longitude must be supplied together.");
        if(r.RadiusKm is <0 or >500) throw new ArgumentException("Radius must be between 0 and 500 km.");
        if(r.MinRating is <0 or >5) throw new ArgumentException("Minimum rating must be between 0 and 5.");
        if(r.MinPrice is <0 || r.MaxPrice is <0 || (r.MinPrice.HasValue && r.MaxPrice.HasValue && r.MinPrice>r.MaxPrice))
            throw new ArgumentException("Invalid price range.");
        var query=db.Clinics.AsNoTracking().Include(c=>c.Doctor).Include(c=>c.Services).Where(c=>c.IsActive && c.Doctor.IsActive);
        if(!string.IsNullOrWhiteSpace(r.Search)) query=query.Where(c=>c.Name.Contains(r.Search)||c.Address.Contains(r.Search)||c.Doctor.FullName.Contains(r.Search));
        if(!string.IsNullOrWhiteSpace(r.Specialty)) query=query.Where(c=>c.Doctor.Specialty.Contains(r.Specialty));
        var clinics=await query.ToListAsync(ct);
        var items=new List<ClinicDiscoveryItem>();
        foreach(var c in clinics)
        {
            var price=c.Services.Where(s=>s.IsActive).Select(s=>(decimal?)s.Price).Min();
            if(r.MinPrice.HasValue && (price is null || price<r.MinPrice) || r.MaxPrice.HasValue && (price is null || price>r.MaxPrice)) continue;
            var rating=await Rating(c.Id,ct);
            if(r.MinRating.HasValue && rating.AverageRating<r.MinRating.Value) continue;
            double? distance=null;
            if(r.Latitude.HasValue && r.Longitude.HasValue && c.Latitude.HasValue && c.Longitude.HasValue)
            {
                distance=Distance(r.Latitude.Value,r.Longitude.Value,c.Latitude.Value,c.Longitude.Value);
                if(r.RadiusKm.HasValue && distance>r.RadiusKm.Value) continue;
            }
            items.Add(new(c.Id,c.Name,c.Address,c.Description,c.PhoneNumber,c.DoctorId,c.Doctor.FullName,c.Doctor.Specialty,price,distance,rating.AverageRating,rating.ReviewCount,c.Latitude,c.Longitude,c.ImageUrl));
        }
        var ordered= r.Latitude.HasValue ? items.OrderBy(x=>x.DistanceKm??double.MaxValue).ToList() : items.OrderByDescending(x=>x.AverageRating).ToList();
        var page=Math.Max(1,r.Page);var size=Math.Clamp(r.PageSize,1,100);
        return new(ordered.Skip((page-1)*size).Take(size).ToList(),ordered.Count,page,size);
    }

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
    // AI assistant - OpenAI-compatible provider configured only on the server.
    public async Task<AiConversationResponse> StartAi(string uid,string? firstMessage,CancellationToken ct)
    {
        var c=new AiConversation{OwnerAuthUserId=uid,Title=string.IsNullOrWhiteSpace(firstMessage)? "New AI conversation":firstMessage.Trim()[..Math.Min(firstMessage.Trim().Length,80)]};
        db.AiConversations.Add(c);await db.SaveChangesAsync(ct);
        if(!string.IsNullOrWhiteSpace(firstMessage)) await SendAi(uid,c.Id,firstMessage,ct);
        return await GetAi(uid,c.Id,ct) ?? throw new KeyNotFoundException();
    }
    public async Task<AiConversationResponse> SendAi(string uid,Guid conversationId,string message,CancellationToken ct)
    {
        var baseUrl=config["Ai:BaseUrl"];var apiKey=config["Ai:ApiKey"];var model=config["Ai:Model"];
        if(string.IsNullOrWhiteSpace(baseUrl)||string.IsNullOrWhiteSpace(apiKey)||string.IsNullOrWhiteSpace(model))
            throw new InvalidOperationException("AI_NOT_CONFIGURED");
        if(string.IsNullOrWhiteSpace(message)||message.Length>4000) throw new ArgumentException("Message must be between 1 and 4000 characters.");
        var conversation=await db.AiConversations.SingleOrDefaultAsync(x=>x.Id==conversationId&&x.OwnerAuthUserId==uid,ct)
            ?? throw new KeyNotFoundException("Conversation not found.");
        db.AiMessages.Add(new AiMessage{ConversationId=conversation.Id,Role="user",Content=message.Trim()});
        await db.SaveChangesAsync(ct);
        var history=await db.AiMessages.Where(x=>x.ConversationId==conversation.Id).OrderByDescending(x=>x.CreatedAt).Take(20).OrderBy(x=>x.CreatedAt)
            .Select(x=>new { role=x.Role,content=x.Content }).ToListAsync(ct);
        var http=clients.CreateClient("ClinicCareAI");http.DefaultRequestHeaders.Authorization=new AuthenticationHeaderValue("Bearer",apiKey);
        var payload=new { model, messages=new object[]{new {role="system",content="You are ClinicCare's health information assistant. Respond in the user's language. Provide general health education only, never diagnose, prescribe, or replace a licensed clinician. For emergencies such as severe chest pain, difficulty breathing, stroke symptoms, or severe bleeding, advise immediate local emergency care. Do not claim access to medical records unless explicitly provided in this conversation."}}.Concat(history.Cast<object>()).ToArray(), temperature=0.3 };
        using var response=await http.PostAsJsonAsync(baseUrl.TrimEnd('/')+"/chat/completions",payload,ct);
        if(!response.IsSuccessStatusCode) throw new AiProviderUnavailableException("The configured AI provider request failed.");
        using var doc=JsonDocument.Parse(await response.Content.ReadAsStringAsync(ct));
        var answer=doc.RootElement.GetProperty("choices")[0].GetProperty("message").GetProperty("content").GetString();
        if(string.IsNullOrWhiteSpace(answer)) throw new AiProviderUnavailableException("The AI provider returned an empty response.");
        db.AiMessages.Add(new AiMessage{ConversationId=conversation.Id,Role="assistant",Content=answer});await db.SaveChangesAsync(ct);
        return await GetAi(uid,conversationId,ct) ?? throw new KeyNotFoundException();
    }
    public async Task<AiConversationResponse?> GetAi(string uid,Guid id,CancellationToken ct)
    {
        var c=await db.AiConversations.AsNoTracking().Include(x=>x.Messages).SingleOrDefaultAsync(x=>x.Id==id&&x.OwnerAuthUserId==uid,ct);
        return c is null?null:new(c.Id,c.Title,c.CreatedAt,c.Messages.OrderBy(m=>m.CreatedAt).Select(m=>new AiMessageResponse(m.Id,m.Role,m.Content,m.CreatedAt)).ToList());
    }
    public async Task<PagedResponse<AiConversationResponse>> AiHistory(string uid,PagedRequest q,CancellationToken ct)
    {
        var query=db.AiConversations.AsNoTracking().Where(x=>x.OwnerAuthUserId==uid);
        var total=await query.CountAsync(ct);var page=Math.Max(1,q.Page);var size=Math.Clamp(q.PageSize,1,100);
        var rows=await query.OrderByDescending(x=>x.CreatedAt).Skip((page-1)*size).Take(size).Select(x=>x.Id).ToListAsync(ct);
        var items=new List<AiConversationResponse>();
        foreach(var id in rows){var item=await GetAi(uid,id,ct);if(item is not null)items.Add(item);}
        return new(items,total,page,size);
    }
}
public sealed class AiProviderUnavailableException(string message) : Exception(message) { }
