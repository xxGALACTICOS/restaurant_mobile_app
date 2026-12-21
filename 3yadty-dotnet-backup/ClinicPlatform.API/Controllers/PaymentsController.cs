using System.Security.Claims;
using System.Text;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Payments;

namespace ClinicPlatform.API.Controllers;

[ApiController, Route("api/payments")]
public class PaymentsController(IPaymentService service,IConfiguration config):ControllerBase
{
    [HttpPost("checkout")]
    public async Task<IActionResult> Checkout(CheckoutRequest request,CancellationToken ct)
    {
        if(string.IsNullOrWhiteSpace(config["Payments:Provider"])||
           string.IsNullOrWhiteSpace(config["Payments:CheckoutEndpoint"])||
           string.IsNullOrWhiteSpace(config["Payments:ApiKey"]))
            return StatusCode(503,new {code="payment_not_configured",message="Payment provider is not configured on the server."});
        return Ok(await service.CreateCheckoutAsync(request,UserId(),ct));
    }

    [HttpGet]
    public async Task<IActionResult> All([FromQuery] PagedRequest q,CancellationToken ct)
        =>Ok(await service.GetClinicPaymentsAsync(UserId(),q,ct));

    [HttpGet("{paymentId:guid}")]
    public async Task<IActionResult> Get(Guid paymentId,CancellationToken ct)
    {
        var x=await service.GetByIdAsync(paymentId,UserId(),ct);
        return x is null?NotFound():Ok(x);
    }

    // Provider callbacks are anonymous at the JWT layer and authenticated by raw-body HMAC.
    [AllowAnonymous]
    [HttpPost("webhook/{provider}")]
    [Consumes("application/json")]
    public async Task<IActionResult> Webhook(string provider,[FromHeader(Name="X-Webhook-Signature")] string? signature,CancellationToken ct)
    {
        if(string.IsNullOrWhiteSpace(signature)) return Unauthorized(new {message="Missing webhook signature."});
        using var reader=new StreamReader(Request.Body,Encoding.UTF8);
        var payload=await reader.ReadToEndAsync(ct);
        if(string.IsNullOrWhiteSpace(payload)) return BadRequest(new {message="Webhook body is empty."});
        await service.HandleWebhookAsync(provider,signature,payload,ct);
        return Ok(new {received=true});
    }

    private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}
