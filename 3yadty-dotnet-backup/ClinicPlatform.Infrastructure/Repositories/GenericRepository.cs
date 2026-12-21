using ClinicPlatform.Application.Interfaces;
using ClinicPlatform.Domain.Entities;
using ClinicPlatform.Infrastructure.Persistence;
using Microsoft.EntityFrameworkCore;
namespace ClinicPlatform.Infrastructure.Repositories;
public sealed class GenericRepository<T>(ClinicPlatformDbContext db) : IGenericRepository<T> where T : BaseEntity
{
    public IQueryable<T> Query() => db.Set<T>().AsQueryable();
    public Task<T?> GetByIdAsync(Guid id, CancellationToken ct) => db.Set<T>().FirstOrDefaultAsync(x => x.Id == id, ct);
    public Task AddAsync(T entity, CancellationToken ct) => db.Set<T>().AddAsync(entity, ct).AsTask();
    public void Update(T entity) => db.Set<T>().Update(entity);
    public void Remove(T entity) => db.Set<T>().Remove(entity);
    public Task<int> SaveChangesAsync(CancellationToken ct) => db.SaveChangesAsync(ct);
}