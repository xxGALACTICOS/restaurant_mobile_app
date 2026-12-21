using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Payments;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/payments")]
public class PaymentsController(IPaymentService service):ControllerBase
{
 [HttpPost("checkout")] public async Task<IActionResult> Checkout(CheckoutRequest request,CancellationToken ct)=>Ok(await service.CreateCheckoutAsync(request,UserId(),ct));
 [HttpGet] public async Task<IActionResult> All([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetClinicPaymentsAsync(UserId(),q,ct));
 [HttpGet("{paymentId:guid}")] public async Task<IActionResult> Get(Guid paymentId,CancellationToken ct){var x=await service.GetByIdAsync(paymentId,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPost("webhook/{provider}")] public async Task<IActionResult> Webhook(string provider,[FromHeader(Name="X-Webhook-Signature")] string signature,[FromBody] string payload,CancellationToken ct){await service.HandleWebhookAsync(provider,signature,payload,ct);return Ok();}
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}