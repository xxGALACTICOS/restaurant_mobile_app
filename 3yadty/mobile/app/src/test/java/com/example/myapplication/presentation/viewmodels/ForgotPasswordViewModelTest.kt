package com.example.myapplication.presentation.viewmodels

import com.example.myapplication.domain.repository.AuthRepository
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
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnitRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(MockitoJUnitRunner::class)
class ForgotPasswordViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Mock
    private lateinit var repository: AuthRepository

    private lateinit var viewModel: ForgotPasswordViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = ForgotPasswordViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    // INVALID EMAIL
    fun send_invalidEmail_setsErrorAndDoesNotCallRepository() = runTest(dispatcher) {
        viewModel.email = "bad-email"

        viewModel.send()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertFalse(viewModel.sent)
        assertEquals("أدخل بريداً إلكترونياً صحيحاً", viewModel.error)
        verifyNoInteractions(repository)
    }

    @Test
    // SUCCESSFUL SEND
    fun send_success_trimsEmailSetsSentAndCallsRepository() = runTest(dispatcher) {
        `when`(repository.sendPasswordRecovery("user@example.com")).thenReturn(Unit)
        viewModel.email = "  user@example.com  "

        viewModel.send()

        assertTrue(viewModel.loading)
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertTrue(viewModel.sent)
        assertNull(viewModel.error)
        verify(repository).sendPasswordRecovery("user@example.com")
    }

    @Test
    // REPOSITORY EXCEPTION
    fun send_repositoryFailure_setsErrorAndKeepsSentFalse() = runTest(dispatcher) {
        `when`(repository.sendPasswordRecovery("user@example.com"))
            .thenThrow(IllegalStateException("البريد الإلكتروني غير مسجل"))
        viewModel.email = "user@example.com"

        viewModel.send()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertFalse(viewModel.sent)
        assertEquals("البريد الإلكتروني غير مسجل", viewModel.error)
        verify(repository).sendPasswordRecovery("user@example.com")
    }

    @Test
    // SENT GUARD
    fun send_afterAlreadySent_ignoresSecondCall() = runTest(dispatcher) {
        `when`(repository.sendPasswordRecovery("user@example.com")).thenReturn(Unit)
        viewModel.email = "user@example.com"

        viewModel.send()
        advanceUntilIdle()
        viewModel.send()
        advanceUntilIdle()

        assertTrue(viewModel.sent)
        verify(repository, times(1)).sendPasswordRecovery("user@example.com")
    }

    @Test
    // LOADING GUARD
    fun send_whileLoading_ignoresSecondCall() = runTest(dispatcher) {
        `when`(repository.sendPasswordRecovery("user@example.com")).thenReturn(Unit)
        viewModel.email = "user@example.com"

        viewModel.send()
        viewModel.send()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertTrue(viewModel.sent)
        verify(repository, times(1)).sendPasswordRecovery("user@example.com")
    }
}
