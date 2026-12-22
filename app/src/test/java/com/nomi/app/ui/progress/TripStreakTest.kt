package com.nomi.app.ui.progress

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TripStreakTest {
    private val today = LocalDate.of(2026, 8, 20)
    private fun ago(vararg days: Int) = days.map { today.minusDays(it.toLong()) }
    private fun trip(from: Int, to: Int): (LocalDate) -> Boolean =
        { it in today.minusDays(from.toLong())..today.minusDays(to.toLong()) }

    @Test
    fun `unlogged trip days neither break nor lengthen the streak`() {
        val dates = ago(0, 1, 6, 7, 8)
        assertEquals(2, loggingStreakDays(dates, today))
        assertEquals(5, loggingStreakDays(dates, today, trip(5, 2)))
        assertEquals(5, longestLoggingStreakDays(dates, today, trip(5, 2)))
    }

    @Test
    fun `a logged trip day counts`() {
        assertEquals(6, loggingStreakDays(ago(0, 1, 3, 6, 7, 8), today, trip(5, 2)))
    }

    @Test
    fun `in the middle of a trip the streak from home is still alive`() {
        assertEquals(3, loggingStreakDays(ago(5, 6, 7), today, trip(4, -3)))
        assertEquals(0, loggingStreakDays(ago(5, 6, 7), today))
    }

    @Test
    fun `the first morning back is not over yet`() {
        assertEquals(3, loggingStreakDays(ago(5, 6, 7), today, trip(4, 1)))
    }

    @Test
    fun `a missed ordinary day after the trip still ends it`() {
        assertEquals(0, loggingStreakDays(ago(5, 6, 7), today, trip(4, 2)))
        assertEquals(3, longestLoggingStreakDays(ago(5, 6, 7), today, trip(4, 2)))
    }

    @Test
    fun `a trip without any log before it is no streak`() {
        assertEquals(0, loggingStreakDays(emptyList(), today, trip(5, 0)))
        assertEquals(1, loggingStreakDays(ago(0), today, trip(5, 1)))
    }
}
