using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
using Npgsql;
namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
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


}
