package com.example.myapplication

import com.example.myapplication.core.InputValidation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputValidationTest {
    @Test fun egyptianMobileValidation() {
        assertTrue(InputValidation.isValidEgyptianMobile("01012345678"))
        assertTrue(InputValidation.isValidEgyptianMobile(" 01112345678 "))
        assertFalse(InputValidation.isValidEgyptianMobile("0101234567"))
        assertFalse(InputValidation.isValidEgyptianMobile("02112345678"))
    }

    @Test fun emailValidation() {
        assertTrue(InputValidation.isValidEmail("user@example.com"))
        assertFalse(InputValidation.isValidEmail("user@"))
        assertFalse(InputValidation.isValidEmail("user example@mail.com"))
        assertFalse(InputValidation.isValidEmail("a".repeat(250) + "@example.com"))
    }

    @Test fun nameValidation() {
        assertTrue(InputValidation.isValidName("أحمد محمد"))
        assertTrue(InputValidation.isValidName("John Smith"))
        assertFalse(InputValidation.isValidName("  "))
        assertFalse(InputValidation.isValidName("12 34"))
        assertFalse(InputValidation.isValidName("ab"))
    }

    @Test fun amountValidation() {
        assertTrue(InputValidation.isValidPositiveAmount("250.50"))
        assertFalse(InputValidation.isValidPositiveAmount("0"))
        assertFalse(InputValidation.isValidPositiveAmount("-1"))
        assertFalse(InputValidation.isValidPositiveAmount("NaN"))
        assertFalse(InputValidation.isValidPositiveAmount("Infinity"))
    }

    @Test fun strictDateAndTimeValidation() {
        assertTrue(InputValidation.isValidIsoDate("2026-12-21"))
        assertFalse(InputValidation.isValidIsoDate("2026-02-30"))
        assertFalse(InputValidation.isValidIsoDate("21-12-2026"))
        assertTrue(InputValidation.isValidTime("23:59"))
        assertFalse(InputValidation.isValidTime("24:00"))
        assertFalse(InputValidation.isValidTime("9:30"))
    }
}
