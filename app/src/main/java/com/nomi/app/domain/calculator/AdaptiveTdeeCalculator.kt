package com.nomi.app.domain.calculator

import com.nomi.app.data.local.entity.NutritionPlanEntity
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.data.local.entity.UserProfileEntity
import com.nomi.app.data.local.entity.WeightEntryEntity
import com.nomi.app.data.local.model.DailyNutritionTotals
import com.nomi.app.data.preferences.AdaptiveTdeePreferences
import com.nomi.app.domain.EnergyCalculator
import com.nomi.app.domain.EnergySex
import com.nomi.app.domain.GoalType
import com.nomi.app.domain.MacroCalculator
import com.nomi.app.domain.MacroTargets
import com.nomi.app.domain.travel.isOutsideRoutine
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.SortedMap
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

enum class AdaptiveTdeeConfidence {
    LOW,
    MEDIUM,
    HIGH,
}

sealed interface AdaptiveTdeeEstimate {
    /** Not enough weight or food history in the last 28 days to estimate expenditure reliably. */
    data class InsufficientData(
        val loggedDays: Int,
        val requiredLoggedDays: Int,
        val weighInDays: Int,
        val requiredWeighInDays: Int,
        val spanDays: Int,
        val requiredSpanDays: Int,
        val baselineMaintenanceKcal: Int?,
        /** Today belongs to a trip or the days after one, so nothing new is being learned. */
        val pausedForTrip: Boolean = false,
    ) : AdaptiveTdeeEstimate

    data class Ready(
        val estimatedTdeeKcal: Int,
        val baselineMaintenanceKcal: Int,
        val tdeeDeltaFromBaselineKcal: Int,
        val currentTargetKcal: Int,
        val suggestedTargetKcal: Int,
        val suggestedDeltaKcal: Int,
        val suggestedMacros: MacroTargets,
        val averageIntakeKcal: Int,
        val trendWeightStartKg: Double,
        val trendWeightEndKg: Double,
        val weeklyWeightChangeKg: Double,
        val windowDays: Int,
        val loggedDays: Int,
        val weighInDays: Int,
        val confidence: AdaptiveTdeeConfidence,
        val checkInAvailable: Boolean,
        val daysUntilNextCheckIn: Int,
        val lastCheckInDate: LocalDate?,
        val pausedForTrip: Boolean = false,
    ) : AdaptiveTdeeEstimate
}

/**
 * Fully local adaptive expenditure estimator and weekly calorie check-in engine.
 *
 * Uses an exponentially weighted moving average (EWMA) over weigh-ins in the last 28 days to damp
 * daily water/sodium noise, compares actual trend weight change against average logged intake, and
 * proposes gentle weekly calorie adjustments bounded by Nomi's safety floors.
 *
 * A trip and the days after it are left out as if they had not happened. The window reaches further
 * back to make up for them, and the weight trend is measured separately on each side of the gap, so
 * weight that changed on the trip is never read as a change in expenditure.
 */
object AdaptiveTdeeCalculator {
    const val WINDOW_DAYS = 28L
    const val REQUIRED_LOGGED_DAYS = 7
    const val REQUIRED_WEIGH_IN_DAYS = 3
    const val REQUIRED_SPAN_DAYS = 10
    const val CHECK_IN_CADENCE_DAYS = 7L

    /** How far back the window may reach when trips take days out of it. */
    private const val MAX_WINDOW_DAYS = 60L
    private const val EWMA_ALPHA = 0.22
    private const val MAX_WEEKLY_ADJUSTMENT_KCAL = 150
    private const val MIN_MEANINGFUL_DELTA_KCAL = 20
    private const val MIN_PLAUSIBLE_DAILY_INTAKE_KCAL = 400.0
    private const val MAX_TDEE_DRIFT_FRACTION = 0.35

    /** The first day to load: [WINDOW_DAYS] ordinary days back, trips not counted. */
    fun windowStart(today: LocalDate, trips: List<TripEntity> = emptyList()): LocalDate {
        var routineDays = 0L
        for (back in 0 until MAX_WINDOW_DAYS) {
            val day = today.minusDays(back)
            if (!trips.isOutsideRoutine(day)) routineDays += 1
            if (routineDays == WINDOW_DAYS) return day
        }
        return today.minusDays(MAX_WINDOW_DAYS - 1)
    }

