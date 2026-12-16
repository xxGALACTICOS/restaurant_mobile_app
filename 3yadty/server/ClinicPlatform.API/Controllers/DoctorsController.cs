using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Doctors;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/doctors")]
public class DoctorsController(IDoctorService service) : ControllerBase
{
 [HttpGet] public async Task<IActionResult> Search([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.SearchAsync(q,ct));
 [HttpGet("{doctorId:guid}")] public async Task<IActionResult> Get(Guid doctorId,CancellationToken ct){var x=await service.GetByIdAsync(doctorId,ct);return x is null?NotFound():Ok(x);}
 [HttpGet("me")] public async Task<IActionResult> Mine(CancellationToken ct)=>Ok(await service.GetMineAsync(UserId(),ct));
 [HttpPut("me")] public async Task<IActionResult> Update(UpdateDoctorRequest request,CancellationToken ct)=>Ok(await service.UpdateMineAsync(UserId(),request,ct));
 [HttpGet("me/appointments")] public async Task<IActionResult> Appointments([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMyAppointmentsAsync(UserId(),q,ct));
 [HttpGet("me/patients")] public async Task<IActionResult> Patients([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMyPatientsAsync(UserId(),q,ct));
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}