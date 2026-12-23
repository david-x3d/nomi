package com.nomi.app.domain.photo

import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.LeftoverItem
import com.nomi.app.ai.model.LeftoverResult
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.model.PhotoAmountOption
import com.nomi.app.ai.model.PhotoAmountQuestion
import com.nomi.app.ai.model.QuantityOrigin
import com.nomi.app.ai.model.QuantityResolutionMetadata
import com.nomi.app.ai.model.QuantitySemantic
import com.nomi.app.ai.model.ServedFood
import com.nomi.app.ai.model.VisionFoodItem
import com.nomi.app.ai.model.VisionFoodResult
import com.nomi.app.ai.prompt.AiPrompts
import com.nomi.app.ai.validation.AiResponseValidator
import com.nomi.app.ai.validation.AiValidationException
import com.nomi.app.data.local.entity.ReferenceObjectEntity
import com.nomi.app.ui.app.withAmountSetByHand
import com.nomi.app.ui.app.withCorrectionsFrom
import com.nomi.app.ui.logging.FoodLoggingUiState
import com.nomi.app.ui.today.MealCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoQuestionTest {
    // Oil: 900 kcal per 100 g. Rice: 130.
    private val meal = FoodAnalysis(listOf(food("Rice", 200.0, 260.0), food("Oil", 10.0, 90.0)))

    @Test
    fun `only a question worth more than eighty calories is asked`() {
        assertNotNull(meal.questionWorthAsking(question(1, 5.0, 15.0)))
        assertNull(meal.questionWorthAsking(question(1, 5.0, 13.0)))
        assertNull("exactly 80 is not more than 80", FoodAnalysis(listOf(food("Oil", 10.0, 80.0))).questionWorthAsking(question(0, 5.0, 15.0)))
        assertNull(meal.questionWorthAsking(null))
        assertNull(meal.questionWorthAsking(question(7, 5.0, 50.0)))
    }

    @Test
    fun `answering scales that food alone and none removes it`() {
        val answered = meal.withAnsweredGrams(1, 20.0)
        assertEquals(180.0, answered.items[1].calories, 0.001)
        assertEquals(meal.items[0], answered.items[0])
        assertEquals(listOf("Rice"), meal.withAnsweredGrams(1, 0.0).items.map { it.name })
        // The only food cannot be answered away.
        assertNull(FoodAnalysis(listOf(meal.items[1])).questionWorthAsking(question(0, 0.0, 30.0)))
    }

    @Test
    fun `an answered amount is shown and still passes the check before saving`() {
        val oil = meal.items[1].copy(
            quantityResolution = QuantityResolutionMetadata(
                origin = QuantityOrigin.USER_EXPLICIT, semantic = QuantitySemantic.DIRECT_AMOUNT,
                canonicalQuantity = 10.0, canonicalUnit = "g", enteredQuantity = 10.0, enteredUnit = "g",
                resolvedWeightGrams = 10.0,
            ),
        )
        val answered = FoodAnalysis(listOf(meal.items[0], oil)).withAnsweredGrams(1, 25.0)
        assertEquals(25.0, answered.items[1].gramsEquivalent!!, 0.001)
        assertEquals(25.0, answered.items[1].userQuantity, 0.001)
        AiResponseValidator.validate(answered)
    }

    @Test
    fun `a malformed question is dropped and the photo still counts`() {
        val items = listOf(VisionFoodItem(name = "Rice"))
        val kept = AiResponseValidator.validate(VisionFoodResult(items, question = question(0, 5.0, 20.0)))
        assertNotNull(kept.question)
        listOf(question(3, 5.0, 20.0), question(0, 5.0), question(0, 5.0, 5.0), question(0, -1.0, 20.0)).forEach {
            assertNull(AiResponseValidator.validate(VisionFoodResult(items, question = it)).question)
        }
    }

    @Test
    fun `leftovers must cover the plate and are capped at what was served`() {
        val served = listOf(ServedFood(0, "Rice", 200.0, "g"), ServedFood(1, "Egg", 1.0, "piece"))
        val result = AiResponseValidator.validate(LeftoverResult(listOf(LeftoverItem(0, 500.0), LeftoverItem(1, -2.0))), served)
        assertEquals(listOf(200.0, 0.0), result.items.map { it.leftoverAmount })
        assertThrows(AiValidationException::class.java) {
            AiResponseValidator.validate(LeftoverResult(listOf(LeftoverItem(0, 5.0))), served)
        }
        assertThrows(AiValidationException::class.java) {
            AiResponseValidator.validate(LeftoverResult(listOf(LeftoverItem(0, 5.0), LeftoverItem(4, 5.0))), served)
        }
    }

    @Test
    fun `a corrected amount outlives the side photo's new reading`() {
        val first = review(ParsedFoodItem("Rice", quantity = 1.0, unit = "bowl", gramsEquivalent = 200.0), ParsedFoodItem("Curry", quantity = 1.0, unit = "ladle", gramsEquivalent = 150.0))
            .withAmountSetByHand(0, 300.0)
        assertEquals(300.0, first.recognizedItems[0].gramsEquivalent!!, 0.001)
        assertEquals(1.5, first.recognizedItems[0].quantity!!, 0.001)
        assertFalse(first.isEdited)

        val second = review(ParsedFoodItem("Curry", quantity = 1.0, unit = "ladle", gramsEquivalent = 220.0), ParsedFoodItem("White rice", quantity = 1.0, unit = "bowl", gramsEquivalent = 180.0))
            .withCorrectionsFrom(first)
        assertEquals(220.0, second.recognizedItems[0].gramsEquivalent!!, 0.001)
        assertEquals(300.0, second.recognizedItems[1].gramsEquivalent!!, 0.001)
        assertEquals(setOf(1), second.amountsSetByHand)
        assertFalse(second.isEdited)

        val missed = review(ParsedFoodItem("Curry", quantity = 1.0, unit = "ladle", gramsEquivalent = 220.0)).withCorrectionsFrom(first)
        assertEquals(listOf("Curry", "Rice"), missed.recognizedItems.map { it.name })
        assertEquals(setOf(1), missed.amountsSetByHand)
    }

    @Test
    fun `reference objects reach the prompt with their size and as data`() {
        val fork = ReferenceObjectEntity(name = "Fork \"A\"", widthMm = 25.0, heightMm = 195.5, createdAtEpochMillis = 1)
        val cup = ReferenceObjectEntity(name = "Cup", widthMm = 80.0, createdAtEpochMillis = 1)
        val prompt = AiPrompts.identifyFoodFromPhoto(references = listOf(fork, cup).map { "${it.name}: ${it.sizeInEnglish()}" })
        assertTrue("Fork \\\"A\\\": 25 x 195.5 mm" in prompt)
        assertTrue("Cup: round, 80 mm in diameter" in prompt)
        assertFalse("measured them" in AiPrompts.identifyFoodFromPhoto())
        assertFalse(fork.copy(widthMm = 0.0).isUsable())
        assertFalse(fork.copy(heightMm = 9_000.0).isUsable())
        assertFalse(fork.copy(name = " ").isUsable())
        assertTrue(cup.isUsable())
    }

    private fun question(item: Int, vararg grams: Double) =
        PhotoAmountQuestion(item, "How much?", grams.map { PhotoAmountOption("$it", it) })

    private fun food(name: String, grams: Double, calories: Double) = AnalyzedFoodItem(
        name = name, quantity = grams, unit = "g", gramsEquivalent = grams, calories = calories,
        proteinGrams = 1.0, carbohydrateGrams = 1.0, fatGrams = 1.0, isEstimate = true,
    )

    private fun review(vararg items: ParsedFoodItem) = FoodLoggingUiState.PhotoReview(
        description = "x", recognizedDescription = "x", recognizedItems = items.toList(), mealCategory = MealCategory.LUNCH,
    )
}
