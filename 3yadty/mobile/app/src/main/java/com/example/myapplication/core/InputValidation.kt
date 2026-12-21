package com.example.myapplication.core

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

object InputValidation {
    private val egyptianMobile = Regex("^01[0125][0-9]{8}$")
    private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun isValidEgyptianMobile(value: String): Boolean =
        egyptianMobile.matches(value.trim())

    fun isValidEmail(value: String): Boolean {
        val normalized = value.trim()
        return normalized.length in 6..254 && emailPattern.matches(normalized)
    }

    fun isValidName(value: String, minLength: Int = 3, maxLength: Int = 100): Boolean {
        val normalized = value.trim()
        return normalized.length in minLength..maxLength &&
            normalized.any(Char::isLetter) &&
            normalized.none(Char::isISOControl)
    }

    fun isValidPositiveAmount(value: String, max: Double = 1_000_000.0): Boolean {
        val amount = value.trim().toDoubleOrNull() ?: return false
        return amount.isFinite() && amount > 0.0 && amount <= max
    }

    fun isValidIsoDate(value: String): Boolean {
        val normalized = value.trim()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(normalized)) return false
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val position = ParsePosition(0)
        val parsed = parser.parse(normalized, position) ?: return false
        return position.index == normalized.length && parser.format(parsed) == normalized
    }

    fun isValidTime(value: String): Boolean =
        Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$").matches(value.trim())
}
