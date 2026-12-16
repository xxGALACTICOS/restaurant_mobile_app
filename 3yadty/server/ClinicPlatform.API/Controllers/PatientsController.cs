using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Patients;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/patients")]
public class PatientsController(IPatientService service):ControllerBase
{
 [HttpGet("me")] public async Task<IActionResult> Mine(CancellationToken ct)=>Ok(await service.GetMineAsync(UserId(),ct));
 [HttpPut("me")] public async Task<IActionResult> Update(UpdatePatientRequest request,CancellationToken ct)=>Ok(await service.UpdateMineAsync(UserId(),request,ct));
 [HttpGet("me/appointments")] public async Task<IActionResult> Appointments([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMyAppointmentsAsync(UserId(),q,ct));
 [HttpGet("me/medical-records")] public async Task<IActionResult> Records([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMyMedicalRecordsAsync(UserId(),q,ct));
 [HttpGet("me/prescriptions")] public async Task<IActionResult> Prescriptions([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMyPrescriptionsAsync(UserId(),q,ct));
 [HttpGet("{patientId:guid}")] public async Task<IActionResult> GetForDoctor(Guid patientId,CancellationToken ct){var x=await service.GetForDoctorAsync(patientId,UserId(),ct);return x is null?NotFound():Ok(x);}
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}