package com.example.myapplication.presentation.viewmodels

import androidx.lifecycle.ViewModel

data class DashboardAppointment(
    val patientName: String,
    val queueNumber: Int,
    val time: String,
    val source: String,
    val status: String
)

class ClinicDashboardViewModel : ViewModel() {
    // Temporary local values until the clinic backend is connected.
    val clinicName = "عيادة النور التخصصية"
    val doctorName = "د. أحمد محمد"
    val currentPatientName = "محمود عبد الرحمن"
    val currentQueueNumber = 8

    val waitingPatients = 4
    val totalAppointments = 18
    val completedAppointments = 11

    val todayRevenue = "3,300"
    val todayExpenses = "450"
    val todayNetProfit = "2,850"

    val upcomingAppointments = listOf(
        DashboardAppointment("نورهان السيد", 9, "02:45 م", "مسجلة حضور", "التالي"),
        DashboardAppointment("كريم مصطفى", 10, "03:00 م", "حجز مباشر", "في الانتظار")
    )
}
