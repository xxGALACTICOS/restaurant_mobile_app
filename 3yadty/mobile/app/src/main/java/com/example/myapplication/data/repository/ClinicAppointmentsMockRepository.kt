package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.util.UUID
import com.example.myapplication.domain.models.cancellationDetails
import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import com.example.myapplication.domain.repository.SupabaseClinicRemoteDataSource

enum class AppointmentSource(val code: String, val label: String) {
    APP("online", "حجز تطبيق"), DIRECT("manual", "حجز مباشر")
}
enum class AppointmentStatus(val code: String, val label: String) {
    PENDING("pending", "في الانتظار"), CONFIRMED("confirmed", "مؤكد"),
    CHECKED_IN("checked_in", "تم تسجيل الحضور"), IN_PROGRESS("in_progress", "جاري الكشف"),
    COMPLETED("completed", "مكتمل"), SKIPPED("skipped", "تم تخطي الدور"),
    NO_SHOW("no_show", "لم يحضر"), CANCELLED("cancelled", "ملغي")
}
enum class AppointmentCategory(val code: String, val label: String) {
    PAST("PAST", "السابقة"), TODAY("TODAY", "اليوم"), UPCOMING("UPCOMING", "القادمة"),
    COMPLETED("COMPLETED", "المكتملة"), CANCELLED("CANCELLED", "الملغاة")
}

data class ClinicAppointment(
    val patientName: String, val phone: String, val time: String, val queueNumber: Int,
    val source: String, val category: String, val status: String,
    val appointmentDate: String = "", val price: String = "", val notes: String = "",
    val appointmentId: String = UUID.randomUUID().toString(), val reference: String = "", val patientId: String? = null,
    val startTime: String? = null, val endTime: String? = null,
    val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis(),
    val scheduledCategory: String = category,
    val periodId: String = "",
    val position: Double = queueNumber.toDouble(),
    val skipReason: String? = null,
    val arrival: String = "",
    val started: Boolean = false,
    val cancellation: String = ""
) {
    val canEdit get() = statusCode in listOf("pending", "confirmed")
    val canCancel get() = !started && when (statusCode) {
        "pending", "confirmed" -> arrival.isBlank()
        "checked_in" -> arrival.isNotBlank()
        "skipped" -> (skipReason == "absent" && arrival.isBlank()) ||
            (skipReason == "manual" && arrival.isNotBlank())
        else -> false
    }
    val canArrive get() = scheduledCategory == AppointmentCategory.TODAY.label &&
        (canEdit || (statusCode == "skipped" && skipReason != null))
    val sourceCode: String get() = if (source == AppointmentSource.APP.label) AppointmentSource.APP.code else AppointmentSource.DIRECT.code
    val statusCode: String get() = when (status) {
        "مؤكد" -> AppointmentStatus.CONFIRMED.code
        "تم تسجيل الحضور" -> AppointmentStatus.CHECKED_IN.code
        "جاري الكشف" -> AppointmentStatus.IN_PROGRESS.code
        "مكتمل" -> AppointmentStatus.COMPLETED.code
        "تم تخطي الدور" -> AppointmentStatus.SKIPPED.code
        "لم يحضر" -> "no_show"
        "ملغي" -> AppointmentStatus.CANCELLED.code
        else -> AppointmentStatus.PENDING.code
    }
    val categoryCode: String get() = when (category) {
        "السابقة" -> AppointmentCategory.PAST.code
        "القادمة" -> AppointmentCategory.UPCOMING.code
        "المكتملة" -> AppointmentCategory.COMPLETED.code
        "الملغاة" -> AppointmentCategory.CANCELLED.code
        else -> AppointmentCategory.TODAY.code
    }
}

object ClinicAppointmentsMockRepository {
    val appointments = mutableStateListOf<ClinicAppointment>()
    private val currentQueueId = mutableStateOf<String?>(null)

    fun clear() {
        appointments.clear()
        currentQueueId.value = null
    }

