package com.example.myapplication.data.repository

import com.example.myapplication.domain.repository.*

object PatientRepositories {
    val clinics: ClinicRepository = MockClinics
    val bookings: BookingRepository = MockBookings
    val favorites: FavoritesRepository = MockFavorites
    val reviews: ReviewsRepository = MockReviews
    val profile: ProfileRepository = MockPatientProfile
}
