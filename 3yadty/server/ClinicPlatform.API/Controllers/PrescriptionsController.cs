using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Prescriptions;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/prescriptions")]
public class PrescriptionsController(IPrescriptionService service):ControllerBase
{
 [HttpGet("patients/{patientId:guid}")] public async Task<IActionResult> PatientPrescriptions(Guid patientId,[FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetPatientPrescriptionsAsync(patientId,UserId(),q,ct));
 [HttpGet("{prescriptionId:guid}")] public async Task<IActionResult> Get(Guid prescriptionId,CancellationToken ct){var x=await service.GetByIdAsync(prescriptionId,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPost] public async Task<IActionResult> Create(CreatePrescriptionRequest request,CancellationToken ct)=>Ok(await service.CreateAsync(request,UserId(),ct));
 [HttpPut("{prescriptionId:guid}")] public async Task<IActionResult> Update(Guid prescriptionId,UpdatePrescriptionRequest request,CancellationToken ct){var x=await service.UpdateAsync(prescriptionId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPatch("{prescriptionId:guid}/deactivate")] public async Task<IActionResult> Deactivate(Guid prescriptionId,CancellationToken ct)=>await service.DeactivateAsync(prescriptionId,UserId(),ct)?NoContent():NotFound();
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}