namespace ClinicPlatform.Application.Features.Queue;

public interface IQueueNotifier
{
    Task PublishAsync(Guid clinicId, int ticketNumber, string status, CancellationToken ct);
}
