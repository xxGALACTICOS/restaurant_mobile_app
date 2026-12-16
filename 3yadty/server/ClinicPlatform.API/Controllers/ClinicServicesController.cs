using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Clinics;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/clinics/{clinicId:guid}/services")]
public class ClinicServicesController(IClinicServicesService service):ControllerBase
{
 [HttpGet] public async Task<IActionResult> All(Guid clinicId,CancellationToken ct)=>Ok(await service.GetAllAsync(clinicId,ct));
 [HttpGet("{serviceId:guid}")] public async Task<IActionResult> Get(Guid clinicId,Guid serviceId,CancellationToken ct){var x=await service.GetByIdAsync(clinicId,serviceId,ct);return x is null?NotFound():Ok(x);}
 [HttpPost] public async Task<IActionResult> Create(Guid clinicId,CreateClinicServiceRequest request,CancellationToken ct)=>Ok(await service.CreateAsync(clinicId,request,UserId(),ct));
 [HttpPut("{serviceId:guid}")] public async Task<IActionResult> Update(Guid clinicId,Guid serviceId,UpdateClinicServiceRequest request,CancellationToken ct){var x=await service.UpdateAsync(clinicId,serviceId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpPatch("{serviceId:guid}/status")] public async Task<IActionResult> Status(Guid clinicId,Guid serviceId,UpdateStatusRequest request,CancellationToken ct){var x=await service.SetStatusAsync(clinicId,serviceId,request.IsActive,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpDelete("{serviceId:guid}")] public async Task<IActionResult> Delete(Guid clinicId,Guid serviceId,CancellationToken ct)=>await service.DeleteAsync(clinicId,serviceId,UserId(),ct)?NoContent():NotFound();
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}