package com.example.myapplication.data.repository

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import com.example.myapplication.domain.repository.SupabaseClinicRemoteDataSource

object ClinicStatusMockRepository {
    private val clinicOpen = mutableStateOf(true)

    suspend fun refreshFromSupabase(source: ClinicRemoteDataSource = SupabaseClinicRemoteDataSource) {
        val clinicId = source.currentClinicId()
        val settings = source.clinicSettings(clinicId)
        clinicOpen.value = (settings?.get("is_open") as? Boolean ?: true) &&
            !(settings?.get("temporary_closure") as? Boolean ?: false)
    }

    fun isOpen(): Boolean = clinicOpen.value
    fun isOpen(context: Context): Boolean = clinicOpen.value
}
