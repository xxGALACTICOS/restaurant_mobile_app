using System.Globalization;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.Infrastructure.Services;

public sealed partial class ClinicCareService
{
    private async Task EnsureAssistantAccessAsync(string uid, string assistantType, CancellationToken ct)
    {
        if (assistantType == "Patient")
        {
            if (!await db.Patients.AnyAsync(x => x.AuthUserId == uid, ct))
                throw new UnauthorizedAccessException("Patient AI is available only to registered patients.");
            return;
        }

        if (assistantType == "Clinic")
        {
            var doctor = await db.Doctors.SingleOrDefaultAsync(
                x => x.AuthUserId == uid && x.IsActive, ct);
            if (doctor is null ||
                !await db.Clinics.AnyAsync(x => x.DoctorId == doctor.Id && x.IsActive, ct))
                throw new UnauthorizedAccessException("Clinic AI is available only to a doctor with an active clinic.");
            return;
        }

        throw new ArgumentException("Assistant type must be Patient or Clinic.");
    }

    public Task<AiConversationResponse> StartAi(string uid, string? firstMessage, CancellationToken ct)
        => StartAi(uid, firstMessage, "Patient", ct);

    public async Task<AiConversationResponse> StartAi(
        string uid, string? firstMessage, string assistantType, CancellationToken ct)
    {
        await EnsureAssistantAccessAsync(uid, assistantType, ct);
        var title = string.IsNullOrWhiteSpace(firstMessage)
            ? "New AI conversation"
            : firstMessage.Trim()[..Math.Min(firstMessage.Trim().Length, 80)];

        var conversation = new AiConversation
        {
            OwnerAuthUserId = uid,
            AssistantType = assistantType,
            Title = title
        };
        db.AiConversations.Add(conversation);
        await db.SaveChangesAsync(ct);

        if (!string.IsNullOrWhiteSpace(firstMessage))
            await SendAi(uid, conversation.Id, firstMessage, assistantType, ct);

        return await GetAi(uid, conversation.Id, assistantType, ct)
            ?? throw new KeyNotFoundException();
    }

    public async Task<AiConversationResponse> SendAi(
        string uid, Guid conversationId, string message, CancellationToken ct)
    {
        var type = await db.AiConversations.AsNoTracking()
            .Where(x => x.Id == conversationId && x.OwnerAuthUserId == uid)
            .Select(x => x.AssistantType)
            .SingleOrDefaultAsync(ct)
            ?? throw new KeyNotFoundException("Conversation not found.");
        return await SendAi(uid, conversationId, message, type, ct);
    }

