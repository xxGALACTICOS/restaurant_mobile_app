using System.Security.Claims;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.SignalR;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;

namespace ClinicPlatform.API.Hubs;

[Authorize]
public sealed class ClinicQueueHub(ClinicPlatformDbContext db) : Hub
{
    public async Task JoinClinicQueue(Guid clinicId)
    {
        var uid=Context.User?.FindFirstValue("sub") ?? throw new HubException("Authentication required.");
        var isDoctor=await db.Doctors.AnyAsync(d=>d.AuthUserId==uid&&d.IsActive&&d.Clinic!.Id==clinicId);
        var isPatient=await db.Appointments.AnyAsync(a=>a.ClinicId==clinicId&&a.Patient.AuthUserId==uid);
        if(!isDoctor&&!isPatient) throw new HubException("You do not have access to this clinic queue.");
        await Groups.AddToGroupAsync(Context.ConnectionId,$"clinic-queue:{clinicId}");
    }
    public Task LeaveClinicQueue(Guid clinicId) => Groups.RemoveFromGroupAsync(Context.ConnectionId,$"clinic-queue:{clinicId}");
}

public sealed class SignalRQueueNotifier(IHubContext<ClinicQueueHub> hub) : ClinicPlatform.Application.Features.Queue.IQueueNotifier
{
    public Task PublishAsync(Guid clinicId,int ticketNumber,string status,CancellationToken ct) =>
        hub.Clients.Group($"clinic-queue:{clinicId}").SendAsync("QueueUpdated",new {clinicId,ticketNumber,status},ct);
}
