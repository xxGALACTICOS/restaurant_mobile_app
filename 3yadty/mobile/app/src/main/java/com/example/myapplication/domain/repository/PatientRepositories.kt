package com.example.myapplication.domain.repository

import com.example.myapplication.domain.models.*

interface ClinicRepository {
    val items: List<ClinicSummary>
}

data class BookingSlot(val date: String, val window: String, val number: Int, val waitMinutes: Int)

interface BookingRepository {
    val items: List<PatientBooking>
    suspend fun slots(clinicId: Int): List<BookingSlot>
    suspend fun create(request: BookingRequest): PatientBooking
    suspend fun cancel(reference: String, reason: String? = null)
}

interface FavoritesRepository {
    fun contains(id: Int): Boolean
    suspend fun toggle(id: Int)
    suspend fun remove(id: Int)
}

interface ReviewsRepository {
    fun hasReview(reference: String): Boolean
    fun forClinic(id: Int): List<PatientReview>
    suspend fun add(reference: String, rating: Int, comment: String): Boolean
}

interface ProfileRepository {
    var name: String
    var phone: String
    var email: String
    var imageUri: String?
    suspend fun update(name: String, phone: String, email: String, imageUri: String?)
}
