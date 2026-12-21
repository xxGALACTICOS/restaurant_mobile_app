using System.Net.Http;
using ClinicPlatform.Infrastructure.Services;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.Configuration;

namespace ClinicPlatform.Tests;

public sealed class SupabaseImageStorageServiceTests
{
    private static SupabaseImageStorageService CreateService()
    {
        var factory = new TestHttpClientFactory();
        var accessor = new HttpContextAccessor();
        IConfiguration configuration = new ConfigurationBuilder().Build();
        return new SupabaseImageStorageService(factory, accessor, configuration);
    }

    [Fact]
    public async Task UploadAsync_RejectsImageWithInvalidFileSignature()
    {
        var service = CreateService();
        await using var stream = new MemoryStream(new byte[] { 0x01, 0x02, 0x03, 0x04 });

        await Assert.ThrowsAsync<ArgumentException>(() =>
            service.UploadAsync(
                "patient-images",
                "auth-user-1",
                stream,
                "photo.jpg",
                "image/jpeg",
                stream.Length,
                CancellationToken.None));
    }

    [Fact]
    public async Task UploadAsync_RejectsFilesLargerThanFiveMegabytes()
    {
        var service = CreateService();
        await using var stream = new MemoryStream(new byte[5 * 1024 * 1024 + 1]);

        await Assert.ThrowsAsync<ArgumentException>(() =>
            service.UploadAsync(
                "patient-images",
                "auth-user-1",
                stream,
                "photo.jpg",
                "image/jpeg",
                stream.Length,
                CancellationToken.None));
    }

    private sealed class TestHttpClientFactory : IHttpClientFactory
    {
        public HttpClient CreateClient(string name) => new();
    }
}
