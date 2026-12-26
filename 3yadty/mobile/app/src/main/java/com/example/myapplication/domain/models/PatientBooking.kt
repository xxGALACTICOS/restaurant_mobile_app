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
    val databaseStatus: String = "",
    val canCancel: Boolean = false,
    val cancellation: String = ""
)

internal fun Map<String, Any?>.cancellationDetails(): String {
    val actor = when (get("cancelled_by_role")) {
        "clinic" -> "العيادة"
        "patient" -> "المريض"
        else -> return ""
    }
    val time = get("cancelled_at")?.toString()?.let { raw ->
        runCatching {
            val input = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US)
            val instant = input.parse(raw.replace(Regex("[.][0-9]+"), ""))
            java.text.SimpleDateFormat("yyyy-MM-dd  hh:mm a", java.util.Locale("ar","EG")).apply {
                timeZone = java.util.TimeZone.getTimeZone("Africa/Cairo")
            }.format(requireNotNull(instant))
        }.getOrDefault(raw)
    }
    return listOfNotNull("ألغى الحجز: $actor", time, get("cancellation_reason")?.toString())
        .joinToString("\n")
}
