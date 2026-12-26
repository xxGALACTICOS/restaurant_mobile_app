package com.example.myapplication.domain.repository

enum class AccountRole { Patient, Clinic }
data class AuthSession(val role: AccountRole, val accessToken: String?, val userId: String? = null)
interface AuthRepository {
    suspend fun login(identifier: String, password: String): AuthSession
    suspend fun registerPatient(name: String, phone: String, email: String, password: String): String
    suspend fun registerClinic(clinicName: String, doctorName: String, specialty: String, phone: String,
                               email: String, address: String, price: Double, latitude: Double?,
                               longitude: Double?, password: String, imageUri: String? = null): String
    suspend fun sendPasswordRecovery(email: String)
}
