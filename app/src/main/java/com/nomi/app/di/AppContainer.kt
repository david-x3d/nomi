package com.nomi.app.di

import android.content.Context
import com.nomi.app.BuildConfig
import com.nomi.app.ai.usage.AiUsageRecorder
import com.nomi.app.data.backup.NomiBackupService
import com.nomi.app.data.export.NomiDiaryExportService
import com.nomi.app.data.local.NomiDatabase
import com.nomi.app.data.preferences.DataStoreAppPreferencesStore
import com.nomi.app.data.remote.SharedHttpClientFactory
import com.nomi.app.data.remote.ai.CachedExaSearch
import com.nomi.app.data.remote.ai.ExaGeminiHttpClient
import com.nomi.app.data.remote.ai.OpenAiCompatibleClient
import com.nomi.app.data.remote.openfoodfacts.OpenFoodFactsClient
import com.nomi.app.data.repository.NomiRepository
import com.nomi.app.data.security.AndroidKeystoreSecureSecretStore
import com.nomi.app.data.security.SecureSecretStore
import com.nomi.app.domain.usecase.RecentFoodAnalysisCache
import com.nomi.app.integration.health.HealthConnectManager
import com.nomi.app.integration.logging.PendingLoggingManager
import com.nomi.app.integration.photos.MealPhotoStore
import com.nomi.app.integration.notifications.ReminderScheduler
import okhttp3.OkHttpClient

/** Small process-wide dependency graph. Nomi keeps construction explicit and testable. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: NomiDatabase by lazy { NomiDatabase.getInstance(appContext) }
    val preferencesStore by lazy { DataStoreAppPreferencesStore(appContext) }
    val repository: NomiRepository by lazy { NomiRepository(database, preferencesStore) }
    val mealPhotoStore by lazy { MealPhotoStore(java.io.File(appContext.filesDir, "meal-photos")) }
    val activityTarget by lazy { com.nomi.app.integration.health.ActivityTargetStore(appContext) }
    val usageRecorder: AiUsageRecorder by lazy { AiUsageRecorder(repository) }
    val secretStore: SecureSecretStore by lazy { AndroidKeystoreSecureSecretStore(appContext) }
    val healthConnect: HealthConnectManager by lazy { HealthConnectManager(appContext) }
    val sharedOkHttpClient: OkHttpClient by lazy { SharedHttpClientFactory.createOkHttpClient() }
    val openAiClient: OpenAiCompatibleClient by lazy {
        OpenAiCompatibleClient.withSharedOkHttp(
            okHttpClient = sharedOkHttpClient,
            onUsageRecorded = usageRecorder::record,
        )
    }
    internal val exaGeminiClient: ExaGeminiHttpClient by lazy {
        ExaGeminiHttpClient.withSharedOkHttp(
            okHttpClient = sharedOkHttpClient,
            onUsageRecorded = usageRecorder::record,
        )
    }
    // Each queued meal creates its own provider access. Share searches across those workers.
    internal val cachedExaSearch by lazy { CachedExaSearch(exaGeminiClient) }
    internal val recentFoodAnalysisCache = RecentFoodAnalysisCache()
    val openFoodFacts: OpenFoodFactsClient by lazy {
        OpenFoodFactsClient.withSharedOkHttp(sharedOkHttpClient)
    }
    val backupService: NomiBackupService by lazy { NomiBackupService(database, preferencesStore, BuildConfig.VERSION_NAME) }
    val diaryExportService: NomiDiaryExportService by lazy {
        NomiDiaryExportService(database, BuildConfig.VERSION_NAME)
    }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext) }
    val pendingLoggingManager: PendingLoggingManager by lazy {
        PendingLoggingManager(appContext, this)
    }
}
