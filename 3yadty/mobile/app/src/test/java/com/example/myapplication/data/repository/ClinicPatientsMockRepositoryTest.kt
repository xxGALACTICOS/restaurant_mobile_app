package com.example.myapplication.data.repository

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClinicPatientsMockRepositoryTest {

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
        val mona = patient(patientId = "2", fullName = "Mona Hassan")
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
}
