using System.Security.Claims;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Infrastructure.Services;
using ClinicPlatform.Application.Interfaces;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;

namespace ClinicPlatform.API.Controllers;

[ApiController]
public abstract class ClinicCareControllerBase : ControllerBase
{
    protected string UserId() => User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier) ?? throw new UnauthorizedAccessException();
}

[Route("api/doctor-dashboard")]
public sealed class DoctorDashboardController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpGet] public async Task<IActionResult> Get([FromQuery] DateOnly? date,CancellationToken ct)=>Ok(await service.Dashboard(UserId(),date,ct));
}

[Route("api/queue")]
public sealed class QueueController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpPost("check-in")] public async Task<IActionResult> CheckIn(QueueCheckInRequest r,CancellationToken ct)=>Ok(await service.CheckIn(UserId(),r,ct));
    [HttpGet("my-ticket/{appointmentId:guid}")] public async Task<IActionResult> MyTicket(Guid appointmentId,CancellationToken ct){var x=await service.PatientTicket(UserId(),appointmentId,ct);return x is null?NotFound():Ok(x);}
    [HttpGet("clinic")] public async Task<IActionResult> Board([FromQuery] DateOnly? date,CancellationToken ct)=>Ok(await service.QueueBoard(UserId(),date,ct));
    [HttpPost("call-next")] public async Task<IActionResult> CallNext(CancellationToken ct)=>Ok(await service.CallNext(UserId(),ct));
    [HttpPost("{ticketId:guid}/{action}")] public async Task<IActionResult> Command(Guid ticketId,string action,CancellationToken ct)
    {
        if(action is not ("call" or "recall" or "start" or "complete" or "no-show")) return BadRequest(new {message="Unsupported queue action."});
        return Ok(await service.QueueCommand(UserId(),ticketId,action,ct));
    }
}

[Route("api/reviews")]
public sealed class ReviewsController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpPost] public async Task<IActionResult> Create(CreateReviewRequest r,CancellationToken ct)=>Created("",await service.AddReview(UserId(),r,ct));
    [HttpGet("clinic/{clinicId:guid}")] public async Task<IActionResult> List(Guid clinicId,[FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.Reviews(clinicId,q,ct));
    [HttpGet("clinic/{clinicId:guid}/rating")] public async Task<IActionResult> Rating(Guid clinicId,CancellationToken ct)=>Ok(await service.Rating(clinicId,ct));
}

[Route("api/favorites")]
public sealed class FavoritesController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpGet] public async Task<IActionResult> List(CancellationToken ct)=>Ok(await service.Favorites(UserId(),ct));
    [HttpPost("{clinicId:guid}")] public async Task<IActionResult> Add(Guid clinicId,CancellationToken ct)=>Ok(new {isFavorite=await service.Favorite(UserId(),clinicId,true,ct)});
    [HttpDelete("{clinicId:guid}")] public async Task<IActionResult> Remove(Guid clinicId,CancellationToken ct)=>Ok(new {isFavorite=await service.Favorite(UserId(),clinicId,false,ct)});
}

[Route("api/discovery")]
public sealed class DiscoveryController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpGet("clinics")] public async Task<IActionResult> Clinics([FromQuery] ClinicDiscoveryRequest q,CancellationToken ct)=>Ok(await service.Discover(q,ct));
}

[Route("api/clinics/me")]
public sealed class ClinicLocationController(ClinicCareService service,IImageStorageService imageStorage) : ClinicCareControllerBase
{
    [HttpPut("location")] public async Task<IActionResult> UpdateLocation(UpdateClinicLocationRequest r,CancellationToken ct){await service.UpdateLocation(UserId(),r,ct);return NoContent();}
    [HttpPut("image")] public async Task<IActionResult> UpdateImage(UpdateClinicImageRequest r,CancellationToken ct){await service.UpdateClinicImage(UserId(),r,ct);return NoContent();}
    [HttpPost("image"),Consumes("multipart/form-data")] public async Task<IActionResult> UploadImage(IFormFile file,CancellationToken ct){if(file is null)return BadRequest(new {message="Image file is required."});await using var stream=file.OpenReadStream();var uid=UserId();var url=await imageStorage.UploadAsync("clinic-images",uid,stream,file.FileName,file.ContentType,file.Length,ct);await service.UpdateClinicImage(uid,new UpdateClinicImageRequest(url),ct);return Ok(new {imageUrl=url});}
}

