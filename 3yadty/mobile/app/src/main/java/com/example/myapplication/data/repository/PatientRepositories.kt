package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.*

object PatientRepositories {
    val clinics: ClinicRepository = SupabaseClinicRepository
    val bookings: BookingRepository = SupabaseBookingRepository
    val favorites: FavoritesRepository = SupabaseFavoritesRepository
    val reviews: ReviewsRepository = SupabaseReviewsRepository
    val profile: ProfileRepository = SupabaseProfileRepository
}
