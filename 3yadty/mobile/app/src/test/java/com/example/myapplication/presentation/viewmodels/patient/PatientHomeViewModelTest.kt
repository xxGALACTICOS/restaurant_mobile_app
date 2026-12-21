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
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.MockitoAnnotations

@OptIn(ExperimentalCoroutinesApi::class)
class PatientHomeViewModelTest {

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

    private fun createViewModel() = PatientHomeViewModel(clinicsRepository) {
        refreshCalls++
        refreshFailure?.let { throw it }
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
    fun testDefaultClinics() {
        // Arrange
        val vm = createViewModel()

        // Act
        val result = vm.filteredClinics

        // Assert
        assertEquals(demoClinics, result)
        verify(clinicsRepository, times(1)).items
    }

    @Test
    fun testFilterBySpecialty() {
        // Arrange
        val vm = createViewModel()

        // Act
        vm.specialty = "أمراض جلدية"
        val result = vm.filteredClinics.map { it.id }

        // Assert
        assertEquals(listOf(1, 2, 3), result)
    }

    @Test
    fun testSearchByName() {
        // Arrange
        val vm = createViewModel()

        // Act
        vm.query = "النور"
        val result = vm.filteredClinics.map { it.id }

        // Assert
        assertEquals(listOf(1), result)
    }

    @Test
    fun testBlankQuery() {
        // Arrange
        val vm = createViewModel()
        vm.specialty = "أمراض القلب"

        // Act
        vm.query = "   "
        val result = vm.filteredClinics.map { it.id }

        // Assert
        assertEquals(listOf(6), result)
    }
}
