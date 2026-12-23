package com.nomi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nomi.app.data.local.entity.MealPhotoEntity
import com.nomi.app.data.local.entity.MealPhotoRole
import com.nomi.app.data.local.entity.ReferenceObjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MealPhotoDao {
    @Query("SELECT * FROM meal_photos ORDER BY created_at_epoch_millis, id")
    fun observePhotos(): Flow<List<MealPhotoEntity>>

    @Query("SELECT * FROM meal_photos ORDER BY created_at_epoch_millis, id")
    suspend fun photos(): List<MealPhotoEntity>

    @Query("SELECT * FROM meal_photos WHERE plate_id = :plateId ORDER BY created_at_epoch_millis, id")
    suspend fun photosOfPlate(plateId: String): List<MealPhotoEntity>

    @Insert
    suspend fun insertPhotos(photos: List<MealPhotoEntity>)

    @Query("DELETE FROM meal_photos WHERE plate_id = :plateId AND role = :role")
    suspend fun deletePhotosOfPlate(plateId: String, role: MealPhotoRole): Int

    @Query("DELETE FROM meal_photos WHERE id IN (:ids)")
    suspend fun deletePhotos(ids: List<Long>): Int

    @Query("UPDATE meal_photos SET plate_id = :target WHERE plate_id IN (:sources)")
    suspend fun movePhotos(sources: List<String>, target: String): Int

    @Query("UPDATE meal_photos SET place = :place WHERE plate_id = :plateId")
    suspend fun setPlace(plateId: String, place: String?): Int

    @Query("SELECT * FROM reference_objects ORDER BY name COLLATE NOCASE, id")
    fun observeReferenceObjects(): Flow<List<ReferenceObjectEntity>>

    @Query("SELECT * FROM reference_objects ORDER BY name COLLATE NOCASE, id")
    suspend fun referenceObjects(): List<ReferenceObjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReferenceObjects(objects: List<ReferenceObjectEntity>)

    @Query("DELETE FROM reference_objects WHERE id = :id")
    suspend fun deleteReferenceObject(id: Long): Int
}
