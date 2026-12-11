package com.nomi.app.ui.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nomi.app.ui.components.NomiFox
import com.nomi.app.ui.components.NomiFoxMood
import com.nomi.app.ui.components.NomiIcons
import com.nomi.app.ui.components.hairlineOnPitchBlack
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiLocale
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.theme.nomiProgressMotionSpec
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class TodayLayout {
    NOTES,
    DASHBOARD,
    JOURNAL,
    QUICK_LOG,
}

@Composable
internal fun TodayLayoutHeader(
    date: LocalDate,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val isToday = date == LocalDate.now()
    val dateLabel = date.format(
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(nomiLocale()),
    )
    Box(
        modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (isToday) {
                    Text(
                        text = nomiString("Today"),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    androidx.compose.material3.TextButton(
                        onClick = onToday,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    ) {
                        Text(nomiString("Go to today"))
                    }
                }
            }
            Row(
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPreviousDay) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, nomiString("Previous day"))
                }
                IconButton(onClick = onNextDay) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, nomiString("Next day"))
                }
            }
            FilledTonalIconButton(onClick = onOpenHistory, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.History, nomiString("History"))
            }
        }
    }
}

@Composable
internal fun TodayJournalHeader(
    date: LocalDate,
    foxMood: NomiFoxMood,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val today = date == LocalDate.now()
    val colors = MaterialTheme.colorScheme
    val dateLabel = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(nomiLocale()))
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NomiFox(mood = foxMood, size = 48.dp)
            Surface(
                onClick = onToday,
                enabled = !today,
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
                color = Color.Transparent,
            ) {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text(
                        if (today) nomiString("Today") else date.dayOfWeek.getDisplayName(
                            java.time.format.TextStyle.SHORT, nomiLocale(),
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(dateLabel, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            Row(Modifier.background(colors.surfaceContainerLow, CircleShape)) {
                IconButton(onClick = onPreviousDay) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, nomiString("Previous day"))
                }
                IconButton(onClick = onNextDay) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, nomiString("Next day"))
                }
            }
            IconButton(onClick = onOpenProgress) {
                Icon(Icons.Outlined.Insights, nomiString("Progress"))
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, nomiString("Settings"))
            }
        }
    }
}

@Composable
internal fun TodayJournalFooter(state: TodayUiState, onGoals: () -> Unit, onCompose: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(
        state.calorieFraction, animationSpec = nomiProgressMotionSpec(), label = "Daily calories",
    )
    Row(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onGoals,
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainerLow,
            border = hairlineOnPitchBlack(),
            modifier = Modifier.weight(1f),
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { progress }, modifier = Modifier.size(44.dp),
                        strokeWidth = 4.dp, trackColor = colors.primary.copy(alpha = 0.13f),
                    )
                    Icon(NomiIcons.Flame, nomiString("Goals"), Modifier.size(22.dp), colors.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        state.calorieBalanceLabel(),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Text(calorieTargetText(state), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, Modifier.size(14.dp))
            }
        }
        if (onCompose != null) {
            FilledTonalIconButton(onClick = onCompose, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Default.Add, nomiString("Add food"), Modifier.size(30.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TodayDashboard(state: TodayUiState, onGoals: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val locale = nomiLocale()
    val difference = state.caloriesDifference.roundToInt()
    val progress by animateFloatAsState(
        targetValue = state.calorieFraction,
        animationSpec = nomiProgressMotionSpec(),
        label = "Calorie progress",
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            onClick = onGoals,
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(nomiString("Goals"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, Modifier.size(16.dp))
                }
                Column {
                    Text(
                        text = abs(difference).formatted(locale),
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (difference < 0) nomiString("kcal over today") else nomiString("kcal left today"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.onPrimaryContainer.copy(alpha = 0.18f),
                )
                Text(calorieTargetText(state), style = MaterialTheme.typography.labelLarge)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TodayMacroTile(
                nomiString("Protein"), state.protein, colors.secondary, colors.secondaryContainer,
                colors.onSecondaryContainer, Modifier.weight(1f),
            )
            TodayMacroTile(
                nomiString("Carbs"), state.carbohydrates, colors.primary, colors.primaryContainer,
                colors.onPrimaryContainer, Modifier.weight(1f),
            )
            TodayMacroTile(
                nomiString("Fat"), state.fat, colors.tertiary, colors.tertiaryContainer,
                colors.onTertiaryContainer, Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TodayMacroTile(
    label: String,
    macro: MacroProgress,
    accent: Color,
    container: Color,
    onContainer: Color,
    modifier: Modifier,
) {
    val amount = macro.consumedGrams.roundToInt().formatted(nomiLocale())
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = onContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text("$amount g", style = MaterialTheme.typography.titleLarge)
            LinearProgressIndicator(
                progress = { macro.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = accent,
                trackColor = onContainer.copy(alpha = 0.18f),
            )
        }
    }
}

internal data class JournalMacro(val label: String, val progress: MacroProgress, val color: Color)

@Composable
internal fun TodayUiState.journalMacros(): List<JournalMacro> {
    val colors = MaterialTheme.colorScheme
    return listOf(
        JournalMacro(nomiString("Protein"), protein, colors.primary),
        JournalMacro(nomiString("Carbs"), carbohydrates, colors.secondary),
        JournalMacro(nomiString("Fat"), fat, colors.tertiary),
    )
}

@Composable
internal fun TodayUiState.calorieBalanceLabel(): String {
    val difference = caloriesDifference.roundToInt()
    return nomiFormat(if (difference < 0) "{0} kcal over" else "{0} kcal left", abs(difference).formatted(nomiLocale()))
}

@Composable
internal fun TodayJournalSummary(state: TodayUiState, onGoals: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val macros = state.journalMacros()
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        onClick = onGoals,
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = hairlineOnPitchBlack(),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            for ((index, entry) in macros.withIndex()) {
                val (label, macro, color) = entry
                val progress by animateFloatAsState(
                    macro.fraction, animationSpec = nomiProgressMotionSpec(), label = label,
                )
                val weight = if (index == 1 && nomiLocale().language == "de") 1.5f else 1f
                Column(Modifier.weight(weight), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                    )
                    Text("${macro.consumedGrams.roundToInt().formatted(nomiLocale())} g", style = MaterialTheme.typography.titleLarge)
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(5.dp)
                        .clip(CircleShape).background(color.copy(alpha = 0.13f))) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(5.dp).background(color, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun TodayFoodLogHeading() {
    Text(
        text = nomiString("Food logs"),
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 8.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun calorieTargetText(state: TodayUiState): String {
    val locale = nomiLocale()
    val consumed = state.caloriesConsumed.roundToInt().formatted(locale)
    val target = state.calorieTarget.roundToInt().formatted(locale)
    return nomiFormat("{0} kcal", "$consumed / $target")
}
