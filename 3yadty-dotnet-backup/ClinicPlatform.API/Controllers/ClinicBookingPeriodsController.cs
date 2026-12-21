using System.Security.Claims;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Clinics;
using Microsoft.AspNetCore.Mvc;

namespace ClinicPlatform.API.Controllers;

[ApiController, Route("api/clinics/{clinicId:guid}/booking-periods")]
public sealed class ClinicBookingPeriodsController(IClinicBookingPeriodService service) : ControllerBase
{
    [HttpGet]
    public async Task<IActionResult> Get(Guid clinicId, [FromQuery] DayOfWeek? dayOfWeek, CancellationToken ct)
        => Ok(await service.GetAllAsync(clinicId, dayOfWeek, ct));

    [HttpPost]
    public async Task<IActionResult> Create(Guid clinicId, BookingPeriodRequest request, CancellationToken ct)
        => Created("", await service.CreateAsync(clinicId, request, UserId(), ct));

    [HttpPut("{periodId:guid}")]
    public async Task<IActionResult> Update(Guid clinicId, Guid periodId, BookingPeriodRequest request, CancellationToken ct)
    {
        var result = await service.UpdateAsync(clinicId, periodId, request, UserId(), ct);
        return result is null ? NotFound() : Ok(result);
    }

    [HttpDelete("{periodId:guid}")]
    public async Task<IActionResult> Delete(Guid clinicId, Guid periodId, CancellationToken ct)
        => await service.DeleteAsync(clinicId, periodId, UserId(), ct) ? NoContent() : NotFound();

    private string UserId() =>
        User.FindFirstValue("sub") ??
        User.FindFirstValue(ClaimTypes.NameIdentifier) ??
        throw new UnauthorizedAccessException();
}
