package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnitRunner
import java.text.SimpleDateFormat
import java.util.Locale

@RunWith(MockitoJUnitRunner::class)
class ClinicPatientsMockRepositoryTest {

    @Mock
    private lateinit var source: ClinicRemoteDataSource

    @Before
    fun setUp() {
        ClinicPatientsMockRepository.patients.clear()
    }

    @After
    fun tearDown() {
        ClinicPatientsMockRepository.patients.clear()
    }

    @Test
    fun searchPatients_returnsAllPatientsWhenQueryIsBlank() {
        val first = patient(patientId = "1", fullName = "Ahmed Ali")
        val second = patient(patientId = "2", fullName = "Mona Hassan")
        ClinicPatientsMockRepository.patients.addAll(listOf(first, second))

        val result = ClinicPatientsMockRepository.searchPatients("   ")

        assertEquals(2, result.size)
        assertEquals(listOf(first, second), result)
    }

    @Test
    fun searchPatients_findsNameWithoutCaseSensitivity() {
        val ahmed = patient(fullName = "Ahmed Mohamed")
        val mona = patient(
            patientId = "2",
            fullName = "Mona Hassan",
            phone = "01198765432",
            email = "mona@example.com"
        )
        ClinicPatientsMockRepository.patients.addAll(listOf(ahmed, mona))

        val result = ClinicPatientsMockRepository.searchPatients("ahmed")

        assertEquals(listOf(ahmed), result)
    }

    @Test
    fun searchPatients_findsPatientByPhone() {
        val ahmed = patient(phone = "01012345678")
        val mona = patient(patientId = "2", fullName = "Mona Hassan", phone = "01198765432")
        ClinicPatientsMockRepository.patients.addAll(listOf(ahmed, mona))

        val result = ClinicPatientsMockRepository.searchPatients("12345")

        assertEquals(listOf(ahmed), result)
    }

    @Test
    fun filterPatients_returnsPatientsWithAtLeastFiveVisitsForMultipleVisitsFilter() {
        val frequent = patient(patientId = "1", totalVisits = 5)
        val occasional = patient(patientId = "2", totalVisits = 4)
        ClinicPatientsMockRepository.patients.addAll(listOf(frequent, occasional))

        val result = ClinicPatientsMockRepository.filterPatients(
            ClinicPatientsMockRepository.patients,
            "زيارات متعددة"
        )

        assertEquals(listOf(frequent), result)
    }

    @Test
    fun filterPatients_returnsPatientsWithZeroOrOneVisitForNewPatientsFilter() {
        val newPatient = patient(patientId = "1", totalVisits = 1)
        val noVisits = patient(patientId = "2", totalVisits = 0)
        val returning = patient(patientId = "3", totalVisits = 2)
        val source = listOf(newPatient, noVisits, returning)

        val result = ClinicPatientsMockRepository.filterPatients(source, "مرضى جدد")

        assertEquals(listOf(newPatient, noVisits), result)
    }

    @Test
    fun filterPatients_returnsOriginalSourceForUnknownFilter() {
        val first = patient(patientId = "1", totalVisits = 1)
        val second = patient(patientId = "2", totalVisits = 7)
        val source = listOf(first, second)

        val result = ClinicPatientsMockRepository.filterPatients(source, "الكل")

        assertSame(source, result)
    }

    @Test
    fun findById_returnsMatchingPatientOrNull() {
        val expected = patient(patientId = "patient-1")
        ClinicPatientsMockRepository.patients.add(expected)

        assertEquals(expected, ClinicPatientsMockRepository.findById("patient-1"))
        assertNull(ClinicPatientsMockRepository.findById("missing"))
    }

    @Test
    fun findByPhone_returnsMatchingPatientOrNull() {
        val expected = patient(phone = "01000000000")
        ClinicPatientsMockRepository.patients.add(expected)

        assertEquals(expected, ClinicPatientsMockRepository.findByPhone("01000000000"))
        assertNull(ClinicPatientsMockRepository.findByPhone("01111111111"))
    }

    @Test
    fun addPatient_addsPatientWhenPhoneIsNotAlreadyRegistered() {
        val expected = patient(phone = "01012345678")

        ClinicPatientsMockRepository.addPatient(expected)

        assertEquals(1, ClinicPatientsMockRepository.patients.size)
        assertEquals(expected, ClinicPatientsMockRepository.patients.first())
    }

    @Test
    fun addPatient_doesNotAddPatientWithDuplicatePhone() {
        val existing = patient(patientId = "1", phone = "01012345678")
        val duplicate = patient(patientId = "2", fullName = "Different Patient", phone = "01012345678")
        ClinicPatientsMockRepository.patients.add(existing)

        ClinicPatientsMockRepository.addPatient(duplicate)

        assertEquals(1, ClinicPatientsMockRepository.patients.size)
        assertEquals(existing, ClinicPatientsMockRepository.patients.first())
    }

