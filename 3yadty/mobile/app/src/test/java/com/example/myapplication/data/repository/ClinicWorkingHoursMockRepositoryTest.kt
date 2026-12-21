package com.example.myapplication.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ClinicWorkingHoursMockRepositoryTest {

    private lateinit var rules: BookingValidationRules

    @Before
    fun setUp() {
        // Arrange: normal Monday schedule, 13:00–22:00, with a 30-minute break.
        rules = BookingValidationRules(
            clinicOpen = true,
            temporaryClosure = false,
            dayIndex = 2,
            dayEnabled = true,
            shiftStart = "13:00",
            shiftEnd = "22:00",
            breakStart = "18:00",
            breakEnd = "18:30",
            dailyLimit = 25,
            bookedCount = 0
        )
    }

    @Test
    fun testGetDayIndexMapsAllWeekdaysCorrectly() {
        // Assert: Saturday = 0 ... Friday = 6.
        assertEquals(0, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-01"))
        assertEquals(1, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-02"))
        assertEquals(2, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-03"))
        assertEquals(3, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-04"))
        assertEquals(4, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-05"))
        assertEquals(5, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-06"))
        assertEquals(6, ClinicWorkingHoursMockRepository.getDayIndex("2024-06-07"))
    }

    @Test
    fun testGetDayIndexReturnsNullForInvalidDate() {
        // Assert
        assertNull(ClinicWorkingHoursMockRepository.getDayIndex("not-a-date"))
    }

    @Test
    fun testValidateBookingRulesRejectsInvalidDate() {

        rules = rules.copy(dayIndex = null)


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "not-a-date", "06:30 PM", rules
        )


        assertEquals("تاريخ الموعد غير صحيح", result)
    }

    @Test
    fun testValidAfternoonBookingReturnsNull() {

        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03",
            "الفترة المسائية (02:00 م – 06:00 م)",
            rules
        )


        assertNull(result)
    }

    @Test
    fun testValidNightBookingReturnsNull() {

        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03",
            "الفترة الليلية (06:30 م – 10:00 م)",
            rules
        )


        assertNull(result)
    }

    @Test
    fun testClosedClinicRejectsBooking() {

        rules = rules.copy(clinicOpen = false)


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )


        assertEquals("العيادة مغلقة حالياً ولا يمكن إضافة حجوزات", result)
    }

    @Test
    fun testTemporaryClosureRejectsBooking() {

        rules = rules.copy(temporaryClosure = true)

        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )


        assertEquals("الحجوزات متوقفة بسبب الإغلاق المؤقت", result)
    }

    @Test
    fun testDateAndDayIndexMustMatch() {
        rules = rules.copy(dayIndex = 3)


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )


        assertEquals("تاريخ الموعد غير صحيح", result)
    }

    @Test
    fun testDayOffRejectsBooking() {

        rules = rules.copy(dayEnabled = false)


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )


        assertEquals("العيادة في إجازة في هذا اليوم", result)
    }

    @Test
    fun testBookingOutsideWorkingHoursIsRejected() {
        // Arrange: the selected night period ends at 22:00, after this shift ends.
        rules = rules.copy(shiftEnd = "20:00")


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )

        assertEquals("الفترة المختارة خارج مواعيد عمل العيادة", result)
    }

    @Test
    fun testBookingOverlappingBreakIsRejected() {

        rules = rules.copy(breakStart = "17:30", breakEnd = "18:30")


        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "02:00 PM", rules
        )

        assertEquals("الفترة المختارة تتعارض مع فترة الراحة، اختر الفترة الأخرى", result)
    }

    @Test
    fun testDailyBookingLimitIsEnforced() {

        rules = rules.copy(dailyLimit = 25, bookedCount = 25)

        val result = ClinicWorkingHoursMockRepository.validateBookingRules(
            "2024-06-03", "06:30 PM", rules
        )


        assertEquals("تم الوصول إلى الحد الأقصى للحجوزات في هذا اليوم", result)
    }
}