    fun evaluate(
        today: LocalDate,
        profile: UserProfileEntity?,
        plan: NutritionPlanEntity?,
        weights: List<WeightEntryEntity>,
        nutrition: List<DailyNutritionTotals>,
        preferences: AdaptiveTdeePreferences,
        trips: List<TripEntity> = emptyList(),
    ): AdaptiveTdeeEstimate {
        val baselineMaintenance = plan?.maintenanceKcal?.roundToInt()
        val windowStart = windowStart(today, trips)
        val pausedForTrip = trips.isOutsideRoutine(today)

        // Collapse multiple weigh-ins on the same day to the latest reading for that date.
        val dailyWeights = weights
            .mapNotNull { entry ->
                val date = runCatching { LocalDate.parse(entry.localDate) }.getOrNull() ?: return@mapNotNull null
                if (date.isBefore(windowStart) || date.isAfter(today)) return@mapNotNull null
                if (trips.isOutsideRoutine(date)) return@mapNotNull null
                date to entry
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.maxBy { it.measuredAtEpochMillis }.weightKg }
            .toSortedMap()

        // Exclude today's incomplete day and trivially partial logs (<400 kcal) from intake average.
        val completeNutrition = nutrition
            .mapNotNull { day ->
                val date = runCatching { LocalDate.parse(day.localDate) }.getOrNull() ?: return@mapNotNull null
                if (date.isBefore(windowStart) || !date.isBefore(today)) return@mapNotNull null
                if (trips.isOutsideRoutine(date)) return@mapNotNull null
                if (day.caloriesKcal < MIN_PLAUSIBLE_DAILY_INTAKE_KCAL) return@mapNotNull null
                date to day.caloriesKcal
            }
            .sortedBy { it.first }

        val segments = weightSegments(dailyWeights, trips)
        val spanDays = segments.sumOf(WeightSegment::spanDays)

        if (profile == null ||
            plan == null ||
            completeNutrition.size < REQUIRED_LOGGED_DAYS ||
            dailyWeights.size < REQUIRED_WEIGH_IN_DAYS ||
            spanDays < REQUIRED_SPAN_DAYS
        ) {
            return AdaptiveTdeeEstimate.InsufficientData(
                loggedDays = completeNutrition.size,
                requiredLoggedDays = REQUIRED_LOGGED_DAYS,
                weighInDays = dailyWeights.size,
                requiredWeighInDays = REQUIRED_WEIGH_IN_DAYS,
                spanDays = spanDays,
                requiredSpanDays = REQUIRED_SPAN_DAYS,
                baselineMaintenanceKcal = baselineMaintenance,
                pausedForTrip = pausedForTrip,
            )
        }

        val trendStartKg = segments.first().startKg
        val trendEndKg = segments.last().endKg

        // Prefer intake days aligned to the observed weight span so calories and weight change
        // describe the same period; fall back to the full 28-day window if the span has too few
        // logged days.
        val spanAlignedNutrition = completeNutrition.filter { (date, _) ->
            segments.any { date in it.firstDate..it.lastDate }
        }
        val intakeSample = if (spanAlignedNutrition.size >= REQUIRED_LOGGED_DAYS) {
            spanAlignedNutrition
        } else {
            completeNutrition
        }

        val averageIntake = intakeSample.map { it.second }.average()
        val weightDeltaKg = segments.sumOf { it.endKg - it.startKg }
        val dailyEnergyImbalanceKcal = (weightDeltaKg * EnergyCalculator.KCAL_PER_KILOGRAM) / spanDays.toDouble()
        val rawEstimatedTdee = averageIntake - dailyEnergyImbalanceKcal

        // Clamp against baseline to prevent extreme swings from incomplete logging.
        val baseline = (plan.maintenanceKcal ?: plan.calorieTargetKcal).coerceAtLeast(1_000.0)
        val minPlausibleTdee = baseline * (1.0 - MAX_TDEE_DRIFT_FRACTION)
        val maxPlausibleTdee = baseline * (1.0 + MAX_TDEE_DRIFT_FRACTION)
        val clampedTdee = rawEstimatedTdee.coerceIn(minPlausibleTdee, maxPlausibleTdee)
        val estimatedTdeeKcal = roundToTen(clampedTdee)
        val baselineMaintenanceKcal = roundToTen(baseline)

        val currentTargetKcal = plan.calorieTargetKcal.roundToInt()
        val desiredTarget = clampedTdee + (plan.goalAdjustmentKcal ?: 0.0)
        val sex = EnergySex.entries.firstOrNull { it.name == profile.energyCalculationSex }
            ?: EnergySex.FEMALE
        val goalType = GoalType.entries.firstOrNull { it.name == profile.goalType }
            ?: GoalType.MAINTAIN
        val safetyFloor = when (sex) {
            EnergySex.MALE -> 1_500.0
            EnergySex.FEMALE, EnergySex.MANUAL -> 1_200.0
        }
        val boundedDesired = desiredTarget.coerceIn(safetyFloor, 10_000.0)
        val unclampedDelta = boundedDesired - currentTargetKcal
        val clampedDelta = unclampedDelta.coerceIn(
            -MAX_WEEKLY_ADJUSTMENT_KCAL.toDouble(),
            MAX_WEEKLY_ADJUSTMENT_KCAL.toDouble(),
        )
        val suggestedTargetKcal = roundToTen((currentTargetKcal + clampedDelta).coerceAtLeast(safetyFloor))
        val suggestedDeltaKcal = suggestedTargetKcal - currentTargetKcal

        val latestWeightKg = dailyWeights.getValue(dailyWeights.lastKey())
        val suggestedMacros = MacroCalculator.calculate(
            weightKg = latestWeightKg,
            goalType = goalType,
            calorieTargetKcal = suggestedTargetKcal,
        )

        val lastCheckInDate = preferences.lastCheckInDate
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val lastDismissedDate = preferences.lastDismissedDate
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val latestActionDate = listOfNotNull(lastCheckInDate, lastDismissedDate).maxOrNull()
        val daysSinceAction = latestActionDate?.let { ChronoUnit.DAYS.between(it, today) }
        val daysUntilNext = if (daysSinceAction == null) {
            0
        } else {
            (CHECK_IN_CADENCE_DAYS - daysSinceAction).coerceAtLeast(0L).toInt()
        }

        val confidence = when {
            completeNutrition.size >= 18 && dailyWeights.size >= 10 && spanDays >= 18 ->
                AdaptiveTdeeConfidence.HIGH
            completeNutrition.size >= 12 && dailyWeights.size >= 6 && spanDays >= 14 ->
                AdaptiveTdeeConfidence.MEDIUM
            else -> AdaptiveTdeeConfidence.LOW
        }

        val checkInAvailable = preferences.enabled &&
            !pausedForTrip &&
            daysUntilNext == 0 &&
            abs(suggestedDeltaKcal) >= MIN_MEANINGFUL_DELTA_KCAL

        return AdaptiveTdeeEstimate.Ready(
            estimatedTdeeKcal = estimatedTdeeKcal,
            baselineMaintenanceKcal = baselineMaintenanceKcal,
            tdeeDeltaFromBaselineKcal = estimatedTdeeKcal - baselineMaintenanceKcal,
            currentTargetKcal = currentTargetKcal,
            suggestedTargetKcal = suggestedTargetKcal,
            suggestedDeltaKcal = suggestedDeltaKcal,
            suggestedMacros = suggestedMacros,
            averageIntakeKcal = averageIntake.roundToInt(),
            trendWeightStartKg = trendStartKg,
            trendWeightEndKg = trendEndKg,
            weeklyWeightChangeKg = (weightDeltaKg / spanDays.toDouble()) * 7.0,
            windowDays = spanDays,
            loggedDays = completeNutrition.size,
            weighInDays = dailyWeights.size,
            confidence = confidence,
            checkInAvailable = checkInAvailable,
            daysUntilNextCheckIn = daysUntilNext,
            lastCheckInDate = lastCheckInDate,
            pausedForTrip = pausedForTrip,
        )
    }

