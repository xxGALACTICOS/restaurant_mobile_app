using System.Net.Http.Headers;
using ClinicPlatform.Application.Interfaces;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Infrastructure.Services;

public sealed class SupabaseImageStorageService(
    IHttpClientFactory clients,
    IHttpContextAccessor httpContextAccessor,
    IConfiguration configuration) : IImageStorageService
{
    private const long MaxFileSize = 5 * 1024 * 1024;

    public async Task<string> UploadAsync(
        string bucket,
        string ownerAuthUserId,
        Stream content,
        string fileName,
        string contentType,
        long length,
        CancellationToken ct)
    {
        if (bucket is not ("clinic-images" or "patient-images"))
            throw new ArgumentException("Unsupported image bucket.");
        if (string.IsNullOrWhiteSpace(ownerAuthUserId) ||
            ownerAuthUserId.StartsWith("guest:", StringComparison.Ordinal))
            throw new UnauthorizedAccessException("A registered authenticated owner is required.");
        if (length <= 0 || length > MaxFileSize)
            throw new ArgumentException("Image size must be between 1 byte and 5 MB.");

        var extension = Path.GetExtension(fileName).ToLowerInvariant();
        var expectedType = extension switch
        {
            ".jpg" or ".jpeg" => "image/jpeg",
            ".png" => "image/png",
            ".webp" => "image/webp",
            _ => throw new ArgumentException("Only JPEG, PNG, and WebP images are allowed.")
        };
        if (!string.Equals(contentType, expectedType, StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("The image extension and content type do not match.");

        Stream uploadStream = content;
        MemoryStream? buffered = null;
        if (!content.CanSeek)
        {
            buffered = new MemoryStream();
            await content.CopyToAsync(buffered, ct);
            if (buffered.Length != length || buffered.Length > MaxFileSize)
                throw new ArgumentException("Invalid image stream length.");
            buffered.Position = 0;
            uploadStream = buffered;
        }

        try
        {
            var signature = new byte[12];
            var read = await uploadStream.ReadAsync(signature.AsMemory(0, signature.Length), ct);
            var valid = expectedType switch
            {
                "image/jpeg" => read >= 3 && signature[0] == 0xFF && signature[1] == 0xD8 && signature[2] == 0xFF,
                "image/png" => read >= 8 && signature.Take(8).SequenceEqual(new byte[] { 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A }),
                "image/webp" => read >= 12 &&
                    System.Text.Encoding.ASCII.GetString(signature, 0, 4) == "RIFF" &&
                    System.Text.Encoding.ASCII.GetString(signature, 8, 4) == "WEBP",
                _ => false
            };
            if (!valid) throw new ArgumentException("The uploaded file is not a valid supported image.");
            if (uploadStream.CanSeek) uploadStream.Position = 0;

            var supabaseUrl = configuration["Supabase:Url"]?.TrimEnd('/');
            var publishableKey = configuration["Supabase:PublishableKey"];
            var authorization = httpContextAccessor.HttpContext?.Request.Headers.Authorization.ToString();
            if (string.IsNullOrWhiteSpace(supabaseUrl) ||
                string.IsNullOrWhiteSpace(publishableKey) ||
                !Uri.TryCreate(supabaseUrl, UriKind.Absolute, out var baseUri) ||
                baseUri.Scheme != Uri.UriSchemeHttps)
                throw new InvalidOperationException("Supabase Storage is not configured.");

            if (!AuthenticationHeaderValue.TryParse(authorization, out var bearer) ||
                !string.Equals(bearer.Scheme, "Bearer", StringComparison.OrdinalIgnoreCase) ||
                string.IsNullOrWhiteSpace(bearer.Parameter))
                throw new UnauthorizedAccessException("A valid Supabase access token is required for image upload.");

            var objectName = $"{ownerAuthUserId}/{Guid.NewGuid():N}{extension}";
            var escapedPath = string.Join("/", objectName.Split('/').Select(Uri.EscapeDataString));
            using var request = new HttpRequestMessage(
                HttpMethod.Post,
                $"{supabaseUrl}/storage/v1/object/{Uri.EscapeDataString(bucket)}/{escapedPath}");
            request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", bearer.Parameter);
            request.Headers.TryAddWithoutValidation("apikey", publishableKey);
            request.Headers.TryAddWithoutValidation("x-upsert", "false");
            var streamContent = new StreamContent(uploadStream);
            streamContent.Headers.ContentType = new MediaTypeHeaderValue(expectedType);
            request.Content = streamContent;

            var client = clients.CreateClient("SupabaseStorage");
            using var response = await client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, ct);
            if (!response.IsSuccessStatusCode)
            {
                var status = (int)response.StatusCode;
                throw new InvalidOperationException(
                    status is 401 or 403
                        ? "Supabase Storage denied the upload. Check the bucket policies and authenticated user permissions."
                        : $"Supabase Storage upload failed with HTTP {status}.");
            }

            return $"{supabaseUrl}/storage/v1/object/public/{Uri.EscapeDataString(bucket)}/{escapedPath}";
        }
        finally
        {
            buffered?.Dispose();
        }
    }
}
