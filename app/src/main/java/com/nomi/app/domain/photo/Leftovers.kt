package com.nomi.app.domain.photo

import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.NutritionValues
import com.nomi.app.data.local.entity.ServedPortion
import com.nomi.app.data.local.entity.scaledBy
import kotlinx.serialization.json.Json

/*
 * What was eaten is what was served minus what came back. The served portion is kept beside the
 * eaten one, so each of these starts from it and none of them can compound.
 */

/** The portion on the plate before anything was taken off it. */
fun FoodLogEntity.servedPortion(): ServedPortion =
    servedJson?.let { runCatching { Json.decodeFromString<ServedPortion>(it) }.getOrNull() }
        ?: ServedPortion(amount, grams, resolvedVolumeMl, nutritionSnapshot)

/** What the leftovers are measured in: grams where the weight is known, the logged unit otherwise. */
fun FoodLogEntity.leftoverUnit(): String = if (servedPortion().grams != null) "g" else unit

/** The served portion in [leftoverUnit]. */
fun FoodLogEntity.servedAmountForLeftovers(): Double = servedPortion().let { it.grams ?: it.amount }

/**
 * Takes [leftover], in [leftoverUnit], off the served portion. More left than was served counts
 * as nothing eaten, never as less than nothing. An amount set by hand afterwards stays.
 */
fun FoodLogEntity.withLeftover(leftover: Double, nowEpochMillis: Long): FoodLogEntity {
    require(leftover.isFinite()) { "The leftover amount must be a number" }
    if (amountSetByHand) return this
    val served = servedAmountForLeftovers()
    val left = leftover.coerceIn(0.0, served)
    val portion = servedPortion()
    return eaten(portion, (served - left) / served).copy(
        servedJson = Json.encodeToString(portion),
        leftoverAmount = left,
        updatedAtEpochMillis = nowEpochMillis,
    )
}

/** Forgets the leftovers and logs the whole portion again, unless the amount was set by hand. */
fun FoodLogEntity.withoutLeftover(nowEpochMillis: Long): FoodLogEntity {
    if (servedJson == null || amountSetByHand) return this
    return eaten(servedPortion(), 1.0).copy(
        servedJson = null,
        leftoverAmount = null,
        updatedAtEpochMillis = nowEpochMillis,
    )
}

/**
 * Sets the eaten amount by hand. Once leftovers were taken off, this is the last word and no
 * later leftover photo changes it; before that it corrects how much was on the plate.
 */
fun FoodLogEntity.withAmountSetByHand(newAmount: Double, nowEpochMillis: Long): FoodLogEntity {
    require(newAmount.isFinite() && newAmount > 0.0) { "Logged amount must be positive" }
    val portion = servedPortion()
    return eaten(portion, newAmount / portion.amount).copy(
        amount = newAmount,
        amountSetByHand = servedJson != null,
        updatedAtEpochMillis = nowEpochMillis,
    )
}

/** A copy of this food for another day: the eaten portion, without the plate it came from. */
fun FoodLogEntity.withoutPlate(): FoodLogEntity =
    copy(plateId = null, servedJson = null, leftoverAmount = null, amountSetByHand = false)

private fun FoodLogEntity.eaten(served: ServedPortion, share: Double): FoodLogEntity = copy(
    amount = served.amount * share,
    grams = served.grams?.times(share),
    resolvedVolumeMl = served.volumeMl?.times(share),
    nutritionSnapshot = if (share > 0.0) served.nutrition.scaledBy(share) else served.nutrition.emptied(),
)

/** Nothing eaten: known nutrients become zero, unknown ones stay unknown. */
private fun NutritionValues.emptied() = NutritionValues(
    fiberGrams = fiberGrams?.let { 0.0 },
    sugarGrams = sugarGrams?.let { 0.0 },
    saturatedFatGrams = saturatedFatGrams?.let { 0.0 },
    sodiumMilligrams = sodiumMilligrams?.let { 0.0 },
)
