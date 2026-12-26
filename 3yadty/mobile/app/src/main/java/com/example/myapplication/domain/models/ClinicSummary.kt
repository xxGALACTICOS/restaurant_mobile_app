package com.example.myapplication.domain.models

data class ClinicSummary(
    val id: Int,
    val name: String,
    val doctor: String,
    val specialty: String,
    val area: String,
    val price: Int,
    val waitingMinutes: Int,
    val distance: Double,
    val rating: Double,
    val waitingPatients: Int,
    val openNow: Boolean,
    val availableToday: Boolean,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val imagePath: String? = null
)
