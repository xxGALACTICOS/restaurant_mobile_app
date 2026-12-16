package com.example.myapplication.domain.repository

import com.example.myapplication.domain.models.*

interface ClinicRepository {
    val items: List<ClinicSummary>
}

interface BookingRepository {
    val items: List<PatientBooking>
    fun estimate(request: BookingRequest): BookingEstimate
    suspend fun create(request: BookingRequest): PatientBooking
    suspend fun cancel(reference: String)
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
