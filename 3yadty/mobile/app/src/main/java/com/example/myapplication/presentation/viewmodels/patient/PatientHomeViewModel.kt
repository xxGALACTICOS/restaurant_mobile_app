package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import com.example.myapplication.data.repository.PatientRepositories
import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.models.ClinicSummary

class PatientHomeViewModel : ViewModel() {
    var query by mutableStateOf("")
    var specialty by mutableStateOf("الكل")
    val specialties = listOf("الكل", "الباطنة", "طب الأسنان", "طب الأطفال", "العظام", "أمراض جلدية")
    private val clinics = PatientRepositories.clinics.items
    val filteredClinics: List<ClinicSummary>
        get() = clinics.filter {
            (specialty == "الكل" || it.specialty == specialty) &&
                (it.name.contains(query.trim(), true) || it.doctor.contains(query.trim(), true) ||
                    it.specialty.contains(query.trim(), true) || it.area.contains(query.trim(), true))
        }
}