    suspend fun refreshFromSupabase(source: ClinicRemoteDataSource = SupabaseClinicRemoteDataSource) {
        val clinicId = source.currentClinicId()
        val rows = source.appointmentsForClinic(clinicId)
        val today = com.example.myapplication.core.HoursDisplay.patientWeek().start
        val mapped = rows.map { row ->
            val statusCode = row["status"]?.toString().orEmpty().lowercase()
            val status = when (statusCode) {
                "confirmed" -> AppointmentStatus.CONFIRMED.label
                "checked_in" -> AppointmentStatus.CHECKED_IN.label
                "in_progress" -> AppointmentStatus.IN_PROGRESS.label
                "completed" -> AppointmentStatus.COMPLETED.label
                "no_show" -> AppointmentStatus.NO_SHOW.label
                "skipped" -> AppointmentStatus.SKIPPED.label
                "cancelled", "canceled" -> AppointmentStatus.CANCELLED.label
                else -> AppointmentStatus.PENDING.label
            }
            val date = row["appointment_date"]?.toString().orEmpty()
            val category = when {
                statusCode == "completed" -> AppointmentCategory.COMPLETED.label
                statusCode == "cancelled" || statusCode == "canceled" -> AppointmentCategory.CANCELLED.label
                statusCode == "no_show" || date < today -> AppointmentCategory.PAST.label
                date == today -> AppointmentCategory.TODAY.label
                else -> AppointmentCategory.UPCOMING.label
            }
            val sourceCode = row["source"]?.toString().orEmpty().lowercase()
            val time = row["scheduled_time"]?.toString()?.take(5).orEmpty()
                .ifBlank { row["period_id"]?.toString().orEmpty() }
            ClinicAppointment(
                patientName = row["patient_name"]?.toString().orEmpty(),
                phone = row["phone"]?.toString().orEmpty(),
                periodId = row["period_id"]?.toString().orEmpty(),
                position = (row["queue_position"] as? Number ?: row["queue_number"] as? Number)?.toDouble() ?: 0.0,
                started = row["started_at"] != null,
                cancellation = row.cancellationDetails(),
                skipReason = row["skip_reason"] as? String,
                arrival = row["checked_in_at"]?.toString().orEmpty(),
                time = time,
                queueNumber = (row["queue_number"] as? Number)?.toInt() ?: 0,
                source = if (sourceCode == "online") AppointmentSource.APP.label else AppointmentSource.DIRECT.label,
                category = category,
                status = status,
                appointmentDate = date,
                price = row["visit_price"]?.toString().orEmpty(),
                notes = row["notes"]?.toString().orEmpty(),
                appointmentId = row["id"]?.toString().orEmpty(),
                reference = row["reference"]?.toString().orEmpty(),
                patientId = row["patient_profile_id"]?.toString(),
                scheduledCategory = when {
                    date == today -> AppointmentCategory.TODAY.label
                    date < today -> AppointmentCategory.PAST.label
                    else -> AppointmentCategory.UPCOMING.label
                }
            )
        }
        appointments.clear()
        appointments.addAll(mapped)
        currentQueueId.value = mapped.firstOrNull { it.status == AppointmentStatus.IN_PROGRESS.label }?.appointmentId
    }

    val currentQueueAppointment: ClinicAppointment?
        get() = appointments.firstOrNull { it.appointmentId == currentQueueId.value }

    val waitingQueue: List<ClinicAppointment>
        get() = appointments.filter {
            it.scheduledCategory == AppointmentCategory.TODAY.label &&
                it.appointmentId != currentQueueId.value &&
                it.category != AppointmentCategory.CANCELLED.label &&
                it.category != AppointmentCategory.COMPLETED.label &&
                it.status == AppointmentStatus.CHECKED_IN.label
        }.sortedWith(compareBy({ it.periodId }, { it.position }, { it.arrival }, { it.queueNumber }))

    fun findById(appointmentId: String): ClinicAppointment? = appointments.firstOrNull { it.appointmentId == appointmentId }
    fun findByPhone(phone: String): ClinicAppointment? = appointments.firstOrNull { it.phone == phone }

