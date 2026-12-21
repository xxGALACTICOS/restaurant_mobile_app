package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.ClinicRemoteDataSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnitRunner

@RunWith(MockitoJUnitRunner::class)
class ClinicStatusMockRepositoryTest {

    @Mock
    private lateinit var source: ClinicRemoteDataSource

    private suspend fun refreshWith(settings: Map<String, Any?>?) {
        `when`(source.currentClinicId()).thenReturn(1L)
        `when`(source.clinicSettings(1L)).thenReturn(settings)
        ClinicStatusMockRepository.refreshFromSupabase(source)
    }

    @Test
    // OPEN CLINIC
    fun refresh_openSettings_marksClinicOpen() = runTest {
        refreshWith(mapOf("is_open" to true, "temporary_closure" to false))

        assertTrue(ClinicStatusMockRepository.isOpen())
    }

    @Test
    // TEMP CLOSED
    fun refresh_temporaryClosure_marksClinicClosed() = runTest {
        refreshWith(mapOf("is_open" to true, "temporary_closure" to true))

        assertFalse(ClinicStatusMockRepository.isOpen())
    }

    @Test
    // CLOSED FLAG
    fun refresh_isOpenFalse_marksClinicClosed() = runTest {
        refreshWith(mapOf("is_open" to false, "temporary_closure" to false))

        assertFalse(ClinicStatusMockRepository.isOpen())
    }

    @Test
    // MISSING SETTINGS DEFAULT OPEN
    fun refresh_nullSettings_defaultsToOpen() = runTest {
        refreshWith(null)

        assertTrue(ClinicStatusMockRepository.isOpen())
    }
}

