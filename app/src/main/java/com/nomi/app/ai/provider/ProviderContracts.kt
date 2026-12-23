package com.nomi.app.ai.provider

import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.FoodEditClassification
import com.nomi.app.ai.model.LeftoverResult
import com.nomi.app.ai.model.MenuScanResult
import com.nomi.app.ai.model.NutritionLabelReading
import com.nomi.app.ai.model.ParsedFoodIntent
import com.nomi.app.ai.model.PortionAdjustment
import com.nomi.app.ai.model.PortionContext
import com.nomi.app.ai.model.ServedFood
import com.nomi.app.ai.model.VisionFoodResult
import com.nomi.app.ai.model.VisionImage

fun interface FoodParsingProvider {
    suspend fun parseFood(text: String): ParsedFoodIntent
}

fun interface NutritionResearchProvider {
    suspend fun researchNutrition(intent: ParsedFoodIntent): FoodAnalysis
}

/**
 * Answers a meal from model knowledge alone, with no search and no sourcing requirement.
 *
 * Separate from [NutritionResearchProvider] so the application can explicitly choose an estimate
 * after its research routes fail. Its results are always marked as estimates.
 */
fun interface NutritionEstimateProvider {
    suspend fun estimateNutrition(intent: ParsedFoodIntent): FoodAnalysis
}

fun interface VisionFoodProvider {
    suspend fun identifyFood(imageBytes: ByteArray, mediaType: String): VisionFoodResult
}

/** Reads a plate from one or two angles, and later what is left on it. */
interface PlateVisionProvider {
    /** [side] shows the same plate from the side; [references] are objects of known size. */
    suspend fun identifyPlate(
        plate: VisionImage,
        side: VisionImage? = null,
        references: List<String> = emptyList(),
    ): VisionFoodResult

    /** Only measures what remains of [served]; nothing new is identified or looked up. */
    suspend fun measureLeftovers(
        after: VisionImage,
        before: VisionImage?,
        served: List<ServedFood>,
        references: List<String> = emptyList(),
    ): LeftoverResult
}

fun interface MenuVisionProvider {
    suspend fun scanMenu(imageBytes: ByteArray, mediaType: String): MenuScanResult
}

/** Reads a printed nutrition table. Separate from [VisionFoodProvider] because it estimates nothing. */
fun interface NutritionLabelProvider {
    suspend fun readNutritionLabel(imageBytes: ByteArray, mediaType: String): NutritionLabelReading
}

fun interface PortionAdjustmentProvider {
    suspend fun interpretAdjustment(
        current: PortionContext,
        userCorrection: String,
    ): PortionAdjustment
}

/**
 * Decides whether a correction is arithmetic or a different food.
 *
 * Deliberately a separate contract from [NutritionResearchProvider]: this is the cheap, fast
 * model whose entire job is to keep the expensive one from being called for something that
 * multiplication can answer.
 */
fun interface FoodEditClassificationProvider {
    suspend fun classifyEdit(
        current: PortionContext,
        userEdit: String,
    ): FoodEditClassification
}