    fun updateStatus(appointmentId: String, newStatus: AppointmentStatus): Boolean {
        val index = appointments.indexOfFirst { it.appointmentId == appointmentId }
        if (index < 0) return false
        val current = appointments[index]
        val newCategory = when (newStatus) {
            AppointmentStatus.CANCELLED -> AppointmentCategory.CANCELLED.label
            AppointmentStatus.COMPLETED -> AppointmentCategory.COMPLETED.label
            else -> current.category
        }
        appointments[index] = current.copy(status = newStatus.label, category = newCategory, updatedAt = System.currentTimeMillis())
        if (newStatus == AppointmentStatus.IN_PROGRESS) currentQueueId.value = appointmentId
        else if (currentQueueId.value == appointmentId && newStatus in listOf(
                AppointmentStatus.COMPLETED, AppointmentStatus.CANCELLED, AppointmentStatus.SKIPPED
            )) currentQueueId.value = null
        return true
    }

    fun startConsultation(appointmentId: String): Boolean {
        if (currentQueueId.value != null || waitingQueue.firstOrNull()?.appointmentId != appointmentId) return false
        return updateStatus(appointmentId, AppointmentStatus.IN_PROGRESS)
    }

    fun finishCurrentConsultation(): Boolean {
        val id = currentQueueId.value ?: return false
        updateStatus(id, AppointmentStatus.COMPLETED)
        promoteNextPatient()
        return true
    }

    fun skipCurrentPatient(): Boolean {
        val id = currentQueueId.value ?: return false
        updateStatus(id, AppointmentStatus.SKIPPED)
        promoteNextPatient()
        return true
    }

    fun skipPatient(appointmentId: String): Boolean =
        if (currentQueueId.value == appointmentId) skipCurrentPatient()
        else updateStatus(appointmentId, AppointmentStatus.SKIPPED)

    fun postponePatient(appointmentId: String): Boolean {
        val index = appointments.indexOfFirst { it.appointmentId == appointmentId }
        if (index < 0) return false
        val appointment = appointments[index]
        if (appointment.statusCode != "checked_in") return false
        appointments[index] = appointment.copy(
            position = appointments.filter { it.periodId == appointment.periodId && it.appointmentDate == appointment.appointmentDate }
                .maxOf { it.position } + 0.5,
            updatedAt = System.currentTimeMillis()
        )
        return true
    }

    private fun promoteNextPatient(): Boolean {
        val next = waitingQueue.firstOrNull() ?: run { currentQueueId.value = null; return false }
        currentQueueId.value = next.appointmentId
        val index = appointments.indexOfFirst { it.appointmentId == next.appointmentId }
        if (index >= 0) appointments[index] = next.copy(
            status = AppointmentStatus.IN_PROGRESS.label, updatedAt = System.currentTimeMillis()
        )
        return true
    }

    fun updateAppointment(
        appointmentId: String, patientName: String, phone: String, date: String,
        period: String, price: String, notes: String
    ): Boolean {
        val index = appointments.indexOfFirst { it.appointmentId == appointmentId }
        if (index < 0) return false
        val old = appointments[index]
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val isToday = date == today
        appointments[index] = old.copy(
            patientName = patientName, phone = phone, appointmentDate = date,
            time = period, price = price, notes = notes,
            category = when (old.status) {
                AppointmentStatus.CANCELLED.label -> AppointmentCategory.CANCELLED.label
                AppointmentStatus.COMPLETED.label -> AppointmentCategory.COMPLETED.label
                else -> if (isToday) AppointmentCategory.TODAY.label else AppointmentCategory.UPCOMING.label
            },
            scheduledCategory = if (isToday) AppointmentCategory.TODAY.label else AppointmentCategory.UPCOMING.label,
            updatedAt = System.currentTimeMillis()
        )
        return true
    }

    fun addManualAppointment(
        patientName: String, phone: String, date: String, period: String,
        price: String, notes: String, isToday: Boolean
    ): ClinicAppointment {
        val nextQueueNumber = (appointments.maxOfOrNull { it.queueNumber } ?: 0) + 1
        val appointment = ClinicAppointment(
            patientName = patientName, phone = phone, time = period, queueNumber = nextQueueNumber,
            source = AppointmentSource.DIRECT.label,
            category = if (isToday) AppointmentCategory.TODAY.label else AppointmentCategory.UPCOMING.label,
            status = AppointmentStatus.PENDING.label, appointmentDate = date, price = price, notes = notes,
            startTime = if (period.contains("02:00")) "14:00" else "18:30",
            endTime = if (period.contains("02:00")) "18:00" else "22:00"
        )
        appointments.add(appointment)
        return appointment
    }
}
