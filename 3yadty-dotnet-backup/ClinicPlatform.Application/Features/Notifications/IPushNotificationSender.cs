namespace ClinicPlatform.Application.Features.Notifications;

public interface IPushNotificationSender
{
    Task SendAsync(
        string userId,
        string title,
        string body,
        CancellationToken ct,
        IReadOnlyDictionary<string, string>? data = null);
}