    public async Task<AiConversationResponse> SendAi(
        string uid, Guid conversationId, string message, string assistantType, CancellationToken ct)
    {
        var baseUrl = config["Ai:BaseUrl"];
        var apiKey = config["Ai:ApiKey"];
        var model = config["Ai:Model"];
        if (string.IsNullOrWhiteSpace(baseUrl) ||
            string.IsNullOrWhiteSpace(apiKey) ||
            string.IsNullOrWhiteSpace(model))
            throw new InvalidOperationException("AI_NOT_CONFIGURED");
        if (string.IsNullOrWhiteSpace(message) || message.Length > 4000)
            throw new ArgumentException("Message must be between 1 and 4000 characters.");

        await EnsureAssistantAccessAsync(uid, assistantType, ct);
        var conversation = await db.AiConversations.SingleOrDefaultAsync(
            x => x.Id == conversationId &&
                 x.OwnerAuthUserId == uid &&
                 x.AssistantType == assistantType, ct)
            ?? throw new KeyNotFoundException("Conversation not found.");

        db.AiMessages.Add(new AiMessage
        {
            ConversationId = conversation.Id,
            Role = "user",
            Content = message.Trim()
        });
        await db.SaveChangesAsync(ct);

        var history = await db.AiMessages
            .Where(x => x.ConversationId == conversation.Id)
            .OrderByDescending(x => x.CreatedAt)
            .Take(20)
            .OrderBy(x => x.CreatedAt)
            .Select(x => new { role = x.Role, content = x.Content })
            .ToListAsync(ct);

        var systemPrompt = assistantType == "Patient"
            ? "You are ClinicCare's Patient Assistant. Respond in the user's language. Provide general health education only. Never diagnose, prescribe, or replace a licensed clinician. For emergencies such as severe chest pain, difficulty breathing, stroke symptoms, or severe bleeding, advise immediate local emergency care. Use the supplied tools for actual clinic availability and the authenticated patient's own appointments. Never reveal another patient's information. Do not book or cancel anything; explain that those actions require a separate explicit confirmation."
            : "You are ClinicCare's Clinic Operations Assistant for the authenticated doctor's own active clinic only. Use the supplied tools for the clinic's own analytics, queue summary, and appointment schedule. Do not diagnose patients or prescribe treatment. Never return patient names, phone numbers, or medical information. Never access or infer another clinic's data. Do not change appointments, queue states, or clinic records; operational changes require a separate explicit confirmation.";

        var messages = new List<object>
        {
            new { role = "system", content = systemPrompt }
        };
        messages.AddRange(history.Cast<object>());

        var http = clients.CreateClient("ClinicCareAI");
        http.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", apiKey);
        var tools = GetAiTools(assistantType);
        string? answer = null;

        for (var round = 0; round < 3; round++)
        {
            var payload = new
            {
                model,
                messages = messages.ToArray(),
                temperature = 0.2,
                tools,
                tool_choice = "auto"
            };

            using var response = await http.PostAsJsonAsync(
                baseUrl.TrimEnd('/') + "/chat/completions", payload, ct);
            if (!response.IsSuccessStatusCode)
                throw new AiProviderUnavailableException("The configured AI provider request failed.");

            using var document = JsonDocument.Parse(await response.Content.ReadAsStringAsync(ct));
            var assistantMessage = document.RootElement.GetProperty("choices")[0].GetProperty("message");
            if (!assistantMessage.TryGetProperty("tool_calls", out var calls) ||
                calls.ValueKind != JsonValueKind.Array || calls.GetArrayLength() == 0)
            {
                answer = assistantMessage.TryGetProperty("content", out var content)
                    ? content.GetString()
                    : null;
                break;
            }

            messages.Add(assistantMessage.Clone());
            foreach (var call in calls.EnumerateArray())
            {
                var callId = call.GetProperty("id").GetString()
                    ?? throw new AiProviderUnavailableException("AI tool call is missing its id.");
                var function = call.GetProperty("function");
                var toolName = function.GetProperty("name").GetString()
                    ?? throw new AiProviderUnavailableException("AI tool call is missing its name.");
                using var arguments = JsonDocument.Parse(function.GetProperty("arguments").GetString() ?? "{}");
                var result = await ExecuteAiToolAsync(uid, conversationId, assistantType, toolName, arguments.RootElement, ct);
                messages.Add(new
                {
                    role = "tool",
                    tool_call_id = callId,
                    content = JsonSerializer.Serialize(result)
                });
            }
        }

        if (string.IsNullOrWhiteSpace(answer))
            throw new AiProviderUnavailableException("The AI provider returned no final response after tool execution.");

        db.AiMessages.Add(new AiMessage
        {
            ConversationId = conversation.Id,
            Role = "assistant",
            Content = answer
        });
        await db.SaveChangesAsync(ct);

        return await GetAi(uid, conversationId, assistantType, ct)
            ?? throw new KeyNotFoundException();
    }

    private static object[] GetAiTools(string assistantType)
    {
        if (assistantType == "Patient")
        {
            return
            [
                new { type = "function", function = new { name = "search_clinics", description = "Search active clinics by specialty, name, location, radius, and rating.", parameters = new { type = "object", properties = new { search = new { type = "string" }, specialty = new { type = "string" }, latitude = new { type = "number" }, longitude = new { type = "number" }, radiusKm = new { type = "number" }, minRating = new { type = "number" } }, additionalProperties = false } } },
                new { type = "function", function = new { name = "get_available_slots", description = "Get available appointment slots for a clinic and date.", parameters = new { type = "object", properties = new { clinicId = new { type = "string" }, date = new { type = "string", format = "date" }, serviceId = new { type = "string" }, bookingPeriodId = new { type = "string" } }, required = new[] { "clinicId", "date" }, additionalProperties = false } } },
                new { type = "function", function = new { name = "get_my_appointments", description = "List the authenticated patient's own recent appointments.", parameters = new { type = "object", properties = new { }, additionalProperties = false } } },
                new { type = "function", function = new { name = "propose_booking", description = "Prepare an appointment booking proposal. This does not book; explicit user confirmation is mandatory.", parameters = new { type = "object", properties = new { clinicId = new { type = "string" }, clinicServiceId = new { type = "string" }, startsAt = new { type = "string", format = "date-time" }, bookingPeriodId = new { type = "string" }, date = new { type = "string", format = "date" }, patientNotes = new { type = "string" } }, required = new[] { "clinicId" }, additionalProperties = false } } },
                new { type = "function", function = new { name = "propose_cancel", description = "Prepare cancellation of the authenticated patient's own appointment. This does not cancel; explicit confirmation is mandatory.", parameters = new { type = "object", properties = new { appointmentId = new { type = "string" } }, required = new[] { "appointmentId" }, additionalProperties = false } } }
            ];
        }

