namespace ClinicPlatform.Domain.Entities;

public class PushDevice : BaseEntity
{
    public string AuthUserId { get; set; } = string.Empty;
    public string Token { get; set; } = string.Empty;
    public string Platform { get; set; } = "Android";
    public string? DeviceId { get; set; }
    public bool IsActive { get; set; } = true;
    public DateTimeOffset LastSeenAt { get; set; } = DateTimeOffset.UtcNow;
}