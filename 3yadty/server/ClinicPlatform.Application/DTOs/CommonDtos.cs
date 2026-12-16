namespace ClinicPlatform.Application.DTOs;

public sealed record PagedRequest(int Page = 1, int PageSize = 20, string? Search = null);
public sealed record PagedResponse<T>(IReadOnlyList<T> Items, int TotalCount, int Page, int PageSize);
public sealed record MessageResponse(string Message);
