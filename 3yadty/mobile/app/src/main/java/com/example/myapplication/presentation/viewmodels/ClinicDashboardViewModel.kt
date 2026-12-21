package com.example.myapplication.presentation.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.data.repository.ClinicAppointmentsMockRepository
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.data.repository.AppointmentCategory
import com.example.myapplication.data.repository.AppointmentStatus

data class DashboardAppointment(
    val patientName: String,
    val queueNumber: Int,
    val time: String,
    val source: String,
    val status: String
)

class ClinicDashboardViewModel : ViewModel() {
    var clinicName by mutableStateOf("العيادة")
        private set
    var doctorName by mutableStateOf("الطبيب")
        private set
    var specialization by mutableStateOf("")
        private set

    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            try {
                ClinicAppointmentsMockRepository.refreshFromSupabase()
                val clinicId = SupabaseDataRepository.currentClinicId()
                val clinic = SupabaseDataRepository.clinic(clinicId)
                    ?: throw IllegalStateException("لم يتم العثور على بيانات العيادة.")
                clinicName = clinic["name"]?.toString().orEmpty().ifBlank { "العيادة" }
                doctorName = clinic["doctor_name"]?.toString().orEmpty().ifBlank { "الطبيب" }
                specialization = clinic["specialty"]?.toString().orEmpty()
                ClinicFinanceMockRepository.refreshFromSupabase()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "تعذر تحميل بيانات لوحة التحكم."
            } finally {
                loading = false
            }
        }
    }

    val currentPatientName: String
        get() = ClinicAppointmentsMockRepository.currentQueueAppointment?.patientName ?: "لا يوجد مريض حالياً"

    val currentQueueNumber: Int
        get() = ClinicAppointmentsMockRepository.currentQueueAppointment?.queueNumber ?: 0

    private val todayAppointments
        get() = ClinicAppointmentsMockRepository.appointments.filter {
            it.scheduledCategory == AppointmentCategory.TODAY.label
        }

    val waitingPatients: Int
        get() = ClinicAppointmentsMockRepository.waitingQueue.size

    val totalAppointments: Int
        get() = todayAppointments.size

    val completedAppointments: Int
        get() = todayAppointments.count {
            it.status == AppointmentStatus.COMPLETED.label
        }

    private val todayDate: String
        get() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    private val moneyFormat = java.text.NumberFormat.getNumberInstance(java.util.Locale("ar", "EG"))

    val todayRevenue: String
        get() = moneyFormat.format(com.example.myapplication.data.repository.ClinicFinanceMockRepository.totalForDate(
            com.example.myapplication.data.repository.FinanceTransactionType.INCOME, todayDate
        ))
    val todayExpenses: String
        get() = moneyFormat.format(com.example.myapplication.data.repository.ClinicFinanceMockRepository.totalForDate(
            com.example.myapplication.data.repository.FinanceTransactionType.EXPENSE, todayDate
        ))
    val todayNetProfit: String
        get() = moneyFormat.format(
            com.example.myapplication.data.repository.ClinicFinanceMockRepository.totalForDate(
                com.example.myapplication.data.repository.FinanceTransactionType.INCOME, todayDate
            ) - com.example.myapplication.data.repository.ClinicFinanceMockRepository.totalForDate(
                com.example.myapplication.data.repository.FinanceTransactionType.EXPENSE, todayDate
            )
        )

    val upcomingAppointments: List<DashboardAppointment>
        get() = ClinicAppointmentsMockRepository.appointments
            .filter {
                it.category == AppointmentCategory.TODAY.label ||
                    it.category == AppointmentCategory.UPCOMING.label
            }
            .sortedBy { it.queueNumber }
            .take(5)
            .map {
                DashboardAppointment(
                    patientName = it.patientName,
                    queueNumber = it.queueNumber,
                    time = it.time,
                    source = it.source,
                    status = it.status
                )
            }
}