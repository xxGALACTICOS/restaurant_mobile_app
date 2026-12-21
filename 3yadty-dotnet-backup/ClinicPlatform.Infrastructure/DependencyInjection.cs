using ClinicPlatform.Application.Features.Auth;
using ClinicPlatform.Application.Features.Appointments;
using ClinicPlatform.Application.Features.Clinics;
using ClinicPlatform.Application.Features.Patients;
using ClinicPlatform.Application.Features.Doctors;
using ClinicPlatform.Application.Features.Notifications;
using ClinicPlatform.Application.Features.MedicalRecords;
using ClinicPlatform.Application.Features.Prescriptions;
using ClinicPlatform.Application.Features.Subscriptions;
using ClinicPlatform.Application.Features.Payments;
using ClinicPlatform.Application.Features.Queue;
using ClinicPlatform.Application.Interfaces;
using ClinicPlatform.Infrastructure.Repositories;
using ClinicPlatform.Infrastructure.Persistence;
using ClinicPlatform.Infrastructure.Services;
using ClinicPlatform.Infrastructure.Notifications;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace ClinicPlatform.Infrastructure;

public static class DependencyInjection
{
    public static IServiceCollection AddInfrastructure(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Supabase");
        if (string.IsNullOrWhiteSpace(connectionString))
            throw new InvalidOperationException("Missing ConnectionStrings:Supabase. Configure it through user-secrets or ConnectionStrings__Supabase.");

        services.AddDbContext<ClinicPlatformDbContext>(options =>
            options.UseNpgsql(connectionString));
        services.AddHttpClient("SupabaseAuth");
        services.AddHttpClient("PaymentGateway", client => client.Timeout = TimeSpan.FromSeconds(30));
        services.AddHttpClient("FirebasePush", client => client.Timeout = TimeSpan.FromSeconds(15));
        services.AddHttpClient("SupabaseStorage", client => client.Timeout = TimeSpan.FromSeconds(30));
        services.AddHttpContextAccessor();
        services.AddScoped(typeof(IGenericRepository<>), typeof(GenericRepository<>));
        services.AddScoped<IAuthService, SupabaseAuthService>();
        services.AddScoped<IAppointmentService, AppointmentService>();
        services.AddScoped<IClinicService, ClinicManagementService>();
        services.AddScoped<IClinicServicesService, ClinicServicesService>();
        services.AddScoped<IWorkingHoursService, WorkingHoursService>();
        services.AddScoped<IClinicBookingPeriodService, ClinicBookingPeriodService>();
        services.AddScoped<IPatientService, PatientService>();
        services.AddScoped<IDoctorService, DoctorProfileService>();
        services.AddScoped<INotificationService, NotificationService>();
        services.AddScoped<IPushNotificationSender, FcmPushNotificationSender>();
        services.AddScoped<IImageStorageService, SupabaseImageStorageService>();
        services.AddHostedService<AppointmentReminderBackgroundService>();
        services.AddScoped<IMedicalRecordService, MedicalRecordService>();
        services.AddScoped<IPrescriptionService, PrescriptionService>();
        services.AddScoped<ISubscriptionService, SubscriptionService>();
        services.AddScoped<IPaymentService, PaymentService>();
        services.AddScoped<ClinicCareService>();
        services.AddHttpClient("ClinicCareAI", client => client.Timeout = TimeSpan.FromSeconds(45));
        return services;
    }
}
