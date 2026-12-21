package com.example.myapplication.data.repository

import android.content.Context
import androidx.compose.runtime.mutableStateOf

object ClinicStatusMockRepository {
    private val clinicOpen = mutableStateOf(true)

    suspend fun refreshFromSupabase() {
        val clinicId = SupabaseDataRepository.currentClinicId()
        val settings = SupabaseDataRepository.clinicSettings(clinicId)
        clinicOpen.value = (settings?.get("is_open") as? Boolean ?: true) &&
            !(settings?.get("temporary_closure") as? Boolean ?: false)
    }

    fun isOpen(context: Context): Boolean = clinicOpen.value
}
