package com.example.myapplication.presentation.screens.clinic

internal data class Shift(
    val day: Int,
    val enabled: Boolean,
    val start: String = "13:00",
    val end: String = "22:00",
    val pause: Boolean = false,
    val from: String = "18:00",
    val until: String = "18:30"
) {
    val name get() = names[day]
    val valid get() = start < end && (!enabled || !pause ||
        (start <= from && from < until && until <= end && (from != start || until != end)))

    fun payload() = mapOf<String, Any?>(
        "weekday" to day, "enabled" to enabled, "start_time" to start, "end_time" to end,
        "pause_start" to from.takeIf { enabled && pause }, "pause_end" to until.takeIf { enabled && pause }
    )

    companion object {
        private val names = listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")
        fun week(rows: List<Map<String, Any?>>) = names.indices.map { i ->
            val row = rows.find { (it["weekday"] as? Number)?.toInt() == i }
            fun time(key: String) = row?.get(key)?.toString()?.take(5)
            Shift(i, row?.get("enabled") as? Boolean ?: (rows.isEmpty() && i != 6),
                time("start_time") ?: "13:00", time("end_time") ?: if (i == 5) "20:00" else "22:00",
                time("pause_start") != null, time("pause_start") ?: "18:00", time("pause_end") ?: "18:30")
        }
    }
}

internal fun List<Shift>.copyHours(source: Shift) =
    map { if (it.enabled) source.copy(day = it.day) else it }
