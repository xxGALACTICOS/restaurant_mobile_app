using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using ClinicPlatform.Infrastructure.Persistence;
namespace ClinicPlatform.API.Controllers;
[ApiController]
[Route("api/admin/doctors")]
[Authorize(Policy = "AdminOnly")]
public sealed class DoctorApprovalsController(ClinicPlatformDbContext db) : ControllerBase
{
    [HttpGet("pending")]
    public async Task<IActionResult> Pending(CancellationToken ct)
    {
        var rows = await db.Doctors.AsNoTracking().Where(x => x.ApprovalStatus == "Pending")
            .OrderBy(x => x.CreatedAt)
            .Select(x => new { x.Id, x.FullName, x.Specialty, x.PhoneNumber, x.CreatedAt }).ToListAsync(ct);
        return Ok(rows);
    }
    [HttpPost("{doctorId:guid}/approve")]
    public async Task<IActionResult> Approve(Guid doctorId, CancellationToken ct)
    {
        var doctor = await db.Doctors.SingleOrDefaultAsync(x => x.Id == doctorId, ct);
        if (doctor is null) return NotFound();
        doctor.ApprovalStatus = "Approved"; doctor.RejectionReason = null; doctor.IsActive = true;
        doctor.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Ok(new { doctor.Id, doctor.ApprovalStatus, doctor.IsActive });
    }
    [HttpPost("{doctorId:guid}/reject")]
    public async Task<IActionResult> Reject(Guid doctorId, [FromBody] RejectRequest request, CancellationToken ct)
    {
        var doctor = await db.Doctors.SingleOrDefaultAsync(x => x.Id == doctorId, ct);
        if (doctor is null) return NotFound();
        if (request.Reason?.Length > 500)
            throw new ArgumentException("Rejection reason must not exceed 500 characters.");
        doctor.ApprovalStatus = "Rejected";
        doctor.RejectionReason = string.IsNullOrWhiteSpace(request.Reason) ? null : request.Reason.Trim();
        doctor.IsActive = false; doctor.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Ok(new { doctor.Id, doctor.ApprovalStatus, doctor.IsActive });
    }
    public sealed record RejectRequest(string? Reason);
}
