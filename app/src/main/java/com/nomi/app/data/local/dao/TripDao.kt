package com.nomi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.nomi.app.data.local.entity.TripEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY start_date DESC, id DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips ORDER BY start_date DESC, id DESC")
    suspend fun trips(): List<TripEntity>

    @Insert
    suspend fun insert(trip: TripEntity): Long

    @Insert
    suspend fun insertAll(trips: List<TripEntity>)

    @Update
    suspend fun update(trip: TripEntity): Int

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
