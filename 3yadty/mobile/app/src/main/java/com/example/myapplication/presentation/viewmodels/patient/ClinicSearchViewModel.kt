package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.models.ClinicSummary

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

class ClinicSearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    var filters by mutableStateOf(ClinicFilters())
    val specialties = listOf("الكل", "أمراض جلدية", "طب الأسنان", "طب الأطفال", "أمراض القلب", "الباطنة", "العظام")

    fun results(f: ClinicFilters = filters): List<ClinicSummary> {
        val matches = PatientRepositories.clinics.items.filter {
            (f.specialty == "الكل" || it.specialty == f.specialty) &&
            listOf(it.name, it.doctor, it.specialty, it.area).any { text -> text.contains(query.trim(), true) } &&
            it.price <= f.maxPrice && it.distance <= f.maxDistance &&
            it.waitingMinutes <= f.maxWait && it.rating >= f.minRating &&
            (!f.todayOnly || it.availableToday) && (!f.openOnly || it.openNow)
        }
        return when (f.sort) {
            "الأقل سعراً" -> matches.sortedBy { it.price }
            "الأعلى تقييماً" -> matches.sortedByDescending { it.rating }
            "الأقصر انتظاراً" -> matches.sortedBy { it.waitingMinutes }
            else -> matches.sortedBy { it.distance }
        }
    }
}
