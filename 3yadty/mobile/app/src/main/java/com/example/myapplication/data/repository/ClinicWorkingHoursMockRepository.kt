package com.example.myapplication.data.repository

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object ClinicWorkingHoursMockRepository {
    fun validateBooking(context: Context, date: String, period: String, excludeAppointmentId: String? = null): String? {
        val clinicPrefs = context.getSharedPreferences("clinic_settings_mock", Context.MODE_PRIVATE)
        if (!clinicPrefs.getBoolean("is_open", true)) return "العيادة مغلقة حالياً ولا يمكن إضافة حجوزات"

        val prefs = context.getSharedPreferences("clinic_working_hours_mock", Context.MODE_PRIVATE)
        if (prefs.getBoolean("temporary_closure", false)) return "الحجوزات متوقفة بسبب الإغلاق المؤقت"

        val calendar = Calendar.getInstance()
        val parsedDate = try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
        } catch (_: Exception) {
            null
        } ?: return "تاريخ الموعد غير صحيح"
        calendar.time = parsedDate

        val dayIndex = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> 0
            Calendar.SUNDAY -> 1
            Calendar.MONDAY -> 2
            Calendar.TUESDAY -> 3
            Calendar.WEDNESDAY -> 4
            Calendar.THURSDAY -> 5
            else -> 6
        }
        if (!prefs.getBoolean("day_${dayIndex}_enabled", dayIndex != 6)) {
            return "العيادة في إجازة في هذا اليوم"
        }

        val start = if (period.contains("02:00")) "14:00" else "18:30"
        val end = if (period.contains("02:00")) "18:00" else "22:00"
        val shiftStart = prefs.getString("day_${dayIndex}_start", "13:00").orEmpty()
        val shiftEnd = prefs.getString("day_${dayIndex}_end", if (dayIndex == 5) "20:00" else "22:00").orEmpty()
        fun minutes(value: String): Int {
            val parts = value.split(":")
            return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 +
                (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }

        if (minutes(start) < minutes(shiftStart) || minutes(end) > minutes(shiftEnd)) {
            return "الفترة المختارة خارج مواعيد عمل العيادة"
        }
        val breakStart = prefs.getString("break_start", "18:00").orEmpty()
        val breakEnd = prefs.getString("break_end", "18:30").orEmpty()
        if (minutes(start) < minutes(breakEnd) && minutes(end) > minutes(breakStart)) {
            return "الفترة المختارة تتعارض مع فترة الراحة، اختر الفترة الأخرى"
        }

        val dailyLimit = prefs.getInt("daily_limit", 25)
        val bookedCount = ClinicAppointmentsMockRepository.appointments.count {
            it.appointmentDate == date && it.appointmentId != excludeAppointmentId && it.category != AppointmentCategory.CANCELLED.label
        }
        if (bookedCount >= dailyLimit) return "تم الوصول إلى الحد الأقصى للحجوزات في هذا اليوم"

        return null
    }
}
