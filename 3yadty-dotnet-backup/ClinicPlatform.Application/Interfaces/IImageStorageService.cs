namespace ClinicPlatform.Application.Interfaces;

public interface IImageStorageService
{
    Task<string> UploadAsync(
        string bucket,
        string ownerAuthUserId,
        Stream content,
        string fileName,
        string contentType,
        long length,
        CancellationToken ct);
}
