package com.example.myapplication.data.repository
import com.example.myapplication.domain.repository.*

import androidx.compose.runtime.mutableStateListOf
import com.example.myapplication.domain.models.*
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import java.util.UUID

object MockBookings : BookingRepository {
    private val bookings = mutableStateListOf(PatientBooking("DEMO-COMPLETED", 3, "زيارة تجريبية سابقة", "الفترة المسائية", "مريض تجريبي", "", 1, 0, "Completed"))
    override val items: List<PatientBooking> get() = bookings

    override fun estimate(request: BookingRequest): BookingEstimate {
        val clinic = MockClinics.items.first { it.id == request.clinicId }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return if (request.date == today && request.periodId == "evening")
            BookingEstimate(8 + clinic.waitingPatients + 1, clinic.waitingMinutes + 5)
        else BookingEstimate(1, 0)
    }
    override suspend fun create(request: BookingRequest): PatientBooking {
        val estimate = estimate(request)
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(request.date)!!
        val booking = PatientBooking("CC-" + UUID.randomUUID().toString().take(8).uppercase(),
            request.clinicId, SimpleDateFormat("EEEE dd MMMM", Locale.forLanguageTag("ar-EG")).format(date),
            if (request.periodId == "evening") "الفترة المسائية" else "الفترة الليلية",
            request.patientName, request.notes, estimate.queueNumber, estimate.waitingMinutes)
        bookings.add(booking)
        return booking
    }
    override suspend fun cancel(reference: String) {
        val index = bookings.indexOfFirst { it.reference == reference && it.status == "Upcoming" }
        if (index >= 0) bookings[index] = bookings[index].copy(status = "Cancelled")
    }
}