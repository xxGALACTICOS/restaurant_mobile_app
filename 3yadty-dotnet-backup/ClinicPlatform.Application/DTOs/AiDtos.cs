namespace ClinicPlatform.Application.DTOs;

public sealed record StartAiConversationRequest(string? Message);
public sealed record SendAiMessageRequest(string Message);
public sealed record AiMessageResponse(Guid Id, string Role, string Content, DateTimeOffset CreatedAt);
public sealed record AiConversationResponse(
    Guid Id,
    string? Title,
    DateTimeOffset CreatedAt,
    IReadOnlyList<AiMessageResponse> Messages,
    string AssistantType = "Patient",
    string? PendingActionJson = null,
    DateTimeOffset? PendingActionExpiresAt = null);
