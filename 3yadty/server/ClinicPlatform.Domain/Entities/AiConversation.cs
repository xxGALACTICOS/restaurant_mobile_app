namespace ClinicPlatform.Domain.Entities;

public class AiConversation : BaseEntity
{
    public string OwnerAuthUserId { get; set; } = string.Empty;
    public string? Title { get; set; }
    public ICollection<AiMessage> Messages { get; set; } = new List<AiMessage>();
}