[Route("api/clinic-analytics")]
public sealed class ClinicAnalyticsController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpGet] public async Task<IActionResult> Get([FromQuery] DateOnly from,[FromQuery] DateOnly to,CancellationToken ct)
        =>Ok(await service.Analytics(UserId(),from,to,ct));
}

[Route("api/clinic-finance")]
public sealed class ClinicFinanceController(ClinicCareService service) : ClinicCareControllerBase
{
    [HttpPost("expenses")] public async Task<IActionResult> AddExpense(CreateClinicExpenseRequest r,CancellationToken ct)=>Created("",await service.AddExpense(UserId(),r,ct));
    [HttpGet("expenses")] public async Task<IActionResult> Expenses([FromQuery] DateOnly? from,[FromQuery] DateOnly? to,[FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.Expenses(UserId(),from,to,q,ct));
    [HttpPut("expenses/{id:guid}")] public async Task<IActionResult> UpdateExpense(Guid id,UpdateClinicExpenseRequest r,CancellationToken ct){var x=await service.UpdateExpense(UserId(),id,r,ct);return x is null?NotFound():Ok(x);}
    [HttpDelete("expenses/{id:guid}")] public async Task<IActionResult> DeleteExpense(Guid id,CancellationToken ct)=>await service.DeleteExpense(UserId(),id,ct)?NoContent():NotFound();
    [HttpPost("revenue")] public async Task<IActionResult> RecordRevenue(CreateRevenueTransactionRequest r,CancellationToken ct)=>Created("",await service.RecordRevenue(UserId(),r,ct));
    [HttpGet("revenue")] public async Task<IActionResult> Revenue([FromQuery] DateOnly? from,[FromQuery] DateOnly? to,[FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.RevenueTransactions(UserId(),from,to,q,ct));
    [HttpGet("summary")] public async Task<IActionResult> Summary([FromQuery] DateOnly from,[FromQuery] DateOnly to,CancellationToken ct)=>Ok(await service.Finance(UserId(),from,to,ct));
}

[Route("api/ai")]
public sealed class AiAssistantController(ClinicCareService service, IConfiguration config) : ClinicCareControllerBase
{
    private bool Configured => !string.IsNullOrWhiteSpace(config["Ai:BaseUrl"])&&!string.IsNullOrWhiteSpace(config["Ai:ApiKey"])&&!string.IsNullOrWhiteSpace(config["Ai:Model"]);
    [HttpPost("conversations")] public async Task<IActionResult> Start(StartAiConversationRequest r,CancellationToken ct)
    {
        if(!Configured)return StatusCode(503,new {code="ai_not_configured",message="AI assistant is not configured on the server yet."});
        return Ok(await service.StartAi(UserId(),r.Message,ct));
    }
    [HttpPost("conversations/{id:guid}/messages")] public async Task<IActionResult> Send(Guid id,SendAiMessageRequest r,CancellationToken ct)
    {
        if(!Configured)return StatusCode(503,new {code="ai_not_configured",message="AI assistant is not configured on the server yet."});
        return Ok(await service.SendAi(UserId(),id,r.Message,"Patient",ct));
    }
    [HttpGet("conversations")] public async Task<IActionResult> History([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.AiHistory(UserId(),q,ct));
    [HttpGet("conversations/{id:guid}")] public async Task<IActionResult> Get(Guid id,CancellationToken ct){var x=await service.GetAi(UserId(),id,ct);return x is null?NotFound():Ok(x);}
}
