package com.example.myapplication.data.repository

import androidx.compose.runtime.mutableStateListOf
import com.example.myapplication.domain.models.PatientBooking

object MockBookings {
    private val bookings = mutableStateListOf<PatientBooking>()
    val items: List<PatientBooking> get() = bookings

    fun add(booking: PatientBooking) {
        bookings.add(booking)
    }
    fun cancel(reference: String) {
        val index = bookings.indexOfFirst { it.reference == reference && it.status == "Upcoming" }
        if (index >= 0) bookings[index] = bookings[index].copy(status = "Cancelled")
    }
}