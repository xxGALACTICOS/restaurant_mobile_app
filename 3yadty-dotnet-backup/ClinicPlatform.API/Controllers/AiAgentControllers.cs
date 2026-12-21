using System.Security.Claims;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.AspNetCore.Mvc;

namespace ClinicPlatform.API.Controllers;

[Route("api/patient-ai")]
public sealed class PatientAiController(ClinicCareService service, IConfiguration config) : ClinicCareControllerBase
{
    private bool Configured =>
        !string.IsNullOrWhiteSpace(config["Ai:BaseUrl"]) &&
        !string.IsNullOrWhiteSpace(config["Ai:ApiKey"]) &&
        !string.IsNullOrWhiteSpace(config["Ai:Model"]);

    [HttpPost("conversations")]
    public async Task<IActionResult> Start(StartAiConversationRequest request, CancellationToken ct)
    {
        if (!Configured) return StatusCode(503, new { code = "ai_not_configured", message = "AI assistant is not configured on the server yet." });
        return Ok(await service.StartAi(UserId(), request.Message, "Patient", ct));
    }

    [HttpPost("conversations/{id:guid}/messages")]
    public async Task<IActionResult> Send(Guid id, SendAiMessageRequest request, CancellationToken ct)
    {
        if (!Configured) return StatusCode(503, new { code = "ai_not_configured", message = "AI assistant is not configured on the server yet." });
        return Ok(await service.SendAi(UserId(), id, request.Message, "Patient", ct));
    }

    [HttpPost("conversations/{id:guid}/actions/confirm")]
    public async Task<IActionResult> ConfirmAction(Guid id, CancellationToken ct)
        => Ok(await service.ConfirmAiAction(UserId(), id, "Patient", ct));

    [HttpPost("conversations/{id:guid}/actions/reject")]
    public async Task<IActionResult> RejectAction(Guid id, CancellationToken ct)
        => Ok(await service.RejectAiAction(UserId(), id, "Patient", ct));
    [HttpGet("conversations")]
    public async Task<IActionResult> History([FromQuery] PagedRequest query, CancellationToken ct)
        => Ok(await service.AiHistory(UserId(), query, "Patient", ct));

    [HttpGet("conversations/{id:guid}")]
    public async Task<IActionResult> Get(Guid id, CancellationToken ct)
    {
        var result = await service.GetAi(UserId(), id, "Patient", ct);
        return result is null ? NotFound() : Ok(result);
    }
}

[Route("api/clinic-ai")]
public sealed class ClinicAiController(ClinicCareService service, IConfiguration config) : ClinicCareControllerBase
{
    private bool Configured =>
        !string.IsNullOrWhiteSpace(config["Ai:BaseUrl"]) &&
        !string.IsNullOrWhiteSpace(config["Ai:ApiKey"]) &&
        !string.IsNullOrWhiteSpace(config["Ai:Model"]);

    [HttpPost("conversations")]
    public async Task<IActionResult> Start(StartAiConversationRequest request, CancellationToken ct)
    {
        if (!Configured) return StatusCode(503, new { code = "ai_not_configured", message = "AI assistant is not configured on the server yet." });
        return Ok(await service.StartAi(UserId(), request.Message, "Clinic", ct));
    }

    [HttpPost("conversations/{id:guid}/messages")]
    public async Task<IActionResult> Send(Guid id, SendAiMessageRequest request, CancellationToken ct)
    {
        if (!Configured) return StatusCode(503, new { code = "ai_not_configured", message = "AI assistant is not configured on the server yet." });
        return Ok(await service.SendAi(UserId(), id, request.Message, "Clinic", ct));
    }


    [HttpPost("conversations/{id:guid}/actions/confirm")]
    public async Task<IActionResult> ConfirmAction(Guid id, CancellationToken ct)
        => Ok(await service.ConfirmAiAction(UserId(), id, "Clinic", ct));

    [HttpPost("conversations/{id:guid}/actions/reject")]
    public async Task<IActionResult> RejectAction(Guid id, CancellationToken ct)
        => Ok(await service.RejectAiAction(UserId(), id, "Clinic", ct));
    [HttpGet("conversations")]
    public async Task<IActionResult> History([FromQuery] PagedRequest query, CancellationToken ct)
        => Ok(await service.AiHistory(UserId(), query, "Clinic", ct));

    [HttpGet("conversations/{id:guid}")]
    public async Task<IActionResult> Get(Guid id, CancellationToken ct)
    {
        var result = await service.GetAi(UserId(), id, "Clinic", ct);
        return result is null ? NotFound() : Ok(result);
    }
}
