package com.nomi.app.integration.photos

import com.nomi.app.data.local.entity.MealPhotoEntity
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.domain.photo.PhotoJob
import com.nomi.app.domain.photo.PlatePhoto
import kotlinx.coroutines.flow.first

/**
 * Removes photos whose foods were deleted, and files no row knows. Both wait a day, so undoing a
 * deletion brings its photo back and a draft on screen never loses the one it is showing.
 */
internal suspend fun removeOrphanedPhotos(
    repository: NomiRepository,
    store: MealPhotoStore,
    now: Long = System.currentTimeMillis(),
) {
    val untouchedSince = now - ORPHAN_GRACE_MILLIS
    val photos = repository.allMealPhotos()
    val logged = repository.loggedPlateIds().toSet()
    val orphans = photos.filter { it.plateId !in logged && it.createdAtEpochMillis < untouchedSince }
    repository.deleteMealPhotos(orphans.map(MealPhotoEntity::id))
    val waiting = repository.allPendingFoodLogs.first()
        .flatMap { PhotoJob.decode(it.photoJson)?.photos.orEmpty() }
        .map(PlatePhoto::fileName)
    store.sweep(keep = ((photos - orphans.toSet()).map(MealPhotoEntity::fileName) + waiting).toSet(), untouchedSince)
}

private const val ORPHAN_GRACE_MILLIS = 24L * 60 * 60 * 1000
