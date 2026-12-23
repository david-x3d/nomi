package com.nomi.app.ui.app

import com.nomi.app.ui.logging.PhotoDraftActions
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nomi.app.data.preferences.WeightUnitPreference
import com.nomi.app.ui.capture.PhotoCaptureSubject
import com.nomi.app.ui.feedback.rememberNomiHaptics
import com.nomi.app.ui.localization.NomiLanguage
import com.nomi.app.ui.progress.ProgressScreen
import com.nomi.app.ui.settings.SettingsScreen
import com.nomi.app.ui.theme.nomiFadeMotionSpec
import com.nomi.app.ui.theme.nomiPageMotionSpec
import com.nomi.app.ui.today.AddFoodMethod
import com.nomi.app.ui.today.NomiNotesTodayScreen
import com.nomi.app.ui.today.TodayLayout

/*
 * Today opens Progress and Settings from its header. Each destination retains its own saved UI
 * state, while nested screens belong to the NavHost.
 */

@Composable
internal fun MainNavigationSuite(
    viewModel: AppViewModel,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onToday: () -> Unit,
    onOpenHistory: () -> Unit,
    onFoodClick: (Long) -> Unit,
    onDeleteFood: (com.nomi.app.ui.today.TodayFoodEntry) -> Unit,
    onUndoDeleteFood: (Long) -> Unit,
    onDuplicateFood: (Long) -> Unit,
    onFavoriteFood: (Long) -> Unit,
    onAddFood: (AddFoodMethod) -> Unit,
    onVoiceTranscription: (String) -> Unit,
    onInlinePhotoSelected: (android.net.Uri, String, PhotoCaptureSubject) -> Unit,
    onInlineBarcodeDetected: (String) -> Unit,
    onLoggingTextChanged: (String) -> Unit,
    onAnalyzeLogging: () -> Unit,
    onConfirmLogging: () -> Unit,
    onRetryLogging: () -> Unit,
    onEditLoggingText: () -> Unit,
    onDismissLoggingDraft: () -> Unit,
    onEditLoggingPreview: () -> Unit,
    onProgressRange: (com.nomi.app.ui.progress.ProgressRange) -> Unit,
    onAddWeight: () -> Unit,
    onTheme: (com.nomi.app.ui.settings.ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onLanguage: (NomiLanguage) -> Unit,
    onUnits: (com.nomi.app.ui.settings.UnitSystem) -> Unit,
    onActivityAdjustment: (Boolean) -> Unit,
    onReminderTime: (index: Int, hour: Int, minute: Int) -> Unit,
    onProfile: () -> Unit,
    onNutrition: () -> Unit,
    onMicronutrients: () -> Unit,
    onAiSettings: () -> Unit,
    onTrips: () -> Unit,
    onPhotoSettings: () -> Unit,
    photoActions: PhotoDraftActions,
    onOpenTrip: (Long) -> Unit,
    onHealth: () -> Unit,
    onReminder: (Int, Boolean) -> Unit,
    onExport: () -> Unit,
    onExportDiary: () -> Unit,
    onImport: () -> Unit,
    showTodayRequest: Int = 0,
) {
    var selected by rememberSaveable { mutableStateOf(MainDestination.TODAY) }
    LaunchedEffect(showTodayRequest) {
        if (showTodayRequest > 0) selected = MainDestination.TODAY
    }
    val haptics = rememberNomiHaptics()
    val destinationStateHolder = rememberSaveableStateHolder()
    val destinationSpatialSpec = nomiPageMotionSpec<IntOffset>()
    val destinationEffectsSpec = nomiFadeMotionSpec<Float>()
    val returnToToday = { selected = MainDestination.TODAY }
    BackHandler(enabled = selected != MainDestination.TODAY, onBack = returnToToday)
    AnimatedContent(
        targetState = selected,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (
                fadeIn(animationSpec = destinationEffectsSpec) +
                    slideInHorizontally(animationSpec = destinationSpatialSpec) { width ->
                        direction * (width / 32)
                    }
                ).togetherWith(
                fadeOut(animationSpec = destinationEffectsSpec) +
                    slideOutHorizontally(animationSpec = destinationSpatialSpec) { width ->
                        -direction * (width / 40)
                    },
            ).using(
                SizeTransform(
                    // Keep both destinations inside the viewport during a slide.
                    clip = true,
                    sizeAnimationSpec = { _, _ -> snap() },
                ),
            )
        },
        contentKey = { it },
        contentAlignment = Alignment.Center,
        label = "Main destination",
    ) { destination ->
        destinationStateHolder.SaveableStateProvider(destination.name) {
            when (destination) {
                MainDestination.TODAY -> {
                    val todayState by viewModel.todayState.collectAsStateWithLifecycle()
                    val pendingDeletions by viewModel.pendingFoodDeletions.collectAsStateWithLifecycle()
                    val loggingState by viewModel.loggingState.collectAsStateWithLifecycle()
                    val editedEntryId by viewModel.editedEntryId.collectAsStateWithLifecycle()
                    val aiSetupNeeded by viewModel.aiSetupNeeded.collectAsStateWithLifecycle()
                    val pendingSources by viewModel.pendingSources.collectAsStateWithLifecycle()
                    val pendingFoodLogs by viewModel.pendingFoodLogs.collectAsStateWithLifecycle()
                    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
                    NomiNotesTodayScreen(
                        state = todayState,
                        pendingDeletions = pendingDeletions,
                        loggingState = loggingState,
                        onPreviousDay = onPreviousDay,
                        onNextDay = onNextDay,
                        onToday = onToday,
                        onOpenHistory = onOpenHistory,
                        layout = TodayLayout.JOURNAL,
                        onOpenProgress = { haptics.selected(); selected = MainDestination.PROGRESS },
                        onOpenSettings = { haptics.selected(); selected = MainDestination.SETTINGS },
                        onFoodClick = onFoodClick,
                        onDeleteFood = onDeleteFood,
                        onUndoDeleteFood = onUndoDeleteFood,
                        onDuplicateFood = onDuplicateFood,
                        onFavoriteFood = onFavoriteFood,
                        editedEntryId = editedEntryId,
                        onEditEntryText = viewModel::editEntryTextInline,
                        onTextChanged = onLoggingTextChanged,
                        onAnalyze = onAnalyzeLogging,
                        onConfirm = onConfirmLogging,
                        onRetry = onRetryLogging,
                        onEditText = onEditLoggingText,
                        onEditPreview = onEditLoggingPreview,
                        onDismissDraft = onDismissLoggingDraft,
                        onQuickMethod = onAddFood,
                        onInlinePhotoSelected = onInlinePhotoSelected,
                        onInlineBarcodeDetected = onInlineBarcodeDetected,
                        onVoiceTranscription = onVoiceTranscription,
                        onPhotoDescriptionChanged = viewModel::updatePhotoDescription,
                        onPhotoPlaceChanged = viewModel::updatePhotoPlace,
                        photoActions = photoActions,
                        onConfirmPhotoDescription = viewModel::confirmPhotoDescription,
                        aiSetupNeeded = aiSetupNeeded,
                        onOpenAiSettings = { haptics.selected(); onAiSettings() },
                        onOpenTrip = { haptics.selected(); onOpenTrip(it) },
                        pendingFoodLogs = pendingFoodLogs,
                        pendingSources = pendingSources,
                        isOnline = isOnline,
                        onRetryPending = { haptics.toggled(); viewModel.retryPendingFoodLog(it) },
                        onRetryAllOffline = { haptics.toggled(); viewModel.retryAllOfflineFoodLogs() },
                        onEditPending = { haptics.selected(); viewModel.editPendingFoodLog(it) },
                        onCancelPending = { haptics.toggled(); viewModel.cancelPendingFoodLog(it) },
                    )
                }
                MainDestination.PROGRESS -> {
                    val progressState by viewModel.progressState.collectAsStateWithLifecycle()
                    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
                    ProgressScreen(
                        state = progressState,
                        metric = preferences.weightUnit == WeightUnitPreference.KILOGRAMS,
                        onRangeChanged = { haptics.toggled(); onProgressRange(it) },
                        onAddWeight = { haptics.selected(); onAddWeight() },
                        onBack = returnToToday,
                        onApplyAdaptiveCheckIn = {
                            haptics.confirmed()
                            viewModel.applyAdaptiveTdeeCheckIn(it)
                        },
                        onDismissAdaptiveCheckIn = {
                            haptics.toggled()
                            viewModel.dismissAdaptiveTdeeCheckIn()
                        },
                    )
                }
                MainDestination.SETTINGS -> {
                    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
                    SettingsScreen(
                        state = settingsState,
                        onThemeModeChanged = { haptics.toggled(); onTheme(it) },
                        onDynamicColorChanged = { haptics.toggled(); onDynamicColor(it) },
                        onLanguageChanged = { haptics.toggled(); onLanguage(it) },
                        onUnitSystemChanged = { haptics.toggled(); onUnits(it) },
                        onActivityTargetAdjustmentChanged = { haptics.toggled(); onActivityAdjustment(it) },
                        onProfile = { haptics.selected(); onProfile() },
                        onNutrition = { haptics.selected(); onNutrition() },
                        onMicronutrients = { haptics.selected(); onMicronutrients() },
                        onAi = { haptics.selected(); onAiSettings() },
                        onTrips = { haptics.selected(); onTrips() },
                        onPhotos = { haptics.selected(); onPhotoSettings() },
                        onHealthConnect = { haptics.selected(); onHealth() },
                        onReminderChanged = { index, enabled -> haptics.toggled(); onReminder(index, enabled) },
                        onReminderTimeChanged = { index, hour, minute ->
                            haptics.confirmed(); onReminderTime(index, hour, minute)
                        },
                        onExport = { haptics.selected(); onExport() },
                        onExportDiary = { haptics.selected(); onExportDiary() },
                        onImport = { haptics.selected(); onImport() },
                        onBack = returnToToday,
                    )
                }
            }
        }
    }
}

private enum class MainDestination { TODAY, PROGRESS, SETTINGS }
