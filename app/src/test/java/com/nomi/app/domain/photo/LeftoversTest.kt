package com.nomi.app.domain.photo

import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.MealPhotoRole
import com.nomi.app.data.local.entity.NutritionValues
import com.nomi.app.data.local.entity.NutritionSourceSnapshot
import com.nomi.app.data.repository.copiedMealLogs
import com.nomi.app.data.repository.savedMealFromLogs
import com.nomi.app.integration.logging.PendingLoggingKind
import com.nomi.app.ui.app.mapPlates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftoversTest {
    @Test
    fun `leftovers come off the served portion with their nutrition`() {
        val eaten = rice.withLeftover(50.0, NOW)
        assertEquals(150.0, eaten.grams!!, 0.001)
        assertEquals(150.0, eaten.amount, 0.001)
        assertEquals(195.0, eaten.nutritionSnapshot.caloriesKcal, 0.001)
        assertEquals(50.0, eaten.leftoverAmount!!, 0.001)
        assertNull("unknown stays unknown", eaten.nutritionSnapshot.sugarGrams)
    }

    @Test
    fun `a second leftover photo replaces the first instead of adding to it`() {
        val eaten = rice.withLeftover(50.0, NOW).withLeftover(100.0, NOW).withLeftover(20.0, NOW)
        assertEquals(180.0, eaten.grams!!, 0.001)
        assertEquals(234.0, eaten.nutritionSnapshot.caloriesKcal, 0.001)
    }

    @Test
    fun `more left than served is nothing eaten and never below zero`() {
        val untouched = rice.withLeftover(900.0, NOW)
        assertEquals(0.0, untouched.grams!!, 0.0)
        assertEquals(0.0, untouched.nutritionSnapshot.caloriesKcal, 0.0)
        assertEquals(200.0, rice.withLeftover(-30.0, NOW).grams!!, 0.0)
        // And the portion can still come back from zero.
        assertEquals(200.0, untouched.withLeftover(0.0, NOW).grams!!, 0.001)
        assertEquals(rice.nutritionSnapshot, untouched.withoutLeftover(NOW).nutritionSnapshot)
        assertNull(untouched.withoutLeftover(NOW).servedJson)
    }

    @Test
    fun `an amount typed after the leftovers has the last word`() {
        val byHand = rice.withLeftover(50.0, NOW).withAmountSetByHand(120.0, NOW)
        assertEquals(120.0, byHand.grams!!, 0.001)
        assertEquals(156.0, byHand.nutritionSnapshot.caloriesKcal, 0.001)
        assertEquals(byHand, byHand.withLeftover(150.0, NOW))
        assertEquals(byHand, byHand.withoutLeftover(NOW))
    }

    @Test
    fun `an amount typed before the leftovers corrects what was served`() {
        val corrected = rice.withAmountSetByHand(300.0, NOW)
        assertFalse(corrected.amountSetByHand)
        assertEquals(250.0, corrected.withLeftover(50.0, NOW).grams!!, 0.001)
    }

    @Test
    fun `a food without a weight is measured in its own unit`() {
        val slices = rice.copy(amount = 4.0, unit = "slice", grams = null)
        assertEquals("slice", slices.leftoverUnit())
        assertEquals(3.0, slices.withLeftover(1.0, NOW).amount, 0.001)
        assertEquals(292.5 / 1.5, slices.withLeftover(1.0, NOW).nutritionSnapshot.caloriesKcal, 0.001)
    }

    @Test
    fun `copies keep what was eaten and leave the plate and untouched foods behind`() {
        val eaten = rice.withLeftover(50.0, NOW)
        val untouched = rice.copy(id = 2, displayNameSnapshot = "Peas").withLeftover(200.0, NOW)
        val copy = copiedMealLogs(
            source = listOf(eaten, untouched), targetLocalDate = "2026-08-02", targetZoneId = "Europe/Berlin",
            targetMealCategory = "LUNCH", targetStartEpochMillis = NOW,
        ).single()
        assertEquals(150.0, copy.grams!!, 0.001)
        assertNull(copy.plateId)
        assertNull(copy.servedJson)
        assertNull(copy.leftoverAmount)
        assertEquals(1, savedMealFromLogs("Lunch", "lunch", null, null, NOW, listOf(eaten, untouched)).second.size)
    }

    @Test
    fun `plates of one meal stay apart and carry their own leftovers`() {
        val second = rice.copy(id = 2, plateId = "b").withLeftover(200.0, NOW)
        val waiting = com.nomi.app.data.local.entity.PendingFoodLogEntity(
            localDate = "2026-08-01", inputText = "Leftovers", inputMethod = "PHOTO", status = "QUEUED_OFFLINE",
            createdAtEpochMillis = NOW, updatedAtEpochMillis = NOW, kind = PendingLoggingKind.LEFTOVER,
            photoJson = PhotoJob("a", listOf(PlatePhoto("x.jpg", MealPhotoRole.LEFTOVER))).encoded(),
        )
        val plates = mapPlates(listOf(rice, second, rice.copy(id = 3, plateId = null)), emptyList(), listOf(waiting)) { null }
        assertEquals(listOf("a", "b"), plates.map { it.id })
        assertEquals("QUEUED_OFFLINE", plates.first().leftoverStatus)
        assertFalse(plates.first().hasLeftovers)
        assertTrue(plates.last().hasLeftovers)
        assertEquals(0.0, plates.last().calories, 0.0)
        assertEquals(200.0, plates.last().foods.single().served!!, 0.001)
    }

    @Test
    fun `a queued plate survives storage and an unknown one is ignored`() {
        val job = PhotoJob("a", listOf(PlatePhoto("x.jpg", MealPhotoRole.MEAL)), groupId = "g", place = "Bistro", described = true)
        assertEquals(job, PhotoJob.decode(job.encoded()))
        assertNull(PhotoJob.decode("{}"))
        assertNull(PhotoJob.decode(null))
    }

    private val rice = FoodLogEntity(
        id = 1,
        loggedAtEpochMillis = NOW,
        localDate = "2026-08-01",
        zoneId = "Europe/Berlin",
        mealCategory = "LUNCH",
        displayNameSnapshot = "Rice",
        amount = 200.0,
        unit = "g",
        grams = 200.0,
        nutritionSnapshot = NutritionValues(caloriesKcal = 260.0, proteinGrams = 5.0, carbohydrateGrams = 56.0, fatGrams = 1.0),
        sourceSnapshot = NutritionSourceSnapshot(),
        inputMethod = "photo",
        createdAtEpochMillis = NOW,
        updatedAtEpochMillis = NOW,
        entryGroupId = "meal",
        plateId = "a",
    )

    private companion object {
        const val NOW = 1_785_585_600_000L
    }
}
