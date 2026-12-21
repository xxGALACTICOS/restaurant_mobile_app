namespace ClinicPlatform.Application.DTOs;

public sealed record QueueTicketResponse(Guid Id, Guid AppointmentId, Guid ClinicId, int TicketNumber, DateOnly QueueDate, string Status, DateTimeOffset? CheckedInAt, int EstimatedWaitMinutes, DateTimeOffset? CalledAt, DateTimeOffset? StartedAt, DateTimeOffset? CompletedAt, string PatientName, string? PatientPhone, DateTimeOffset AppointmentStartsAt, string? ServiceName);
public sealed record PatientQueueStatusResponse(Guid Id, Guid AppointmentId, Guid ClinicId, int TicketNumber, DateOnly QueueDate, string Status, DateTimeOffset? CheckedInAt, int EstimatedWaitMinutes, DateTimeOffset? CalledAt, DateTimeOffset? StartedAt, DateTimeOffset? CompletedAt, int PatientsAhead = 0, int? CurrentQueueNumber = null, DateTimeOffset? UpdatedAt = null);
public sealed record QueueCheckInRequest(Guid AppointmentId);
public sealed record QueueBoardResponse(Guid ClinicId, DateOnly QueueDate, int WaitingCount, int? CurrentTicketNumber, IReadOnlyList<QueueTicketResponse> Tickets);
public sealed record QueueActionResponse(QueueTicketResponse Ticket, string Message);

public sealed record DoctorDashboardResponse(Guid ClinicId, DateOnly Date, int TotalAppointments, int WaitingAppointments, int CompletedAppointments, int CancelledAppointments, int QueueWaiting, decimal TodayRevenue, decimal TodayExpenses, decimal NetToday, int TotalPatients, int NewPatientsToday);

public sealed record CreateReviewRequest(Guid AppointmentId, int Rating, string? Comment);
public sealed record ClinicReviewResponse(Guid Id, Guid ClinicId, Guid AppointmentId, string PatientName, int Rating, string? Comment, DateTimeOffset CreatedAt);
public sealed record ClinicRatingResponse(double AverageRating, int ReviewCount);
public sealed record FavoriteClinicResponse(Guid ClinicId, string ClinicName, string Address, double? Latitude, double? Longitude, double? AverageRating, string? ImageUrl);

public sealed record UpdateClinicLocationRequest(double Latitude, double Longitude);
public sealed record UpdateClinicImageRequest(string ImageUrl);
public sealed record ClinicDiscoveryRequest(double? Latitude, double? Longitude, double? RadiusKm, string? Search, string? Specialty, decimal? MinPrice, decimal? MaxPrice, double? MinRating, int Page = 1, int PageSize = 20, string? Sort = null, int? MaxWaitMinutes = null, double? MaxDistanceKm = null, bool? OpenNow = null, bool? AvailableToday = null);
public sealed record ClinicDiscoveryItem(Guid Id, string Name, string Address, string? Description, string? PhoneNumber, Guid DoctorId, string DoctorName, string Specialty, decimal? StartingPrice, double? DistanceKm, double? AverageRating, int ReviewCount, double? Latitude, double? Longitude, string? ImageUrl, int WaitingCount = 0, int? CurrentQueueNumber = null, int EstimatedWaitMinutes = 0, bool IsOpenNow = false, bool HasAvailabilityToday = false);
public sealed record ClinicDiscoveryResponse(IReadOnlyList<ClinicDiscoveryItem> Items, int TotalCount, int Page, int PageSize);

public sealed record CreateClinicExpenseRequest(string Title, string? Category, decimal Amount, DateOnly ExpenseDate, string? Notes);
public sealed record UpdateClinicExpenseRequest(string Title, string? Category, decimal Amount, DateOnly ExpenseDate, string? Notes);
public sealed record ClinicExpenseResponse(Guid Id, string Title, string? Category, decimal Amount, DateOnly ExpenseDate, string? Notes);
public sealed record FinanceSummaryResponse(DateOnly From, DateOnly To, decimal Revenue, decimal Expenses, decimal Net, int CompletedAppointments, IReadOnlyList<DailyFinanceResponse> Daily);
public sealed record DailyFinanceResponse(DateOnly Date, decimal Revenue, decimal Expenses, decimal Net);
public sealed record PeakHourResponse(int Hour, int AppointmentCount);
public sealed record ClinicAnalyticsResponse(DateOnly From, DateOnly To, int TotalAppointments, int CompletedAppointments, int CancelledAppointments, int NoShowAppointments, int OnlineBookings, int ManualBookings, int UniquePatients, double AverageWaitMinutes, double AverageConsultationMinutes, IReadOnlyList<PeakHourResponse> PeakHours, decimal Revenue, decimal Expenses, decimal NetProfit, int NewPatients = 0, int ReturningPatients = 0);

public sealed record CreateRevenueTransactionRequest(Guid? AppointmentId, decimal Amount, string Type, string PaymentMethod, string Currency = "EGP", string? Reference = null, string? Notes = null);
public sealed record RevenueTransactionResponse(Guid Id, Guid ClinicId, Guid? AppointmentId, decimal Amount, string Currency, string Type, string PaymentMethod, string? Reference, string? Notes, DateTimeOffset RecordedAt);
