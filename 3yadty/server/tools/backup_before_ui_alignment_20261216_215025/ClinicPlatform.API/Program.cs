using ClinicPlatform.Infrastructure;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Authorization;
using Microsoft.IdentityModel.Tokens;
using ClinicPlatform.API.Security;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.RateLimiting;

var builder = WebApplication.CreateBuilder(args);
builder.Services.AddControllers();
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.AddPolicy("auth", context =>
        RateLimitPartition.GetFixedWindowLimiter(
            partitionKey: context.Connection.RemoteIpAddress?.ToString() ?? "unknown",
            factory: _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = 10,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
                AutoReplenishment = true
            }));
});
builder.Services.AddEndpointsApiExplorer();
builder.Services.AddSwaggerGen();
builder.Services.AddInfrastructure(builder.Configuration);

var supabaseUrl = builder.Configuration["Supabase:Url"]
    ?? throw new InvalidOperationException("Missing Supabase:Url configuration.");
builder.Services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
    .AddJwtBearer(options =>
    {
        options.Authority = $"{supabaseUrl.TrimEnd('/')}/auth/v1";
        options.Audience = builder.Configuration["Jwt:Audience"] ?? "authenticated";
        options.RequireHttpsMetadata = true;
        options.TokenValidationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuer = builder.Configuration["Jwt:Issuer"] ?? $"{supabaseUrl.TrimEnd('/')}/auth/v1",
            ValidateAudience = true,
            ValidAudience = builder.Configuration["Jwt:Audience"] ?? "authenticated",
            ValidateLifetime = true,
            NameClaimType = "sub",
            ClockSkew = TimeSpan.FromMinutes(1)
        };
    });

builder.Services.AddTransient<IClaimsTransformation, SupabaseAppMetadataClaimsTransformation>();

builder.Services.AddAuthorization(options =>
{
    options.FallbackPolicy = new AuthorizationPolicyBuilder()
        .RequireAuthenticatedUser().Build();
    options.AddPolicy("AdminOnly", p => p.RequireAuthenticatedUser().RequireClaim("app_role", "admin"));
});

var app = builder.Build();
app.UseMiddleware<ClinicPlatform.API.Middleware.GlobalExceptionHandlingMiddleware>();
app.UseMiddleware<ClinicPlatform.API.Middleware.RequestLoggingMiddleware>();
if (app.Environment.IsDevelopment()) { app.UseSwagger(); app.UseSwaggerUI(); }
app.UseHttpsRedirection();
app.UseRateLimiter();
app.UseAuthentication();
app.UseAuthorization();
app.MapControllers();

// Supabase email verification currently redirects to localhost:3000.
// This anonymous landing page makes that local redirect useful during development.
app.MapGet("/", () => Results.Content(
    "<!doctype html><html lang='en'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>3yadty</title><body style='font-family:Arial,sans-serif;max-width:680px;margin:12vh auto;padding:24px;line-height:1.6'><h1>Email confirmed</h1><p>Your 3yadty email address has been verified successfully.</p><p>You can close this page and return to the app. Doctor accounts remain pending until an administrator approves them.</p></body></html>",
    "text/html; charset=utf-8")).AllowAnonymous();
app.MapGet("/auth/confirmed", () => Results.Redirect("/")).AllowAnonymous();

app.Run();


