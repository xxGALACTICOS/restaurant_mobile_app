package com.example.myapplication.presentation.viewmodels

import com.example.myapplication.data.repository.AppointmentCategory
import com.example.myapplication.data.repository.AppointmentSource
import com.example.myapplication.data.repository.AppointmentStatus
import com.example.myapplication.data.repository.ClinicAppointment
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.domain.repository.ClinicAppointmentsSource
import com.example.myapplication.domain.repository.ClinicFinanceSource
import com.example.myapplication.domain.repository.ClinicInfoSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnitRunner
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(MockitoJUnitRunner::class)
class ClinicDashboardViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Mock
    private lateinit var appointmentsSource: ClinicAppointmentsSource

    @Mock
    private lateinit var financeSource: ClinicFinanceSource

    @Mock
    private lateinit var clinicInfoSource: ClinicInfoSource

    private lateinit var viewModel: ClinicDashboardViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        infoSource: ClinicInfoSource = clinicInfoSource
    ) {
        viewModel = ClinicDashboardViewModel(appointmentsSource, financeSource, infoSource)
    }

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun money(value: Double): String =
        NumberFormat.getNumberInstance(Locale("ar", "EG")).format(value)

    private suspend fun stubInitSuccess(
        clinic: Map<String, Any?> = mapOf(
            "name" to "عيادة الشفاء",
            "doctor_name" to "د. أحمد",
            "specialty" to "باطنة"
        )
    ) {
        `when`(appointmentsSource.refresh()).thenReturn(Unit)
        `when`(clinicInfoSource.loadClinic()).thenReturn(clinic)
        `when`(financeSource.refresh()).thenReturn(Unit)
    }

    private fun appointment(
        patientName: String = "أحمد",
        queueNumber: Int = 1,
        category: AppointmentCategory = AppointmentCategory.TODAY,
        status: AppointmentStatus = AppointmentStatus.PENDING,
        time: String = "10:00",
        source: AppointmentSource = AppointmentSource.APP
    ) = ClinicAppointment(
        patientName = patientName,
        phone = "01012345678",
        time = time,
        queueNumber = queueNumber,
        source = source.label,
        category = category.label,
        status = status.label,
        scheduledCategory = category.label
    )

    @Test
    // LOADING STATE
    fun init_setsLoadingTrueThenFalseAfterLoad() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val delayedInfoSource = object : ClinicInfoSource {
            override suspend fun loadClinic(): Map<String, Any?>? {
                gate.await()
                return mapOf(
                    "name" to "عيادة الشفاء",
                    "doctor_name" to "د. أحمد",
                    "specialty" to "باطنة"
                )
            }
        }
        `when`(appointmentsSource.refresh()).thenReturn(Unit)
        `when`(financeSource.refresh()).thenReturn(Unit)
        createViewModel(delayedInfoSource)

        assertTrue(viewModel.loading)
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.error)
        verify(appointmentsSource).refresh()
        verify(financeSource).refresh()
    }

    @Test
    // CLINIC INFO LOADED
    fun init_loadsClinicInfo() = runTest(dispatcher) {
        stubInitSuccess(
            mapOf(
                "name" to "عيادة الشفاء",
                "doctor_name" to "د. أحمد",
                "specialty" to "باطنة"
            )
        )
        createViewModel()
        advanceUntilIdle()

        assertEquals("عيادة الشفاء", viewModel.clinicName)
        assertEquals("د. أحمد", viewModel.doctorName)
        assertEquals("باطنة", viewModel.specialization)
        assertNull(viewModel.error)
        verify(clinicInfoSource).loadClinic()
    }

    @Test
    // CLINIC NAME FALLBACK
    fun init_blankClinicInfo_usesFallbackNames() = runTest(dispatcher) {
        stubInitSuccess(emptyMap())
        createViewModel()
        advanceUntilIdle()

        assertEquals("العيادة", viewModel.clinicName)
        assertEquals("الطبيب", viewModel.doctorName)
        assertEquals("", viewModel.specialization)
        assertNull(viewModel.error)
    }

    @Test
    // LOAD ERROR
    fun init_loadFailure_setsErrorAndStopsFinanceRefresh() = runTest(dispatcher) {
        `when`(appointmentsSource.refresh()).thenReturn(Unit)
        `when`(clinicInfoSource.loadClinic())
            .thenThrow(IllegalStateException("فشل تحميل العيادة"))
        createViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertEquals("فشل تحميل العيادة", viewModel.error)
        assertEquals("العيادة", viewModel.clinicName)
        assertEquals("الطبيب", viewModel.doctorName)
        verify(financeSource, never()).refresh()
    }

    @Test
    // CURRENT QUEUE
    fun currentQueue_returnsCurrentAppointmentInfo() = runTest(dispatcher) {
        stubInitSuccess()
        `when`(appointmentsSource.currentQueueAppointment)
            .thenReturn(appointment(patientName = "محمود", queueNumber = 5))
        createViewModel()
        advanceUntilIdle()

        assertEquals("محمود", viewModel.currentPatientName)
        assertEquals(5, viewModel.currentQueueNumber)
    }

    @Test
    // QUEUE EMPTY FALLBACK
    fun currentQueue_null_returnsFallbackValues() = runTest(dispatcher) {
        stubInitSuccess()
        createViewModel()
        advanceUntilIdle()

        assertEquals("لا يوجد مريض حالياً", viewModel.currentPatientName)
        assertEquals(0, viewModel.currentQueueNumber)
    }

    @Test
    // TODAY APPOINTMENTS
    fun todayAppointments_countsOnlyTodayAndCompletedToday() = runTest(dispatcher) {
        stubInitSuccess()
        val appointments = listOf(
            appointment(queueNumber = 1, category = AppointmentCategory.TODAY, status = AppointmentStatus.PENDING),
            appointment(
                queueNumber = 2,
                category = AppointmentCategory.TODAY,
                status = AppointmentStatus.COMPLETED
            ),
            appointment(queueNumber = 3, category = AppointmentCategory.UPCOMING, status = AppointmentStatus.PENDING)
        )
        `when`(appointmentsSource.appointments).thenReturn(appointments)
        createViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.totalAppointments)
        assertEquals(1, viewModel.completedAppointments)
    }

    @Test
    // WAITING COUNT
    fun waitingPatients_returnsWaitingQueueSize() = runTest(dispatcher) {
        stubInitSuccess()
        `when`(appointmentsSource.waitingQueue)
            .thenReturn(listOf(appointment(queueNumber = 1), appointment(queueNumber = 2)))
        createViewModel()
        advanceUntilIdle()

        assertEquals(2, viewModel.waitingPatients)
    }

    @Test
    // UPCOMING APPOINTMENTS
    fun upcomingAppointments_filtersSortsTakesFiveAndMaps() = runTest(dispatcher) {
        stubInitSuccess()
        val appointments = listOf(
            appointment(patientName = "A", queueNumber = 5, category = AppointmentCategory.TODAY, time = "10:00"),
            appointment(patientName = "B", queueNumber = 1, category = AppointmentCategory.UPCOMING, time = "09:00"),
            appointment(patientName = "C", queueNumber = 3, category = AppointmentCategory.TODAY, time = "11:00"),
            appointment(patientName = "D", queueNumber = 2, category = AppointmentCategory.UPCOMING, time = "09:30"),
            appointment(patientName = "E", queueNumber = 4, category = AppointmentCategory.TODAY, time = "12:00"),
            appointment(patientName = "F", queueNumber = 6, category = AppointmentCategory.UPCOMING, time = "13:00"),
            appointment(patientName = "G", queueNumber = 0, category = AppointmentCategory.COMPLETED)
        )
        `when`(appointmentsSource.appointments).thenReturn(appointments)
        createViewModel()
        advanceUntilIdle()

        val result = viewModel.upcomingAppointments
        assertEquals(5, result.size)
        assertEquals(listOf("B", "D", "C", "E", "A"), result.map { it.patientName })
        assertEquals(1, result.first().queueNumber)
        assertEquals("09:00", result.first().time)
        assertEquals(AppointmentSource.APP.label, result.first().source)
        assertEquals(AppointmentStatus.PENDING.label, result.first().status)
    }

    @Test
    // TODAY FINANCE
    fun todayFinance_formatsRevenueExpensesAndNetProfit() = runTest(dispatcher) {
        stubInitSuccess()
        val date = today()
        `when`(financeSource.totalForDate(FinanceTransactionType.INCOME, date)).thenReturn(500.0)
        `when`(financeSource.totalForDate(FinanceTransactionType.EXPENSE, date)).thenReturn(120.0)
        createViewModel()
        advanceUntilIdle()

        assertEquals(money(500.0), viewModel.todayRevenue)
        assertEquals(money(120.0), viewModel.todayExpenses)
        assertEquals(money(380.0), viewModel.todayNetProfit)
    }
}
