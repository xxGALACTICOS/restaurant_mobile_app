package com.example.myapplication.presentation.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.data.repository.AppointmentCategory
import com.example.myapplication.data.repository.AppointmentStatus
import com.example.myapplication.domain.repository.ClinicAppointmentsSource
import com.example.myapplication.domain.repository.ClinicFinanceSource
import com.example.myapplication.domain.repository.ClinicInfoSource
import com.example.myapplication.domain.repository.DefaultClinicAppointmentsSource
import com.example.myapplication.domain.repository.DefaultClinicFinanceSource
import com.example.myapplication.domain.repository.DefaultClinicInfoSource
import com.example.myapplication.data.repository.FinanceTransactionType

data class DashboardAppointment(
    val patientName: String,
    val queueNumber: Int,
    val time: String,
    val source: String,
    val status: String
)

class ClinicDashboardViewModel(
    private val appointmentsSource: ClinicAppointmentsSource = DefaultClinicAppointmentsSource,
    private val financeSource: ClinicFinanceSource = DefaultClinicFinanceSource,
    private val clinicInfoSource: ClinicInfoSource = DefaultClinicInfoSource
) : ViewModel() {
    var clinicId by mutableStateOf<Long?>(null)
        private set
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
                appointmentsSource.refresh()
                val clinic = clinicInfoSource.loadClinic()
                    ?: throw IllegalStateException("لم يتم العثور على بيانات العيادة.")
                clinicId = (clinic["id"] as? Number)?.toLong()
                    ?: clinic["id"]?.toString()?.toLongOrNull()
                clinicName = clinic["name"]?.toString().orEmpty().ifBlank { "العيادة" }
                doctorName = clinic["doctor_name"]?.toString().orEmpty().ifBlank { "الطبيب" }
                specialization = clinic["specialty"]?.toString().orEmpty()
                financeSource.refresh()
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
        get() = appointmentsSource.currentQueueAppointment?.patientName ?: "لا يوجد مريض حالياً"

    val currentQueueNumber: Int
        get() = appointmentsSource.currentQueueAppointment?.queueNumber ?: 0

    private val todayAppointments
        get() = appointmentsSource.appointments.filter {
            it.scheduledCategory == AppointmentCategory.TODAY.label
        }

    val waitingPatients: Int
        get() = appointmentsSource.waitingQueue.size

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
        get() = moneyFormat.format(financeSource.totalForDate(
            FinanceTransactionType.INCOME, todayDate
        ))
    val todayExpenses: String
        get() = moneyFormat.format(financeSource.totalForDate(
            FinanceTransactionType.EXPENSE, todayDate
        ))
    val todayNetProfit: String
        get() = moneyFormat.format(
            financeSource.totalForDate(
                FinanceTransactionType.INCOME, todayDate
            ) - financeSource.totalForDate(
                FinanceTransactionType.EXPENSE, todayDate
            )
        )

    val upcomingAppointments: List<DashboardAppointment>
        get() = appointmentsSource.appointments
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