package com.nomi.app.ui.progress

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WeightChartPositionsTest {
    private val date = LocalDate.of(2026, 9, 1)
    private fun point(day: Long) = WeightPoint(date.plusDays(day), 80.0)

    @Test
    fun `uneven weigh-ins preserve the interval in days`() {
        assertEquals(listOf(0f, .8f, 1f), weightChartPositions(listOf(point(0), point(8), point(10))))
    }

    @Test
    fun `a single date never produces invalid chart coordinates`() {
        assertEquals(listOf(0f), weightChartPositions(listOf(point(0))))
        assertEquals(listOf(0f, 1f), weightChartPositions(listOf(point(0), point(0))))
        assertEquals(emptyList<Float>(), weightChartPositions(emptyList()))
    }
}
