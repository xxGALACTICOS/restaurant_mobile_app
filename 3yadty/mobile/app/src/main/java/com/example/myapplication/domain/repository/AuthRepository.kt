package com.example.myapplication.domain.repository

enum class AccountRole { Patient, Clinic }
data class AuthSession(val role: AccountRole, val accessToken: String?, val userId: String? = null)
interface AuthRepository {
    suspend fun login(identifier: String, password: String): AuthSession
}
