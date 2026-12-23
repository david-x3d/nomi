package com.nomi.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * One photo of a plate. The picture is a file in Nomi's private storage; this row only says what
 * it shows. Photos never leave the phone through a backup, so neither do these rows.
 */
@Entity(
    tableName = "meal_photos",
    indices = [Index(value = ["plate_id"]), Index(value = ["local_date"])],
)
data class MealPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Joins the photo to the foods logged from it, see [FoodLogEntity.plateId]. */
    @ColumnInfo(name = "plate_id") val plateId: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    val role: MealPhotoRole,
    @ColumnInfo(name = "local_date") val localDate: String,
    /** Where it was eaten, only ever typed by hand. */
    val place: String? = null,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
)

/** [MEAL] is the plate from above, [SIDE] shows its height, [LEFTOVER] what came back. */
enum class MealPhotoRole { MEAL, SIDE, LEFTOVER }

/** Something the user owns whose size Nomi can measure a photo against. */
@Entity(tableName = "reference_objects")
data class ReferenceObjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The diameter when [heightMm] is null. */
    @ColumnInfo(name = "width_mm") val widthMm: Double,
    /** Null for something round. */
    @ColumnInfo(name = "height_mm") val heightMm: Double? = null,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
)

/**
 * A food as it was served, kept once leftovers were taken off it. Every later correction starts
 * from here, so photographing the leftovers twice can never subtract them twice.
 */
@Serializable
data class ServedPortion(
    val amount: Double,
    val grams: Double? = null,
    val volumeMl: Double? = null,
    val nutrition: NutritionValues,
)
