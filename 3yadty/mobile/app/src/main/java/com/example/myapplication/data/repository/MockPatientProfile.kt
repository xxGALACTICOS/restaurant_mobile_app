package com.example.myapplication.data.repository
import com.example.myapplication.domain.repository.*

import androidx.compose.runtime.*

object MockPatientProfile : ProfileRepository {
    override var name by mutableStateOf("أحمد محمود علي")
    override var phone by mutableStateOf("01012345678")
    override var email by mutableStateOf("ahmed@example.com")
    override var imageUri by mutableStateOf<String?>(null)
    override suspend fun update(name: String, phone: String, email: String, imageUri: String?) {
        this.name = name; this.phone = phone; this.email = email; this.imageUri = imageUri
    }
}
