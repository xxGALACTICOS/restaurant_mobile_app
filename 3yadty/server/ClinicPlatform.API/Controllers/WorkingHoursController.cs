using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Clinics;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/clinics/{clinicId:guid}/working-hours")]
public class WorkingHoursController(IWorkingHoursService service):ControllerBase
{
 [HttpGet] public async Task<IActionResult> All(Guid clinicId,CancellationToken ct)=>Ok(await service.GetAllAsync(clinicId,ct));
 [HttpPut] public async Task<IActionResult> Replace(Guid clinicId,IReadOnlyList<WorkingHourRequest> request,CancellationToken ct)=>Ok(await service.ReplaceAsync(clinicId,request,UserId(),ct));
 [HttpPut("{workingHourId:guid}")] public async Task<IActionResult> Update(Guid clinicId,Guid workingHourId,WorkingHourRequest request,CancellationToken ct){var x=await service.UpdateAsync(clinicId,workingHourId,request,UserId(),ct);return x is null?NotFound():Ok(x);}
 [HttpDelete("{workingHourId:guid}")] public async Task<IActionResult> Delete(Guid clinicId,Guid workingHourId,CancellationToken ct)=>await service.DeleteAsync(clinicId,workingHourId,UserId(),ct)?NoContent():NotFound();
 private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}