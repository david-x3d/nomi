package com.nomi.app.ui.logging

import com.nomi.app.ai.model.AiProcessingStage
import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.ai.model.PhotoAmountQuestion
import com.nomi.app.ai.model.PortionAdjustment
import com.nomi.app.ai.model.PortionContext
import com.nomi.app.domain.DecimalInput
import com.nomi.app.ui.today.MealCategory

sealed interface FoodLoggingUiState {
    data class Input(
        val text: String = "",
        val mealCategory: MealCategory = MealCategory.SNACKS,
    ) : FoodLoggingUiState

    data class Processing(
        val stage: AiProcessingStage,
        val originalText: String = "",
        val sourceUrls: List<String> = emptyList(),
    ) : FoodLoggingUiState

    /**
     * What the photo was understood to be, before anything is looked up.
     *
     * Recognition and research are separate jobs, and this is the seam between them. The
     * description is shown as ordinary editable words because that is what it is: the sentence
     * the user would have typed. Correcting "tuna" to "chicken" here costs one word; correcting
     * it after a full nutrition search costs the whole search.
     *
     * [place] is the restaurant or shop the meal came from, if the user names one. It is passed
     * on as the brand of every item, which is what sends research to that chain's own published
     * numbers rather than to a generic recipe.
     */
    data class PhotoReview(
        val description: String,
        /** The vision model's own wording, kept to detect whether the user changed anything. */
        val recognizedDescription: String,
        val place: String = "",
        val recognizedItems: List<ParsedFoodItem> = emptyList(),
        val mealCategory: MealCategory = MealCategory.SNACKS,
        val notes: List<String> = emptyList(),
        /** Positions in [recognizedItems] whose amount the user set; no later reading changes them. */
        val amountsSetByHand: Set<Int> = emptySet(),
        val hasSidePhoto: Boolean = false,
        /** Held back until the calories are known, which decide whether it is worth asking. */
        val question: PhotoAmountQuestion? = null,
    ) : FoodLoggingUiState {
        val canContinue: Boolean
            get() = description.isNotBlank()

        val isEdited: Boolean
            get() = description.trim() != recognizedDescription.trim()
    }

    data class Preview(
        val analysis: FoodAnalysis,
        val mealCategory: MealCategory,
        val originalText: String = "",
        /** The single thing the photo left open, until it is answered or skipped. */
        val question: PhotoAmountQuestion? = null,
    ) : FoodLoggingUiState

    data class Error(
        val message: String,
        val canRetry: Boolean = true,
        val originalText: String = "",
    ) : FoodLoggingUiState {
        /**
         * True when the way out is in Settings - a missing or rejected key, a model the provider
         * does not know. The messages are the English catalogue keys and every one of those names
         * Settings, so the note can offer the way there instead of only pointing at it.
         */
        val pointsToSettings: Boolean
            get() = message.contains("Settings", ignoreCase = true)
    }
    data class Manual(val draft: ManualFoodDraft = ManualFoodDraft()) : FoodLoggingUiState
}

data class ManualFoodDraft(
    val name: String = "",
    val amount: String = "",
    val unit: String = "g",
    val calories: String = "",
    val protein: String = "",
    val carbohydrates: String = "",
    val fat: String = "",
    val mealCategory: MealCategory = MealCategory.SNACKS,
) {
    internal val isEmptyForm: Boolean
        get() = this == ManualFoodDraft(amount = INITIAL_AMOUNT, mealCategory = mealCategory)

    companion object {
        const val INITIAL_AMOUNT = "100"
    }

    val isValid: Boolean
        get() = name.isNotBlank() && unit.isNotBlank() &&
            DecimalInput.parseOrNull(amount)?.let { it > 0 } == true &&
            DecimalInput.parseOrNull(calories) != null &&
            DecimalInput.parseOrNull(protein) != null &&
            DecimalInput.parseOrNull(carbohydrates) != null &&
            DecimalInput.parseOrNull(fat) != null
}

data class PortionEditUiState(
    val current: PortionContext,
    val correction: String = "",
    val proposed: PortionAdjustment? = null,
    /**
     * The fully scaled result, computed in app code the moment the change was understood.
     *
     * Holding the finished item rather than recomputing it on apply means what the preview
     * shows and what gets saved are the same object, not two calculations that could disagree.
     */
    val scaledItem: AnalyzedFoodItem? = null,
    /** Set when the edit changed the food, so arithmetic cannot answer it. */
    val needsResearch: Boolean = false,
    val researchReason: String? = null,
    val isProcessing: Boolean = false,
    val errorMessage: String? = null,
)

