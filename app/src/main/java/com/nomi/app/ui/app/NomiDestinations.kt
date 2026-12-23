package com.nomi.app.ui.app

import com.nomi.app.integration.photos.canSaveToGallery
import com.nomi.app.ui.photos.PhotoStorage
import com.nomi.app.ui.photos.PlateActions
import com.nomi.app.ui.photos.PhotoSettingsScreen
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.nomi.app.ai.usage.AiCostEstimator
import com.nomi.app.data.preferences.enabledMicronutrients
import com.nomi.app.integration.camera.MealImagePreprocessor
import com.nomi.app.ui.capture.BarcodeCaptureScreen
import com.nomi.app.ui.capture.MenuScanScreen
import com.nomi.app.ui.capture.PhotoCaptureScreen
import com.nomi.app.ui.capture.PhotoCaptureSubject
import com.nomi.app.ui.history.HistoryScreen
import com.nomi.app.ui.library.LibraryItemKind
import com.nomi.app.ui.library.LibraryScreen
import com.nomi.app.ui.localization.nomiFormat
import com.nomi.app.ui.localization.nomiString
import com.nomi.app.ui.profile.MicronutrientSettingsScreen
import com.nomi.app.ui.profile.NutritionPlanSettingsScreen
import com.nomi.app.ui.profile.ProfileSettingsScreen
import com.nomi.app.ui.settings.AiKeyEntryState
import com.nomi.app.ui.settings.AiKeyField
import com.nomi.app.ui.settings.AiSettingsScreen
import com.nomi.app.ui.settings.AiUsageScreen
import com.nomi.app.ui.travel.TripEditorScreen
import com.nomi.app.ui.travel.TripsScreen
import kotlin.math.roundToInt

/**
 * The camera-backed ways of adding food: a plate, a nutrition label, a restaurant menu and a
 * barcode. Each one hands its result to the view model and returns to Today, where the entry
 * is confirmed in the same note as a typed meal.
 */
