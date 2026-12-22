package com.nomi.app.domain.travel

import com.nomi.app.ai.prompt.AiPrompts
import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.NutritionPlanEntity
import com.nomi.app.data.local.entity.NutritionSourceSnapshot
import com.nomi.app.data.local.entity.NutritionValues
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.data.preferences.MicronutrientPreferences
import com.nomi.app.data.remote.ai.inCountry
import com.nomi.app.domain.usecase.FoodAnalysisCacheKey
import com.nomi.app.ui.app.mapHistory
import com.nomi.app.ui.app.mapToday
import com.nomi.app.ui.localization.NomiLanguage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TripRulesTest {
    private val first = LocalDate.of(2026, 8, 3)
    private val last = LocalDate.of(2026, 8, 12)

    private fun trip(
        start: LocalDate = first,
        end: LocalDate = last,
        goal: TripGoal = TripGoal.HOLD,
        country: String = "TH",
        id: Long = 1,
        name: String = "Thailand",
    ) = TripEntity(id, name, start.toString(), end.toString(), country, goal.name, 1, 1)

    private val plan = NutritionPlanEntity(
        id = 7, version = 3, effectiveFromLocalDate = "2026-01-01", calculationMethod = "MIFFLIN_ST_JEOR",
        maintenanceKcal = 2_500.0, goalAdjustmentKcal = -500.0, calorieTargetKcal = 2_000.0,
        proteinTargetGrams = 150.0, carbohydrateTargetGrams = 200.0, fatTargetGrams = 600.0 / 9.0,
        createdAtEpochMillis = 1,
    )

    @Test
    fun `both ends of a trip belong to it`() {
        assertFalse(trip().isActiveOn(first.minusDays(1)))
        assertTrue(trip().isActiveOn(first))
        assertTrue(trip().isActiveOn(last))
        assertFalse(trip().isActiveOn(last.plusDays(1)))
    }

    @Test
    fun `holding raises the target to maintenance and keeps protein`() {
        val held = plan.duringTrip(trip())
        assertEquals(2_500.0, held.calorieTargetKcal, 0.001)
        assertEquals(150.0, held.proteinTargetGrams, 0.001)
        val kcal = held.proteinTargetGrams * 4 + held.carbohydrateTargetGrams * 4 + held.fatTargetGrams * 9
        assertEquals(2_500.0, kcal, 0.001)
        assertEquals("the stored plan is a different object and unchanged", 2_000.0, plan.calorieTargetKcal, 0.0)
    }

    @Test
    fun `without a stored maintenance holding undoes the goal adjustment`() {
        assertEquals(2_500.0, plan.copy(maintenanceKcal = null).duringTrip(trip()).calorieTargetKcal, 0.001)
        val nothingKnown = plan.copy(maintenanceKcal = null, goalAdjustmentKcal = null)
        assertSame(nothingKnown, nothingKnown.duringTrip(trip()))
    }

    @Test
    fun `holding while gaining lowers the target and never goes below zero grams`() {
        val gaining = plan.copy(calorieTargetKcal = 3_000.0, maintenanceKcal = 1_000.0)
        val held = gaining.duringTrip(trip())
        assertEquals(1_000.0, held.calorieTargetKcal, 0.001)
        assertTrue(held.carbohydrateTargetGrams >= 0.0 && held.fatTargetGrams >= 0.0)
    }

    @Test
    fun `the normal target and days outside a trip leave the plan alone`() {
        assertSame(plan, plan.duringTrip(trip(goal = TripGoal.NORMAL)))
        assertSame(plan, plan.duringTrip(listOf(trip()).activeOn(last.plusDays(1))))
    }

    @Test
    fun `ending early keeps today on the trip and frees tomorrow`() {
        val today = first.plusDays(3)
        val ended = trip().endedOn(today)
        assertTrue(ended.isActiveOn(today))
        assertFalse(ended.isActiveOn(today.plusDays(1)))
    }

    @Test
    fun `the phone's own date decides, so crossing the date line moves the trip day`() {
        val instant = Instant.parse("2026-08-12T20:00:00Z")
        val inBerlin = instant.atZone(ZoneId.of("Europe/Berlin")).toLocalDate()
        val inBangkok = instant.atZone(ZoneId.of("Asia/Bangkok")).toLocalDate()
        val inHonolulu = instant.atZone(ZoneId.of("Pacific/Honolulu")).toLocalDate()
        assertTrue(trip().isActiveOn(inBerlin))
        assertFalse("already the 13th in Bangkok", trip().isActiveOn(inBangkok))
        assertTrue(trip().isActiveOn(inHonolulu))
    }

    @Test
    fun `a daylight saving change inside a trip does not lose or repeat a day`() {
        val zone = ZoneId.of("Europe/Berlin")
        val spring = trip(start = LocalDate.of(2026, 3, 28), end = LocalDate.of(2026, 3, 30))
        val days = (0L..72L step 6).map {
            LocalDate.of(2026, 3, 28).atStartOfDay(zone).toInstant().plusSeconds(it * 3_600).atZone(zone).toLocalDate()
        }.filter(spring::isActiveOn).distinct()
        assertEquals(3, days.size)
    }

    @Test
    fun `the country counts only abroad`() {
        val trips = listOf(trip())
        assertEquals("TH", trips.foodCountryOn(first, "DE"))
        assertNull(trips.foodCountryOn(first.minusDays(1), "DE"))
        assertNull("a trip at home changes no lookup", trips.foodCountryOn(first, "th"))
    }

    @Test
    fun `the country reaches the cache key, the search and the prompts`() {
        fun key(country: String) = FoodAnalysisCacheKey.create("cola", country, "a", "b")
        assertNotEquals(key("DE"), key("TH"))
        assertEquals(listOf("nutrition cola Thailand"), listOf("nutrition cola").inCountry("TH"))
        assertEquals(listOf("nutrition cola"), listOf("nutrition cola").inCountry(null))
        assertTrue("Thailand" in AiPrompts.readRestaurantMenu("Thailand"))
        assertTrue("Thailand" in AiPrompts.identifyFoodFromPhoto("de", "Thailand"))
        assertFalse("travelling" in AiPrompts.identifyFoodFromPhoto("de"))
    }

    @Test
    fun `a trip needs a name, a country, sensible dates and free days`() {
        assertNull(tripProblem(trip(), emptyList()))
        assertEquals(TripProblem.NAME, tripProblem(trip(name = " "), emptyList()))
        assertEquals(TripProblem.COUNTRY, tripProblem(trip(country = "XX"), emptyList()))
        assertEquals(TripProblem.DATES, tripProblem(trip(end = first.minusDays(1)), emptyList()))
        assertEquals(TripProblem.DATES, tripProblem(trip(end = first.plusDays(MAX_TRIP_DAYS)), emptyList()))
        val other = trip(start = last, end = last.plusDays(4), id = 2)
        assertEquals(TripProblem.OVERLAP, tripProblem(trip(), listOf(other)))
        assertNull("changing a trip never collides with itself", tripProblem(trip(), listOf(trip())))
    }

    @Test
    fun `history judges every day by the target it had`() {
        val history = mapHistory(
            logs = listOf(log(first.minusDays(1)), log(first)),
            query = "", selected = last, plan = plan, language = NomiLanguage.ENGLISH,
            fallbackZone = ZoneId.of("UTC"), trips = listOf(trip()),
        )
        assertEquals(listOf(2_500.0, 2_000.0), history.visibleDays.map { it.calorieTarget })
    }

    @Test
    fun `today carries the trip and its target`() {
        val state = mapToday(
            date = first.plusDays(2), logs = emptyList(), plan = plan.duringTrip(trip()),
            micronutrients = MicronutrientPreferences(), freshInputs = emptyMap(),
            language = NomiLanguage.ENGLISH, fallbackZone = ZoneId.of("UTC"), trip = trip(),
        )
        assertEquals(2_500.0, state.calorieTarget, 0.001)
        assertEquals(3, state.trip?.day)
        assertEquals(10, state.trip?.totalDays)
    }

    private fun log(date: LocalDate) = FoodLogEntity(
        inputMethod = "ai", displayNameSnapshot = "Apple", mealCategory = "SNACKS", amount = 100.0, unit = "g",
        nutritionSnapshot = NutritionValues(52.0, 0.3, 14.0, 0.2),
        sourceSnapshot = NutritionSourceSnapshot(kind = "database"),
        localDate = date.toString(), loggedAtEpochMillis = 1, zoneId = "UTC",
        createdAtEpochMillis = 1, updatedAtEpochMillis = 1,
    )
}
