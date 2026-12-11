package com.nomi.app.ui.today

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nomi.app.ai.model.AnalyzedFoodItem
import com.nomi.app.ai.model.MenuDish
import com.nomi.app.ui.capture.BarcodeCaptureScreen
import com.nomi.app.ui.capture.ScanAmountSheet
import com.nomi.app.ui.capture.ScanAmountUiState
import com.nomi.app.ui.capture.MenuScanScreen
import com.nomi.app.ui.capture.MenuScanUiState
import com.nomi.app.ui.capture.PhotoCaptureScreen
import com.nomi.app.ui.capture.PhotoCaptureSubject
import com.nomi.app.ui.capture.menuDishKey
import com.nomi.app.ui.history.HistoryDay
import com.nomi.app.ui.history.HistoryScreen
import com.nomi.app.ui.history.HistoryUiState
import com.nomi.app.ui.library.LibraryItem
import com.nomi.app.ui.library.LibraryItemKind
import com.nomi.app.ui.library.LibraryScreen
import com.nomi.app.ui.library.LibraryUiState
import com.nomi.app.ui.logging.FoodLoggingScreen
import com.nomi.app.ui.logging.FoodLoggingUiState
import com.nomi.app.ui.logging.ManualFoodDraft
import com.nomi.app.ui.motion.MotionDemoScreen
import com.nomi.app.ui.theme.NomiTheme
import com.nomi.app.ui.progress.ProgressScreen
import com.nomi.app.ui.progress.ProgressUiState
import com.nomi.app.ui.progress.WeightPoint
import java.time.LocalDate
import java.time.LocalTime

internal enum class ReviewScreen(val label: String) {
    BARCODE("Barcode scanner"),
    SCAN_AMOUNT("Scan amount"),
    PHOTO("Meal camera"),
    LABEL("Nutrition label camera"),
    MENU_CAMERA("Menu camera"),
    MENU("Menu results"),
    MANUAL("Manual entry"),
    LIBRARY("Food library"),
    HISTORY("History"),
    PROGRESS("Progress"),
    MOTION_LIGHT("Summary wipe · light"),
    MOTION_DARK("Summary wipe · dark"),
}

