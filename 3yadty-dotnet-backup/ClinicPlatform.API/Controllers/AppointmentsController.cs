using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Appointments;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/appointments")]
public class AppointmentsController(IAppointmentService service):ControllerBase
{
 [HttpGet("available-slots")] public async Task<IActionResult> Slots([FromQuery] AvailableSlotsRequest q,CancellationToken ct)=>Ok(await service.GetAvailableSlotsAsync(q,ct));
 [HttpPost] public async Task<IActionResult> Create(CreateAppointmentRequest request,CancellationToken ct)=>Created("",await service.CreateAsync(request,UserId(),ct));
 [HttpPost("manual")] public async Task<IActionResult> CreateManual(CreateManualAppointmentRequest request,CancellationToken ct)=>Created("",await service.CreateManualAsync(request,UserId(),ct));
 [HttpGet] public async Task<IActionResult> Search([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.SearchAsync(q,UserId(),ct));
 [HttpGet("{appointmentId:guid}")] public async Task<IActionResult> Get(Guid appointmentId,CancellationToken ct){var x=await service.GetByIdAsync(appointmentId,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPut("{appointmentId:guid}/reschedule")] public async Task<IActionResult> Reschedule(Guid appointmentId,RescheduleAppointmentRequest request,CancellationToken ct){var x=await service.RescheduleAsync(appointmentId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPatch("{appointmentId:guid}/cancel")] public async Task<IActionResult> Cancel(Guid appointmentId,CancellationToken ct){var x=await service.CancelAsync(appointmentId,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPatch("{appointmentId:guid}/status")] public async Task<IActionResult> Status(Guid appointmentId,UpdateAppointmentStatusRequest request,CancellationToken ct){var x=await service.UpdateStatusAsync(appointmentId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}