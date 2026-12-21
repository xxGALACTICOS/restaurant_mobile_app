package com.example.myapplication.domain.models

data class PatientBooking(
    val reference: String,
    val clinicId: Int,
    val date: String,
    val period: String,
    val patientName: String,
    val notes: String,
    val queueNumber: Int,
    val waitingMinutes: Int,
    val status: String = "Upcoming",
    val appointmentId: String = "",
    val databaseStatus: String = ""
)
