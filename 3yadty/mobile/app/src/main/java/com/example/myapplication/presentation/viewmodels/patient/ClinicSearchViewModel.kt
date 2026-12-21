package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabasePatientStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.domain.repository.ClinicRepository

data class ClinicFilters(
    val specialty: String = "الكل",
    val maxPrice: Int = 800,
    val maxDistance: Int = 10,
    val maxWait: Int = 60,
    val minRating: Double = 0.0,
    val todayOnly: Boolean = false,
    val openOnly: Boolean = false,
    val sort: String = "الأقرب مسافة"
)

class ClinicSearchViewModel(
    private val clinics: ClinicRepository = PatientRepositories.clinics,
    private val refreshClinicsData: suspend () -> Unit = SupabasePatientStore::refreshClinics
) : ViewModel() {
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            try {
                refreshClinicsData()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "تعذر تحميل نتائج البحث. تحقق من الاتصال وحاول مرة أخرى."
            } finally {
                loading = false
            }
        }
    }
    var query by mutableStateOf("")
    var filters by mutableStateOf(ClinicFilters())
    val specialties = listOf("الكل", "أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")

    fun results(f: ClinicFilters = filters): List<ClinicSummary> {
        val matches = clinics.items.filter {
            (f.specialty == "الكل" || it.specialty == f.specialty) &&
            listOf(it.name, it.doctor, it.specialty, it.area).any { text -> text.contains(query.trim(), true) } &&
            it.price <= f.maxPrice && (it.distance.isNaN() || it.distance <= f.maxDistance) &&
            (it.waitingMinutes < 0 || it.waitingMinutes <= f.maxWait) && it.rating >= f.minRating &&
            (!f.todayOnly || it.availableToday) && (!f.openOnly || it.openNow)
        }
        return when (f.sort) {
            "الأقل سعراً" -> matches.sortedBy { it.price }
            "الأعلى تقييماً" -> matches.sortedByDescending { it.rating }
            "الأقصر انتظاراً" -> matches.sortedBy { if (it.waitingMinutes < 0) Int.MAX_VALUE else it.waitingMinutes }
            else -> matches.sortedBy { if (it.distance.isNaN()) Double.MAX_VALUE else it.distance }
        }
    }
}
