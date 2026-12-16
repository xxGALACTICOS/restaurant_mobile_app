using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Subscriptions;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/subscriptions")]
public class SubscriptionsController(ISubscriptionService service):ControllerBase
{
 [HttpGet("plans")] public async Task<IActionResult> Plans(CancellationToken ct)=>Ok(await service.GetPlansAsync(ct));
 [HttpGet("plans/{planId:guid}")] public async Task<IActionResult> Plan(Guid planId,CancellationToken ct){var x=await service.GetPlanAsync(planId,ct);return x is null?NotFound():Ok(x);}
 [Authorize(Policy = "AdminOnly"), HttpPost("plans")] public async Task<IActionResult> CreatePlan(CreateSubscriptionPlanRequest request,CancellationToken ct)=>Ok(await service.CreatePlanAsync(request,ct));
 [Authorize(Policy = "AdminOnly"), HttpPut("plans/{planId:guid}")] public async Task<IActionResult> UpdatePlan(Guid planId,UpdateSubscriptionPlanRequest request,CancellationToken ct){var x=await service.UpdatePlanAsync(planId,request,ct);return x is null?NotFound():Ok(x);}
 [HttpGet("clinic/current")] public async Task<IActionResult> Current(CancellationToken ct){var x=await service.GetCurrentClinicSubscriptionAsync(UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPost("clinic/subscribe")] public async Task<IActionResult> Subscribe(SubscribeClinicRequest request,CancellationToken ct)=>Ok(await service.SubscribeClinicAsync(request,UserId(),ct));
 [HttpPost("clinic/cancel")] public async Task<IActionResult> Cancel(CancellationToken ct)=>await service.CancelClinicSubscriptionAsync(UserId(),ct)?NoContent():NotFound();
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}