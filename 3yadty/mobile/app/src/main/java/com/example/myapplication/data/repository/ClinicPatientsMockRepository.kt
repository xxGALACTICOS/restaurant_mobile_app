package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf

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
    val patients = mutableStateListOf(
        ClinicPatient(
            "patient-001", "أحمد محمود علي", "01012345678", 12, "12 ديسمبر 2026",
            "ahmed.mahmoud@gmail.com",
            listOf(
                ClinicPatientVisit("كشف جلدية", "12 ديسمبر 2026", "03:30 م", "مكتمل"),
                ClinicPatientVisit("استشارة متابعة", "28 نوفمبر 2026", "05:00 م", "مكتمل")
            ),
            listOf(
                ClinicPatientPayment("كشف — 12 ديسمبر", "12 ديسمبر 2026", "نقداً بالعيادة", 300),
                ClinicPatientPayment("استشارة — 28 نوفمبر", "28 نوفمبر 2026", "محفظة إلكترونية", 150)
            )
        ),
        ClinicPatient(
            "patient-002", "نورهان السيد", "01098765432", 3, "16 ديسمبر 2026",
            "nourhan.elsayed@example.com",
            listOf(
                ClinicPatientVisit("كشف جلدية", "16 ديسمبر 2026", "02:45 م", "جاري الكشف"),
                ClinicPatientVisit("متابعة", "30 نوفمبر 2026", "04:00 م", "مكتمل")
            ),
            listOf(
                ClinicPatientPayment("كشف — 16 ديسمبر", "16 ديسمبر 2026", "نقداً بالعيادة", 300)
            )
        ),
        ClinicPatient(
            "patient-003", "كريم مصطفى", "01122334455", 2, "5 ديسمبر 2026",
            "karim.mostafa@example.com",
            listOf(ClinicPatientVisit("جلسة علاجية", "5 ديسمبر 2026", "03:00 م", "مكتمل")),
            listOf(ClinicPatientPayment("جلسة علاجية", "5 ديسمبر 2026", "محفظة إلكترونية", 600))
        ),
        ClinicPatient(
            "patient-004", "محمد سمير", "01234567890", 1, "16 ديسمبر 2026",
            "mohamed.samir@example.com",
            listOf(ClinicPatientVisit("كشف أول مرة", "16 ديسمبر 2026", "01:30 م", "مكتمل")),
            listOf(ClinicPatientPayment("كشف أول مرة", "16 ديسمبر 2026", "نقداً بالعيادة", 300))
        )
    )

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
