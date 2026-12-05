package com.nomi.app.ui.today

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    var showDays by rememberSaveable { mutableStateOf(false) }
    val today = date == LocalDate.now()
    val dateLabel = if (today) {
        nomiString("Today")
    } else {
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(nomiLocale()))
    }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { NomiFox(mood = foxMood, size = 44.dp) }
            Box {
                Surface(
                    onClick = { showDays = true },
                    shape = CircleShape,
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                ) {
                    Text(
                        dateLabel,
                        modifier = Modifier.widthIn(max = 124.dp)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                DropdownMenu(expanded = showDays, onDismissRequest = { showDays = false }) {
                    val days = listOf(
                        nomiString("Previous day") to onPreviousDay,
                        nomiString("Next day") to onNextDay,
                        nomiString("Go to today") to onToday,
                    )
                    for ((label, changeDay) in days) {
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            showDays = false
                            changeDay()
                        })
                    }
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(
                    modifier = Modifier.background(colors.surfaceContainerLow, CircleShape),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenProgress) {
                        Icon(Icons.Outlined.Insights, nomiString("Progress"))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, nomiString("Settings"))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TodayJournalFooter(state: TodayUiState, onGoals: () -> Unit, onCompose: () -> Unit) {
    val locale = nomiLocale()
    val colors = MaterialTheme.colorScheme
    val macros = listOf(
        Triple(nomiString("Carbs"), state.carbohydrates, colors.primary),
        Triple(nomiString("Protein"), state.protein, colors.secondary),
        Triple(nomiString("Fat"), state.fat, colors.tertiary),
    )
    Row(
        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onGoals,
            shape = CircleShape,
            color = colors.surfaceContainerLow,
            border = hairlineOnPitchBlack(),
            modifier = Modifier.weight(1f),
        ) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NomiIcons.Flame, nomiString("Calories"), Modifier.size(16.dp), colors.primary)
                    Text(
                        state.caloriesConsumed.roundToInt().formatted(locale),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                for ((label, macro, color) in macros) {
                    val grams = macro.consumedGrams.roundToInt().formatted(locale)
                    Row(
                        modifier = Modifier.clearAndSetSemantics { contentDescription = "$label, $grams g" },
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label.take(1), style = MaterialTheme.typography.labelMedium, color = color)
                        Text(grams, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        FilledTonalIconButton(onClick = onCompose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Add, nomiString("Add food"))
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

@Composable
internal fun TodayJournalSummary(state: TodayUiState, onGoals: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onGoals,
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = hairlineOnPitchBlack(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(36.dp).background(colors.tertiaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NomiIcons.Flame, null, Modifier.size(20.dp), tint = colors.onTertiaryContainer)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(nomiString("Goals"), style = MaterialTheme.typography.labelMedium)
                Text(calorieTargetText(state), style = MaterialTheme.typography.titleMedium)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun TodayFoodLogHeading() {
    Text(
        text = nomiString("Food logs"),
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)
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
