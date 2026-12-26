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
import java.util.Date
import java.util.Locale

@RunWith(MockitoJUnitRunner::class)
class ClinicAppointmentsMockRepositoryTest {

    @Mock
    private lateinit var source: ClinicRemoteDataSource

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
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("Africa/Cairo") }.format(Date())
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
    fun absentPatientsCannotStart() {
        val repo = ClinicAppointmentsMockRepository
        repo.appointments.add(createAppointment("absent", 4))
        assertFalse(repo.startConsultation("absent"))
        assertTrue(repo.waitingQueue.isEmpty())
    }

    @Test
    fun serverOrderBeatsOriginalNumber() = runTest {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.appointmentsForClinic(1L)).thenReturn(listOf(4,6,7).map { number ->
            mapOf("appointment_date" to today(), "queue_number" to number, "status" to "checked_in",
                "queue_position" to if (number == 4) 6.5 else null)
        })
        ClinicAppointmentsMockRepository.refreshFromSupabase(source)
        assertEquals(listOf(6,4,7), ClinicAppointmentsMockRepository.waitingQueue.map { it.queueNumber })
    }

    @Test
    fun pastNoShowIsNotUpcomingOrEligible() = runTest {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.appointmentsForClinic(1L)).thenReturn(
            listOf(mapOf("status" to "no_show", "appointment_date" to "2000-01-01")))
        ClinicAppointmentsMockRepository.refreshFromSupabase(source)
        val visit = ClinicAppointmentsMockRepository.appointments.single()
        assertEquals("no_show", visit.statusCode)
        assertEquals("PAST", visit.categoryCode)
        assertFalse(visit.canArrive || visit.canEdit || visit.canCancel)
    }

    @Test
    fun cancellationEligibilityUsesAttendanceAndStart() {
        val booked = createAppointment("A", 1)
        assertTrue(booked.canCancel)
        val skipped = booked.copy(status = AppointmentStatus.SKIPPED.label)
        assertFalse(skipped.canCancel)
        assertTrue(skipped.copy(skipReason = "absent").canCancel)
        val manual = skipped.copy(skipReason = "manual", arrival = "10:00")
        assertTrue(manual.canCancel)
        assertFalse(manual.copy(started = true).canCancel)
        assertFalse(booked.copy(status = AppointmentStatus.NO_SHOW.label).canCancel)
    }

    @Test
    fun testWaitingQueue() {
        ClinicAppointmentsMockRepository.appointments.addAll(
            listOf(
                createAppointment("A3", 3, AppointmentStatus.CHECKED_IN.label),
                createAppointment("A1", 1, AppointmentStatus.CHECKED_IN.label),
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
            createAppointment("A1", 1, AppointmentStatus.CHECKED_IN.label)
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
                createAppointment("A1", 1, AppointmentStatus.CHECKED_IN.label),
                createAppointment("A2", 2, AppointmentStatus.CHECKED_IN.label)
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
                createAppointment("A1", 1, AppointmentStatus.CHECKED_IN.label),
                createAppointment("A2", 2, AppointmentStatus.CHECKED_IN.label)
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
                createAppointment("A1", 1, AppointmentStatus.CHECKED_IN.label),
                createAppointment("A2", 2, AppointmentStatus.CHECKED_IN.label),
                createAppointment("A3", 3, AppointmentStatus.CHECKED_IN.label)
            )
        )

        val postponed = ClinicAppointmentsMockRepository.postponePatient("A1")
        val result = ClinicAppointmentsMockRepository.findById("A1")
        val missingAppointment = ClinicAppointmentsMockRepository.postponePatient("missing")

        assertTrue(postponed)
        assertEquals(1, result?.queueNumber)
        assertEquals(AppointmentStatus.CHECKED_IN.label, result?.status)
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

    @Test
    // MAPS ROWS AND QUEUE
    fun refresh_mapsRowsAndSetsCurrentQueue() = runTest {
        val today = today()
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.appointmentsForClinic(1L)).thenReturn(
            listOf(
                mapOf(
                    "id" to "a1", "patient_name" to "أحمد", "phone" to "01012345678",
                    "scheduled_time" to "10:30:00", "queue_number" to 1, "source" to "online",
                    "status" to "confirmed", "appointment_date" to today, "visit_price" to 100,
                    "notes" to "note", "reference" to "REF1", "patient_profile_id" to "p1"
                ),
                mapOf(
                    "id" to "a2", "patient_name" to "محمود", "phone" to "01112345678",
                    "period_id" to "فترة مسائية", "queue_number" to 2, "source" to "manual",
                    "status" to "in_progress", "appointment_date" to "2099-01-01",
                    "visit_price" to "150"
                ),
                mapOf("id" to "a3", "status" to "completed", "appointment_date" to today),
                mapOf("id" to "a4", "status" to "cancelled", "appointment_date" to today)
            )
        )

        ClinicAppointmentsMockRepository.refreshFromSupabase(source)

        val appointments = ClinicAppointmentsMockRepository.appointments
        assertEquals(4, appointments.size)

        val first = appointments.first { it.appointmentId == "a1" }
        assertEquals("أحمد", first.patientName)
        assertEquals("01012345678", first.phone)
        assertEquals("10:30", first.time)
        assertEquals(1, first.queueNumber)
        assertEquals(AppointmentSource.APP.label, first.source)
        assertEquals(AppointmentStatus.CONFIRMED.label, first.status)
        assertEquals(AppointmentCategory.TODAY.label, first.category)
        assertEquals(AppointmentCategory.TODAY.label, first.scheduledCategory)
        assertEquals("REF1", first.reference)
        assertEquals("p1", first.patientId)
        assertEquals("100", first.price)
        assertEquals("note", first.notes)

        val second = appointments.first { it.appointmentId == "a2" }
        assertEquals("فترة مسائية", second.time)
        assertEquals(AppointmentSource.DIRECT.label, second.source)
        assertEquals(AppointmentStatus.IN_PROGRESS.label, second.status)
        assertEquals(AppointmentCategory.UPCOMING.label, second.category)
        assertEquals(AppointmentCategory.UPCOMING.label, second.scheduledCategory)
        assertEquals("150", second.price)

        assertEquals(
            AppointmentCategory.COMPLETED.label,
            appointments.first { it.appointmentId == "a3" }.category
        )
        assertEquals(
            AppointmentCategory.CANCELLED.label,
            appointments.first { it.appointmentId == "a4" }.category
        )
        assertEquals("a2", ClinicAppointmentsMockRepository.currentQueueAppointment?.appointmentId)
    }

    @Test
    // CLEARS OLD DATA
    fun refresh_emptyRows_clearsExistingAppointments() = runTest {
        ClinicAppointmentsMockRepository.appointments.add(
            ClinicAppointment(
                patientName = "قديم", phone = "010", time = "10:00", queueNumber = 1,
                source = AppointmentSource.APP.label, category = AppointmentCategory.TODAY.label,
                status = AppointmentStatus.PENDING.label
            )
        )
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.appointmentsForClinic(1L)).thenReturn(emptyList())

        ClinicAppointmentsMockRepository.refreshFromSupabase(source)

        assertTrue(ClinicAppointmentsMockRepository.appointments.isEmpty())
        assertNull(ClinicAppointmentsMockRepository.currentQueueAppointment)
    }

    @Test
    // PROPAGATES ERROR
    fun refresh_sourceFailure_propagatesAndKeepsOldData() = runTest {
        ClinicAppointmentsMockRepository.appointments.add(
            ClinicAppointment(
                patientName = "قديم", phone = "010", time = "10:00", queueNumber = 1,
                source = AppointmentSource.APP.label, category = AppointmentCategory.TODAY.label,
                status = AppointmentStatus.PENDING.label
            )
        )
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.appointmentsForClinic(1L)).thenThrow(IllegalStateException("boom"))

        val error = runCatching {
            ClinicAppointmentsMockRepository.refreshFromSupabase(source)
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals("boom", error?.message)
        assertEquals(1, ClinicAppointmentsMockRepository.appointments.size)
    }
}
