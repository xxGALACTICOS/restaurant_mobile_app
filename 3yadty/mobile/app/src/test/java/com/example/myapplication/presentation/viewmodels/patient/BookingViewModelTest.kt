package com.example.myapplication.presentation.viewmodels.patient

import com.example.myapplication.domain.models.BookingEstimate
import com.example.myapplication.domain.models.BookingRequest
import com.example.myapplication.domain.models.PatientBooking
import com.example.myapplication.domain.repository.BookingRepository
import com.example.myapplication.domain.repository.ProfileRepository
import com.example.myapplication.fixtures.demoClinics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.Mockito.*
import org.mockito.MockitoAnnotations
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class BookingViewModelTest {

    @Mock
    private lateinit var repository: BookingRepository

    @Mock
    private lateinit var profile: ProfileRepository

    private lateinit var vm: BookingViewModel
    private lateinit var mocks: AutoCloseable

    private val clinic = demoClinics.first()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        mocks = MockitoAnnotations.openMocks(this)
        `when`(profile.name).thenReturn("Ahmed")
        vm = BookingViewModel(repository, profile)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mocks.close()
    }

    @Test
    fun confirmRejectsEmptyPatientName() {
        // Arrange
        vm.name = ""

        // Act
        vm.confirm(clinic)

        // Assert
        assertEquals("أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً)", vm.error)
        assertNull(vm.confirmed)
        assertFalse(vm.loading)
        verifyNoInteractions(repository)
    }

    @Test
    fun expectedQueueReturnsEstimatedQueueNumber() {
        // Arrange
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val request = BookingRequest(clinic.id, date, "evening", "Ahmed", "")
        `when`(repository.estimate(request)).thenReturn(BookingEstimate(3, 25))

        // Act
        val result = vm.expectedQueue(clinic)

        // Assert
        assertEquals(3, result)
        verify(repository, times(1)).estimate(request)
    }

    @Test
    fun expectedWaitReturnsEstimatedWaitingMinutes() {
        // Arrange
        val request = bookingRequest()
        `when`(repository.estimate(request)).thenReturn(BookingEstimate(3, 25))

        // Act
        val result = vm.expectedWait(clinic)

        // Assert
        assertEquals(25, result)
        verify(repository, times(1)).estimate(request)
    }

    @Test
    fun confirmRejectsShortPatientName() {
        // Arrange
        vm.name = "Al"

        // Act
        vm.confirm(clinic)

        // Assert
        assertEquals("أدخل اسم المريض بشكل صحيح (3 إلى 150 حرفاً)", vm.error)
        assertNull(vm.confirmed)
        assertFalse(vm.loading)
        verifyNoInteractions(repository)
    }

    @Test
    fun confirmRejectsLongNotes() {
        // Arrange
        vm.notes = "a".repeat(1001)

        // Act
        vm.confirm(clinic)

        // Assert
        assertEquals("الملاحظات يجب ألا تتجاوز 1000 حرف", vm.error)
        assertNull(vm.confirmed)
        assertFalse(vm.loading)
        verifyNoInteractions(repository)
    }

    @Test
    fun confirmCreatesBookingSuccessfully() = runTest {
        // Arrange
        val request = bookingRequest()
        val booking = sampleBooking(request)
        `when`(repository.create(request)).thenReturn(booking)

        // Act
        vm.confirm(clinic)
        advanceUntilIdle()

        // Assert
        assertEquals(booking, vm.confirmed)
        assertNull(vm.error)
        assertFalse(vm.loading)
        verify(repository, times(1)).create(request)
    }

    @Test
    fun confirmShowsErrorWhenBookingFails() = runTest {
        // Arrange
        val request = bookingRequest()
        `when`(repository.create(request)).thenThrow(RuntimeException("Booking failed"))

        // Act
        vm.confirm(clinic)
        advanceUntilIdle()

        // Assert
        assertEquals("Booking failed", vm.error)
        assertNull(vm.confirmed)
        assertFalse(vm.loading)
        verify(repository, times(1)).create(request)
    }

    @Test
    fun confirmPreventsDuplicateBookingWhileLoading() = runTest {
        // Arrange
        val request = bookingRequest()
        val booking = sampleBooking(request)
        `when`(repository.create(request)).thenReturn(booking)

        // Act
        vm.confirm(clinic)
        assertTrue(vm.loading)
        vm.confirm(clinic)
        advanceUntilIdle()

        // Assert
        assertEquals(booking, vm.confirmed)
        assertFalse(vm.loading)
        verify(repository, times(1)).create(request)
    }

    private fun bookingRequest(): BookingRequest {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return BookingRequest(clinic.id, date, "evening", "Ahmed", "")
    }

    private fun sampleBooking(request: BookingRequest) = PatientBooking(
        reference = "BOOK-001",
        clinicId = request.clinicId,
        date = request.date,
        period = request.periodId,
        patientName = request.patientName,
        notes = request.notes,
        queueNumber = 3,
        waitingMinutes = 25
    )
}
