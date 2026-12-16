using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.MedicalRecords;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/medical-records")]
public class MedicalRecordsController(IMedicalRecordService service):ControllerBase
{
 [HttpGet("patients/{patientId:guid}")] public async Task<IActionResult> PatientRecords(Guid patientId,[FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetPatientRecordsAsync(patientId,UserId(),q,ct));
 [HttpGet("{recordId:guid}")] public async Task<IActionResult> Get(Guid recordId,CancellationToken ct){var x=await service.GetByIdAsync(recordId,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPost] public async Task<IActionResult> Create(CreateMedicalRecordRequest request,CancellationToken ct)=>Ok(await service.CreateAsync(request,UserId(),ct));
 [HttpPut("{recordId:guid}")] public async Task<IActionResult> Update(Guid recordId,UpdateMedicalRecordRequest request,CancellationToken ct){var x=await service.UpdateAsync(recordId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}