    private fun patient(
        patientId: String = "patient-1",
        fullName: String = "Ahmed Mohamed",
        phone: String = "01012345678",
        totalVisits: Int = 3,
        lastVisitDate: String = "20 December 2026",
        email: String = "ahmed@example.com"
    ) = ClinicPatient(
        patientId = patientId,
        fullName = fullName,
        phone = phone,
        totalVisits = totalVisits,
        lastVisitDate = lastVisitDate,
        email = email
    )

    private fun formatDate(value: String): String {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value) ?: return value
        return SimpleDateFormat("dd MMMM yyyy", Locale("ar", "EG")).format(parsed)
    }

    @Test
    // MAPS PATIENTS VISITS PAYMENTS
    fun refresh_mapsPatientsVisitsAndPayments() = runTest {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.clinicPatients(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "cp1", "patient_profile_id" to "pp1",
                    "full_name" to "أحمد محمود", "phone" to "01012345678",
                    "email" to "ahmed@example.com"
                ),
                mapOf(
                    "id" to "cp2", "patient_profile_id" to null,
                    "full_name" to "سارة علي", "phone" to "01112345678",
                    "email" to ""
                )
            )
        )
        `when`(source.appointmentsForClinic(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "ap1", "clinic_patient_id" to "cp1",
                    "appointment_date" to "2026-12-20", "scheduled_time" to "10:00:00",
                    "status" to "completed"
                ),
                mapOf(
                    "id" to "ap2", "patient_profile_id" to "pp1",
                    "appointment_date" to "2026-12-21", "scheduled_time" to "11:30:00",
                    "status" to "pending"
                ),
                mapOf(
                    "id" to "ap3", "clinic_patient_id" to "cp2",
                    "appointment_date" to "2026-12-19", "scheduled_time" to "09:00",
                    "status" to "completed"
                )
            )
        )
        `when`(source.transactions(1L)).thenReturn(
            listOf(
                mapOf(
                    "appointment_id" to "ap2", "amount" to 150, "category" to "كشف",
                    "transaction_date" to "2026-12-21", "payment_method" to "نقدي"
                ),
                mapOf(
                    "appointment_id" to "ap3", "amount" to "75", "category" to "",
                    "type" to "income", "transaction_date" to "2026-12-19",
                    "payment_method" to "كارت"
                )
            )
        )

        ClinicPatientsMockRepository.refreshFromSupabase(source)

        val patients = ClinicPatientsMockRepository.patients
        assertEquals(2, patients.size)

        val ahmed = patients.first { it.patientId == "cp1" }
        assertEquals("أحمد محمود", ahmed.fullName)
        assertEquals("01012345678", ahmed.phone)
        assertEquals("ahmed@example.com", ahmed.email)
        assertEquals(2, ahmed.totalVisits)
        assertEquals(formatDate("2026-12-21"), ahmed.lastVisitDate)
        assertEquals(listOf("2026-12-21", "2026-12-20"), ahmed.visits.map { it.date })
        assertEquals("موعد عيادة", ahmed.visits.first().title)
        assertEquals("11:30", ahmed.visits.first().time)
        assertEquals("pending", ahmed.visits.first().status)
        assertEquals(1, ahmed.payments.size)
        assertEquals("كشف", ahmed.payments.first().title)
        assertEquals("2026-12-21", ahmed.payments.first().date)
        assertEquals("نقدي", ahmed.payments.first().method)
        assertEquals(150, ahmed.payments.first().amount)

        val sara = patients.first { it.patientId == "cp2" }
        assertEquals(1, sara.totalVisits)
        assertEquals(formatDate("2026-12-19"), sara.lastVisitDate)
        assertEquals("income", sara.payments.first().title)
        assertEquals(75, sara.payments.first().amount)
    }

    @Test
    // PATIENT WITHOUT VISITS
    fun refresh_patientWithoutVisits_setsEmptyVisitState() = runTest {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.clinicPatients(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "cp3", "patient_profile_id" to null,
                    "full_name" to "منى حسن", "phone" to "01212345678"
                )
            )
        )
        `when`(source.appointmentsForClinic(1L)).thenReturn(emptyList())
        `when`(source.transactions(1L)).thenReturn(emptyList())

        ClinicPatientsMockRepository.refreshFromSupabase(source)

        val patient = ClinicPatientsMockRepository.patients.single()
        assertEquals(0, patient.totalVisits)
        assertEquals("لا توجد زيارات", patient.lastVisitDate)
        assertTrue(patient.visits.isEmpty())
        assertTrue(patient.payments.isEmpty())
    }

    @Test
    // CLEARS OLD DATA
    fun refresh_emptyRows_clearsExistingPatients() = runTest {
        ClinicPatientsMockRepository.patients.add(
            ClinicPatient(
                patientId = "old", fullName = "قديم", phone = "010",
                totalVisits = 0, lastVisitDate = "لا توجد زيارات"
            )
        )
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.clinicPatients(1L)).thenReturn(emptyList())
        `when`(source.appointmentsForClinic(1L)).thenReturn(emptyList())
        `when`(source.transactions(1L)).thenReturn(emptyList())

        ClinicPatientsMockRepository.refreshFromSupabase(source)

        assertTrue(ClinicPatientsMockRepository.patients.isEmpty())
    }
}
