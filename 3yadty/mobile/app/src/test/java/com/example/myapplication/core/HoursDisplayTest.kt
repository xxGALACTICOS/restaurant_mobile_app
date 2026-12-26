package com.example.myapplication.core

import org.junit.Assert.*
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class HoursDisplayTest {
    @Test fun clock() {
        assertEquals("12 ص", HoursDisplay.time("00:00"))
        assertEquals("12 م", HoursDisplay.time("12:00"))
        assertEquals("1:05 م", HoursDisplay.time("13:05:00"))
    }

    @Test fun onlyWorkingPeriods() {
        val day = mapOf("enabled" to true, "start_time" to "13:00:00", "end_time" to "22:00")
        assertEquals(listOf("من 1 م إلى 10 م"), HoursDisplay.periods(day))
        val split = day + mapOf("pause_start" to "17:00", "pause_end" to "18:30")
        assertEquals(listOf("من 1 م إلى 5 م", "من 6:30 م إلى 10 م"), HoursDisplay.periods(split))
        assertEquals(listOf("من 6:30 م إلى 10 م"), HoursDisplay.periods(split + ("pause_start" to "13:00")))
        assertTrue(HoursDisplay.periods(split + ("enabled" to false)).isEmpty())
    }

    @Test fun weekIncludesTodayAndSixMoreAcrossYearBoundary() {
        val utc = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val dates = HoursDisplay.patientWeek(utc.parse("2026-12-29 23:00")!!.time)
        assertEquals("2026-12-30", dates.start)
        assertEquals("2027-01-05", dates.endInclusive)
        assertFalse("2027-01-06" in dates)
    }
}
