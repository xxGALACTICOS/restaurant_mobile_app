using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Clinics;
namespace ClinicPlatform.API.Controllers;
[ApiController, Route("api/clinics")]
public class ClinicsController(IClinicService service) : ControllerBase
{
 [HttpGet] public async Task<IActionResult> Search([FromQuery] PagedRequest q, CancellationToken ct) => Ok(await service.SearchAsync(q, ct));
 [HttpGet("{clinicId:guid}")] public async Task<IActionResult> Get(Guid clinicId, CancellationToken ct) { var x=await service.GetByIdAsync(clinicId,ct); return x is null?NotFound():Ok(x); }
 [HttpPost] public async Task<IActionResult> Create(CreateClinicRequest request, CancellationToken ct) => Ok(await service.CreateAsync(request, UserId(), ct));
 [HttpPut("{clinicId:guid}")] public async Task<IActionResult> Update(Guid clinicId, UpdateClinicRequest request, CancellationToken ct) { var x=await service.UpdateAsync(clinicId,request,UserId(),ct); return x is null?NotFound():Ok(x); }
 [HttpPatch("{clinicId:guid}/status")] public async Task<IActionResult> Status(Guid clinicId, UpdateStatusRequest request, CancellationToken ct) { var x=await service.SetStatusAsync(clinicId,request.IsActive,UserId(),ct); return x is null?NotFound():Ok(x); }
 [HttpGet("{clinicId:guid}/doctors")] public async Task<IActionResult> Doctor(Guid clinicId, CancellationToken ct) { var x=await service.GetDoctorAsync(clinicId,ct); return x is null?NotFound():Ok(x); }
 private string UserId() => User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier) ?? throw new UnauthorizedAccessException();
}