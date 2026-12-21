using System.Security.Claims;
using Microsoft.AspNetCore.Mvc;
using ClinicPlatform.Application.DTOs;
using ClinicPlatform.Application.Features.Notifications;

namespace ClinicPlatform.API.Controllers;

[ApiController, Route("api/notifications")]
public class NotificationsController(INotificationService service):ControllerBase
{
    [HttpGet] public async Task<IActionResult> All([FromQuery] PagedRequest q,CancellationToken ct)=>Ok(await service.GetMineAsync(UserId(),q,ct));
    [HttpGet("unread-count")] public async Task<IActionResult> UnreadCount(CancellationToken ct)=>Ok(await service.GetUnreadCountAsync(UserId(),ct));
    [HttpPatch("{notificationId:guid}/read")] public async Task<IActionResult> Read(Guid notificationId,CancellationToken ct)=>await service.MarkAsReadAsync(notificationId,UserId(),ct)?NoContent():NotFound();
    [HttpPatch("read-all")] public async Task<IActionResult> ReadAll(CancellationToken ct)=>Ok(new { Updated=await service.MarkAllAsReadAsync(UserId(),ct) });
    [HttpDelete("{notificationId:guid}")] public async Task<IActionResult> Delete(Guid notificationId,CancellationToken ct)=>await service.DeleteAsync(notificationId,UserId(),ct)?NoContent():NotFound();

    [HttpPost("devices")] public async Task<IActionResult> RegisterDevice(RegisterPushDeviceRequest request,CancellationToken ct)=>Ok(await service.RegisterDeviceAsync(UserId(),request,ct));
    [HttpDelete("devices/{deviceId:guid}")] public async Task<IActionResult> RemoveDevice(Guid deviceId,CancellationToken ct)=>await service.RemoveDeviceAsync(deviceId,UserId(),ct)?NoContent():NotFound();

    private string UserId()=>User.FindFirstValue("sub") ?? User.FindFirstValue(ClaimTypes.NameIdentifier)??throw new UnauthorizedAccessException();
}
