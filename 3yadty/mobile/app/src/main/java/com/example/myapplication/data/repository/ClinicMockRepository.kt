package com.example.myapplication.data.repository

import android.content.Context

data class ClinicMockAccount(
    val clinicName: String,
    val doctorName: String,
    val specialization: String,
    val phone: String,
    val price: String,
    val email: String,
    val address: String,
    val password: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val imageUri: String? = null
)

object ClinicMockRepository {
    private const val PREFS_NAME = "clinic_mock_account"
    private const val KEY_CLINIC_NAME = "clinic_name"
    private const val KEY_DOCTOR_NAME = "doctor_name"
    private const val KEY_SPECIALIZATION = "specialization"
    private const val KEY_PHONE = "phone"
    private const val KEY_PRICE = "price"
    private const val KEY_EMAIL = "email"
    private const val KEY_ADDRESS = "address"
    private const val KEY_PASSWORD = "password"
    private const val KEY_LATITUDE = "latitude"
    private const val KEY_LONGITUDE = "longitude"
    private const val KEY_IMAGE_URI = "image_uri"
    private const val KEY_REGISTERED = "registered"

    fun save(context: Context, account: ClinicMockAccount) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLINIC_NAME, account.clinicName)
            .putString(KEY_DOCTOR_NAME, account.doctorName)
            .putString(KEY_SPECIALIZATION, account.specialization)
            .putString(KEY_PHONE, account.phone)
            .putString(KEY_PRICE, account.price)
            .putString(KEY_EMAIL, account.email)
            .putString(KEY_ADDRESS, account.address)
            .putString(KEY_PASSWORD, account.password)
            .putString(KEY_LATITUDE, account.latitude?.toString())
            .putString(KEY_LONGITUDE, account.longitude?.toString())
            .putString(KEY_IMAGE_URI, account.imageUri)
            .putBoolean(KEY_REGISTERED, true)
            .apply()
    }

    fun getAccount(context: Context): ClinicMockAccount? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_REGISTERED, false)) return null
        return ClinicMockAccount(
            clinicName = prefs.getString(KEY_CLINIC_NAME, "").orEmpty(),
            doctorName = prefs.getString(KEY_DOCTOR_NAME, "").orEmpty(),
            specialization = prefs.getString(KEY_SPECIALIZATION, "").orEmpty(),
            phone = prefs.getString(KEY_PHONE, "").orEmpty(),
            price = prefs.getString(KEY_PRICE, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            address = prefs.getString(KEY_ADDRESS, "").orEmpty(),
            password = prefs.getString(KEY_PASSWORD, "").orEmpty(),
            latitude = prefs.getString(KEY_LATITUDE, null)?.toDoubleOrNull(),
            longitude = prefs.getString(KEY_LONGITUDE, null)?.toDoubleOrNull(),
            imageUri = prefs.getString(KEY_IMAGE_URI, null)
        )
    }

    fun clearAccount(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun findByIdentifier(context: Context, identifier: String): ClinicMockAccount? {
        val account = getAccount(context) ?: return null
        val value = identifier.trim()
        return account.takeIf {
            it.email.equals(value, ignoreCase = true) || it.phone == value
        }
    }
}