@Composable
internal fun ScreenReviews(
    onBack: () -> Unit,
    initialScreen: ReviewScreen? = null,
    libraryKind: LibraryItemKind = LibraryItemKind.RECENT,
) {
    var screen by rememberSaveable { mutableStateOf(initialScreen) }
    val close = { if (initialScreen == null) screen = null else onBack() }
    BackHandler { if (screen == null) onBack() else close() }

    // Keep the gallery behind the three modal previews.
    if (screen == null || screen == ReviewScreen.SCAN_AMOUNT) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding()
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Review more screens", style = MaterialTheme.typography.headlineSmall)
            for (option in ReviewScreen.entries) {
                FilledTonalButton(onClick = { screen = option }, modifier = Modifier.fillMaxWidth()) {
                    Text(option.label)
                }
            }
        }
    }
    when (screen) {
        ReviewScreen.BARCODE -> BarcodeCaptureScreen(
            onBack = close,
            onBarcodeDetected = { screen = ReviewScreen.SCAN_AMOUNT },
            onManualEntry = { screen = ReviewScreen.MANUAL },
        )
        ReviewScreen.SCAN_AMOUNT -> {
            var state by remember { mutableStateOf(ScanAmountUiState(sampleProduct.name, "150", "g")) }
            ScanAmountSheet(
                state = state,
                onAmountChanged = { state = state.copy(amount = it) },
                onAdd = close,
                onDismiss = close,
            )
        }
        ReviewScreen.PHOTO, ReviewScreen.LABEL, ReviewScreen.MENU_CAMERA -> PhotoCaptureScreen(
            subject = when (screen) {
                ReviewScreen.LABEL -> PhotoCaptureSubject.NUTRITION_LABEL
                ReviewScreen.MENU_CAMERA -> PhotoCaptureSubject.MENU
                else -> PhotoCaptureSubject.MEAL
            },
            onBack = close,
            onPhotoSelected = { _, _ ->
                screen = when (screen) {
                    ReviewScreen.LABEL -> ReviewScreen.SCAN_AMOUNT
                    ReviewScreen.MENU_CAMERA -> ReviewScreen.MENU
                    else -> ReviewScreen.MANUAL
                }
            },
            onManualEntry = { screen = ReviewScreen.MANUAL },
        )
        ReviewScreen.MENU -> {
            var state by remember { mutableStateOf(MenuScanUiState(
                restaurantName = "Juniper Kitchen",
                items = sampleDishes,
                pageCount = 1,
                selectedDishKeys = setOf(menuDishKey(sampleDishes.first())),
            )) }
            MenuScanScreen(
                state = state,
                onBack = close,
                onQueryChanged = { state = state.copy(query = it) },
                onToggleDish = {
                    val key = menuDishKey(it)
                    val selected = state.selectedDishKeys
                    state = state.copy(selectedDishKeys = if (key in selected) selected - key else selected + key)
                },
                onAddSelected = { screen = ReviewScreen.MANUAL },
            )
        }
        ReviewScreen.MANUAL -> {
            var draft by remember { mutableStateOf(ManualFoodDraft(name = sampleProduct.name, amount = "150")) }
            FoodLoggingScreen(
                state = FoodLoggingUiState.Manual(draft),
                onBack = close,
                onTextChanged = {},
                onMealCategoryChanged = { draft = draft.copy(mealCategory = it) },
                onAnalyze = {},
                onRetry = {},
                onManual = {},
                onManualDraftChanged = { draft = it },
                onChangePortion = {},
                onRemoveItem = {},
                onConfirm = close,
            )
        }
        ReviewScreen.LIBRARY -> LibraryScreen(
            state = LibraryUiState(
                recent = sampleEntries.map {
                    LibraryItem(it.id, LibraryItemKind.RECENT, it.name, it.amountText, it.calories)
                },
                favorites = sampleEntries.take(1).map {
                    LibraryItem(it.id, LibraryItemKind.FAVORITE, it.name, it.amountText, it.calories)
                },
            ),
            initialKind = libraryKind,
            onBack = close,
            onAdd = {},
            pendingDeletions = emptyMap(),
            onDelete = {},
            onUndoDelete = {},
        )
        ReviewScreen.HISTORY -> {
            val today = LocalDate.now()
            var query by remember { mutableStateOf("") }
            var date by remember { mutableStateOf(today.minusDays(1)) }
            val entries = sampleEntries.filter { it.name.contains(query, ignoreCase = true) }
            HistoryScreen(
                state = HistoryUiState(
                    query = query,
                    selectedDate = date,
                    visibleDays = if (entries.isEmpty()) emptyList() else listOf(
                        HistoryDay(date, entries.sumOf { it.calories }, 2100.0, 40.0, 56.0, 28.0, entries),
                    ),
                ),
                today = today,
                onQueryChanged = { query = it },
                onDateSelected = { date = it },
                onFoodClick = {},
                onCopyDay = {},
                onStartSelection = { _, _ -> },
                onCancelSelection = {},
                onToggleSelection = {},
                onSaveMeal = { _, _, _ -> },
                onAddToToday = { _, _ -> },
                onBack = close,
            )
        }
        ReviewScreen.PROGRESS -> ProgressDesign(onBack = close)
        ReviewScreen.MOTION_LIGHT, ReviewScreen.MOTION_DARK -> NomiTheme(
            darkTheme = screen == ReviewScreen.MOTION_DARK,
            dynamicColor = false,
        ) { MotionDemoScreen() }
        null -> Unit
    }
}

@Composable
internal fun ProgressDesign(onBack: () -> Unit) {
    val today = LocalDate.now()
    var state by remember { mutableStateOf(ProgressUiState(
        weights = listOf(WeightPoint(today.minusDays(9), 78.9), WeightPoint(today.minusDays(3), 78.5), WeightPoint(today, 78.1)),
        startingWeightKg = 78.9,
        targetWeightKg = 75.0,
        loggingDays = 17,
        rangeStart = today.minusDays(29),
        streakDays = 12,
        longestStreakDays = 20,
    )) }
    ProgressScreen(
        state = state,
        metric = true,
        onRangeChanged = { state = state.copy(range = it) },
        onAddWeight = {},
        onBack = onBack,
    )
}

private val sampleProduct = AnalyzedFoodItem(
    name = "Vanilla oat yogurt",
    quantity = 100.0,
    unit = "g",
    calories = 116.0,
    proteinGrams = 4.0,
    carbohydrateGrams = 15.0,
    fatGrams = 4.5,
    isEstimate = false,
)

private val sampleDishes = listOf(
    MenuDish("12", "Miso salmon bowl", "Rice, pickled carrot and sesame", "Bowls", "€14.90"),
    MenuDish("16", "Ginger tofu bowl", "Brown rice, edamame and greens", "Bowls", "€12.90"),
    MenuDish("21", "Chicken and avocado wrap", "Lemon dressing and crunchy lettuce", "Wraps", "€11.50"),
)

private val sampleEntries = listOf(
    TodayFoodEntry(1, "Vanilla oat yogurt", amountText = "150 g", calories = 174.0,
        mealCategory = MealCategory.BREAKFAST, time = LocalTime.of(8, 30)),
    TodayFoodEntry(2, "Chicken and avocado wrap", amountText = "1 wrap", calories = 612.0,
        mealCategory = MealCategory.LUNCH, time = LocalTime.of(12, 30)),
    TodayFoodEntry(3, "Apple and almond butter", amountText = "1 serving", calories = 238.0,
        mealCategory = MealCategory.SNACKS, time = LocalTime.of(15, 20)),
)
