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
class ClinicRegistrationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Mock
    private lateinit var repository: AuthRepository

    private lateinit var viewModel: ClinicRegistrationViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = ClinicRegistrationViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fillValidForm() {
        viewModel.clinicName = "عيادة الشفاء"
        viewModel.doctorName = "د. أحمد"
        viewModel.specialization = "باطنة"
        viewModel.phone = "01012345678"
        viewModel.price = "150"
        viewModel.email = "clinic@example.com"
        viewModel.address = "شارع التحرير، القاهرة"
        viewModel.password = "password123"
        viewModel.confirmPassword = "password123"
        viewModel.selectedLatitude = 30.0444
        viewModel.selectedLongitude = 31.2357
    }

    @Test
    // ALL FIELDS INVALID
    fun validate_allFieldsInvalid_setsEveryError() {
        viewModel.clinicName = "a"
        viewModel.doctorName = "b"
        viewModel.specialization = " "
        viewModel.phone = "123"
        viewModel.price = "-5"
        viewModel.email = "bad-email"
        viewModel.address = "abc"
        viewModel.password = "short"
        viewModel.confirmPassword = "different"

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals(
            setOf(
                "clinicName", "doctorName", "specialization", "phone",
                "price", "email", "address", "password", "confirmPassword"
            ),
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
    // INVALID PARTIAL LOCATION
    fun validate_onlyLatitudeSet_setsLocationError() {
        fillValidForm()
        viewModel.selectedLatitude = 30.0444
        viewModel.selectedLongitude = null

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals("حدد موقعاً صحيحاً على الخريطة", viewModel.errors["location"])
        assertEquals(setOf("location"), viewModel.errors.keys)
    }

    @Test
    // LOCATION OUT OF RANGE
    fun validate_outOfRangeLocation_setsLocationError() {
        fillValidForm()
        viewModel.selectedLatitude = 91.0
        viewModel.selectedLongitude = 181.0

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals("حدد موقعاً صحيحاً على الخريطة", viewModel.errors["location"])
    }

    @Test
    // NON-FINITE LOCATION
    fun validate_nonFiniteLocation_setsLocationError() {
        fillValidForm()
        viewModel.selectedLatitude = Double.NaN
        viewModel.selectedLongitude = 31.2357

        val valid = viewModel.validate()

        assertFalse(valid)
        assertEquals("حدد موقعاً صحيحاً على الخريطة", viewModel.errors["location"])
    }

    @Test
    // SUCCESSFUL REGISTRATION
    fun register_success_setsMessageClearsPasswordsAndCallsRepository() = runTest(dispatcher) {
        `when`(
            repository.registerClinic(
                "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
                "clinic@example.com", "شارع التحرير، القاهرة",
                150.0, 30.0444, 31.2357, "password123"
            )
        ).thenReturn("تم إنشاء حساب العيادة بنجاح.")
        fillValidForm()

        viewModel.register()

        assertTrue(viewModel.loading)
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.errorMessage)
        assertEquals("تم إنشاء حساب العيادة بنجاح.", viewModel.successMessage)
        assertEquals("", viewModel.password)
        assertEquals("", viewModel.confirmPassword)
        verify(repository).registerClinic(
            "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
            "clinic@example.com", "شارع التحرير، القاهرة",
            150.0, 30.0444, 31.2357, "password123"
        )
    }

    @Test
    // IMAGE WARNING APPENDED
    fun register_withImageUri_appendsStorageWarning() = runTest(dispatcher) {
        `when`(
            repository.registerClinic(
                "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
                "clinic@example.com", "شارع التحرير، القاهرة",
                150.0, 30.0444, 31.2357, "password123"
            )
        ).thenReturn("تم إنشاء حساب العيادة بنجاح.")
        fillValidForm()
        viewModel.imageUri = "content://clinic-image.jpg"

        viewModel.register()
        advanceUntilIdle()

        assertEquals(
            "تم إنشاء حساب العيادة بنجاح. لم يتم رفع صورة العيادة لأن Storage لم يتم إعداده بعد.",
            viewModel.successMessage
        )
        assertEquals("", viewModel.password)
        assertEquals("", viewModel.confirmPassword)
    }

    @Test
    // REPOSITORY EXCEPTION
    fun register_repositoryFailure_setsErrorAndKeepsPasswords() = runTest(dispatcher) {
        `when`(
            repository.registerClinic(
                "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
                "clinic@example.com", "شارع التحرير، القاهرة",
                150.0, 30.0444, 31.2357, "password123"
            )
        ).thenThrow(IllegalStateException("البريد الإلكتروني مسجل بالفعل"))
        fillValidForm()

        viewModel.register()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertNull(viewModel.successMessage)
        assertEquals("البريد الإلكتروني مسجل بالفعل", viewModel.errorMessage)
        assertEquals("password123", viewModel.password)
        assertEquals("password123", viewModel.confirmPassword)
        verify(repository).registerClinic(
            "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
            "clinic@example.com", "شارع التحرير، القاهرة",
            150.0, 30.0444, 31.2357, "password123"
        )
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
        `when`(
            repository.registerClinic(
                "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
                "clinic@example.com", "شارع التحرير، القاهرة",
                150.0, 30.0444, 31.2357, "password123"
            )
        ).thenReturn("تم إنشاء حساب العيادة بنجاح.")
        fillValidForm()

        viewModel.register()
        viewModel.register()
        advanceUntilIdle()

        assertFalse(viewModel.loading)
        assertEquals("تم إنشاء حساب العيادة بنجاح.", viewModel.successMessage)
        verify(repository, times(1)).registerClinic(
            "عيادة الشفاء", "د. أحمد", "باطنة", "01012345678",
            "clinic@example.com", "شارع التحرير، القاهرة",
            150.0, 30.0444, 31.2357, "password123"
        )
    }
}
