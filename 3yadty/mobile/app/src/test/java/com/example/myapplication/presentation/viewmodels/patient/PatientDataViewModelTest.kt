package com.example.myapplication.presentation.viewmodels.patient

import com.example.myapplication.domain.models.PatientReview
import com.example.myapplication.domain.repository.BookingRepository
import com.example.myapplication.domain.repository.ClinicRepository
import com.example.myapplication.domain.repository.FavoritesRepository
import com.example.myapplication.domain.repository.ProfileRepository
import com.example.myapplication.domain.repository.ReviewsRepository
import com.example.myapplication.fixtures.demoBooking
import com.example.myapplication.fixtures.demoClinics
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
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.MockitoAnnotations

@OptIn(ExperimentalCoroutinesApi::class)
class PatientDataViewModelTest {

    @Mock
    private lateinit var clinics: ClinicRepository

    @Mock
    private lateinit var bookings: BookingRepository

    @Mock
    private lateinit var favorites: FavoritesRepository

    @Mock
    private lateinit var reviews: ReviewsRepository

    @Mock
    private lateinit var profile: ProfileRepository

    private lateinit var mocks: AutoCloseable
    private var refreshCalls = 0
    private var refreshFailure: Exception? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        mocks = MockitoAnnotations.openMocks(this)
        refreshCalls = 0
        refreshFailure = null
        `when`(profile.name).thenReturn("Ahmed Mohamed")
        `when`(profile.phone).thenReturn("01012345678")
        `when`(profile.email).thenReturn("ahmed@example.com")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mocks.close()
    }

    private fun createViewModel() = PatientDataViewModel(
        clinics, bookings, favorites, reviews, profile
    ) {
        refreshCalls++
        refreshFailure?.let { throw it }
    }

    @Test
    fun testLoadData() = runTest {
        // Arrange + Act
        val vm = createViewModel()
        assertTrue(vm.loading)

        advanceUntilIdle()

        // Assert
        assertEquals(1, refreshCalls)
        assertFalse(vm.loading)
        assertNull(vm.error)
    }

    @Test
    fun testLoadDataFailure() = runTest {
        // Arrange
        refreshFailure = RuntimeException("load failed")
        val vm = createViewModel()

        // Act
        advanceUntilIdle()

        // Assert
        assertEquals("load failed", vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testRefreshData() = runTest {
        // Arrange
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.refresh()
        assertTrue(vm.loading)
        advanceUntilIdle()

        // Assert
        assertEquals(2, refreshCalls)
        assertFalse(vm.loading)
    }

    @Test
    fun testPatientData() {
        // Arrange
        val clinic = demoClinics.first()
        val booking = demoBooking
        val review = PatientReview("REF-1", 1, 5, "Excellent")
        `when`(clinics.items).thenReturn(listOf(clinic))
        `when`(bookings.items).thenReturn(listOf(booking))
        `when`(favorites.contains(1)).thenReturn(true)
        `when`(favorites.contains(2)).thenReturn(false)
        `when`(reviews.hasReview("REF-1")).thenReturn(true)
        `when`(reviews.hasReview("REF-2")).thenReturn(false)
        `when`(reviews.forClinic(1)).thenReturn(listOf(review))

        // Act
        val vm = createViewModel()

        // Assert
        assertEquals(listOf(clinic), vm.clinicItems)
        assertEquals(listOf(booking), vm.bookingItems)
        assertEquals("Ahmed Mohamed", vm.name)
        assertEquals("01012345678", vm.phone)
        assertEquals("ahmed@example.com", vm.email)
        assertTrue(vm.isFavorite(1))
        assertFalse(vm.isFavorite(2))
        assertTrue(vm.hasReview("REF-1"))
        assertFalse(vm.hasReview("REF-2"))
        assertEquals(listOf(review), vm.clinicReviews(1))
        verify(favorites).contains(1)
        verify(reviews).hasReview("REF-1")
    }

    @Test
    fun testToggleFavorite() = runTest {
        // Arrange
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.toggleFavorite(5)
        assertTrue(vm.loading)
        advanceUntilIdle()

        // Assert
        verify(favorites, times(1)).toggle(5)
        assertNull(vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testRemoveFavorite() = runTest {
        // Arrange
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.removeFavorite(3)
        advanceUntilIdle()

        // Assert
        verify(favorites, times(1)).remove(3)
        assertNull(vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testCancelBooking() = runTest {
        // Arrange
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.cancelBooking("REF-1")
        advanceUntilIdle()

        // Assert
        verify(bookings, times(1)).cancel("REF-1")
        assertNull(vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testCancelBookingFailure() = runTest {
        // Arrange
        `when`(bookings.cancel("REF-1")).thenThrow(RuntimeException("cancel failed"))
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.cancelBooking("REF-1")
        advanceUntilIdle()

        // Assert
        assertEquals("cancel failed", vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testSubmitReview() = runTest {
        // Arrange
        `when`(reviews.add("REF-1", 5, "Excellent")).thenReturn(true)
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.submitReview("REF-1", 5, "Excellent")
        advanceUntilIdle()

        // Assert
        verify(reviews, times(1)).add("REF-1", 5, "Excellent")
        assertNull(vm.reviewError)
        assertNull(vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testSubmitReviewFailure() = runTest {
        // Arrange
        `when`(reviews.add("REF-1", 5, "Excellent")).thenReturn(false)
        val vm = createViewModel()
        advanceUntilIdle()

        // Act
        vm.submitReview("REF-1", 5, "Excellent")
        advanceUntilIdle()

        // Assert
        assertEquals("تعذر حفظ التقييم. تحقق من الحجز وصلاحيات الحساب.", vm.reviewError)
        assertNull(vm.error)
        assertFalse(vm.loading)
    }
}
