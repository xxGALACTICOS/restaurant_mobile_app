package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.PatientRepositories
import com.example.myapplication.domain.models.*
import com.example.myapplication.domain.repository.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import com.example.myapplication.core.InputValidation

class BookingViewModel(
    private val repository: BookingRepository = PatientRepositories.bookings,
    profile: ProfileRepository = PatientRepositories.profile
) : ViewModel() {
    private val days = (0..3).map { offset -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time }
    val dates = days.map { SimpleDateFormat("EEEE dd MMMM", Locale.forLanguageTag("ar-EG")).format(it) }
    val periods = listOf("الفترة المسائية", "الفترة الليلية")
    var day by mutableIntStateOf(0)
    var period by mutableIntStateOf(0)
    var name by mutableStateOf(profile.name)
    var notes by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var confirmed by mutableStateOf<PatientBooking?>(null)
        private set

    private fun request(clinic: ClinicSummary) = BookingRequest(clinic.id,
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(days[day]),
        if (period == 0) "evening" else "night", name.trim(), notes.trim())
    fun expectedQueue(clinic: ClinicSummary) = repository.estimate(request(clinic)).queueNumber
    fun expectedWait(clinic: ClinicSummary) = repository.estimate(request(clinic)).waitingMinutes

    fun confirm(clinic: ClinicSummary) {
        if (loading || confirmed != null) return
        if (!InputValidation.isValidName(name, 3, 150)) { error = "أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً)"; return }
        if (!InputValidation.isValidIsoDate(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(days[day]))) {
            error = "تاريخ الموعد غير صحيح"; return
        }
        if (notes.trim().length > 1000) { error = "الملاحظات يجب ألا تتجاوز 1000 حرف"; return }
        val request = request(clinic)
        loading = true
        error = null
        viewModelScope.launch {
            try { confirmed = repository.create(request) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "تعذر تأكيد الحجز. حاول مرة أخرى." }
            finally { loading = false }
        }
    }
}
