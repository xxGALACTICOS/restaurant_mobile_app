package com.example.myapplication.domain.models

data class BookingRequest(val clinicId: Int, val date: String, val periodId: String, val patientName: String, val notes: String)
data class BookingEstimate(val queueNumber: Int, val waitingMinutes: Int)
