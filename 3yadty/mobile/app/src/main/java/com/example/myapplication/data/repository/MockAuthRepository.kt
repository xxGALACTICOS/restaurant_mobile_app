package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.*

object MockAuthRepository : AuthRepository {
    override suspend fun login(identifier: String, password: String) = AuthSession(AccountRole.Patient, null)
}
