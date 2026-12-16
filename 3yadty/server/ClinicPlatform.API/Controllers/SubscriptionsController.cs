using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Subscriptions;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/subscriptions")]
public class SubscriptionsController(ISubscriptionService service):ControllerBase
{
 [HttpGet("plans")] public async Task<IActionResult> Plans(CancellationToken ct)=>Ok(await service.GetPlansAsync(ct));
 [HttpGet("plans/{planId:guid}")] public async Task<IActionResult> Plan(Guid planId,CancellationToken ct){var x=await service.GetPlanAsync(planId,ct);return x is null?NotFound():Ok(x);}
 [HttpGet("clinic/current")] public async Task<IActionResult> Current(CancellationToken ct){var x=await service.GetCurrentClinicSubscriptionAsync(UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPost("clinic/subscribe")] public IActionResult Subscribe()=>Conflict(new {code="checkout_required",message="Use POST /api/payments/checkout to create a subscription and payment together. This endpoint no longer creates unpaid subscription records."});
 [HttpPost("clinic/cancel")] public async Task<IActionResult> Cancel(CancellationToken ct)=>await service.CancelClinicSubscriptionAsync(UserId(),ct)?NoContent():NotFound();
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}