package com.example.myapplication.domain.repository

import com.example.myapplication.data.repository.ClinicAppointmentsMockRepository
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.ClinicAppointment
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.data.repository.SupabaseDataRepository

interface ClinicAppointmentsSource {
    val appointments: List<ClinicAppointment>
    val currentQueueAppointment: ClinicAppointment?
    val waitingQueue: List<ClinicAppointment>
    suspend fun refresh()
}

interface ClinicFinanceSource {
    suspend fun refresh()
    fun totalForDate(type: FinanceTransactionType, date: String): Double
}

interface ClinicInfoSource {
    suspend fun loadClinic(): Map<String, Any?>?
}

object DefaultClinicAppointmentsSource : ClinicAppointmentsSource {
    override val appointments: List<ClinicAppointment>
        get() = ClinicAppointmentsMockRepository.appointments
    override val currentQueueAppointment: ClinicAppointment?
        get() = ClinicAppointmentsMockRepository.currentQueueAppointment
    override val waitingQueue: List<ClinicAppointment>
        get() = ClinicAppointmentsMockRepository.waitingQueue
    override suspend fun refresh() = ClinicAppointmentsMockRepository.refreshFromSupabase()
}

object DefaultClinicFinanceSource : ClinicFinanceSource {
    override suspend fun refresh() = ClinicFinanceMockRepository.refreshFromSupabase()
    override fun totalForDate(type: FinanceTransactionType, date: String): Double =
        ClinicFinanceMockRepository.totalForDate(type, date)
}

object DefaultClinicInfoSource : ClinicInfoSource {
    override suspend fun loadClinic(): Map<String, Any?>? {
        val clinicId = SupabaseDataRepository.currentClinicId()
        return SupabaseDataRepository.clinic(clinicId)
    }
}
