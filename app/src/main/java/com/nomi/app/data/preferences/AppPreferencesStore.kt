package com.nomi.app.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.nomiPreferencesDataStore by preferencesDataStore(name = "nomi_preferences")

interface AppPreferencesStore {
    val preferences: Flow<AppPreferences>

    suspend fun setAppearance(theme: ThemePreference, dynamicColorEnabled: Boolean)
    suspend fun setLanguageTag(languageTag: String)
    suspend fun setUnits(weight: WeightUnitPreference, height: HeightUnitPreference)
    suspend fun setProvider(pipeline: ProviderPipeline, selection: ProviderSelection)
    suspend fun setProviders(selections: Map<ProviderPipeline, ProviderSelection>)
    suspend fun setReminders(reminders: ReminderPreferences)
    suspend fun setMicronutrients(micronutrients: MicronutrientPreferences)
    suspend fun setOnboardingDraft(draft: PersistedOnboardingDraft?)
    suspend fun markOnboardingCompleted(completed: Boolean, clearDraft: Boolean = completed)

    /**
     * Records that this install was set up before Gemini became the default, so pipelines it
     * never saved a provider for stay on OpenRouter. Does nothing once the install is stamped
     * either way.
     */
    suspend fun keepLegacyProviderDefaults()
    suspend fun setAiDebugEnabled(enabled: Boolean)
    suspend fun setAdjustTargetFromActivity(enabled: Boolean)
    suspend fun setCalorieEstimateBias(bias: CalorieEstimateBias)
    suspend fun setGoalsCardStyle(style: GoalsCardStyle)
    suspend fun setAiRequestTimeoutDisabled(disabled: Boolean)
    suspend fun setExaFullPageText(enabled: Boolean)
    suspend fun setOpenRouterPreferredProvider(slug: String)
    suspend fun setHealthNutritionSync(state: HealthNutritionSyncState)
    suspend fun setAdaptiveTdee(state: AdaptiveTdeePreferences)
    suspend fun setAiUsage(state: AiUsagePreferences)
}

