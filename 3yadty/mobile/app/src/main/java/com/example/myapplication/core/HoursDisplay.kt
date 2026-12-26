package com.example.myapplication.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal object HoursDisplay {
    fun time(value: String): String {
        val hour = value.substringBefore(':').toIntOrNull() ?: return value
        val minute = value.substringAfter(':').take(2)
        val suffix = if (hour % 24 < 12) "ص" else "م"
        val digits = if (minute == "00") "" else ":$minute"
        return "${(hour + 11) % 12 + 1}$digits $suffix"
    }

    fun window(id: String): String {
        val pair = id.split('-')
        if (pair.size != 2) return id
        return "من ${time(pair[0])} إلى ${time(pair[1])}"
    }

    fun periods(row: Map<String, Any?>): List<String> {
        if (row["enabled"] != true) return emptyList()
        fun read(key: String) = row[key]?.toString()?.take(5)
        val start = read("start_time") ?: return emptyList()
        val end = read("end_time") ?: return emptyList()
        val from = read("pause_start")
        val until = read("pause_end")
        if (from == null || until == null || from >= end || until <= start || from >= until)
            return listOf(window("$start-$end"))
        return buildList {
            if (start < from) add(window("$start-$from"))
            if (until < end) add(window("$until-$end"))
        }
    }

    fun patientWeek(now: Long = System.currentTimeMillis()): ClosedRange<String> {
        val cairo = TimeZone.getTimeZone("Africa/Cairo")
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = cairo }
        val day = Calendar.getInstance(cairo).apply { timeInMillis = now }
        val first = format.format(day.time)
        day.add(Calendar.DAY_OF_MONTH, 6)
        return first..format.format(day.time)
    }
}
