package com.nomi.app.domain.travel

import com.nomi.app.data.local.entity.NutritionPlanEntity
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.domain.Nutrition
import java.time.LocalDate
import java.util.Locale

/** What a trip does to the daily target while it runs. */
enum class TripGoal { HOLD, NORMAL }

enum class TripProblem { NAME, COUNTRY, DATES, OVERLAP }

/*
 * The rules of a trip, as pure functions of calendar days. Today, History, the widget, the watch
 * and Wisp all go through these, so they can never disagree about whether a trip is running or
 * what the day's target is.
 */

/** Days after a trip whose weight still carries the trip: water, salt and a changed rhythm. */
const val TRIP_RECOVERY_DAYS = 5L

val TripEntity.firstDay: LocalDate get() = LocalDate.parse(startDate)
val TripEntity.lastDay: LocalDate get() = LocalDate.parse(endDate)
val TripEntity.goal: TripGoal get() = TripGoal.entries.firstOrNull { it.name == goalMode } ?: TripGoal.NORMAL

fun TripEntity.isActiveOn(date: LocalDate): Boolean = date in firstDay..lastDay

fun List<TripEntity>.activeOn(date: LocalDate): TripEntity? = firstOrNull { it.isActiveOn(date) }

/**
 * The country to look food up in on [date], or null when the user is at home.
 *
 * A trip inside [homeCountry] is null as well: it changes nothing about which products are meant,
 * and must not split the caches.
 */
fun List<TripEntity>.foodCountryOn(date: LocalDate, homeCountry: String?): String? =
    activeOn(date)?.country?.uppercase(Locale.ROOT)
        ?.takeIf { it.isNotBlank() && !it.equals(homeCountry, ignoreCase = true) }

/**
 * The plan that counts on a day of [trip]. The stored plan is only ever read here: the result is
 * for showing, and must never be handed to a save.
 *
 * Holding means eating what the body uses. Protein stays where the user set it, and the calories
 * the goal had taken away (or added) come back through carbohydrate and fat in their own ratio.
 */
fun NutritionPlanEntity.duringTrip(trip: TripEntity?): NutritionPlanEntity {
    if (trip == null || trip.goal != TripGoal.HOLD) return this
    val hold = maintenanceKcal ?: (calorieTargetKcal - (goalAdjustmentKcal ?: 0.0))
    if (!hold.isFinite() || hold <= 0.0 || hold == calorieTargetKcal) return this
    val change = hold - calorieTargetKcal
    val carbohydrateKcal = carbohydrateTargetGrams * Nutrition.CARBOHYDRATE_KCAL_PER_GRAM
    val fatKcal = fatTargetGrams * Nutrition.FAT_KCAL_PER_GRAM
    val flexible = carbohydrateKcal + fatKcal
    val carbohydrateShare = if (flexible > 0.0) carbohydrateKcal / flexible else DEFAULT_CARBOHYDRATE_SHARE
    return copy(
        calorieTargetKcal = hold,
        carbohydrateTargetGrams = ((carbohydrateKcal + change * carbohydrateShare) / Nutrition.CARBOHYDRATE_KCAL_PER_GRAM)
            .coerceAtLeast(0.0),
        fatTargetGrams = ((fatKcal + change * (1.0 - carbohydrateShare)) / Nutrition.FAT_KCAL_PER_GRAM).coerceAtLeast(0.0),
    )
}

/** Days that say nothing about the user's normal expenditure: every trip and the days after it. */
fun List<TripEntity>.isOutsideRoutine(date: LocalDate): Boolean =
    any { date in it.firstDay..it.lastDay.plusDays(TRIP_RECOVERY_DAYS) }

/** Ending early makes [today] the last day, so today still belongs to the trip and keeps one target. */
fun TripEntity.endedOn(today: LocalDate): TripEntity = copy(endDate = today.toString())

/** What stops [trip] from being saved beside [others], or null when nothing does. */
fun tripProblem(trip: TripEntity, others: List<TripEntity>): TripProblem? {
    if (trip.name.isBlank()) return TripProblem.NAME
    if (trip.country.uppercase(Locale.ROOT) !in COUNTRY_CODES) return TripProblem.COUNTRY
    if (trip.lastDay < trip.firstDay || trip.firstDay.plusDays(MAX_TRIP_DAYS - 1) < trip.lastDay) return TripProblem.DATES
    val overlaps = others.any { it.id != trip.id && it.firstDay <= trip.lastDay && trip.firstDay <= it.lastDay }
    return if (overlaps) TripProblem.OVERLAP else null
}

val COUNTRY_CODES: Set<String> by lazy { Locale.getISOCountries().toSet() }

/** The English name, for prompts and searches. */
fun countryNameInEnglish(code: String): String =
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH).ifBlank { code }

const val MAX_TRIP_DAYS = 366L
const val MAX_TRIP_NAME_CHARS = 60

private const val DEFAULT_CARBOHYDRATE_SHARE = 0.6
