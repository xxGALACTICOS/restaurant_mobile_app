using System.Net;
using System.Security.Authentication;
using System.Text.Json;

namespace ClinicPlatform.API.Middleware;

public sealed class GlobalExceptionHandlingMiddleware
{
    private readonly RequestDelegate _next;
    private readonly ILogger<GlobalExceptionHandlingMiddleware> _logger;

    public GlobalExceptionHandlingMiddleware(
        RequestDelegate next,
        ILogger<GlobalExceptionHandlingMiddleware> logger)
    {
        _next = next;
        _logger = logger;
    }

    public async Task InvokeAsync(HttpContext context)
    {
        try
        {
            await _next(context);
        }
        catch (Exception exception)
        {
            if (context.Response.HasStarted) throw;

            var (status, title) = exception switch
            {
                AuthenticationException => (HttpStatusCode.Unauthorized, "Authentication failed."),
                UnauthorizedAccessException => (HttpStatusCode.Forbidden, "Access denied."),
                KeyNotFoundException => (HttpStatusCode.NotFound, "Resource not found."),
                ArgumentException => (HttpStatusCode.BadRequest, "Invalid request."),
                NotSupportedException => (HttpStatusCode.NotImplemented, "Feature is not configured."),
                ClinicPlatform.Infrastructure.Services.AiProviderUnavailableException => (HttpStatusCode.ServiceUnavailable, "AI provider is unavailable."),
                InvalidOperationException => (HttpStatusCode.Conflict, "The requested operation conflicts with current state."),
                _ => (HttpStatusCode.InternalServerError, "An unexpected error occurred.")
            };

            if ((int)status >= 500) _logger.LogError(exception, "Unhandled server error.");
            else _logger.LogInformation("Request rejected with {Status}: {Message}", (int)status, exception.Message);

            context.Response.Clear();
            context.Response.StatusCode = (int)status;
            context.Response.ContentType = "application/problem+json";
            var problem = new
            {
                type = $"https://httpstatuses.com/{(int)status}",
                title,
                status = (int)status,
                detail = exception is ArgumentException ? exception.Message : null,
                traceId = context.TraceIdentifier
            };
            await context.Response.WriteAsync(JsonSerializer.Serialize(problem));
        }
    }
}
