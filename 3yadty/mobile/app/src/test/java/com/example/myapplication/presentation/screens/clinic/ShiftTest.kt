package com.example.myapplication.presentation.screens.clinic

import org.junit.Assert.*
import org.junit.Test

class ShiftTest {
    @Test fun copyKeepsClosedDaysAndWeekdayIds() {
        val original = Shift.week(emptyList())
        val first = original.first().copy(start = "09:30", pause = true)
        val copied = original.copyHours(first)
        assertEquals(original.last(), copied.last())
        assertEquals((0..6).toList(), copied.map { it.day })
        assertEquals(first.copy(day = 3), copied[3])
    }

    @Test fun validatesBreakAndHours() {
        val day = Shift(1, true, pause = true)
        assertTrue(day.valid)
        assertFalse(day.copy(start = day.end).valid)
        assertFalse(day.copy(from = "11:00").valid)
        assertFalse(day.copy(until = day.from).valid)
        assertFalse(day.copy(from = day.start, until = day.end).valid)
        assertTrue(day.copy(pause = false, end = "14:30").valid)
    }

    @Test fun roundTripOptionalBreak() {
        val day = Shift(2, true, pause = true)
        assertEquals(day, Shift.week(listOf(day.payload()))[2])
        assertNull(day.copy(pause = false).payload()["pause_start"])
        assertNull(day.copy(enabled = false).payload()["pause_end"])
        assertFalse(Shift.week(listOf(day.payload()))[1].enabled)
    }
}
