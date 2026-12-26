package com.example.myapplication.presentation.viewmodels.patient

import com.example.myapplication.domain.repository.BookingSlot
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

    private val slot = BookingSlot("2030-04-12", "13:00-15:00", 3, 25)

    @Test
    fun usesServerWindowsAndEstimate() = runTest {
        val later = slot.copy(window = "16:00-21:00")
        val tomorrow = slot.copy(date = "2030-04-13", number = 1)
        `when`(repository.slots(clinic.id)).thenReturn(listOf(slot, later, tomorrow))
        vm.refresh(clinic)
        advanceUntilIdle()
        assertEquals(3, vm.selected?.number)
        assertEquals(25, vm.selected?.waitMinutes)
        assertEquals(2, vm.dates.size)
        vm.select(later)
        assertEquals(later, vm.selected)
        vm.chooseDate(tomorrow.date)
        assertEquals(tomorrow, vm.selected)
    }

    @Test
    fun emptyOrFailedRefreshClearsSelection() = runTest {
        `when`(repository.slots(clinic.id)).thenReturn(listOf(slot)).thenReturn(emptyList())
            .thenThrow(RuntimeException("offline"))
        vm.refresh(clinic)
        advanceUntilIdle()
        vm.refresh(clinic)
        advanceUntilIdle()
        assertNull(vm.selected)
        assertTrue(vm.loaded)
        vm.confirm(clinic)
        assertNotNull(vm.error)
        vm.refresh(clinic)
        advanceUntilIdle()
        assertFalse(vm.loaded)
        assertNull(vm.selected)
        assertNotNull(vm.error)
        verify(repository, times(3)).slots(clinic.id)
        verifyNoMoreInteractions(repository)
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
        `when`(repository.slots(clinic.id)).thenReturn(listOf(slot))
        vm.refresh(clinic)
        advanceUntilIdle()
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
        `when`(repository.slots(clinic.id)).thenReturn(listOf(slot))
        vm.refresh(clinic)
        advanceUntilIdle()
        val request = bookingRequest()
        `when`(repository.create(request)).thenThrow(RuntimeException("Booking failed"))

        // Act
        vm.confirm(clinic)
        advanceUntilIdle()

        // Assert
        assertNotNull(vm.error)
        assertNull(vm.selected)
        assertNull(vm.confirmed)
        assertFalse(vm.loading)
        verify(repository, times(1)).create(request)
    }

    @Test
    fun confirmPreventsDuplicateBookingWhileLoading() = runTest {
        // Arrange
        `when`(repository.slots(clinic.id)).thenReturn(listOf(slot))
        vm.refresh(clinic)
        advanceUntilIdle()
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
        return BookingRequest(clinic.id, slot.date, slot.window, "Ahmed", "")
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
