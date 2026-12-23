package com.nomi.app.domain.photo

import com.nomi.app.data.local.entity.MealPhotoRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A plate that is still on its way into the diary, from the shutter to the saved foods. */
@Serializable
data class PhotoJob(
    val plateId: String,
    val photos: List<PlatePhoto>,
    /** The meal this plate joins; null when it starts one. */
    val groupId: String? = null,
    val mealCategory: String? = null,
    val place: String? = null,
    /** True once the photo was read and the queued text describes it. */
    val described: Boolean = false,
    /** Opens the meal after saving, ready for the next plate. */
    val buffet: Boolean = false,
) {
    fun encoded(): String = Json.encodeToString(this)

    companion object {
        fun decode(json: String?): PhotoJob? =
            json?.let { runCatching { Json.decodeFromString<PhotoJob>(it) }.getOrNull() }
    }
}

@Serializable
data class PlatePhoto(val fileName: String, val role: MealPhotoRole)
