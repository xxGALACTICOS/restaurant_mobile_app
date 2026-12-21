package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf
import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import com.example.myapplication.domain.repository.SupabaseClinicRemoteDataSource

data class ClinicPatientVisit(
    val title: String,
    val date: String,
    val time: String,
    val status: String
)

data class ClinicPatientPayment(
    val title: String,
    val date: String,
    val method: String,
    val amount: Int
)

data class ClinicPatient(
    val patientId: String,
    val fullName: String,
    val phone: String,
    val totalVisits: Int,
    val lastVisitDate: String,
    val email: String = "",
    val visits: List<ClinicPatientVisit> = emptyList(),
    val payments: List<ClinicPatientPayment> = emptyList()
) {
    val initials: String
        get() = fullName.trim().split(Regex("\\s+")).take(2)
            .mapNotNull { it.firstOrNull()?.toString() }.joinToString("")
}

object ClinicPatientsMockRepository {
    val patients = mutableStateListOf<ClinicPatient>()

    fun clear() {
        patients.clear()
    }

    suspend fun refreshFromSupabase(source: ClinicRemoteDataSource = SupabaseClinicRemoteDataSource) {
        val clinicId = source.currentClinicId()
        val rows = source.clinicPatients(clinicId)
        val appointmentRows = source.appointmentsForClinic(clinicId)
        val transactionRows = source.transactions(clinicId)
        val mapped = rows.map { row ->
            val patientId = row["id"]?.toString().orEmpty()
            val profileId = row["patient_profile_id"]?.toString()
            val visits = appointmentRows.filter {
                it["clinic_patient_id"]?.toString() == patientId ||
                    (!profileId.isNullOrBlank() && it["patient_profile_id"]?.toString() == profileId)
            }.sortedByDescending { it["appointment_date"]?.toString().orEmpty() }
            val visitIds = visits.mapNotNull { it["id"]?.toString() }.toSet()
            val payments = transactionRows.filter { it["appointment_id"]?.toString() in visitIds }
                .map { transaction ->
                    val amount = (transaction["amount"] as? Number)?.toDouble()
                        ?: transaction["amount"]?.toString()?.toDoubleOrNull() ?: 0.0
                    ClinicPatientPayment(
                        title = transaction["category"]?.toString().orEmpty()
                            .ifBlank { transaction["type"]?.toString().orEmpty() },
                        date = transaction["transaction_date"]?.toString().orEmpty(),
                        method = transaction["payment_method"]?.toString().orEmpty(),
                        amount = amount.toInt()
                    )
                }
            val lastDate = visits.firstOrNull()?.get("appointment_date")?.toString().orEmpty()
            val formattedLastDate = try {
                val parsed = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(lastDate)
                if (parsed != null) java.text.SimpleDateFormat("dd MMMM yyyy", java.util.Locale("ar", "EG")).format(parsed) else lastDate
            } catch (_: Exception) { lastDate }
            ClinicPatient(
                patientId = patientId,
                fullName = row["full_name"]?.toString().orEmpty(),
                phone = row["phone"]?.toString().orEmpty(),
                totalVisits = visits.size,
                lastVisitDate = formattedLastDate.ifBlank { "لا توجد زيارات" },
                email = row["email"]?.toString().orEmpty(),
                visits = visits.map { visit ->
                    ClinicPatientVisit(
                        "موعد عيادة",
                        visit["appointment_date"]?.toString().orEmpty(),
                        visit["scheduled_time"]?.toString()?.take(5).orEmpty(),
                        visit["status"]?.toString().orEmpty()
                    )
                },
                payments = payments
            )
        }
        patients.clear()
        patients.addAll(mapped)
    }

    fun searchPatients(query: String): List<ClinicPatient> {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) return patients
        return patients.filter {
            it.fullName.contains(normalizedQuery, ignoreCase = true) ||
                it.phone.contains(normalizedQuery) ||
                it.email.contains(normalizedQuery, ignoreCase = true)
        }
    }

    fun filterPatients(source: List<ClinicPatient>, filter: String): List<ClinicPatient> =
        when (filter) {
            "زيارات متعددة" -> source.filter { it.totalVisits >= 5 }
            "مرضى جدد" -> source.filter { it.totalVisits <= 1 }
            else -> source
        }

    fun findById(patientId: String): ClinicPatient? = patients.firstOrNull { it.patientId == patientId }
    fun findByPhone(phone: String): ClinicPatient? = patients.firstOrNull { it.phone == phone }

    fun addPatient(patient: ClinicPatient) {
        if (patients.none { it.phone == patient.phone }) patients.add(patient)
    }
}