    /** One unbroken stretch of ordinary days with its own smoothed weight at both ends. */
    private data class WeightSegment(
        val firstDate: LocalDate,
        val lastDate: LocalDate,
        val startKg: Double,
        val endKg: Double,
    ) {
        val spanDays: Int get() = ChronoUnit.DAYS.between(firstDate, lastDate).toInt()
    }

    /** Splits [weights] wherever a trip lies between two weigh-ins. A lone weigh-in shows no trend. */
    private fun weightSegments(
        weights: SortedMap<LocalDate, Double>,
        trips: List<TripEntity>,
    ): List<WeightSegment> {
        val runs = mutableListOf<MutableList<Pair<LocalDate, Double>>>()
        weights.forEach { (date, kilograms) ->
            val previous = runs.lastOrNull()?.last()?.first
            val interrupted = previous != null &&
                generateSequence(previous.plusDays(1)) { it.plusDays(1) }
                    .takeWhile { it.isBefore(date) }
                    .any { trips.isOutsideRoutine(it) }
            if (previous == null || interrupted) runs += mutableListOf(date to kilograms)
            else runs.last() += date to kilograms
        }
        return runs.filter { it.size >= 2 }.map { run ->
            WeightSegment(
                firstDate = run.first().first,
                lastDate = run.last().first,
                startKg = smoothedTowardsEnd(run.asReversed()),
                endKg = smoothedTowardsEnd(run),
            )
        }
    }

    /**
     * Time-aware EWMA over [readings] in the order given, so a single water-retention spike cannot
     * decide an endpoint and irregular gaps decay in proportion to the days they span.
     */
    private fun smoothedTowardsEnd(readings: List<Pair<LocalDate, Double>>): Double =
        readings.zipWithNext().fold(readings.first().second) { trend, (from, to) ->
            val gapDays = abs(ChronoUnit.DAYS.between(from.first, to.first)).coerceAtLeast(1L).toDouble()
            val alpha = 1.0 - (1.0 - EWMA_ALPHA).pow(gapDays)
            alpha * to.second + (1.0 - alpha) * trend
        }

    private fun roundToTen(value: Double): Int = ((value / 10.0).roundToInt() * 10)
}
