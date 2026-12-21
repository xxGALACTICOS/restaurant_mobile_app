package com.example.myapplication.data.repository

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class BookingValidationRules(
    val clinicOpen: Boolean = true,
    val temporaryClosure: Boolean = false,
    val dayIndex: Int?,
    val dayEnabled: Boolean = true,
    val shiftStart: String = "13:00",
    val shiftEnd: String = "22:00",
    val breakStart: String = "18:00",
    val breakEnd: String = "18:30",
    val dailyLimit: Int = 25,
    val bookedCount: Int = 0
)

object ClinicWorkingHoursMockRepository {


    fun validateBookingRules(
        date: String,
        period: String,
        rules: BookingValidationRules
    ): String? {
        if (!rules.clinicOpen) return "العيادة مغلقة حالياً ولا يمكن إضافة حجوزات"
        if (rules.temporaryClosure) return "الحجوزات متوقفة بسبب الإغلاق المؤقت"

        val parsedDayIndex = getDayIndex(date) ?: return "تاريخ الموعد غير صحيح"
        val dayIndex = rules.dayIndex ?: return "تاريخ الموعد غير صحيح"
        if (dayIndex !in 0..6 || dayIndex != parsedDayIndex) {
            return "تاريخ الموعد غير صحيح"
        }

        if (!rules.dayEnabled) return "العيادة في إجازة في هذا اليوم"

        val start = if (period.contains("02:00")) "14:00" else "18:30"
        val end = if (period.contains("02:00")) "18:00" else "22:00"

        fun minutes(value: String): Int {
            val parts = value.split(":")
            return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 +
                (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }

        if (minutes(start) < minutes(rules.shiftStart) || minutes(end) > minutes(rules.shiftEnd)) {
            return "الفترة المختارة خارج مواعيد عمل العيادة"
        }

        if (minutes(start) < minutes(rules.breakEnd) && minutes(end) > minutes(rules.breakStart)) {
            return "الفترة المختارة تتعارض مع فترة الراحة، اختر الفترة الأخرى"
        }

        if (rules.bookedCount >= rules.dailyLimit) {
            return "تم الوصول إلى الحد الأقصى للحجوزات في هذا اليوم"
        }

        return null
    }


    fun getDayIndex(date: String): Int? {
        val parsedDate = try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
        } catch (_: Exception) {
            null
        } ?: return null

        val calendar = Calendar.getInstance()
        calendar.time = parsedDate

        return when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> 0
            Calendar.SUNDAY -> 1
            Calendar.MONDAY -> 2
            Calendar.TUESDAY -> 3
            Calendar.WEDNESDAY -> 4
            Calendar.THURSDAY -> 5
            else -> 6
        }
    }


    fun validateBooking(
        context: Context,
        date: String,
        period: String,
        excludeAppointmentId: String? = null
    ): String? {
        val clinicPrefs = context.getSharedPreferences("clinic_settings_mock", Context.MODE_PRIVATE)
        val prefs = context.getSharedPreferences("clinic_working_hours_mock", Context.MODE_PRIVATE)

        val dayIndex = getDayIndex(date)
        val safeDayIndex = dayIndex ?: 0

        val bookedCount = ClinicAppointmentsMockRepository.appointments.count {
            it.appointmentDate == date &&
                it.appointmentId != excludeAppointmentId &&
                it.category != AppointmentCategory.CANCELLED.label
        }

        val rules = BookingValidationRules(
            clinicOpen = clinicPrefs.getBoolean("is_open", true),
            temporaryClosure = prefs.getBoolean("temporary_closure", false),
            dayIndex = dayIndex,
            dayEnabled = prefs.getBoolean("day_${safeDayIndex}_enabled", safeDayIndex != 6),
            shiftStart = prefs.getString("day_${safeDayIndex}_start", "13:00").orEmpty(),
            shiftEnd = prefs.getString(
                "day_${safeDayIndex}_end",
                if (safeDayIndex == 5) "20:00" else "22:00"
            ).orEmpty(),
            breakStart = prefs.getString("break_start", "18:00").orEmpty(),
            breakEnd = prefs.getString("break_end", "18:30").orEmpty(),
            dailyLimit = prefs.getInt("daily_limit", 25),
            bookedCount = bookedCount
        )

        return validateBookingRules(date, period, rules)
    }
}
