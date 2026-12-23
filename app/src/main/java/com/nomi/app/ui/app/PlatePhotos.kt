package com.nomi.app.ui.app

import com.nomi.app.ai.model.ParsedFoodItem
import com.nomi.app.data.local.entity.MealPhotoEntity
import com.nomi.app.data.local.entity.MealPhotoRole
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.domain.photo.PhotoJob
import com.nomi.app.domain.photo.sizeInEnglish
import com.nomi.app.integration.photos.MealPhotoStore
import com.nomi.app.ui.logging.FoodLoggingUiState
import com.nomi.app.ui.logging.toPhotoMealDescription
import com.nomi.app.ui.today.MealCategory
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The meal a further plate belongs to. */
internal data class PlateTarget(
    val groupId: String,
    val category: MealCategory,
    val destination: LogDestination,
)

/** Everything a photographed plate needs besides the model that reads it. */
internal class PlatePhotos(
    private val repository: NomiRepository,
    private val store: MealPhotoStore,
    private val isOnline: () -> Boolean = { true },
    /** Hands a plate to the offline queue. Null while the queue itself is working on it. */
    private val enqueue: (suspend (PhotoJob, text: String, LocalDate) -> Unit)? = null,
) {
    suspend fun store(bytes: ByteArray): String = withContext(Dispatchers.IO) { store.save(bytes) }

    suspend fun read(job: PhotoJob, role: MealPhotoRole): ByteArray? = withContext(Dispatchers.IO) {
        job.photos.firstOrNull { it.role == role }?.let { store.read(it.fileName) }
    }

    suspend fun delete(files: List<String>) = withContext(Dispatchers.IO) { store.delete(files) }

    /** Name and size of every reference object, as the vision model reads them. */
    suspend fun references(): List<String> =
        repository.referenceObjects.first().map { "${it.name}: ${it.sizeInEnglish()}" }

    /** Keeps the photos with the foods that were just logged from them. */
    suspend fun attach(job: PhotoJob, date: LocalDate) {
        val now = System.currentTimeMillis()
        delete(
            repository.addMealPhotos(
                job.photos.map { photo ->
                    MealPhotoEntity(
                        plateId = job.plateId,
                        fileName = photo.fileName,
                        role = photo.role,
                        localDate = date.toString(),
                        place = job.place?.trim()?.takeIf(String::isNotBlank),
                        createdAtEpochMillis = now,
                    )
                },
            ),
        )
    }

    /** True once the plate waits in the queue because there is no connection. */
    suspend fun queueWhenOffline(job: PhotoJob, text: String, date: LocalDate): Boolean {
        val enqueue = enqueue ?: return false
        if (isOnline()) return false
        enqueue(job.copy(described = text.isNotBlank()), text, date)
        return true
    }
}

/**
 * A fresh reading of the plate with the amounts the user already corrected put back. A corrected
 * food the new reading missed stays on the plate: it was seen by someone who was there.
 */
internal fun FoodLoggingUiState.PhotoReview.withCorrectionsFrom(
    previous: FoodLoggingUiState.PhotoReview,
): FoodLoggingUiState.PhotoReview {
    val corrected = previous.amountsSetByHand.mapNotNull(previous.recognizedItems::getOrNull).toMutableList()
    val byHand = mutableSetOf<Int>()
    val merged = recognizedItems.mapIndexed { index, item ->
        val match = corrected.firstOrNull { it.isSameFoodAs(item) } ?: return@mapIndexed item
        corrected -= match
        byHand += index
        item.copy(quantity = match.quantity, unit = match.unit, gramsEquivalent = match.gramsEquivalent)
    } + corrected
    corrected.indices.forEach { byHand += recognizedItems.size + it }
    return withItems(merged).copy(
        amountsSetByHand = byHand,
        place = previous.place,
        mealCategory = previous.mealCategory,
    )
}

/** Sets one amount in grams where the weight is known, otherwise in the food's own unit. */
internal fun FoodLoggingUiState.PhotoReview.withAmountSetByHand(
    index: Int,
    amount: Double,
): FoodLoggingUiState.PhotoReview {
    val item = recognizedItems.getOrNull(index) ?: return this
    if (!amount.isFinite() || amount <= 0.0) return this
    val grams = item.gramsEquivalent?.takeIf { it > 0.0 }
    val updated = if (grams == null) {
        item.copy(quantity = amount)
    } else {
        item.copy(quantity = item.quantity?.times(amount / grams), gramsEquivalent = amount)
    }
    return withItems(recognizedItems.mapIndexed { at, other -> if (at == index) updated else other })
        .copy(amountsSetByHand = amountsSetByHand + index)
}

private fun FoodLoggingUiState.PhotoReview.withItems(items: List<ParsedFoodItem>): FoodLoggingUiState.PhotoReview {
    val words = items.toPhotoMealDescription()
    return copy(recognizedItems = items, recognizedDescription = words, description = words)
}

private fun ParsedFoodItem.isSameFoodAs(other: ParsedFoodItem): Boolean {
    fun words(name: String) = name.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotBlank).toSet()
    val mine = words(name)
    val theirs = words(other.name)
    return mine.isNotEmpty() && theirs.isNotEmpty() && (mine.containsAll(theirs) || theirs.containsAll(mine))
}
