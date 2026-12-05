package com.nomi.app.ui.today

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nomi.app.ui.logging.FoodLoggingUiState
import com.nomi.app.BuildConfig
import com.nomi.app.ui.app.NomiFoodDetailScreen
import com.nomi.app.ui.settings.SettingsScreen
import com.nomi.app.ui.settings.SettingsUiState
import com.nomi.app.ui.share.LocalNomiShareCoordinator
import com.nomi.app.ui.share.NomiShareCoordinator
import com.nomi.app.ui.theme.NomiTheme
import java.time.LocalDate
import java.time.LocalTime

class TodayDesignActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NomiTheme(dynamicColor = false) {
                Surface(Modifier.fillMaxSize()) { TodayDesignPicker() }
            }
        }
    }
}

@Composable
private fun TodayDesignPicker() {
    var layout by rememberSaveable { mutableStateOf<TodayLayout?>(null) }
    var showScreenReviews by rememberSaveable { mutableStateOf(false) }
    if (showScreenReviews) {
        ScreenReviews(onBack = { showScreenReviews = false })
        return
    }
    val selected = layout
    BackHandler(enabled = selected != null) { layout = null }
    if (selected == null) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Today designs", style = MaterialTheme.typography.headlineMedium)
            val designs = listOf(
                TodayLayout.DASHBOARD to "A · Dashboard",
                TodayLayout.JOURNAL to "B · Meal journal",
                TodayLayout.QUICK_LOG to "C · Quick log",
            )
            for ((option, label) in designs) {
                FilledTonalButton(onClick = { layout = option }, modifier = Modifier.fillMaxWidth()) {
                    Text(label)
                }
            }
            FilledTonalButton(
                onClick = { showScreenReviews = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Review more screens") }
        }
    } else {
        TodayDesign(selected)
    }
}

