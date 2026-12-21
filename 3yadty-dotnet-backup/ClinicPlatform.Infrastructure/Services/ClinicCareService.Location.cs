using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    // Clinic geolocation and discovery
    public async Task UpdateLocation(string uid, UpdateClinicLocationRequest r, CancellationToken ct)
    {
        if (r.Latitude is <-90 or >90 || r.Longitude is <-180 or >180)
            throw new ArgumentException("Invalid latitude or longitude.");
        var clinic = await OwnedClinic(uid, ct);
        clinic.Latitude = r.Latitude;
        clinic.Longitude = r.Longitude;
        clinic.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
    }

    public async Task UpdateClinicImage(string uid, UpdateClinicImageRequest r, CancellationToken ct)
    {
        var doctor = await Doctor(uid, ct);
        var clinic = await db.Clinics.SingleOrDefaultAsync(
            c => c.DoctorId == doctor.Id && c.IsActive, ct)
            ?? throw new KeyNotFoundException("Create and activate your clinic profile first.");

        var storageBase = config["Supabase:Url"];
        if (!Uri.TryCreate(storageBase, UriKind.Absolute, out var baseUri) ||
            !Uri.TryCreate(r.ImageUrl, UriKind.Absolute, out var imageUri) ||
            imageUri.Scheme != "https" ||
            !string.Equals(imageUri.Host, baseUri.Host, StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Clinic image must be uploaded to this project's Supabase Storage.");

        var expectedPrefix = $"/storage/v1/object/public/clinic-images/{doctor.AuthUserId}/";
        if (!imageUri.AbsolutePath.StartsWith(expectedPrefix, StringComparison.Ordinal))
            throw new ArgumentException("Clinic image must be stored in your own clinic-images folder.");

        clinic.ImageUrl = imageUri.ToString();
        clinic.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
    }

    public async Task<ClinicDiscoveryResponse> Discover(ClinicDiscoveryRequest r, CancellationToken ct)
    {
        if ((r.Latitude is null) != (r.Longitude is null))
            throw new ArgumentException("Latitude and longitude must be supplied together.");
        if (r.RadiusKm is <0 or >500 || r.MaxDistanceKm is <0 or >500)
            throw new ArgumentException("Radius and maximum distance must be between 0 and 500 km.");
        if (r.MaxWaitMinutes is <0)
            throw new ArgumentException("Maximum wait cannot be negative.");
        if (r.MaxDistanceKm.HasValue && (!r.Latitude.HasValue || !r.Longitude.HasValue))
            throw new ArgumentException("Latitude and longitude are required when filtering by maximum distance.");
        if (r.MinRating is <0 or >5)
            throw new ArgumentException("Minimum rating must be between 0 and 5.");
        if (r.MinPrice is <0 || r.MaxPrice is <0 ||
            (r.MinPrice.HasValue && r.MaxPrice.HasValue && r.MinPrice > r.MaxPrice))
            throw new ArgumentException("Invalid price range.");

        var query = db.Clinics.AsNoTracking().Include(c => c.Doctor).Include(c => c.Services)
            .Where(c => c.IsActive && c.Doctor.IsActive);
        if (!string.IsNullOrWhiteSpace(r.Search))
            query = query.Where(c => c.Name.Contains(r.Search) || c.Address.Contains(r.Search) ||
                                     c.Doctor.FullName.Contains(r.Search));
        if (!string.IsNullOrWhiteSpace(r.Specialty))
            query = query.Where(c => c.Doctor.Specialty.Contains(r.Specialty));

        var clinics = await query.ToListAsync(ct);
        var items = new List<ClinicDiscoveryItem>();
        foreach (var clinic in clinics)
        {
            var price = clinic.Services.Where(s => s.IsActive).Select(s => (decimal?)s.Price).Min();
            if ((r.MinPrice.HasValue && (price is null || price < r.MinPrice)) ||
                (r.MaxPrice.HasValue && (price is null || price > r.MaxPrice)))
                continue;

            var rating = await Rating(clinic.Id, ct);
            if (r.MinRating.HasValue && rating.AverageRating < r.MinRating.Value)
                continue;

            double? distance = null;
            if (r.Latitude.HasValue && r.Longitude.HasValue &&
                clinic.Latitude.HasValue && clinic.Longitude.HasValue)
            {
                distance = Distance(r.Latitude.Value, r.Longitude.Value,
                    clinic.Latitude.Value, clinic.Longitude.Value);
                if ((r.RadiusKm.HasValue && distance > r.RadiusKm.Value) || (r.MaxDistanceKm.HasValue && distance > r.MaxDistanceKm.Value))
                    continue;
            }

            var localNow = TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow, Cairo);
            var hours = await db.WorkingHours.AsNoTracking()
                .SingleOrDefaultAsync(h => h.ClinicId == clinic.Id && h.DayOfWeek == Today.DayOfWeek, ct);
            var isOpenNow = hours is not null && !hours.IsClosed &&
                TimeOnly.FromDateTime(localNow.DateTime) >= hours.OpensAt &&
                TimeOnly.FromDateTime(localNow.DateTime) < hours.ClosesAt;

            var queue = await db.QueueTickets.AsNoTracking()
                .Where(q => q.ClinicId == clinic.Id && q.QueueDate == Today)
                .Select(q => new { q.TicketNumber, q.Status, q.EstimatedWaitMinutes })
                .ToListAsync(ct);
            var waiting = queue.Where(q => q.Status is "Booked" or "Waiting" or "Called")
                .OrderBy(q => q.TicketNumber).ToList();
            var current = queue.Where(q => q.Status is "Called" or "InConsultation")
                .OrderBy(q => q.TicketNumber).Select(q => (int?)q.TicketNumber).FirstOrDefault();
            var estimatedWait = waiting.FirstOrDefault()?.EstimatedWaitMinutes ?? 0;
            if (r.MaxWaitMinutes.HasValue && estimatedWait > r.MaxWaitMinutes.Value) continue;
            var availableSlots = await appointmentService.GetAvailableSlotsAsync(
                new AvailableSlotsRequest(clinic.Id, null, Today, 30), ct);
            if (r.OpenNow == true && !isOpenNow) continue;
            if (r.AvailableToday == true && availableSlots.Count == 0) continue;

            items.Add(new ClinicDiscoveryItem(
                clinic.Id, clinic.Name, clinic.Address, clinic.Description, clinic.PhoneNumber,
                clinic.DoctorId, clinic.Doctor.FullName, clinic.Doctor.Specialty, price, distance,
                rating.AverageRating, rating.ReviewCount, clinic.Latitude, clinic.Longitude,
                clinic.ImageUrl, waiting.Count, current, estimatedWait, isOpenNow, availableSlots.Count > 0));
        }

        var sort = r.Sort?.Trim().ToLowerInvariant();
        var ordered = sort switch
        {
            "price" => items.OrderBy(x => x.StartingPrice ?? decimal.MaxValue).ToList(),
            "rating" => items.OrderByDescending(x => x.AverageRating).ToList(),
            "waiting" => items.OrderBy(x => x.EstimatedWaitMinutes).ToList(),
            "distance" when r.Latitude.HasValue => items.OrderBy(x => x.DistanceKm ?? double.MaxValue).ToList(),
            _ => r.Latitude.HasValue
                ? items.OrderBy(x => x.DistanceKm ?? double.MaxValue).ToList()
                : items.OrderByDescending(x => x.AverageRating).ToList()
        };

        var page = Math.Max(1, r.Page);
        var size = Math.Clamp(r.PageSize, 1, 100);
        return new ClinicDiscoveryResponse(ordered.Skip((page - 1) * size).Take(size).ToList(),
            ordered.Count, page, size);
    }
}
