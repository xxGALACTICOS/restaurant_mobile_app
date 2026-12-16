namespace ClinicPlatform.Domain.Entities;

public class Notification : BaseEntity
{
    // Supabase Auth user ID of the recipient.
    public string RecipientAuthUserId { get; set; } = string.Empty;
    public string Title { get; set; } = string.Empty;
    public string Message { get; set; } = string.Empty;
    public string Type { get; set; } = string.Empty;
    public bool IsRead { get; set; }
    public DateTimeOffset? ReadAt { get; set; }
}