@Composable
private fun TodayDesign(layout: TodayLayout) {
    var dayOffset by rememberSaveable { mutableStateOf(0L) }
    var draft by rememberSaveable { mutableStateOf("") }
    var demoInput by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showProgress by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(enabled = showSettings || showProgress || detailId != null) {
        showSettings = false
        showProgress = false
        detailId = null
    }
    if (showSettings) {
        SettingsDesign(onBack = { showSettings = false })
        return
    }
    if (showProgress) {
        ProgressDesign(onBack = { showProgress = false })
        return
    }
    val date = LocalDate.now().plusDays(dayOffset)
    val state = remember(date, dayOffset, demoInput) {
        if (dayOffset != 0L) {
            TodayUiState(date = date)
        } else {
            val demo = demoInput?.let { foodRevealSample.copy(originalInput = it, revealText = it) }
            sampleDay.copy(
                date = date,
                entries = sampleDay.entries + listOfNotNull(demo),
                caloriesConsumed = sampleDay.caloriesConsumed + (demo?.calories ?: 0.0),
                protein = sampleDay.protein.copy(
                    consumedGrams = sampleDay.protein.consumedGrams + (demo?.proteinGrams ?: 0.0),
                ),
                carbohydrates = sampleDay.carbohydrates.copy(
                    consumedGrams = sampleDay.carbohydrates.consumedGrams + (demo?.carbohydrateGrams ?: 0.0),
                ),
                fat = sampleDay.fat.copy(
                    consumedGrams = sampleDay.fat.consumedGrams + (demo?.fatGrams ?: 0.0),
                ),
            )
        }
    }
    val entry = state.entries.firstOrNull { it.id == detailId }
    if (entry != null) {
        NomiFoodDetailScreen(
            entry = entry,
            enabledMicronutrients = emptyList(),
            onBack = { detailId = null },
            onFavorite = {},
            onDuplicate = {},
            onDelete = {},
        )
        return
    }
    val scope = rememberCoroutineScope()
    val share = remember(scope) { NomiShareCoordinator(reader = null, scope = scope, onAddToDiary = {}) }
    CompositionLocalProvider(LocalNomiShareCoordinator provides share) {
        val menuNavigation = layout == TodayLayout.JOURNAL
        val content: @Composable () -> Unit = {
            NomiNotesTodayScreen(
                state = state,
                loggingState = FoodLoggingUiState.Input(draft),
                onPreviousDay = { dayOffset-- },
                onNextDay = { dayOffset++ },
                onToday = { dayOffset = 0 },
                onFoodClick = { detailId = it },
                onTextChanged = { draft = it },
                onAnalyze = {
                    if (draft.isNotBlank() && dayOffset == 0L) {
                        demoInput = draft
                        draft = ""
                    }
                },
                onConfirm = {},
                onRetry = {},
                onEditText = {},
                onEditPreview = {},
                onDismissDraft = { draft = "" },
                onQuickMethod = {},
                layout = layout,
                onOpenProgress = if (menuNavigation) ({ showProgress = true }) else null,
                onOpenSettings = if (menuNavigation) ({ showSettings = true }) else null,
            )
        }
        if (menuNavigation) {
            content()
        } else {
            NavigationSuiteScaffold(
                navigationSuiteItems = {
                    item(true, {}, { Icon(Icons.Default.Today, null) }, label = { Text("Today") })
                    item(false, { showProgress = true }, { Icon(Icons.Default.Insights, null) }, label = { Text("Progress") })
                    item(false, { showSettings = true }, { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
                },
            ) { content() }
        }
    }
}

@Composable
private fun SettingsDesign(onBack: () -> Unit) {
    var state by remember { mutableStateOf(SettingsUiState(appVersion = BuildConfig.VERSION_NAME)) }
    SettingsScreen(
        state = state,
        onThemeModeChanged = { state = state.copy(themeMode = it) },
        onDynamicColorChanged = { state = state.copy(dynamicColor = it) },
        onLanguageChanged = { state = state.copy(language = it) },
        onUnitSystemChanged = { state = state.copy(unitSystem = it) },
        onActivityTargetAdjustmentChanged = { state = state.copy(activityTargetAdjustment = it) },
        onProfile = {},
        onNutrition = {},
        onMicronutrients = {},
        onAi = {},
        onHealthConnect = {},
        onReminderChanged = { index, enabled ->
            state = state.copy(reminders = state.reminders.mapIndexed { position, reminder ->
                if (position == index) reminder.copy(enabled = enabled) else reminder
            })
        },
        onGoalsCardStyleChanged = { state = state.copy(goalsCardStyle = it) },
        onReminderTimeChanged = { _, _, _ -> },
        onExport = {},
        onExportDiary = {},
        onImport = {},
        onBack = onBack,
    )
}

private val sampleDay = TodayUiState(
    caloriesConsumed = 1_342.0,
    calorieTarget = 2_100.0,
    protein = MacroProgress(82.0, 130.0),
    carbohydrates = MacroProgress(148.0, 240.0),
    fat = MacroProgress(46.0, 65.0),
    entries = listOf(
        TodayFoodEntry(1L, "Blueberry yogurt bowl", amountText = "1 bowl", calories = 368.0,
            mealCategory = MealCategory.BREAKFAST, time = LocalTime.of(8, 15)),
        TodayFoodEntry(2L, "Oat flat white", amountText = "1 cup", calories = 124.0,
            mealCategory = MealCategory.BREAKFAST, time = LocalTime.of(9, 0)),
        TodayFoodEntry(3L, "Chicken and avocado wrap", amountText = "1 wrap", calories = 612.0,
            mealCategory = MealCategory.LUNCH, time = LocalTime.of(12, 30)),
        TodayFoodEntry(4L, "Apple and almond butter", amountText = "1 serving", calories = 238.0,
            proteinGrams = 6.0, carbohydrateGrams = 26.0, fatGrams = 12.0,
            isEstimated = true, confidence = 0.87,
            mealCategory = MealCategory.SNACKS, time = LocalTime.of(15, 20)),
    ),
)

// The debug preview exercises the real reveal without sending the draft to a provider.
private val foodRevealSample = TodayFoodEntry(
    id = 5L,
    name = "2 eggs, sourdough toast, avocado, oat flat white",
    amountText = "1 meal",
    calories = 545.0,
    proteinGrams = 42.0,
    carbohydrateGrams = 58.0,
    fatGrams = 17.0,
    mealCategory = MealCategory.DINNER,
    time = LocalTime.of(19, 10),
    isEstimated = true,
)
