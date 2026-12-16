package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.models.*
import com.example.myapplication.data.repository.MockBookings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class BookingViewModel : ViewModel() {
    val dates = (0..3).map { offset ->
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, offset)
        SimpleDateFormat("EEEE dd MMMM", Locale("ar", "EG")).format(calendar.time)
    }
    val periods = listOf("الفترة المسائية", "الفترة الليلية")
    var day by mutableStateOf(0)
    var period by mutableStateOf(0)
    var name by mutableStateOf("")
    var notes by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
        private set
    private var confirmed: PatientBooking? = null

    fun expectedQueue(clinic: ClinicSummary): Int =
        if (day == 0 && period == 0) 8 + clinic.waitingPatients + 1 else 1

    fun expectedWait(clinic: ClinicSummary): Int =
        if (day == 0 && period == 0) clinic.waitingMinutes + 5 else 0

    fun confirm(clinic: ClinicSummary): PatientBooking? {
        confirmed?.let { return it }
        if (name.isBlank()) {
            error = "أدخل اسم المريض"
            return null
        }
        error = null
        val booking = PatientBooking(
            "CC-" + UUID.randomUUID().toString().take(8).uppercase(),
            clinic.id, dates[day], periods[period], name.trim(), notes.trim(),
            expectedQueue(clinic), expectedWait(clinic)
        )
        MockBookings.add(booking)
        confirmed = booking
        return booking
    }
}