        return
        [
            new { type = "function", function = new { name = "get_clinic_analytics", description = "Get aggregate analytics for the authenticated doctor's own clinic.", parameters = new { type = "object", properties = new { from = new { type = "string", format = "date" }, to = new { type = "string", format = "date" } }, required = new[] { "from", "to" }, additionalProperties = false } } },
            new { type = "function", function = new { name = "get_queue_summary", description = "Get the authenticated clinic's queue summary without patient personal data.", parameters = new { type = "object", properties = new { date = new { type = "string", format = "date" } }, additionalProperties = false } } },
            new { type = "function", function = new { name = "get_today_appointments", description = "Get appointment times and statuses for the authenticated clinic without patient personal data.", parameters = new { type = "object", properties = new { date = new { type = "string", format = "date" } }, additionalProperties = false } } },
            new { type = "function", function = new { name = "propose_manual_booking", description = "Prepare a manual booking for the authenticated doctor's clinic. This does not create it; explicit doctor confirmation is mandatory.", parameters = new { type = "object", properties = new { patientName = new { type = "string" }, patientPhone = new { type = "string" }, patientEmail = new { type = "string" }, clinicServiceId = new { type = "string" }, startsAt = new { type = "string", format = "date-time" }, bookingPeriodId = new { type = "string" }, date = new { type = "string", format = "date" }, patientNotes = new { type = "string" } }, required = new[] { "patientName", "patientPhone" }, additionalProperties = false } } }
        ];
    }
    private async Task<object> ExecuteAiToolAsync(
        string uid, Guid conversationId, string assistantType, string toolName, JsonElement args, CancellationToken ct)
    {
        if (assistantType == "Patient")
        {
            if (toolName == "search_clinics")
            {
                var latitude = ReadNullableDouble(args, "latitude");
                var longitude = ReadNullableDouble(args, "longitude");
                var request = new ClinicDiscoveryRequest(
                    latitude, longitude, ReadNullableDouble(args, "radiusKm"),
                    ReadString(args, "search"), ReadString(args, "specialty"),
                    null, null, ReadNullableDouble(args, "minRating"),
                    1, 10, "rating");
                return await Discover(request, ct);
            }

            if (toolName == "get_available_slots")
            {
                var clinicId = ReadGuid(args, "clinicId");
                var date = ReadDate(args, "date");
                var serviceId = ReadNullableGuid(args, "serviceId");
                var periodId = ReadNullableGuid(args, "bookingPeriodId");
                return await appointmentService.GetAvailableSlotsAsync(
                    new AvailableSlotsRequest(clinicId, serviceId, date, null, periodId), ct);
            }

            if (toolName == "get_my_appointments")
            {
                var patient = await db.Patients.SingleAsync(x => x.AuthUserId == uid, ct);
                return await db.Appointments.AsNoTracking()
                    .Where(a => a.PatientId == patient.Id)
                    .OrderByDescending(a => a.StartsAt)
                    .Take(10)
                    .Select(a => new
                    {
                        appointmentId = a.Id,
                        clinic = a.Clinic.Name,
                        startsAt = a.StartsAt,
                        endsAt = a.EndsAt,
                        status = a.Status,
                        queueTicketNumber = db.QueueTickets
                            .Where(q => q.AppointmentId == a.Id)
                            .Select(q => (int?)q.TicketNumber)
                            .FirstOrDefault(),
                        estimatedWaitMinutes = db.QueueTickets
                            .Where(q => q.AppointmentId == a.Id)
                            .Select(q => (int?)q.EstimatedWaitMinutes)
                            .FirstOrDefault()
                    })
                    .ToListAsync(ct);
            }
        }
            if (toolName == "propose_booking")
            {
                var clinicId = ReadGuid(args, "clinicId");
                if (!await db.Clinics.AnyAsync(x => x.Id == clinicId && x.IsActive, ct))
                    throw new KeyNotFoundException("Clinic not found or inactive.");
                return await SavePendingAiAction(uid, conversationId, assistantType, new
                {
                    type = "PatientBooking",
                    clinicId,
                    clinicServiceId = ReadNullableGuid(args, "clinicServiceId"),
                    startsAt = ReadString(args, "startsAt"),
                    bookingPeriodId = ReadNullableGuid(args, "bookingPeriodId"),
                    date = ReadOptionalDate(args, "date"),
                    patientNotes = ReadString(args, "patientNotes")
                }, ct);
            }

            if (toolName == "propose_cancel")
            {
                var appointmentId = ReadGuid(args, "appointmentId");
                var patientId = await db.Patients.Where(x => x.AuthUserId == uid).Select(x => x.Id).SingleAsync(ct);
                var owned = await db.Appointments.AnyAsync(x => x.Id == appointmentId && x.PatientId == patientId &&
                    x.Status != "Cancelled" && x.Status != "Completed" && x.Status != "Rejected" && x.Status != "NoShow", ct);
                if (!owned) throw new KeyNotFoundException("Active appointment not found for this patient.");
                return await SavePendingAiAction(uid, conversationId, assistantType,
                    new { type = "PatientCancel", appointmentId }, ct);
            }
        else if (assistantType == "Clinic")
        {
            if (toolName == "get_clinic_analytics")
            {
                var from = ReadDate(args, "from");
                var to = ReadDate(args, "to");
                return await Analytics(uid, from, to, ct);
            }

            if (toolName == "get_queue_summary")
            {
                var clinic = await OwnedClinic(uid, ct);
                var date = ReadOptionalDate(args, "date") ?? Today;
                var tickets = await db.QueueTickets.AsNoTracking()
                    .Where(q => q.ClinicId == clinic.Id && q.QueueDate == date)
                    .Select(q => new { q.TicketNumber, q.Status, q.EstimatedWaitMinutes })
                    .ToListAsync(ct);
                return new
                {
                    clinicId = clinic.Id,
                    queueDate = date,
                    waitingCount = tickets.Count(x => x.Status is "Booked" or "Waiting" or "Called"),
                    inConsultationCount = tickets.Count(x => x.Status == "InConsultation"),
                    completedCount = tickets.Count(x => x.Status == "Completed"),
                    currentTicketNumber = tickets.Where(x => x.Status is "Called" or "InConsultation")
                        .OrderBy(x => x.TicketNumber).Select(x => (int?)x.TicketNumber).FirstOrDefault(),
                    estimatedWaitMinutes = tickets.Where(x => x.Status is "Booked" or "Waiting" or "Called")
                        .Select(x => x.EstimatedWaitMinutes).DefaultIfEmpty(0).First()
                };
            }

            if (toolName == "get_today_appointments")
            {
                var clinic = await OwnedClinic(uid, ct);
                var date = ReadOptionalDate(args, "date") ?? Today;
                var startLocal = date.ToDateTime(TimeOnly.MinValue);
                var endLocal = date.AddDays(1).ToDateTime(TimeOnly.MinValue);
                var startUtc = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(startLocal, Cairo), TimeSpan.Zero);
                var endUtc = new DateTimeOffset(TimeZoneInfo.ConvertTimeToUtc(endLocal, Cairo), TimeSpan.Zero);
                return await db.Appointments.AsNoTracking()
                    .Where(a => a.ClinicId == clinic.Id && a.StartsAt >= startUtc && a.StartsAt < endUtc)
                    .OrderBy(a => a.StartsAt)
                    .Select(a => new
                    {
                        appointmentId = a.Id,
                        startsAt = a.StartsAt,
                        status = a.Status,
                        bookingSource = a.BookingSource,
                        serviceName = a.ClinicService != null ? a.ClinicService.Name : null,
                        queueTicketNumber = db.QueueTickets
                            .Where(q => q.AppointmentId == a.Id)
                            .Select(q => (int?)q.TicketNumber)
                            .FirstOrDefault()
                    })
                    .ToListAsync(ct);
            }
        }

