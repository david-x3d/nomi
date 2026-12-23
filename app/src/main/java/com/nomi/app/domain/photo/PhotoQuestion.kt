package com.nomi.app.domain.photo

import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.PhotoAmountQuestion

/** A photo is asked about at most once, and only when the answer moves the meal by more than this. */
const val PHOTO_QUESTION_MIN_KCAL = 80.0

/**
 * [question] if its answers are far enough apart to be worth a tap, judged by the researched
 * calories of that food rather than by the camera's guess. Null otherwise.
 */
fun FoodAnalysis.questionWorthAsking(question: PhotoAmountQuestion?): PhotoAmountQuestion? {
    val item = question?.let { items.getOrNull(it.item) } ?: return null
    val grams = item.gramsEquivalent?.takeIf { it > 0.0 } ?: return null
    // Answering "none" removes the food, which would leave an empty meal if it is the only one.
    val options = question.options.filter { it.grams > 0.0 || items.size > 1 }
    if (options.size < 2) return null
    val spread = options.maxOf { it.grams } - options.minOf { it.grams }
    return question.copy(options = options).takeIf { item.calories / grams * spread > PHOTO_QUESTION_MIN_KCAL }
}

/** Applies an answer by arithmetic; nothing is looked up again. */
fun FoodAnalysis.withAnsweredGrams(index: Int, grams: Double): FoodAnalysis {
    val item = items.getOrNull(index) ?: return this
    val current = item.gramsEquivalent?.takeIf { it > 0.0 } ?: return this
    val answered = if (grams <= 0.0) null else item.scaledPortion(grams / current)
    return copy(items = items.flatMapIndexed { position, other ->
        if (position == index) listOfNotNull(answered) else listOf(other)
    })
}

private fun AnalyzedFoodItem.scaledPortion(factor: Double) = copy(
    quantity = quantity * factor,
    gramsEquivalent = gramsEquivalent?.times(factor),
    resolvedVolumeMl = resolvedVolumeMl?.times(factor),
    calories = calories * factor,
    proteinGrams = proteinGrams * factor,
    carbohydrateGrams = carbohydrateGrams * factor,
    fatGrams = fatGrams * factor,
    fiberGrams = fiberGrams?.times(factor),
    sugarGrams = sugarGrams?.times(factor),
    saturatedFatGrams = saturatedFatGrams?.times(factor),
    sodiumMilligrams = sodiumMilligrams?.times(factor),
)
