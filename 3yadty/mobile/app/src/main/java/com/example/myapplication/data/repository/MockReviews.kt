package com.example.myapplication.data.repository
import com.example.myapplication.domain.repository.*

import androidx.compose.runtime.mutableStateListOf
import com.example.myapplication.domain.models.PatientReview

object MockReviews : ReviewsRepository {
    private val reviews = mutableStateListOf<PatientReview>()
    override fun hasReview(reference: String) = reviews.any { it.reference == reference }
    override fun forClinic(id: Int) = reviews.filter { it.clinicId == id }
    override suspend fun add(reference: String, rating: Int, comment: String): Boolean {
        val booking = MockBookings.items.find { it.reference == reference && it.status == "Completed" } ?: return false
        if (rating !in 1..5 || comment.length > 500 || hasReview(reference)) return false
        reviews.add(PatientReview(reference, booking.clinicId, rating, comment.trim()))
        return true
    }
}
