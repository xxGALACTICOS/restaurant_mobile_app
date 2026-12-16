using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class NotificationService(ClinicPlatformDbContext db) : INotificationService
{
    private static NotificationResponse Map(Notification n)=>new(n.Id,n.Title,n.Message,n.Type,n.IsRead,n.CreatedAt);
    private static PushDeviceResponse Map(PushDevice d)=>new(d.Id,d.Platform,d.IsActive,d.LastSeenAt);
    public async Task<PagedResponse<NotificationResponse>> GetMineAsync(string userId,PagedRequest q,CancellationToken ct)
    {
        var x=db.Notifications.AsNoTracking().Where(n=>n.RecipientAuthUserId==userId);
        var total=await x.CountAsync(ct);var pg=Math.Max(1,q.Page);var sz=Math.Clamp(q.PageSize,1,100);
        var rows=await x.OrderByDescending(n=>n.CreatedAt).Skip((pg-1)*sz).Take(sz).ToListAsync(ct);
        return new(rows.Select(Map).ToList(),total,pg,sz);
    }
    public async Task<UnreadCountResponse> GetUnreadCountAsync(string userId,CancellationToken ct)=>new(await db.Notifications.CountAsync(n=>n.RecipientAuthUserId==userId&&!n.IsRead,ct));
    public async Task<bool> MarkAsReadAsync(Guid id,string userId,CancellationToken ct)
    {
        var n=await db.Notifications.SingleOrDefaultAsync(x=>x.Id==id&&x.RecipientAuthUserId==userId,ct);
        if(n is null)return false;n.IsRead=true;n.ReadAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return true;
    }
    public async Task<int> MarkAllAsReadAsync(string userId,CancellationToken ct)
    {
        var rows=await db.Notifications.Where(x=>x.RecipientAuthUserId==userId&&!x.IsRead).ToListAsync(ct);
        foreach(var n in rows){n.IsRead=true;n.ReadAt=DateTimeOffset.UtcNow;}
        await db.SaveChangesAsync(ct);return rows.Count;
    }
    public async Task<bool> DeleteAsync(Guid id,string userId,CancellationToken ct)
    {
        var n=await db.Notifications.SingleOrDefaultAsync(x=>x.Id==id&&x.RecipientAuthUserId==userId,ct);
        if(n is null)return false;db.Notifications.Remove(n);await db.SaveChangesAsync(ct);return true;
    }
    public async Task<PushDeviceResponse> RegisterDeviceAsync(string userId,RegisterPushDeviceRequest r,CancellationToken ct)
    {
        if(string.IsNullOrWhiteSpace(r.Token)||r.Token.Length<20||r.Token.Length>4096) throw new ArgumentException("A valid push token is required.");
        var platform=r.Platform?.Trim();
        if(platform is not ("Android" or "iOS")) throw new ArgumentException("Platform must be Android or iOS.");
        var token=r.Token.Trim();
        var existing=await db.PushDevices.SingleOrDefaultAsync(x=>x.Token==token,ct);
        if(existing is null)
        {
            existing=new PushDevice{AuthUserId=userId,Token=token,Platform=platform,DeviceId=string.IsNullOrWhiteSpace(r.DeviceId)?null:r.DeviceId.Trim()};
            db.PushDevices.Add(existing);
        }
        else
        {
            existing.AuthUserId=userId;existing.Platform=platform;existing.IsActive=true;
            existing.DeviceId=string.IsNullOrWhiteSpace(r.DeviceId)?existing.DeviceId:r.DeviceId.Trim();
            existing.LastSeenAt=DateTimeOffset.UtcNow;existing.UpdatedAt=DateTimeOffset.UtcNow;
        }
        await db.SaveChangesAsync(ct);return Map(existing);
    }
    public async Task<bool> RemoveDeviceAsync(Guid id,string userId,CancellationToken ct)
    {
        var device=await db.PushDevices.SingleOrDefaultAsync(x=>x.Id==id&&x.AuthUserId==userId,ct);
        if(device is null)return false;
        device.IsActive=false;device.UpdatedAt=DateTimeOffset.UtcNow;await db.SaveChangesAsync(ct);return true;
    }
}
