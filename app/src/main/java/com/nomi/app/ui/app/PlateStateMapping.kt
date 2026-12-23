package com.nomi.app.ui.app

import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.MealPhotoEntity
import com.nomi.app.data.local.entity.MealPhotoRole
import com.nomi.app.data.local.entity.PendingFoodLogEntity
import com.nomi.app.domain.photo.PhotoJob
import com.nomi.app.domain.photo.leftoverUnit
import com.nomi.app.domain.photo.servedAmountForLeftovers
import com.nomi.app.integration.logging.PendingLoggingKind
import java.io.File

/** One photographed plate of a meal, as the detail page shows it. */
data class MealPlate(
    val id: String,
    val photo: File?,
    val leftoverPhoto: File?,
    val foods: List<PlateFood>,
    /** Status of a leftover photo that is still being read, see PendingLoggingStatus. */
    val leftoverStatus: String? = null,
) {
    val calories: Double get() = foods.sumOf(PlateFood::calories)
    val hasLeftovers: Boolean get() = foods.any { it.leftover != null }
}

data class PlateFood(
    val logId: Long,
    val name: String,
    val amount: Double,
    val unit: String,
    val calories: Double,
    /** Served and left over in [leftoverUnit], once leftovers were taken off. */
    val served: Double? = null,
    val leftover: Double? = null,
    val leftoverUnit: String = "g",
    val setByHand: Boolean = false,
)

/** Plates in the order they were eaten. Foods typed into the same meal belong to no plate. */
internal fun mapPlates(
    logs: List<FoodLogEntity>,
    photos: List<MealPhotoEntity>,
    pending: List<PendingFoodLogEntity>,
    file: (String) -> File?,
): List<MealPlate> {
    val photosByPlate = photos.groupBy(MealPhotoEntity::plateId)
    val reading = pending.filter { it.kind == PendingLoggingKind.LEFTOVER }
        .mapNotNull { entry -> PhotoJob.decode(entry.photoJson)?.let { it.plateId to entry.status } }
        .toMap()
    return logs.filter { it.plateId != null }.groupBy { it.plateId!! }.map { (plateId, foods) ->
        fun photo(role: MealPhotoRole) =
            photosByPlate[plateId]?.lastOrNull { it.role == role }?.let { file(it.fileName) }?.takeIf(File::isFile)
        MealPlate(
            id = plateId,
            photo = photo(MealPhotoRole.MEAL),
            leftoverPhoto = photo(MealPhotoRole.LEFTOVER),
            foods = foods.map { log ->
                PlateFood(
                    logId = log.id,
                    name = log.displayNameSnapshot,
                    amount = log.amount,
                    unit = log.unit,
                    calories = log.nutritionSnapshot.caloriesKcal,
                    served = log.leftoverAmount?.let { log.servedAmountForLeftovers() },
                    leftover = log.leftoverAmount,
                    leftoverUnit = log.leftoverUnit(),
                    setByHand = log.amountSetByHand,
                )
            },
            leftoverStatus = reading[plateId],
        )
    }
}