            if (toolName == "propose_manual_booking")
            {
                var clinic = await OwnedClinic(uid, ct);
                var patientName = ReadString(args, "patientName");
                var patientPhone = ReadString(args, "patientPhone");
                if (string.IsNullOrWhiteSpace(patientName) || string.IsNullOrWhiteSpace(patientPhone))
                    throw new ArgumentException("Patient name and phone are required for a manual booking.");
                return await SavePendingAiAction(uid, conversationId, assistantType, new
                {
                    type = "ClinicManualBooking",
                    clinicId = clinic.Id,
                    patientName,
                    patientPhone,
                    patientEmail = ReadString(args, "patientEmail"),
                    clinicServiceId = ReadNullableGuid(args, "clinicServiceId"),
                    startsAt = ReadString(args, "startsAt"),
                    bookingPeriodId = ReadNullableGuid(args, "bookingPeriodId"),
                    date = ReadOptionalDate(args, "date"),
                    patientNotes = ReadString(args, "patientNotes")
                }, ct);
            }
        throw new ArgumentException("The requested AI tool is not available for this assistant.");
    }

    private static string? ReadString(JsonElement args, string name) =>
        args.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.String
            ? value.GetString()
            : null;

    private static double? ReadNullableDouble(JsonElement args, string name) =>
        args.TryGetProperty(name, out var value) && value.ValueKind == JsonValueKind.Number
            ? value.GetDouble()
            : null;

    private static Guid ReadGuid(JsonElement args, string name) =>
        Guid.TryParse(ReadString(args, name), out var value)
            ? value
            : throw new ArgumentException($"AI tool argument '{name}' must be a valid UUID.");

    private static Guid? ReadNullableGuid(JsonElement args, string name) =>
        Guid.TryParse(ReadString(args, name), out var value) ? value : null;

    private static DateOnly ReadDate(JsonElement args, string name) =>
        DateOnly.TryParse(ReadString(args, name), CultureInfo.InvariantCulture, DateTimeStyles.None, out var value)
            ? value
            : throw new ArgumentException($"AI tool argument '{name}' must be an ISO date.");

    private static DateOnly? ReadOptionalDate(JsonElement args, string name) =>
        DateOnly.TryParse(ReadString(args, name), CultureInfo.InvariantCulture, DateTimeStyles.None, out var value)
            ? value
            : null;

    public Task<AiConversationResponse?> GetAi(string uid, Guid id, CancellationToken ct)
        => GetAi(uid, id, "Patient", ct);

    public async Task<AiConversationResponse?> GetAi(
        string uid, Guid id, string assistantType, CancellationToken ct)
    {
        var conversation = await db.AiConversations.AsNoTracking()
            .Include(x => x.Messages)
            .SingleOrDefaultAsync(x =>
                x.Id == id &&
                x.OwnerAuthUserId == uid &&
                x.AssistantType == assistantType, ct);

        return conversation is null
            ? null
            : new AiConversationResponse(
                conversation.Id,
                conversation.Title,
                conversation.CreatedAt,
                conversation.Messages.OrderBy(m => m.CreatedAt)
                    .Select(m => new AiMessageResponse(m.Id, m.Role, m.Content, m.CreatedAt))
                    .ToList(),
                conversation.AssistantType,
                conversation.PendingActionJson,
                conversation.PendingActionExpiresAt);
    }

    public Task<PagedResponse<AiConversationResponse>> AiHistory(
        string uid, PagedRequest query, CancellationToken ct)
        => AiHistory(uid, query, "Patient", ct);

    public async Task<PagedResponse<AiConversationResponse>> AiHistory(
        string uid, PagedRequest query, string assistantType, CancellationToken ct)
    {
        await EnsureAssistantAccessAsync(uid, assistantType, ct);
        var conversations = db.AiConversations.AsNoTracking()
            .Where(x => x.OwnerAuthUserId == uid && x.AssistantType == assistantType);
        var total = await conversations.CountAsync(ct);
        var page = Math.Max(1, query.Page);
        var size = Math.Clamp(query.PageSize, 1, 100);
        var ids = await conversations.OrderByDescending(x => x.CreatedAt)
            .Skip((page - 1) * size).Take(size).Select(x => x.Id).ToListAsync(ct);

        var items = new List<AiConversationResponse>();
        foreach (var id in ids)
        {
            var item = await GetAi(uid, id, assistantType, ct);
            if (item is not null) items.Add(item);
        }
        return new PagedResponse<AiConversationResponse>(items, total, page, size);
    }
}

public sealed class AiProviderUnavailableException(string message) : Exception(message) { }
