package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.SupabasePatientStore
import com.example.myapplication.domain.models.ClinicSummary
import com.example.myapplication.domain.repository.ClinicRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

class PatientHomeViewModel(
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
                error = e.message ?: "تعذر تحميل العيادات. تحقق من الاتصال وحاول مرة أخرى."
            } finally {
                loading = false
            }
        }
    }
    var query by mutableStateOf("")
    var specialty by mutableStateOf("الكل")
    val specialties = listOf("الكل", "الباطنة", "طب الأسنان", "طب الأطفال", "العظام", "أمراض جلدية")
    val filteredClinics: List<ClinicSummary>
        get() = clinics.items.filter {
            (specialty == "الكل" || it.specialty == specialty) &&
                (it.name.contains(query.trim(), true) || it.doctor.contains(query.trim(), true) ||
                    it.specialty.contains(query.trim(), true) || it.area.contains(query.trim(), true))
        }
}
