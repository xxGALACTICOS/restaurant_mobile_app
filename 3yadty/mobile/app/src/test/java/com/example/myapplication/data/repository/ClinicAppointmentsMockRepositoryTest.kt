package com.example.myapplication.data.repository

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ClinicAppointmentsMockRepositoryTest {


    @Before
    fun setUp() {
        clearRepository()
    }

    @After
    fun tearDown() {
        clearRepository()
    }

    private fun clearRepository() {
        ClinicAppointmentsMockRepository.currentQueueAppointment?.let {
            ClinicAppointmentsMockRepository.updateStatus(
                it.appointmentId,
                AppointmentStatus.CANCELLED
            )
        }
        ClinicAppointmentsMockRepository.appointments.clear()
    }

    private fun today(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun createAppointment(
        id: String,
        queueNumber: Int,
        status: String = AppointmentStatus.PENDING.label,
        category: String = AppointmentCategory.TODAY.label,
        scheduledCategory: String = AppointmentCategory.TODAY.label
    ): ClinicAppointment {
        return ClinicAppointment(
            patientName = "Patient $id",
            phone = "010000000$id",
            time = "10:00",
            queueNumber = queueNumber,
            source = AppointmentSource.DIRECT.label,
            category = category,
            status = status,
            appointmentDate = today(),
            appointmentId = id,
            scheduledCategory = scheduledCategory
        )
    }

    @Test
    fun testFindByIdAndPhone() {
        val patient = createAppointment("A1", 1)
        ClinicAppointmentsMockRepository.appointments.add(patient)

        val byId = ClinicAppointmentsMockRepository.findById("A1")
        val byPhone = ClinicAppointmentsMockRepository.findByPhone(patient.phone)
        val missingId = ClinicAppointmentsMockRepository.findById("missing")
        val missingPhone = ClinicAppointmentsMockRepository.findByPhone("missing")

        assertEquals(patient, byId)
        assertEquals(patient, byPhone)
        assertNull(missingId)
        assertNull(missingPhone)
    }

    @Test
    fun testAddManualAppointment() {
        ClinicAppointmentsMockRepository.appointments.add(
            createAppointment("A1", 3)
        )

        val added = ClinicAppointmentsMockRepository.addManualAppointment(
            patientName = "New Patient",
            phone = "01012345678",
            date = today(),
            period = "10:00",
            price = "200",
            notes = "First visit",
            isToday = true
        )

        assertEquals(4, added.queueNumber)
        assertEquals(AppointmentSource.DIRECT.label, added.source)
        assertEquals(AppointmentStatus.PENDING.label, added.status)
        assertEquals(AppointmentCategory.TODAY.label, added.category)
        assertTrue(ClinicAppointmentsMockRepository.appointments.contains(added))
    }

    @Test
    fun testWaitingQueue() {
        ClinicAppointmentsMockRepository.appointments.addAll(
            listOf(
                createAppointment("A3", 3),
                createAppointment("A1", 1),
                createAppointment(
                    "A4", 4,
                    status = AppointmentStatus.SKIPPED.label
                ),
                createAppointment(
                    "A5", 5,
                    category = AppointmentCategory.CANCELLED.label
                ),
                createAppointment(
                    "A6", 6,
                    category = AppointmentCategory.COMPLETED.label
                ),
                createAppointment(
                    "A7", 7,
                    scheduledCategory = AppointmentCategory.UPCOMING.label
                )
            )
        )


        val result = ClinicAppointmentsMockRepository.waitingQueue


        assertEquals(listOf("A1", "A3"), result.map { it.appointmentId })
    }

    @Test
    fun testUpdateStatus() {
        ClinicAppointmentsMockRepository.appointments.add(
            createAppointment("A1", 1)
        )


        val updated = ClinicAppointmentsMockRepository.updateStatus(
            "A1",
            AppointmentStatus.CANCELLED
        )
        val result = ClinicAppointmentsMockRepository.findById("A1")
        val missingAppointment = ClinicAppointmentsMockRepository.updateStatus(
            "missing",
            AppointmentStatus.COMPLETED
        )


        assertTrue(updated)
        assertEquals(AppointmentStatus.CANCELLED.label, result?.status)
        assertEquals(AppointmentCategory.CANCELLED.label, result?.category)
        assertFalse(missingAppointment)
    }

    @Test
    fun testStartConsultation() {
        ClinicAppointmentsMockRepository.appointments.addAll(
            listOf(
                createAppointment("A1", 1),
                createAppointment("A2", 2)
            )
        )

        val firstStarted = ClinicAppointmentsMockRepository.startConsultation("A1")
        val secondStarted = ClinicAppointmentsMockRepository.startConsultation("A2")
        assertTrue(firstStarted)
        assertFalse(secondStarted)
        assertEquals(
            "A1",
            ClinicAppointmentsMockRepository.currentQueueAppointment?.appointmentId
        )
        assertEquals(
            AppointmentStatus.IN_PROGRESS.label,
            ClinicAppointmentsMockRepository.findById("A1")?.status
        )
    }

    @Test
    fun testFinishCurrentConsultation() {
        ClinicAppointmentsMockRepository.appointments.addAll(
            listOf(
                createAppointment("A1", 1),
                createAppointment("A2", 2)
            )
        )
        ClinicAppointmentsMockRepository.startConsultation("A1")


        val finished = ClinicAppointmentsMockRepository.finishCurrentConsultation()


        assertTrue(finished)
        assertEquals(
            AppointmentStatus.COMPLETED.label,
            ClinicAppointmentsMockRepository.findById("A1")?.status
        )
        assertEquals(
            "A2",
            ClinicAppointmentsMockRepository.currentQueueAppointment?.appointmentId
        )
        assertEquals(
            AppointmentStatus.IN_PROGRESS.label,
            ClinicAppointmentsMockRepository.findById("A2")?.status
        )
    }

    @Test
    fun testPostponePatient() {
        ClinicAppointmentsMockRepository.appointments.addAll(
            listOf(
                createAppointment("A1", 1),
                createAppointment("A2", 2),
                createAppointment("A3", 3)
            )
        )


        val postponed = ClinicAppointmentsMockRepository.postponePatient("A1")
        val result = ClinicAppointmentsMockRepository.findById("A1")
        val missingAppointment = ClinicAppointmentsMockRepository.postponePatient("missing")


        assertTrue(postponed)
        assertEquals(4, result?.queueNumber)
        assertEquals(AppointmentStatus.PENDING.label, result?.status)
        assertFalse(missingAppointment)
    }

    @Test
    fun testUpdateAppointment() {

        ClinicAppointmentsMockRepository.appointments.add(
            createAppointment("A1", 1)
        )


        val updated = ClinicAppointmentsMockRepository.updateAppointment(
            appointmentId = "A1",
            patientName = "Updated Patient",
            phone = "01099999999",
            date = "2099-01-15",
            period = "12:30",
            price = "250",
            notes = "Updated notes"
        )
        val result = ClinicAppointmentsMockRepository.findById("A1")
        val missingAppointment = ClinicAppointmentsMockRepository.updateAppointment(
            "missing", "Name", "Phone", today(), "10:00", "100", ""
        )
        assertTrue(updated)
        assertEquals("Updated Patient", result?.patientName)
        assertEquals("01099999999", result?.phone)
        assertEquals("2099-01-15", result?.appointmentDate)
        assertEquals("12:30", result?.time)
        assertEquals("250", result?.price)
        assertEquals("Updated notes", result?.notes)
        assertEquals(AppointmentCategory.UPCOMING.label, result?.category)
        assertEquals(AppointmentCategory.UPCOMING.label, result?.scheduledCategory)
        assertFalse(missingAppointment)
    }
}