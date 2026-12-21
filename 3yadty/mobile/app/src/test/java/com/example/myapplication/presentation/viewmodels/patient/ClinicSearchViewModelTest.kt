package com.example.myapplication.presentation.viewmodels.patient

import com.example.myapplication.domain.repository.ClinicRepository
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
import org.mockito.MockitoAnnotations

@OptIn(ExperimentalCoroutinesApi::class)
class ClinicSearchViewModelTest {

    @Mock
    private lateinit var clinicsRepository: ClinicRepository

    private lateinit var mocks: AutoCloseable
    private var refreshCalls = 0
    private var refreshFailure: Exception? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        mocks = MockitoAnnotations.openMocks(this)
        refreshCalls = 0
        refreshFailure = null
        `when`(clinicsRepository.items).thenReturn(demoClinics)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        mocks.close()
    }

    private fun createViewModel() = ClinicSearchViewModel(clinicsRepository) {
        refreshCalls++
        refreshFailure?.let { throw it }
    }

    private fun ids(filters: ClinicFilters = ClinicFilters(), query: String = "") = createViewModel().let { vm ->
        vm.query = query
        vm.results(filters).map { it.id }
    }

    @Test
    fun testLoadClinics() = runTest {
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
    fun testLoadClinicsFailure() = runTest {
        // Arrange
        refreshFailure = RuntimeException("network is down")
        val vm = createViewModel()

        // Act
        advanceUntilIdle()

        // Assert
        assertEquals("network is down", vm.error)
        assertFalse(vm.loading)
    }

    @Test
    fun testSearchByName() {
        // Act
        val result = ids(query = "النور")

        // Assert
        assertEquals(listOf(1), result)
    }

    @Test
    fun testFilterBySpecialty() {
        // Arrange
        val filters = ClinicFilters(specialty = "أمراض جلدية")

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(1, 2, 3), result)
    }

    @Test
    fun testFilterByPrice() {
        // Arrange
        val filters = ClinicFilters(maxPrice = 250)

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(2, 7, 4), result)
    }

    @Test
    fun testFilterByDistance() {
        // Arrange
        val filters = ClinicFilters(maxDistance = 2)

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(1, 2), result)
    }

    @Test
    fun testFilterByWaitingTime() {
        // Arrange
        val filters = ClinicFilters(maxWait = 15)

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(2, 7, 5), result)
    }

    @Test
    fun testFilterByRating() {
        // Arrange
        val filters = ClinicFilters(minRating = 4.6)

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(1, 2, 3, 5), result)
    }

    @Test
    fun testFilterOpenClinics() {
        // Arrange
        val filters = ClinicFilters(openOnly = true)

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(1, 2, 7, 3, 4), result)
    }

    @Test
    fun testSortByPrice() {
        // Arrange
        val filters = ClinicFilters(sort = "الأقل سعراً")

        // Act
        val result = ids(filters)

        // Assert
        assertEquals(listOf(7, 2, 4, 1, 3, 5, 6), result)
    }
}
