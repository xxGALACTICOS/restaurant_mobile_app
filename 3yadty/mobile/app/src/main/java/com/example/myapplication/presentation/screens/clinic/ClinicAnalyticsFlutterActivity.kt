package com.example.myapplication.presentation.screens.clinic

import androidx.lifecycle.lifecycleScope
import com.example.myapplication.data.repository.SupabaseDataRepository
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class ClinicAnalyticsFlutterActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "loadAnalytics" -> lifecycleScope.launch {
                        try {
                            result.success(loadAnalytics())
                        } catch (error: Exception) {
                            result.error("ANALYTICS_LOAD_FAILED", error.message ?: "Unable to load clinic analytics.", null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    private suspend fun loadAnalytics(): Map<String, Any?> {
        val clinicId = SupabaseDataRepository.currentClinicId()
        val appointments = SupabaseDataRepository.appointmentsForClinic(clinicId)
        val transactions = SupabaseDataRepository.transactions(clinicId)
        val today = Calendar.getInstance()
        val endDate = formatDate(today.time)
        val currentStart = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
        val previousEnd = (currentStart.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val previousStart = (previousEnd.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
        val currentStartText = formatDate(currentStart.time)
        val previousEndText = formatDate(previousEnd.time)
        val previousStartText = formatDate(previousStart.time)

        val currentAppointments = appointments.filter {
            val date = it["appointment_date"]?.toString().orEmpty()
            date >= currentStartText && date <= endDate
        }
        val previousAppointments = appointments.filter {
            val date = it["appointment_date"]?.toString().orEmpty()
            date >= previousStartText && date <= previousEndText
        }
        val completed = currentAppointments.filter { it["status"]?.toString() == "completed" }
        val cancelledCount = currentAppointments.count { it["status"]?.toString() == "cancelled" }
        val durations = completed.mapNotNull { row ->
            val started = parseTimestamp(row["started_at"]?.toString()) ?: return@mapNotNull null
            val finished = parseTimestamp(row["completed_at"]?.toString()) ?: return@mapNotNull null
            ((finished - started) / 60_000L).takeIf { it >= 0 }?.toDouble()
        }
        val averageVisit = durations.takeIf { it.isNotEmpty() }?.average()

        val waitingDurations = currentAppointments.mapNotNull { row ->
            val started = parseTimestamp(row["started_at"]?.toString()) ?: return@mapNotNull null
            val scheduled = parseScheduledLocalTimestamp(
                row["appointment_date"]?.toString(),
                row["scheduled_time"]?.toString()
            ) ?: return@mapNotNull null
            val minutes = (started - scheduled) / 60_000L
            minutes.takeIf { it in 0..360 }?.toDouble()
        }
        val averageWaiting = waitingDurations.takeIf { it.isNotEmpty() }?.average()

        val currentTransactions = transactions.filter {
            val date = it["transaction_date"]?.toString().orEmpty()
            date >= currentStartText && date <= endDate
        }
        val previousTransactions = transactions.filter {
            val date = it["transaction_date"]?.toString().orEmpty()
            date >= previousStartText && date <= previousEndText
        }
        fun net(rows: List<Map<String, Any?>>): Double = rows.sumOf { row ->
            val amount = (row["amount"] as? Number)?.toDouble()
                ?: row["amount"]?.toString()?.toDoubleOrNull() ?: 0.0
            if (row["type"]?.toString() == "income") amount else -amount
        }
        val currentNet = net(currentTransactions)
        val previousNet = net(previousTransactions)
        val netProfitGrowth = if (previousNet != 0.0) {
            ((currentNet - previousNet) / kotlin.math.abs(previousNet)) * 100.0
        } else null
        val appointmentGrowth = if (previousAppointments.isNotEmpty()) {
            ((currentAppointments.size - previousAppointments.size).toDouble() / previousAppointments.size) * 100.0
        } else null

        val allHourCounts = IntArray(24)
        currentAppointments.forEach { row ->
            val hour = row["scheduled_time"]?.toString().orEmpty().take(2).toIntOrNull() ?: return@forEach
            if (hour in 0..23) allHourCounts[hour]++
        }
        val activeHours = allHourCounts.indices.filter { allHourCounts[it] > 0 }
        val peakStart = allHourCounts.indices.maxByOrNull { allHourCounts[it] } ?: 14
        val peakEnd = (peakStart + 1) % 24
        val windowStart = when {
            activeHours.isEmpty() -> 14
            activeHours.first() in 14..19 && activeHours.last() in 14..19 -> 14
            else -> (peakStart - 2).coerceIn(0, 18)
        }
        val windowHours = (windowStart until windowStart + 6).toList()
        val hourCounts = windowHours.map { allHourCounts[it] }
        val hourLabels = windowHours.map { shortHourLabel(it) }
        val totalHourly = allHourCounts.sum()
        val peakText = if (totalHourly == 0) "لا توجد بيانات كافية لتحديد وقت الذروة."
            else "أكثر وقت للحجوزات خلال آخر 30 يومًا كان بين " + hourLabel(peakStart) + " و" + hourLabel(peakEnd) + "."
        val insight = when {
            currentAppointments.isEmpty() -> "لا توجد مواعيد كافية خلال آخر 30 يومًا لاستخلاص مؤشرات تشغيلية."
            cancelledCount > 0 -> "تم تسجيل " + cancelledCount + " حجز ملغي خلال آخر 30 يومًا من إجمالي " + currentAppointments.size + " حجز."
            else -> peakText
        }

        return mapOf(
            "totalAppointments" to currentAppointments.size,
            "previousAppointments" to previousAppointments.size,
            "completedAppointments" to completed.size,
            "cancelledAppointments" to cancelledCount,
            "cancellationRate" to if (currentAppointments.isEmpty()) 0.0 else cancelledCount * 100.0 / currentAppointments.size,
            "averageVisitMinutes" to averageVisit,
            "averageWaitingMinutes" to averageWaiting,
            "netProfit" to currentNet,
            "netProfitGrowthPercent" to netProfitGrowth,
            "appointmentGrowthPercent" to appointmentGrowth,
            "hourlyBookings" to hourCounts,
            "hourlyLabels" to hourLabels,
            "peakHoursLabel" to if (totalHourly == 0) "لا توجد بيانات" else hourLabel(peakStart) + " – " + hourLabel(peakEnd),
            "operationalInsight" to insight
        )
    }

    private fun formatDate(date: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)

    private fun parseScheduledLocalTimestamp(dateStr: String?, timeStr: String?): Long? {
        if (dateStr.isNullOrBlank() || timeStr.isNullOrBlank()) return null
        val normalizedTime = if (timeStr.length == 5) "$timeStr:00" else timeStr.take(8)
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse("$dateStr $normalizedTime")?.time
        }.getOrNull()
    }

    private fun parseTimestamp(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        return patterns.firstNotNullOfOrNull { pattern ->
            runCatching { SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(value)?.time }.getOrNull()
        }
    }

    private fun hourLabel(hour: Int): String {
        val normalized = ((hour + 11) % 12) + 1
        return normalized.toString().padStart(2, '0') + if (hour < 12) "ص" else "م"
    }

    private fun shortHourLabel(hour: Int): String {
        val normalized = ((hour + 11) % 12) + 1
        return normalized.toString() + if (hour < 12) "ص" else "م"
    }

    companion object { private const val CHANNEL = "3yadty/clinic_analytics" }
}