internal fun NavGraphBuilder.captureDestinations(
    navController: NavHostController,
    viewModel: AppViewModel,
    images: MealImageLoader,
    onShowToday: () -> Unit,
) {
    fun enterFoodManually() {
        viewModel.showManualLogging(prefillName = "")
        navController.navigate(Routes.LOGGING) {
            popUpTo(Routes.HOME)
            launchSingleTop = true
        }
    }

    composable(Routes.PHOTO) {
        PhotoCaptureScreen(
            onBack = { navController.popBackStack() },
            onPhotoSelected = { uri, _ ->
                images.load(uri, MealImagePreprocessor.Profile.MEAL_PHOTO) { prepared ->
                    viewModel.analyzePhoto(prepared.bytes)
                    // A photo returns to the page, the way voice does, so its result is
                    // confirmed in the same note as a typed meal instead of in the logging
                    // form with its meal-time picker.
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            },
            onManualEntry = ::enterFoodManually,
        )
    }

    composable(
        route = Routes.PLATE_PHOTO,
        arguments = listOf(
            navArgument("subject") { type = NavType.StringType },
            navArgument("id") { type = NavType.StringType },
        ),
    ) { entry ->
        val subject = PhotoCaptureSubject.valueOf(requireNotNull(entry.arguments?.getString("subject")))
        val id = entry.arguments?.getString("id").orEmpty()
        PhotoCaptureScreen(
            subject = subject,
            onBack = { navController.popBackStack() },
            onPhotoSelected = { uri, _ ->
                images.load(uri, MealImagePreprocessor.Profile.MEAL_PHOTO) { prepared ->
                    when (subject) {
                        PhotoCaptureSubject.SIDE -> {
                            viewModel.addSidePhoto(prepared.bytes)
                            navController.popBackStack()
                        }
                        PhotoCaptureSubject.LEFTOVERS -> {
                            viewModel.addLeftoverPhoto(id, prepared.bytes)
                            navController.popBackStack()
                        }
                        // One more plate is checked on Today like the first, then the meal reopens.
                        else -> {
                            viewModel.analyzeNextPlate(id.toLong(), prepared.bytes)
                            navController.popBackStack(Routes.HOME, inclusive = false)
                            onShowToday()
                        }
                    }
                }
            },
            onManualEntry = ::enterFoodManually,
        )
    }

    composable(Routes.LABEL) {
        PhotoCaptureScreen(
            subject = PhotoCaptureSubject.NUTRITION_LABEL,
            onBack = { navController.popBackStack() },
            onPhotoSelected = { uri, _ ->
                images.load(uri) { prepared ->
                    viewModel.analyzeNutritionLabel(prepared.bytes, prepared.mediaType)
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            },
            onManualEntry = ::enterFoodManually,
        )
    }

    composable(Routes.MENU_CAPTURE) {
        PhotoCaptureScreen(
            subject = PhotoCaptureSubject.MENU,
            onBack = { navController.popBackStack() },
            onPhotoSelected = { uri, _ ->
                images.load(uri) { prepared ->
                    viewModel.scanMenuPage(prepared.bytes, prepared.mediaType)
                    navController.navigate(Routes.MENU_RESULTS) {
                        popUpTo(Routes.MENU_CAPTURE) { inclusive = true }
                    }
                }
            },
            onManualEntry = ::enterFoodManually,
        )
    }

    composable(Routes.MENU_RESULTS) {
        val menuState by viewModel.menuScanState.collectAsStateWithLifecycle()
        MenuScanScreen(
            state = menuState,
            onBack = { navController.popBackStack() },
            onQueryChanged = viewModel::updateMenuSearch,
            onPhotoSelected = { uri, _ ->
                images.load(uri) { prepared ->
                    viewModel.scanMenuPage(prepared.bytes, prepared.mediaType)
                }
            },
            onToggleDish = viewModel::toggleMenuDish,
            onAddSelected = {
                viewModel.selectMenuDishes()
                navController.navigate(Routes.LOGGING) {
                    popUpTo(Routes.MENU_RESULTS) { inclusive = true }
                }
            },
        )
    }

    composable(Routes.BARCODE) {
        BarcodeCaptureScreen(
            onBack = { navController.popBackStack() },
            onBarcodeDetected = { barcode ->
                viewModel.lookupBarcode(barcode)
                navController.popBackStack(Routes.HOME, inclusive = false)
            },
            onManualEntry = ::enterFoodManually,
        )
    }
}

/**
 * The screens reached from Today, History and Settings that only read and edit stored data:
 * the library, history, one entry's details, and the settings sub-pages.
 */
internal fun NavGraphBuilder.detailDestinations(
    navController: NavHostController,
    viewModel: AppViewModel,
    libraryKind: () -> LibraryItemKind,
    providerSession: AiProviderEditorSession,
    onConnectHealth: () -> Unit,
) {
    composable(Routes.LIBRARY) {
        val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
        val pendingDeletions by viewModel.pendingLibraryDeletions.collectAsStateWithLifecycle()
        LibraryScreen(
            state = libraryState,
            initialKind = libraryKind(),
            onBack = { navController.popBackStack() },
            onAdd = viewModel::addLibraryItem,
            pendingDeletions = pendingDeletions,
            onDelete = viewModel::deleteLibraryItem,
            onUndoDelete = viewModel::undoLibraryDeletion,
        )
    }

    composable(Routes.HISTORY) {
        val historyState by viewModel.historyState.collectAsStateWithLifecycle()
        val historySelection by viewModel.historySelection.collectAsStateWithLifecycle()
        HistoryScreen(
            state = historyState,
            today = viewModel.currentDate,
            selection = historySelection,
            onQueryChanged = viewModel::setHistoryQuery,
            onDateSelected = viewModel::setHistoryDate,
            onFoodClick = { id -> navController.navigate(Routes.food(id)) },
            onCopyDay = { day -> viewModel.copyDayToToday(day.date) },
            onStartSelection = viewModel::startHistorySelection,
            onCancelSelection = viewModel::cancelHistorySelection,
            onToggleSelection = viewModel::toggleHistorySelection,
            onSaveMeal = { day, logIds, name ->
                viewModel.saveHistoryRowsAsMeal(day, logIds, name)
            },
            onAddToToday = { day, logIds ->
                viewModel.addHistoryRowsToToday(day, logIds)
            },
            onBack = { navController.popBackStack() },
        )
    }

    composable(
        route = Routes.FOOD,
        arguments = listOf(navArgument("id") { type = NavType.LongType }),
    ) { entry ->
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        // Resolved straight from the database by id. The previous lookup scanned the
        // selected day's entries plus a 30-day history window, so opening a food older
        // than 30 days - which the Today day-pager lets a user reach - showed
        // "This entry is no longer available."
        val food by remember(viewModel, entry) { viewModel.foodDetail(entry.arguments?.getLong("id") ?: 0L) }
            .collectAsStateWithLifecycle(initialValue = null)
        val id = entry.arguments?.getLong("id") ?: 0L
        val plates by remember(viewModel, id) { viewModel.mealPlates(id) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        // Deleting the last plate deletes the meal, and with it this page.
        var wasShown by remember { mutableStateOf(false) }
        LaunchedEffect(food == null) {
            if (food != null) {
                wasShown = true
            } else if (wasShown && navController.currentBackStackEntry?.id == entry.id) {
                navController.popBackStack()
            }
        }
        NomiFoodDetailScreen(
            plates = plates,
            plateActions = PlateActions(
                onAddLeftovers = { navController.navigate(Routes.platePhoto(PhotoCaptureSubject.LEFTOVERS, it)) },
                onRemoveLeftovers = viewModel::clearLeftovers,
                onDelete = viewModel::deletePlate,
                onAmount = viewModel::setAmountByHand,
                onAddPlate = {
                    navController.navigate(Routes.platePhoto(PhotoCaptureSubject.BUFFET, id.toString()))
                },
            ),
            entry = food,
            enabledMicronutrients = preferences.micronutrients.enabledMicronutrients(),
            onBack = { navController.popBackStack() },
            onDuplicate = viewModel::duplicateFoodLog,
            onFavorite = viewModel::favoriteFoodLog,
            onDelete = viewModel::deleteFoodLog,
        )
    }

    composable(Routes.TRIPS) {
        val trips by viewModel.trips.collectAsStateWithLifecycle()
        TripsScreen(
            trips = trips,
            today = viewModel.currentDate,
            onBack = { navController.popBackStack() },
            onOpen = { navController.navigate(Routes.tripEdit(it)) },
            onNew = { navController.navigate(Routes.tripEdit(0)) },
        )
    }

    composable(
        route = Routes.TRIP_EDIT,
        arguments = listOf(navArgument("id") { type = NavType.LongType }),
    ) { entry ->
        val id = entry.arguments?.getLong("id") ?: 0L
        val trips by viewModel.trips.collectAsStateWithLifecycle()
        val trip = trips.firstOrNull { it.id == id }
        // After process death the list is read again; the form must not start out empty meanwhile.
        if (id != 0L && trip == null) {
            LoadingPage()
        } else {
            TripEditorScreen(
                trip = trip,
                today = viewModel.currentDate,
                onBack = { navController.popBackStack() },
                onSave = viewModel::saveTrip,
                onEnd = viewModel::endTrip,
                onDelete = viewModel::deleteTrip,
            )
        }
    }

    composable(Routes.PHOTO_SETTINGS) {
        val objects by viewModel.referenceObjects.collectAsStateWithLifecycle()
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        val storage by viewModel.photoStorage.collectAsStateWithLifecycle(initialValue = PhotoStorage())
        PhotoSettingsScreen(
            objects = objects,
            storage = storage,
            saveToGallery = preferences.savePhotosToGallery.takeIf { canSaveToGallery },
            onSaveToGallery = viewModel::setSavePhotosToGallery,
            onDeletePhotos = viewModel::deletePhotos,
            onBack = { navController.popBackStack() },
            onSave = viewModel::saveReferenceObject,
            onDelete = viewModel::deleteReferenceObject,
        )
    }

    composable(Routes.PROFILE) {
        val profile by viewModel.profile.collectAsStateWithLifecycle()
        profile?.let { value ->
            ProfileSettingsScreen(
                profile = value,
                onBack = { navController.popBackStack() },
                onSave = { edit -> viewModel.saveProfile(edit); navController.popBackStack() },
            )
        } ?: LoadingPage()
    }

    composable(Routes.PLAN) {
        val plan by viewModel.currentPlan.collectAsStateWithLifecycle()
        plan?.let { value ->
            NutritionPlanSettingsScreen(
                plan = value,
                onBack = { navController.popBackStack() },
                onSave = { calories, protein, carbs, fat ->
                    viewModel.saveNutritionTargets(calories, protein, carbs, fat)
                    navController.popBackStack()
                },
            )
        } ?: LoadingPage()
    }

    composable(Routes.MICRONUTRIENTS) {
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        MicronutrientSettingsScreen(
            preferences = preferences.micronutrients,
            onBack = { navController.popBackStack() },
            onSave = { updated ->
                viewModel.saveMicronutrientPreferences(updated)
                navController.popBackStack()
            },
        )
    }

    composable(Routes.HEALTH) {
        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
        HealthConnectScreen(
            available = settingsState.healthConnectAvailable,
            connected = settingsState.healthConnectEnabled,
            health = settingsState.healthConnect,
            onBack = { navController.popBackStack() },
            onConnect = onConnectHealth,
            onSyncNow = viewModel::syncHealthConnect,
        )
    }

    composable(Routes.AI) {
        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        val canUndoOpenAiSwitch by viewModel.canUndoOpenAiSwitch.collectAsStateWithLifecycle()
        val monthlyUsage by viewModel.aiUsageMonthlySummary.collectAsStateWithLifecycle()
        val allTimeExaCost by viewModel.allTimeExaCostUsd.collectAsStateWithLifecycle()
        // The key being typed is held here and nowhere else: not in saved state, and not past
        // the moment it is stored.
        var keyEntry by remember { mutableStateOf(AiKeyEntryState()) }
        val monthlyOutOfPocket = monthlyUsage.outOfPocketCostUsd(
            exaFreeTierEnabled = preferences.aiUsage.exaFreeTierEnabled,
            exaFreeCreditUsd = preferences.aiUsage.exaFreeCreditUsd,
            allTimeExaCostUsd = allTimeExaCost,
        )
        val usageSupporting = if (monthlyUsage.totalEvents == 0) {
            nomiString("Track token counts, cache savings, and estimated spend")
        } else {
            nomiFormat(
                "{0} in 30d · {1}% free via cache/local",
                AiCostEstimator.formatUsd(monthlyOutOfPocket),
                (monthlyUsage.freeResolutionRate * 100f).roundToInt(),
            )
        }
        AiSettingsScreen(
            state = settingsState,
            keyEntry = keyEntry,
            onKeyChanged = { keyEntry = AiKeyEntryState(it, keyEntry.searchInput) },
            onSearchKeyChanged = { keyEntry = AiKeyEntryState(keyEntry.input, it) },
            onConnectKeys = {
                val typed = keyEntry
                keyEntry = AiKeyEntryState(typed.input, typed.searchInput, isChecking = true)
                viewModel.connectAiKeys(typed.input, typed.searchInput) { success, message, field ->
                    keyEntry = if (success) {
                        AiKeyEntryState(message = message)
                    } else {
                        AiKeyEntryState(
                            // A first key that passed before the second failed is stored
                            // already, so it is not left sitting in its field.
                            input = if (field == AiKeyField.SEARCH) "" else typed.input,
                            searchInput = typed.searchInput,
                            message = message,
                            failed = true,
                            failedField = field,
                        )
                    }
                }
            },
            onProvider = { index ->
                providerSession.open(index, viewModel.providerEditorState(index))
                navController.navigate(Routes.AI_PROVIDER)
            },
            onCalorieEstimateBiasChanged = viewModel::setCalorieEstimateBias,
            onAiRequestTimeoutDisabledChanged = viewModel::setAiRequestTimeoutDisabled,
            onExaFullPageTextChanged = viewModel::setExaFullPageText,
            onOpenRouterPreferredProviderChanged = viewModel::setOpenRouterPreferredProvider,
            onCompareModels = {
                viewModel.openModelComparison()
                navController.navigate(Routes.MODEL_COMPARE)
            },
            canUndoOpenAiSwitch = canUndoOpenAiSwitch,
            onUseOpenAiAndExa = viewModel::useOpenAiAndExaEverywhere,
            onUndoOpenAiSwitch = viewModel::undoOpenAiSwitch,
            onUsage = { navController.navigate(Routes.AI_USAGE) },
            usageSummaryText = usageSupporting,
            onDebug = { navController.navigate(Routes.DEVELOPER) },
            onBack = { navController.popBackStack() },
        )
    }

    composable(Routes.AI_USAGE) {
        val range by viewModel.aiUsageRange.collectAsStateWithLifecycle()
        val summary by viewModel.aiUsageSummary.collectAsStateWithLifecycle()
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        val allTimeExaCost by viewModel.allTimeExaCostUsd.collectAsStateWithLifecycle()
        AiUsageScreen(
            range = range,
            summary = summary,
            usagePreferences = preferences.aiUsage,
            allTimeExaCostUsd = allTimeExaCost,
            onRangeChanged = viewModel::setAiUsageRange,
            onExaFreeTierEnabledChanged = viewModel::setExaFreeTierEnabled,
            onClearHistory = viewModel::clearAiUsageHistory,
            onBack = { navController.popBackStack() },
        )
    }

    composable(Routes.AI_PROVIDER) {
        AiProviderEditorPage(
            viewModel = viewModel,
            session = providerSession,
            onClose = { navController.popBackStack(Routes.AI, inclusive = false) },
        )
    }

    composable(Routes.MODEL_COMPARE) {
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        val comparison by viewModel.modelComparison.collectAsStateWithLifecycle()
        val research = preferences.foodResearchProvider
        ModelComparisonScreen(
            state = comparison,
            fullPageText = preferences.exaFullPageText,
            researchModel = research.model.takeIf {
                research.providerId.equals(comparison.source.providerId, ignoreCase = true)
            },
            onSourceChanged = viewModel::setModelComparisonSource,
            onInputChanged = viewModel::setModelComparisonInput,
            onToggleModel = viewModel::toggleComparedModel,
            onCustomModelChanged = viewModel::setCustomComparedModel,
            onAddCustomModel = viewModel::addCustomComparedModel,
            onCompare = viewModel::runModelComparison,
            onUseModel = viewModel::useResearchModel,
            onBack = { navController.popBackStack() },
        )
    }

    composable(Routes.DEVELOPER) {
        val preferences by viewModel.preferences.collectAsStateWithLifecycle()
        val debugEvents by viewModel.aiDebugEvents.collectAsStateWithLifecycle()
        DeveloperScreen(
            debugEnabled = preferences.aiDebugEnabled,
            events = debugEvents,
            onBack = { navController.popBackStack() },
            onDebugEnabledChanged = viewModel::setAiDebugEnabled,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingPage() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    LoadingIndicator()
}

/** Every NavHost route. Today, Progress and Settings share [HOME]. */
internal object Routes {
    const val HOME = "home"
    const val LOGGING = "logging"
    const val PHOTO = "photo"
    const val MENU_CAPTURE = "menu_capture"
    const val MENU_RESULTS = "menu_results"
    const val LABEL = "label"
    const val BARCODE = "barcode"
    const val LIBRARY = "library"
    const val HISTORY = "history"
    const val FOOD = "food/{id}"
    const val PROFILE = "profile"
    const val PLAN = "plan"
    const val MICRONUTRIENTS = "micronutrients"
    const val HEALTH = "health"
    const val AI = "ai"
    const val AI_PROVIDER = "ai_provider"
    const val AI_USAGE = "ai_usage"
    const val DEVELOPER = "developer"
    const val TRIPS = "trips"
    const val TRIP_EDIT = "trip_edit/{id}"
    const val MODEL_COMPARE = "model_compare"
    const val PHOTO_SETTINGS = "photo_settings"
    const val PLATE_PHOTO = "plate_photo/{subject}/{id}"

    /** [id] is the plate whose leftovers are photographed, or the meal that gets another plate. */
    fun platePhoto(subject: PhotoCaptureSubject, id: String = "0") = "plate_photo/$subject/$id"
    fun food(id: Long) = "food/$id"

    /** Id 0 plans a new trip. */
    fun tripEdit(id: Long) = "trip_edit/$id"
}
