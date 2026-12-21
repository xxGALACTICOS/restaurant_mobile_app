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
class PatientRegistrationViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Mock
    private lateinit var repository: AuthRepository

    private lateinit var viewModel: PatientRegistrationViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = PatientRegistrationViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fillValidForm() {
        viewModel.name = "أحمد محمود"
        viewModel.phone = "01012345678"
        viewModel.email = "ahmed@example.com"
        viewModel.password = "password123"
        viewModel.confirmPassword = "password123"
        viewModel.acceptedTerms = true
    }

    @Test
    // ALL FIELDS INVALID
    fun validate_allFieldsInvalid_setsEveryError() {
        viewModel.name = "a"
        viewModel.phone = "123"
        viewModel.email = "bad-email"
        viewModel.password = "short"
        viewModel.confirmPassword = "different"
        viewModel.acceptedTerms = false

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals(
            setOf("name", "phone", "email", "password", "confirm", "terms"),
            viewModel.errors.keys
        )
        verifyNoInteractions(repository)
    }

    @Test
    // VALID FORM PASSES
    fun validate_validInput_clearsErrors() {
        fillValidForm()

        val valid = viewModel.validate()

        assertTrue(valid)
        assertTrue(viewModel.errors.isEmpty())
        verifyNoInteractions(repository)
    }

    @Test
    // SUCCESSFUL REGISTRATION
    fun register_success_setsMessageClearsPasswordsAndCallsRepository() = runTest(dispatcher) {
        `when`(repository.registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123"))
            .thenReturn("تم إنشاء حساب المريض بنجاح.")
        fillValidForm()

        viewModel.register()

        assertTrue(viewModel.loading)
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.errorMessage)
        assertEquals("تم إنشاء حساب المريض بنجاح.", viewModel.successMessage)
        assertEquals("", viewModel.password)
        assertEquals("", viewModel.confirmPassword)
        verify(repository).registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123")
    }

    @Test
    // REPOSITORY EXCEPTION
    fun register_repositoryFailure_setsErrorAndKeepsPasswords() = runTest(dispatcher) {
        `when`(repository.registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123"))
            .thenThrow(IllegalStateException("البريد الإلكتروني مسجل بالفعل"))
        fillValidForm()

        viewModel.register()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.successMessage)
        assertEquals("البريد الإلكتروني مسجل بالفعل", viewModel.errorMessage)
        assertEquals("password123", viewModel.password)
        assertEquals("password123", viewModel.confirmPassword)
        verify(repository).registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123")
    }

    @Test
    // INVALID INPUT BLOCKED
    fun register_invalidInput_doesNotCallRepository() = runTest(dispatcher) {
        viewModel.email = "bad-email"

        viewModel.register()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.successMessage)
        verifyNoInteractions(repository)
    }

    @Test
    // LOADING GUARD
    fun register_whileLoading_ignoresSecondCall() = runTest(dispatcher) {
        `when`(repository.registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123"))
            .thenReturn("تم إنشاء حساب المريض بنجاح.")
        fillValidForm()

        viewModel.register()
        viewModel.register()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertEquals("تم إنشاء حساب المريض بنجاح.", viewModel.successMessage)
        verify(repository, times(1)).registerPatient("أحمد محمود", "01012345678", "ahmed@example.com", "password123")
    }
}
