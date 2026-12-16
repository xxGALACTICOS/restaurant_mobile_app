using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.API.Controllers;

[ApiController]
[Route("api/health")]
public sealed class HealthController(ClinicPlatformDbContext db) : ControllerBase
{
    // Exposes connectivity only; it does not reveal records or connection details.
    [AllowAnonymous]
    [HttpGet("database")]
    public async Task<IActionResult> Database(CancellationToken ct)
    {
        var canConnect = await db.Database.CanConnectAsync(ct);

        return canConnect
            ? Ok(new { status = "healthy", database = "reachable" })
            : StatusCode(StatusCodes.Status503ServiceUnavailable,
                new { status = "unhealthy", database = "unreachable" });
    }
}
