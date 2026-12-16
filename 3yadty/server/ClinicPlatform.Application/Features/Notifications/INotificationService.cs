using ClinicPlatform.Application.DTOs;
namespace ClinicPlatform.Application.Features.Notifications;
public interface INotificationService
{
    Task<PagedResponse<NotificationResponse>> GetMineAsync(string userId,PagedRequest query,CancellationToken ct);
    Task<UnreadCountResponse> GetUnreadCountAsync(string userId,CancellationToken ct);
    Task<bool> MarkAsReadAsync(Guid id,string userId,CancellationToken ct);
    Task<int> MarkAllAsReadAsync(string userId,CancellationToken ct);
    Task<bool> DeleteAsync(Guid id,string userId,CancellationToken ct);
    Task<PushDeviceResponse> RegisterDeviceAsync(string userId,RegisterPushDeviceRequest request,CancellationToken ct);
    Task<bool> RemoveDeviceAsync(Guid id,string userId,CancellationToken ct);
}
