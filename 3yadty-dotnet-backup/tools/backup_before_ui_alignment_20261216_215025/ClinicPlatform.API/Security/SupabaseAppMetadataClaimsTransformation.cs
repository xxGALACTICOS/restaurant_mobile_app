using System.Security.Claims;
using System.Text.Json;
using Microsoft.AspNetCore.Authentication;

namespace ClinicPlatform.API.Security;

public sealed class SupabaseAppMetadataClaimsTransformation : IClaimsTransformation
{
    public Task<ClaimsPrincipal> TransformAsync(ClaimsPrincipal principal)
    {
        if (principal.Identity is not ClaimsIdentity identity || !identity.IsAuthenticated)
            return Task.FromResult(principal);

        if (identity.HasClaim("app_role", "admin"))
            return Task.FromResult(principal);

        // Supabase app_metadata is server-managed. Never authorize from user_metadata.
        var metadataClaim = principal.FindFirst("app_metadata");
        if (metadataClaim is null)
            return Task.FromResult(principal);

        try
        {
            using var document = JsonDocument.Parse(metadataClaim.Value);
            if (document.RootElement.TryGetProperty("app_role", out var role) &&
                role.ValueKind == JsonValueKind.String &&
                string.Equals(role.GetString(), "admin", StringComparison.OrdinalIgnoreCase))
            {
                identity.AddClaim(new Claim("app_role", "admin"));
            }
        }
        catch (JsonException)
        {
            // Invalid metadata is ignored; the AdminOnly policy will deny access.
        }

        return Task.FromResult(principal);
    }
}
