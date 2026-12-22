package com.nomi.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A trip, stored as calendar days rather than instants.
 *
 * Both ends are inclusive local dates, so crossing a time zone in the middle never moves a trip:
 * whichever day the phone says it is decides whether the trip is running.
 */
@Entity(
    tableName = "trips",
    indices = [Index(value = ["start_date"])],
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "start_date") val startDate: String,
    @ColumnInfo(name = "end_date") val endDate: String,
    /** ISO 3166-1 alpha-2, upper case. */
    val country: String,
    /** A [com.nomi.app.domain.travel.TripGoal] name. */
    @ColumnInfo(name = "goal_mode") val goalMode: String,
    @ColumnInfo(name = "created_at_epoch_millis") val createdAtEpochMillis: Long,
    @ColumnInfo(name = "updated_at_epoch_millis") val updatedAtEpochMillis: Long,
)
