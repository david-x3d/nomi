package com.nomi.app.ui.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.components.NomiIcons
import com.nomi.app.ui.components.NomiSheet
import com.nomi.app.ui.components.hairlineOnPitchBlack
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.profile.localizedName
import com.nomi.app.ui.theme.nomiProgressMotionSpec
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun GoalsSheet(state: TodayUiState, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    NomiSheet(onDismissRequest = onDismiss, containerColor = colors.surface) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(nomiString("Goals"), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(
                    state.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(nomiLocale())),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, nomiString("Close")) }
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            EnergySummary(state)
            Text(nomiString("Macronutrients"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            for (macro in state.journalMacros()) {
                val value = macro.progress
                GoalRow(macro.label, value.consumedGrams, value.targetGrams, "g", value.fraction, macro.color)
            }
            if (state.micronutrients.isNotEmpty()) {
                Text(nomiString("Micronutrients"), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                for (entry in state.micronutrients) {
                    val color = when {
                        entry.isOverLimit -> colors.error
                        entry.nutrient.isLimit -> colors.secondary
                        else -> colors.tertiary
                    }
                    GoalRow(
                        entry.nutrient.localizedName(), entry.consumed, entry.target, entry.nutrient.storageUnit.suffix,
                        entry.fraction, color, partial = entry.isPartial,
                    )
                }
            }
        }
    }
}

@Composable
private fun EnergySummary(state: TodayUiState) {
    val colors = MaterialTheme.colorScheme
    val locale = nomiLocale()
    val progress by animateFloatAsState(state.calorieFraction, nomiProgressMotionSpec(), label = "Daily calories")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = hairlineOnPitchBlack(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { progress }, modifier = Modifier.size(72.dp),
                        strokeWidth = 7.dp, trackColor = colors.primary.copy(alpha = 0.13f),
                    )
                    Icon(NomiIcons.Flame, null, Modifier.size(32.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.calorieBalanceLabel(), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${nomiString("Eaten")} ${state.caloriesConsumed.roundToInt().formatted(locale)}  ·  " +
                            "${nomiString("Goal")} ${state.calorieTarget.roundToInt().formatted(locale)}",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
            }
            state.effectiveBurnedCaloriesKcal?.let { burned ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(NomiIcons.Runner, null, tint = colors.secondary)
                    Column {
                        Text(
                            listOfNotNull(
                                state.steps?.let { nomiFormat("{0} steps", it.formatted(locale)) }
                                    ?: nomiString("Estimated from steps"),
                                estimatedStepCaloriesText(burned, locale),
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (state.activityTargetAdjustmentKcal > 0) {
                            Text(
                                "${state.baseCalorieTarget.roundToInt().formatted(locale)} + " +
                                    "${state.activityTargetAdjustmentKcal.roundToInt().formatted(locale)} = " +
                                    "${state.calorieTarget.roundToInt().formatted(locale)} kcal",
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalRow(
    label: String,
    consumed: Double?,
    target: Double,
    unit: String,
    fraction: Float,
    color: Color,
    partial: Boolean = false,
) {
    val locale = nomiLocale()
    val colors = MaterialTheme.colorScheme
    val filled by animateFloatAsState(fraction, nomiProgressMotionSpec(), label = label)
    val track = color.copy(alpha = 0.14f)
    val amount = consumed?.roundToInt()?.formatted(locale) ?: "—"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$amount / ${target.roundToInt().formatted(locale)} $unit",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
            if (consumed != null && !partial && target > 0) {
                val balance = (target - consumed).roundToInt()
                Text(
                    nomiFormat(if (balance < 0) "{0} over" else "{0} left", "${abs(balance).formatted(locale)} $unit"),
                    style = MaterialTheme.typography.titleSmall, color = color,
                )
            }
        }
        if (consumed != null) {
            LinearProgressIndicator(
                progress = { filled }, modifier = Modifier.fillMaxWidth().height(7.dp),
                color = color, trackColor = track, drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
        if (partial) {
            Text(
                nomiString("Some of today's foods didn't publish this value, so the real total is higher."),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
        }
    }
}

internal fun Int.formatted(locale: Locale): String = String.format(locale, "%,d", this)

internal fun Long.formatted(locale: Locale): String = String.format(locale, "%,d", this)
