using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    private static readonly JsonSerializerOptions AiJsonOptions = new(JsonSerializerDefaults.Web)
    {
        PropertyNameCaseInsensitive = true
    };

    private async Task<object> SavePendingAiAction(
        string uid, Guid conversationId, string assistantType, object action, CancellationToken ct)
    {
        var conversation = await db.AiConversations.SingleOrDefaultAsync(x =>
            x.Id == conversationId && x.OwnerAuthUserId == uid && x.AssistantType == assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");

        var expiresAt = DateTimeOffset.UtcNow.AddMinutes(5);
        var pending = JsonSerializer.Serialize(action, AiJsonOptions);
        conversation.PendingActionJson = pending;
        conversation.PendingActionExpiresAt = expiresAt;
        await db.SaveChangesAsync(ct);

        return new
        {
            status = "confirmation_required",
            action = JsonDocument.Parse(pending).RootElement.Clone(),
            expiresAt,
            confirmationEndpoint = $"/api/{(assistantType == "Patient" ? "patient" : "clinic")}-ai/conversations/{conversationId}/actions/confirm",
            message = "No change has been made. Explicit confirmation is required."
        };
    }

    public async Task<AiConversationResponse> ConfirmAiAction(
        string uid, Guid conversationId, string assistantType, CancellationToken ct)
    {
        var conversation = await db.AiConversations.AsNoTracking().SingleOrDefaultAsync(x =>
            x.Id == conversationId && x.OwnerAuthUserId == uid && x.AssistantType == assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");

        var pendingJson = conversation.PendingActionJson;
        if (string.IsNullOrWhiteSpace(pendingJson) ||
            conversation.PendingActionExpiresAt is null ||
            conversation.PendingActionExpiresAt <= DateTimeOffset.UtcNow)
            throw new InvalidOperationException("There is no valid pending action to confirm.");

        var claimed = await db.AiConversations
            .Where(x => x.Id == conversationId && x.OwnerAuthUserId == uid &&
                        x.AssistantType == assistantType && x.PendingActionJson == pendingJson &&
                        x.PendingActionExpiresAt > DateTimeOffset.UtcNow)
            .ExecuteUpdateAsync(setters => setters
                .SetProperty(x => x.PendingActionJson, (string?)null)
                .SetProperty(x => x.PendingActionExpiresAt, (DateTimeOffset?)null), ct);

        if (claimed != 1)
            throw new InvalidOperationException("This action was already confirmed, rejected, or expired.");

        using var document = JsonDocument.Parse(pendingJson);
        var root = document.RootElement;
        var type = root.GetProperty("type").GetString();

        switch (type)
        {
            case "PatientBooking":
            {
                if (assistantType != "Patient") throw new UnauthorizedAccessException();
                var request = JsonSerializer.Deserialize<CreateAppointmentRequest>(pendingJson, AiJsonOptions)
                    ?? throw new InvalidOperationException("Invalid booking proposal.");
                await appointmentService.CreateAsync(request, uid, ct);
                break;
            }
            case "PatientCancel":
            {
                if (assistantType != "Patient") throw new UnauthorizedAccessException();
                var id = root.GetProperty("appointmentId").GetGuid();
                var result = await appointmentService.CancelAsync(id, uid, ct);
                if (result is null) throw new KeyNotFoundException("Appointment not found for this patient.");
                break;
            }
            case "ClinicManualBooking":
            {
                if (assistantType != "Clinic") throw new UnauthorizedAccessException();
                var request = JsonSerializer.Deserialize<CreateManualAppointmentRequest>(pendingJson, AiJsonOptions)
                    ?? throw new InvalidOperationException("Invalid manual booking proposal.");
                await appointmentService.CreateManualAsync(request, uid, ct);
                break;
            }
            default:
                throw new InvalidOperationException("Unsupported pending AI action.");
        }

        db.AiMessages.Add(new ClinicPlatform.Domain.Entities.AiMessage
        {
            ConversationId = conversationId,
            Role = "system",
            Content = "The user explicitly confirmed the proposed action and it was executed."
        });
        await db.SaveChangesAsync(ct);

        return await GetAi(uid, conversationId, assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");
    }

    public async Task<AiConversationResponse> RejectAiAction(
        string uid, Guid conversationId, string assistantType, CancellationToken ct)
    {
        var conversation = await db.AiConversations.SingleOrDefaultAsync(x =>
            x.Id == conversationId && x.OwnerAuthUserId == uid && x.AssistantType == assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");

        var pendingJson = conversation.PendingActionJson;
        if (string.IsNullOrWhiteSpace(pendingJson))
            throw new InvalidOperationException("There is no pending action to reject.");

        var rejected = await db.AiConversations
            .Where(x => x.Id == conversationId && x.OwnerAuthUserId == uid &&
                        x.AssistantType == assistantType && x.PendingActionJson == pendingJson)
            .ExecuteUpdateAsync(setters => setters
                .SetProperty(x => x.PendingActionJson, (string?)null)
                .SetProperty(x => x.PendingActionExpiresAt, (DateTimeOffset?)null), ct);

        if (rejected != 1)
            throw new InvalidOperationException("This action is no longer pending.");

        db.AiMessages.Add(new ClinicPlatform.Domain.Entities.AiMessage
        {
            ConversationId = conversationId,
            Role = "system",
            Content = "The user rejected the proposed action. No change was made."
        });
        await db.SaveChangesAsync(ct);

        return await GetAi(uid, conversationId, assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");
    }
}