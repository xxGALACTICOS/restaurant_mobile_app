package com.example.myapplication.presentation.viewmodels

import com.example.myapplication.domain.repository.AccountRole
import com.example.myapplication.domain.repository.AuthRepository
import com.example.myapplication.domain.repository.AuthSession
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
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Mock
    private lateinit var repository: AuthRepository

    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = LoginViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    // EMPTY EMAIL VALIDATION
    fun validate_emptyEmail_setsIdentifierError() {
        viewModel.identifier = ""
        viewModel.password = "password123"

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals("أدخل البريد الإلكتروني", viewModel.identifierError)
        assertNull(viewModel.passwordError)
        verifyNoInteractions(repository)
    }

    @Test
    // INVALID EMAIL AND PASSWORD
    fun validate_invalidEmailAndShortPassword_setsBothErrors() {
        viewModel.identifier = "not-an-email"
        viewModel.password = "1234567"

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals("أدخل بريداً إلكترونياً صحيحاً", viewModel.identifierError)
        assertEquals("كلمة المرور يجب أن تكون من 8 إلى 72 حرفاً.", viewModel.passwordError)
        verifyNoInteractions(repository)
    }

    @Test
    // PASSWORD TOO LONG
    fun validate_tooLongPassword_setsPasswordError() {
        viewModel.identifier = "user@example.com"
        viewModel.password = "a".repeat(73)

        val valid = viewModel.validate()

        assertFalse(valid)
        assertNull(viewModel.identifierError)
        assertEquals("كلمة المرور يجب أن تكون من 8 إلى 72 حرفاً.", viewModel.passwordError)
        verifyNoInteractions(repository)
    }

    @Test
    // SUCCESSFUL LOGIN
    fun login_success_setsLoadingSessionAndClearsPassword() = runTest(dispatcher) {
        val session = AuthSession(AccountRole.Patient, "access-token", "user-1")
        `when`(repository.login("user@example.com", "password123")).thenReturn(session)
        viewModel.identifier = "  user@example.com  "
        viewModel.password = "password123"

        viewModel.login()

        assertTrue(viewModel.loading)
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.error)
        assertEquals(session, viewModel.session)
        assertEquals("", viewModel.password)
        verify(repository).login("user@example.com", "password123")
    }

    @Test
    // REPOSITORY EXCEPTION
    fun login_repositoryFailure_setsErrorAndKeepsSessionNull() = runTest(dispatcher) {
        `when`(repository.login("user@example.com", "password123"))
            .thenThrow(IllegalStateException("البريد أو كلمة المرور غير صحيحة"))
        viewModel.identifier = "user@example.com"
        viewModel.password = "password123"

        viewModel.login()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.session)
        assertEquals("البريد أو كلمة المرور غير صحيحة", viewModel.error)
        assertEquals("password123", viewModel.password)
        verify(repository).login("user@example.com", "password123")
    }

    @Test
    // INVALID INPUT BLOCKED
    fun login_invalidInput_doesNotCallRepository() = runTest(dispatcher) {
        viewModel.identifier = "bad-email"
        viewModel.password = "short"

        viewModel.login()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.session)
        verifyNoInteractions(repository)
    }

    @Test
    // LOADING GUARD
    fun login_whileLoading_ignoresSecondCall() = runTest(dispatcher) {
        val session = AuthSession(AccountRole.Clinic, "access-token", "clinic-1")
        `when`(repository.login("clinic@example.com", "password123")).thenReturn(session)
        viewModel.identifier = "clinic@example.com"
        viewModel.password = "password123"

        viewModel.login()
        viewModel.login()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertEquals(session, viewModel.session)
        verify(repository, times(1)).login("clinic@example.com", "password123")
    }
}
