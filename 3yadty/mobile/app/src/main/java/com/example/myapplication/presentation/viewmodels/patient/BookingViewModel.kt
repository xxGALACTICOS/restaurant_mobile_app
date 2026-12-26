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
import java.util.TimeZone
import java.util.Locale
import com.example.myapplication.core.InputValidation

class BookingViewModel(
    private val repository: BookingRepository = PatientRepositories.bookings,
    profile: ProfileRepository = PatientRepositories.profile
) : ViewModel() {
    private var loadedClinic: Int? = null
    private var slots by mutableStateOf(emptyList<BookingSlot>())
    var selected by mutableStateOf<BookingSlot?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    val dates get() = slots.map { it.date }.distinct()
    val periods get() = slots.filter { it.date == selected?.date }

    fun dateLabel(iso: String): String {
        val zone = TimeZone.getTimeZone("Africa/Cairo")
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.parse(iso)
        return if (date == null) iso else SimpleDateFormat("EEEE dd MMMM", Locale.forLanguageTag("ar-EG"))
            .apply { timeZone = zone }.format(date)
    }

    fun select(slot: BookingSlot) {
        if (!loading && slot in slots) selected = slot
    }

    fun chooseDate(date: String) {
        slots.firstOrNull { it.date == date }?.let(::select)
    }

    fun refresh(clinic: ClinicSummary) {
        if (loading || confirmed != null) return
        loading = true
        loaded = false
        error = null
        val previous = selected
        selected = null
        slots = emptyList()
        viewModelScope.launch {
            try {
                slots = repository.slots(clinic.id)
                loadedClinic = clinic.id
                selected = slots.find { it.date == previous?.date && it.window == previous.window }
                    ?: slots.firstOrNull()
                loaded = true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = "تعذر تحميل المواعيد. تحقق من الاتصال وحاول مرة أخرى." }
            finally { loading = false }
        }
    }

    var name by mutableStateOf(profile.name)
    var notes by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var confirmed by mutableStateOf<PatientBooking?>(null)
        private set

    fun confirm(clinic: ClinicSummary) {
        if (loading || confirmed != null) return
        if (!InputValidation.isValidName(name, 3, 150)) { error = "أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً)"; return }
        if (notes.trim().length > 1000) { error = "الملاحظات يجب ألا تتجاوز 1000 حرف"; return }
        val slot = selected
        if (slot == null || clinic.id != loadedClinic) {
            error = "حدّث المواعيد واختر فترة متاحة"
            return
        }
        val request = BookingRequest(clinic.id, slot.date, slot.window, name.trim(), notes.trim())
        loading = true
        error = null
        viewModelScope.launch {
            try { confirmed = repository.create(request) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                error = if (e is com.example.myapplication.data.repository.SupabaseDataException) e.message
                    else "تعذر التحقق من الحجز. راجع حجوزاتي قبل إعادة المحاولة."
                selected = null
                slots = emptyList()
                loaded = false
            }
            finally { loading = false }
        }
    }
}
