package com.example.myapplication.domain.repository

import com.example.myapplication.data.repository.SupabaseDataRepository

interface ClinicRemoteDataSource {
    suspend fun currentClinicId(): Long
    suspend fun appointmentsForClinic(clinicId: Long): List<Map<String, Any?>>
    suspend fun transactions(clinicId: Long): List<Map<String, Any?>>
    suspend fun clinicPatients(clinicId: Long): List<Map<String, Any?>>
    suspend fun clinicSettings(clinicId: Long): Map<String, Any?>?
}

object SupabaseClinicRemoteDataSource : ClinicRemoteDataSource {
    override suspend fun currentClinicId(): Long = SupabaseDataRepository.currentClinicId()
    override suspend fun appointmentsForClinic(clinicId: Long): List<Map<String, Any?>> =
        SupabaseDataRepository.appointmentsForClinic(clinicId)
    override suspend fun transactions(clinicId: Long): List<Map<String, Any?>> =
        SupabaseDataRepository.transactions(clinicId)
    override suspend fun clinicPatients(clinicId: Long): List<Map<String, Any?>> =
        SupabaseDataRepository.clinicPatients(clinicId)
    override suspend fun clinicSettings(clinicId: Long): Map<String, Any?>? =
        SupabaseDataRepository.clinicSettings(clinicId)
}
