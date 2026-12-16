namespace ClinicPlatform.Application.DTOs;

public sealed record NotificationResponse(Guid Id, string Title, string Message, string Type, bool IsRead, DateTimeOffset CreatedAt);
public sealed record UnreadCountResponse(int Count);
public sealed record RegisterPushDeviceRequest(string Token, string Platform, string? DeviceId = null);
public sealed record PushDeviceResponse(Guid Id, string Platform, bool IsActive, DateTimeOffset LastSeenAt);
