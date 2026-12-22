package com.nomi.app.integration.health

import android.content.Context
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The walking calories last worked out for one day. */
data class ActivityBonus(val date: LocalDate, val kcal: Double)

/**
 * The walking calories today's target was last raised by, shared by every surface that shows it.
 *
 * Health Connect answers only while Nomi is open, so the widget and the watch cannot work this out
 * for themselves. Whoever can read the steps writes the result here, and the others show the same
 * number instead of a target without it.
 */
class ActivityTargetStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("activity_target", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val bonus: StateFlow<ActivityBonus?> = state.asStateFlow()

    fun record(date: LocalDate, kcal: Double) {
        if (!kcal.isFinite() || kcal < 0.0) return
        val next = ActivityBonus(date, kcal)
        if (state.value == next) return
        state.value = next
        preferences.edit().putString(KEY_DATE, date.toString()).putString(KEY_KCAL, kcal.toString()).apply()
    }

    /** What [date]'s target grows by, zero when the setting is off or nothing was read that day. */
    fun kcalOn(date: LocalDate, enabled: Boolean): Double =
        state.value?.takeIf { enabled && it.date == date }?.kcal ?: 0.0

    private fun read(): ActivityBonus? {
        val date = preferences.getString(KEY_DATE, null)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val kcal = preferences.getString(KEY_KCAL, null)?.toDoubleOrNull() ?: return null
        return ActivityBonus(date, kcal)
    }

    private companion object {
        const val KEY_DATE = "date"
        const val KEY_KCAL = "kcal"
    }
}
