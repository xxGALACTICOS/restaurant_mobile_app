namespace ClinicPlatform.Domain.Entities;

public class AiConversation : BaseEntity
{
    public string OwnerAuthUserId { get; set; } = string.Empty;
    public string AssistantType { get; set; } = "Patient";
    public string? Title { get; set; }
    public string? PendingActionJson { get; set; }
    public DateTimeOffset? PendingActionExpiresAt { get; set; }
    public ICollection<AiMessage> Messages { get; set; } = new List<AiMessage>();
}