class DataStoreAppPreferencesStore(
    context: Context,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    },
) : AppPreferencesStore {
    private val dataStore = context.applicationContext.nomiPreferencesDataStore

    override val preferences: Flow<AppPreferences> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map(::decodePreferences)

    override suspend fun setAppearance(
        theme: ThemePreference,
        dynamicColorEnabled: Boolean,
    ) {
        dataStore.edit { values ->
            values[Keys.THEME] = theme.name
            values[Keys.DYNAMIC_COLOR] = dynamicColorEnabled
        }
    }

    override suspend fun setLanguageTag(languageTag: String) {
        dataStore.edit { values ->
            values[Keys.LANGUAGE_TAG] = languageTag
            // The legacy flag is dropped once a language is chosen explicitly, so the migration
            // below cannot later override the newer choice.
            values.remove(Keys.GERMAN_TRANSLATION_ENABLED)
        }
    }

    override suspend fun setUnits(
        weight: WeightUnitPreference,
        height: HeightUnitPreference,
    ) {
        dataStore.edit { values ->
            values[Keys.WEIGHT_UNIT] = weight.name
            values[Keys.HEIGHT_UNIT] = height.name
        }
    }

    override suspend fun setProvider(pipeline: ProviderPipeline, selection: ProviderSelection) =
        setProviders(mapOf(pipeline to selection))

    override suspend fun setProviders(selections: Map<ProviderPipeline, ProviderSelection>) {
        dataStore.edit { values ->
            for ((pipeline, selection) in selections) {
                values[Keys.provider(pipeline)] =
                    json.encodeToString(selection.withSupportedModel(pipeline))
            }
        }
    }

    override suspend fun setReminders(reminders: ReminderPreferences) {
        dataStore.edit { values ->
            values[Keys.REMINDERS] = json.encodeToString(reminders)
        }
    }

    override suspend fun setMicronutrients(micronutrients: MicronutrientPreferences) {
        dataStore.edit { values ->
            values[Keys.MICRONUTRIENTS] = json.encodeToString(micronutrients)
        }
    }

    override suspend fun setOnboardingDraft(draft: PersistedOnboardingDraft?) {
        dataStore.edit { values ->
            if (draft == null) {
                values.remove(Keys.ONBOARDING_DRAFT)
            } else {
                values[Keys.ONBOARDING_DRAFT] = json.encodeToString(draft)
            }
        }
    }

    override suspend fun markOnboardingCompleted(completed: Boolean, clearDraft: Boolean) {
        dataStore.edit { values ->
            // Onboarding finishing on this build is what makes an install a new one. An
            // install already stamped as legacy stays legacy.
            if (completed && values[Keys.PROVIDER_DEFAULTS] == null) {
                values[Keys.PROVIDER_DEFAULTS] = RECOMMENDED_PROVIDER_DEFAULTS
            }
            values[Keys.ONBOARDING_COMPLETED] = completed
            if (clearDraft) values.remove(Keys.ONBOARDING_DRAFT)
        }
    }

    override suspend fun keepLegacyProviderDefaults() {
        dataStore.edit { values ->
            if (values[Keys.PROVIDER_DEFAULTS] == null) {
                values[Keys.PROVIDER_DEFAULTS] = LEGACY_PROVIDER_DEFAULTS
            }
        }
    }

    override suspend fun setAiDebugEnabled(enabled: Boolean) {
        dataStore.edit { values -> values[Keys.AI_DEBUG_ENABLED] = enabled }
    }

    override suspend fun setAdjustTargetFromActivity(enabled: Boolean) {
        dataStore.edit { values -> values[Keys.ADJUST_TARGET_FROM_ACTIVITY] = enabled }
    }

    override suspend fun setCalorieEstimateBias(bias: CalorieEstimateBias) {
        dataStore.edit { values -> values[Keys.CALORIE_ESTIMATE_BIAS] = bias.name }
    }

    override suspend fun setGoalsCardStyle(style: GoalsCardStyle) {
        dataStore.edit { values -> values[Keys.GOALS_CARD_STYLE] = style.name }
    }

    override suspend fun setAiRequestTimeoutDisabled(disabled: Boolean) {
        dataStore.edit { values -> values[Keys.AI_REQUEST_TIMEOUT_DISABLED] = disabled }
    }

    override suspend fun setExaFullPageText(enabled: Boolean) {
        dataStore.edit { values -> values[Keys.EXA_FULL_PAGE_TEXT] = enabled }
    }

    override suspend fun setOpenRouterPreferredProvider(slug: String) {
        dataStore.edit { values -> values[Keys.OPENROUTER_PREFERRED_PROVIDER] = slug.trim() }
    }

    override suspend fun setHealthNutritionSync(state: HealthNutritionSyncState) {
        dataStore.edit { values ->
            if (state.isEmpty) {
                values.remove(Keys.HEALTH_NUTRITION_SYNC)
            } else {
                values[Keys.HEALTH_NUTRITION_SYNC] = json.encodeToString(state)
            }
        }
    }

    override suspend fun setAdaptiveTdee(state: AdaptiveTdeePreferences) {
        dataStore.edit { values -> values[Keys.ADAPTIVE_TDEE] = json.encodeToString(state) }
    }

    override suspend fun setAiUsage(state: AiUsagePreferences) {
        dataStore.edit { values -> values[Keys.AI_USAGE] = json.encodeToString(state) }
    }

    private fun decodePreferences(values: Preferences): AppPreferences {
        val defaults = AppPreferences()
        val legacyProviders = usesLegacyProviderDefaults(values[Keys.PROVIDER_DEFAULTS])
        fun unsaved(pipeline: ProviderPipeline): ProviderSelection =
            if (legacyProviders) pipeline.legacyProvider() else pipeline.recommendedProvider()
        return AppPreferences(
            theme = values[Keys.THEME]
                ?.let { encoded -> enumValues<ThemePreference>().firstOrNull { it.name == encoded } }
                ?: defaults.theme,
            dynamicColorEnabled = values[Keys.DYNAMIC_COLOR] ?: defaults.dynamicColorEnabled,
            // An install that predates the language picker only ever had a German on/off flag.
            // Honouring it keeps that user on exactly the language they were already reading,
            // instead of silently switching them to their device locale on upgrade.
            languageTag = values[Keys.LANGUAGE_TAG]
                ?: values[Keys.GERMAN_TRANSLATION_ENABLED]?.let { german -> if (german) "de" else "en" }
                ?: defaults.languageTag,
            weightUnit = values[Keys.WEIGHT_UNIT]
                ?.let { encoded -> enumValues<WeightUnitPreference>().firstOrNull { it.name == encoded } }
                ?: defaults.weightUnit,
            heightUnit = values[Keys.HEIGHT_UNIT]
                ?.let { encoded -> enumValues<HeightUnitPreference>().firstOrNull { it.name == encoded } }
                ?: defaults.heightUnit,
            foodResearchProvider = decode(
                values[Keys.FOOD_RESEARCH_PROVIDER],
                unsaved(ProviderPipeline.FOOD_RESEARCH),
            ).withSupportedModel(ProviderPipeline.FOOD_RESEARCH),
            foodInterpretationProvider = decode(
                values[Keys.FOOD_INTERPRETATION_PROVIDER],
                unsaved(ProviderPipeline.FOOD_INTERPRETATION),
            ).withSupportedModel(ProviderPipeline.FOOD_INTERPRETATION),
            portionChangeProvider = decode(
                values[Keys.PORTION_CHANGE_PROVIDER],
                unsaved(ProviderPipeline.PORTION_CHANGE),
            ).withSupportedModel(ProviderPipeline.PORTION_CHANGE),
            visionProvider = decode(
                values[Keys.VISION_PROVIDER],
                unsaved(ProviderPipeline.VISION),
            ).withSupportedModel(ProviderPipeline.VISION),
            smartFallbackProvider = decode(
                values[Keys.SMART_FALLBACK_PROVIDER],
                unsaved(ProviderPipeline.SMART_FALLBACK),
            ).withSupportedModel(ProviderPipeline.SMART_FALLBACK),
            reminders = decode(values[Keys.REMINDERS], defaults.reminders),
            micronutrients = decode(values[Keys.MICRONUTRIENTS], defaults.micronutrients),
            onboardingDraft = decodeOrNull(values[Keys.ONBOARDING_DRAFT]),
            onboardingCompleted = values[Keys.ONBOARDING_COMPLETED] ?: false,
            aiDebugEnabled = values[Keys.AI_DEBUG_ENABLED] ?: false,
            adjustTargetFromActivity = values[Keys.ADJUST_TARGET_FROM_ACTIVITY] ?: false,
            calorieEstimateBias = values[Keys.CALORIE_ESTIMATE_BIAS]
                ?.let { encoded ->
                    enumValues<CalorieEstimateBias>().firstOrNull { it.name == encoded }
                }
                ?: defaults.calorieEstimateBias,
            goalsCardStyle = values[Keys.GOALS_CARD_STYLE]
                ?.let { encoded -> enumValues<GoalsCardStyle>().firstOrNull { it.name == encoded } }
                ?: defaults.goalsCardStyle,
            aiRequestTimeoutDisabled = values[Keys.AI_REQUEST_TIMEOUT_DISABLED]
                ?: defaults.aiRequestTimeoutDisabled,
            exaFullPageText = values[Keys.EXA_FULL_PAGE_TEXT] ?: defaults.exaFullPageText,
            openRouterPreferredProvider = values[Keys.OPENROUTER_PREFERRED_PROVIDER]
                ?: defaults.openRouterPreferredProvider,
            healthNutritionSync = decode(
                values[Keys.HEALTH_NUTRITION_SYNC],
                defaults.healthNutritionSync,
            ),
            adaptiveTdee = decode(
                values[Keys.ADAPTIVE_TDEE],
                defaults.adaptiveTdee,
            ),
            aiUsage = decode(
                values[Keys.AI_USAGE],
                defaults.aiUsage,
            ),
        )
    }

    private inline fun <reified T> decode(encoded: String?, fallback: T): T =
        encoded?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: fallback

    private inline fun <reified T> decodeOrNull(encoded: String?): T? =
        encoded?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private object Keys {
        val THEME = stringPreferencesKey("appearance.theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("appearance.dynamic_color")
        val GERMAN_TRANSLATION_ENABLED = booleanPreferencesKey("language.german_translation_enabled")
        val LANGUAGE_TAG = stringPreferencesKey("language.app_language")
        val WEIGHT_UNIT = stringPreferencesKey("units.weight")
        val HEIGHT_UNIT = stringPreferencesKey("units.height")
        val FOOD_RESEARCH_PROVIDER = stringPreferencesKey("providers.food_research")
        val FOOD_INTERPRETATION_PROVIDER = stringPreferencesKey("providers.food_interpretation")
        val PORTION_CHANGE_PROVIDER = stringPreferencesKey("providers.portion_change")
        val VISION_PROVIDER = stringPreferencesKey("providers.vision")
        val SMART_FALLBACK_PROVIDER = stringPreferencesKey("providers.smart_fallback")
        val PROVIDER_DEFAULTS = intPreferencesKey("providers.defaults")
        val REMINDERS = stringPreferencesKey("reminders")
        val MICRONUTRIENTS = stringPreferencesKey("nutrition.micronutrients")
        val ONBOARDING_DRAFT = stringPreferencesKey("onboarding.draft")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding.completed")
        val AI_DEBUG_ENABLED = booleanPreferencesKey("developer.ai_debug")
        val ADJUST_TARGET_FROM_ACTIVITY = booleanPreferencesKey("nutrition.adjust_from_activity")
        val CALORIE_ESTIMATE_BIAS = stringPreferencesKey("nutrition.calorie_estimate_bias")
        val GOALS_CARD_STYLE = stringPreferencesKey("appearance.goals_card_style")
        val AI_REQUEST_TIMEOUT_DISABLED = booleanPreferencesKey("ai.request_timeout_disabled")
        val EXA_FULL_PAGE_TEXT = booleanPreferencesKey("ai.exa_full_page_text")
        val OPENROUTER_PREFERRED_PROVIDER = stringPreferencesKey("ai.openrouter_preferred_provider")
        val HEALTH_NUTRITION_SYNC = stringPreferencesKey("health.nutrition_sync")
        val ADAPTIVE_TDEE = stringPreferencesKey("nutrition.adaptive_tdee")
        val AI_USAGE = stringPreferencesKey("ai.usage")

        fun provider(pipeline: ProviderPipeline) = when (pipeline) {
            ProviderPipeline.FOOD_RESEARCH -> FOOD_RESEARCH_PROVIDER
            ProviderPipeline.FOOD_INTERPRETATION -> FOOD_INTERPRETATION_PROVIDER
            ProviderPipeline.PORTION_CHANGE -> PORTION_CHANGE_PROVIDER
            ProviderPipeline.VISION -> VISION_PROVIDER
            ProviderPipeline.SMART_FALLBACK -> SMART_FALLBACK_PROVIDER
        }
    }
}
