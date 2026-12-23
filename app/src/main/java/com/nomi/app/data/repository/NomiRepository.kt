package com.nomi.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.nomi.app.ai.model.FoodAnalysis
import com.nomi.app.data.local.NomiDatabase
import com.nomi.app.data.local.entity.AiDebugEventEntity
import com.nomi.app.data.local.entity.AiUsageEventEntity
import com.nomi.app.data.local.entity.FavoriteFoodEntity
import com.nomi.app.data.local.entity.FoodAliasEntity
import com.nomi.app.data.local.entity.FoodEntity
import com.nomi.app.data.local.entity.FoodLogEntity
import com.nomi.app.data.local.entity.FoodResearchCacheEntity
import com.nomi.app.data.local.entity.FoodServingEntity
import com.nomi.app.data.local.entity.MealPhotoEntity
import com.nomi.app.data.local.entity.MealPhotoRole
import com.nomi.app.data.local.entity.NutritionPlanEntity
import com.nomi.app.data.local.entity.NutritionSourceEntity
import com.nomi.app.data.local.entity.NutritionValues
import com.nomi.app.data.local.entity.PendingFoodLogEntity
import com.nomi.app.data.local.entity.ReferenceObjectEntity
import com.nomi.app.data.local.entity.SavedMealEntity
import com.nomi.app.data.local.entity.SavedMealItemEntity
import com.nomi.app.data.local.entity.TripEntity
import com.nomi.app.data.local.entity.UserProfileEntity
import com.nomi.app.data.local.entity.WeightEntryEntity
import com.nomi.app.data.local.entity.scaledBy
import com.nomi.app.data.local.model.DailyNutritionTotals
import com.nomi.app.data.local.model.FavoriteFoodWithCatalog
import com.nomi.app.data.local.model.MealNutritionTotals
import com.nomi.app.data.local.model.OnboardingPersistenceResult
import com.nomi.app.data.local.model.SavedMealWithItems
import com.nomi.app.data.preferences.AppPreferences
import com.nomi.app.data.preferences.AppPreferencesStore
import com.nomi.app.data.preferences.DataStoreAppPreferencesStore
import com.nomi.app.domain.PortionChangeValidator
import com.nomi.app.domain.photo.isUsable
import com.nomi.app.domain.photo.withAmountSetByHand
import com.nomi.app.domain.photo.withLeftover
import com.nomi.app.domain.photo.withoutLeftover
import com.nomi.app.domain.travel.TripProblem
import com.nomi.app.domain.travel.activeOn
import com.nomi.app.domain.travel.duringTrip
import com.nomi.app.domain.travel.endedOn
import com.nomi.app.domain.travel.isActiveOn
import com.nomi.app.domain.travel.tripProblem
import com.nomi.app.domain.usecase.FoodAnalysisCacheKey
import com.nomi.app.domain.usecase.canPersistForResearchReuse
import com.nomi.app.domain.usecase.foodResearchExpiry
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class CompleteOnboardingRequest(
    val profile: UserProfileEntity,
    val plan: NutritionPlanEntity,
    val localDate: String,
    val completedAtEpochMillis: Long,
    val zoneId: String,
    val startingWeightNote: String? = "Starting weight",
)

data class AddSavedMealToLogRequest(
    val savedMealId: Long,
    val mealCategory: String,
    val localDate: String,
    val startEpochMillis: Long,
    val zoneId: String,
    val entryGroupId: String = UUID.randomUUID().toString(),
)

data class SaveLoggedMealRequest(
    val name: String,
    val normalizedName: String,
    val logIds: List<Long>,
    val notes: String? = null,
    val defaultMealCategory: String? = null,
    val createdAtEpochMillis: Long,
)

const val HEALTH_CONNECT_WEIGHT_SOURCE = "health_connect"
private const val HEALTH_CONNECT_WEIGHT_LOOKUP_BATCH_SIZE = 500
private const val RESEARCH_CACHE_PRUNE_INTERVAL_MILLIS = 60L * 60_000L

internal data class ExternalWeightChanges(
    val additions: List<WeightEntryEntity>,
    val updates: List<WeightEntryEntity>,
)

internal fun externalWeightChanges(
    entries: List<WeightEntryEntity>,
    existingEntries: List<WeightEntryEntity>,
): ExternalWeightChanges {
    val existingByExternalId = existingEntries
        .filter { !it.externalId.isNullOrBlank() }
        .associateBy { it.externalId }
    val additions = mutableListOf<WeightEntryEntity>()
    val updates = mutableListOf<WeightEntryEntity>()

    entries.asSequence()
        .filter { !it.externalId.isNullOrBlank() }
        .distinctBy { it.externalId }
        .forEach { incoming ->
            val existing = existingByExternalId[incoming.externalId]
            if (existing == null) {
                additions += incoming.copy(id = 0)
                return@forEach
            }

            // Health Connect has no note field. Keep a local note and the original creation time,
            // while refreshing the measurements that the external record actually owns.
            val changed = existing.weightKg != incoming.weightKg ||
                existing.localDate != incoming.localDate ||
                existing.measuredAtEpochMillis != incoming.measuredAtEpochMillis ||
                existing.zoneId != incoming.zoneId ||
                existing.source != incoming.source
            if (changed) {
                updates += existing.copy(
                    weightKg = incoming.weightKg,
                    localDate = incoming.localDate,
                    measuredAtEpochMillis = incoming.measuredAtEpochMillis,
                    zoneId = incoming.zoneId,
                    source = incoming.source,
                    updatedAtEpochMillis = incoming.updatedAtEpochMillis,
                )
            }
        }

    return ExternalWeightChanges(additions = additions, updates = updates)
}

/**
 * Cohesive local-first boundary. It deliberately returns persistence models; domain adapters can
 * live in separate mapping files without making Room depend on UI or calculation packages.
 */
class NomiRepository(
    private val database: NomiDatabase,
    val appPreferencesStore: AppPreferencesStore,
) {
    private val profileDao = database.profilePlanDao()
    private val catalogDao = database.foodCatalogDao()
    private val logDao = database.foodLogDao()
    private val mealDao = database.savedMealDao()
    private val weightDao = database.weightDao()
    private val debugDao = database.aiDebugEventDao()
    private val usageDao = database.aiUsageEventDao()
    private val pendingLogDao = database.pendingFoodLogDao()
    private val tripDao = database.tripDao()
    private val photoDao = database.mealPhotoDao()
    private val researchCacheJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lastResearchCachePruneMillis = java.util.concurrent.atomic.AtomicLong(0L)

    val profile: Flow<UserProfileEntity?> = profileDao.observeProfile()
    val currentPlan: Flow<NutritionPlanEntity?> = profileDao.observeCurrentPlan()
    val trips: Flow<List<TripEntity>> = tripDao.observeTrips()

    /**
     * The target that counts on [localDate]: the stored plan, or what a trip on that day makes of
     * it. Every surface that shows a target reads it here. Never hand the result to [saveNewPlan].
     */
    fun planOn(localDate: LocalDate): Flow<NutritionPlanEntity?> =
        combine(currentPlan, trips) { plan, trips -> plan?.duringTrip(trips.activeOn(localDate)) }
            .distinctUntilChanged()

    /** Adds or changes a trip, or returns what is wrong with it and stores nothing. */
    suspend fun saveTrip(trip: TripEntity): TripProblem? = database.withTransaction {
        val problem = tripProblem(trip, tripDao.trips())
        if (problem == null) {
            if (trip.id == 0L) tripDao.insert(trip) else tripDao.update(trip)
        }
        problem
    }

    suspend fun endTrip(id: Long, today: LocalDate) = database.withTransaction {
        tripDao.trips().firstOrNull { it.id == id && it.isActiveOn(today) }?.let { trip ->
            tripDao.update(trip.endedOn(today).copy(updatedAtEpochMillis = System.currentTimeMillis()))
        }
    }

    suspend fun deleteTrip(id: Long): Boolean = tripDao.deleteById(id) == 1

    val planHistory: Flow<List<NutritionPlanEntity>> = profileDao.observePlanHistory()
    val preferences: Flow<AppPreferences> = appPreferencesStore.preferences
    val favorites: Flow<List<FavoriteFoodWithCatalog>> = catalogDao.observeFavorites()
    val savedMeals: Flow<List<SavedMealWithItems>> = mealDao.observeMeals()
    val latestWeight: Flow<WeightEntryEntity?> = weightDao.observeLatest()
    val startingWeight: Flow<WeightEntryEntity?> = weightDao.observeStartingWeight()

    fun dayLogs(localDate: String): Flow<List<FoodLogEntity>> {
        validateLocalDate(localDate)
        return logDao.observeDayLogs(localDate)
    }

    fun dayTotals(localDate: String): Flow<DailyNutritionTotals> {
        validateLocalDate(localDate)
        return logDao.observeDayTotals(localDate)
    }

    fun mealTotals(localDate: String): Flow<List<MealNutritionTotals>> {
        validateLocalDate(localDate)
        return logDao.observeMealTotals(localDate)
    }

    fun history(startLocalDate: String, endLocalDate: String): Flow<List<FoodLogEntity>> {
        validateDateRange(startLocalDate, endLocalDate)
        return logDao.observeHistoryRange(startLocalDate, endLocalDate)
    }

    suspend fun logsInRange(
        startLocalDate: String,
        endLocalDate: String,
    ): List<FoodLogEntity> {
        validateDateRange(startLocalDate, endLocalDate)
        return logDao.logsInRange(startLocalDate, endLocalDate)
    }

    fun nutritionHistory(
        startLocalDate: String,
        endLocalDate: String,
    ): Flow<List<DailyNutritionTotals>> {
        validateDateRange(startLocalDate, endLocalDate)
        return logDao.observeDailyTotalsInRange(startLocalDate, endLocalDate)
    }

    fun searchHistory(query: String, limit: Int = 100): Flow<List<FoodLogEntity>> =
        logDao.searchHistory(query.trim(), validatedLimit(limit))

    fun searchHistory(
        query: String,
        startLocalDate: String,
        endLocalDate: String,
        limit: Int = 100,
    ): Flow<List<FoodLogEntity>> {
        validateDateRange(startLocalDate, endLocalDate)
        return logDao.searchHistoryInRange(
            query = query.trim(),
            startLocalDate = startLocalDate,
            endLocalDate = endLocalDate,
            limit = validatedLimit(limit),
        )
    }

    fun searchFoods(query: String, limit: Int = 50): Flow<List<FoodEntity>> =
        catalogDao.searchFoods(normalize(query), validatedLimit(limit))

    fun recentFoods(limit: Int = 25): Flow<List<FoodEntity>> =
        catalogDao.observeRecentFoods(validatedLimit(limit))

    fun searchSavedMeals(query: String, limit: Int = 50): Flow<List<SavedMealWithItems>> =
        mealDao.searchMeals(normalize(query), validatedLimit(limit))

    fun recentWeights(limit: Int = 30): Flow<List<WeightEntryEntity>> =
        weightDao.observeRecent(validatedLimit(limit))

    fun weights(startLocalDate: String, endLocalDate: String): Flow<List<WeightEntryEntity>> {
        validateDateRange(startLocalDate, endLocalDate)
        return weightDao.observeRange(startLocalDate, endLocalDate)
    }

    suspend fun completeOnboarding(
        request: CompleteOnboardingRequest,
    ): OnboardingPersistenceResult {
        validateLocalDate(request.localDate)
        ZoneId.of(request.zoneId)
        validateProfile(request.profile)
        validatePlan(request.plan)

        val now = request.completedAtEpochMillis
        val persisted = profileDao.completeOnboarding(
            profile = request.profile.copy(
                id = UserProfileEntity.SINGLETON_ID,
                onboardingCompleted = true,
                updatedAtEpochMillis = now,
            ),
            plan = request.plan.copy(
                id = 0,
                profileId = UserProfileEntity.SINGLETON_ID,
                createdAtEpochMillis = now,
            ),
            initialWeight = WeightEntryEntity(
                weightKg = request.profile.startingWeightKg,
                localDate = request.localDate,
                measuredAtEpochMillis = now,
                zoneId = request.zoneId,
                note = request.startingWeightNote,
                source = "onboarding",
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )

        // If this process dies here, the Room transaction remains complete. Retrying is safe and
        // repairs this startup hint without duplicating the first plan or weight measurement.
        appPreferencesStore.markOnboardingCompleted(completed = true, clearDraft = true)
        return persisted
    }

    suspend fun saveNewPlan(plan: NutritionPlanEntity): Long {
        validatePlan(plan)
        return database.withTransaction {
            profileDao.insertPlan(
                plan.copy(
                    id = 0,
                    profileId = UserProfileEntity.SINGLETON_ID,
                    version = profileDao.nextPlanVersion(),
                ),
            )
        }
    }

    suspend fun updateProfile(profile: UserProfileEntity): Boolean {
        validateProfile(profile)
        return profileDao.updateProfile(profile.copy(id = UserProfileEntity.SINGLETON_ID)) == 1
    }

    suspend fun addNutritionSource(source: NutritionSourceEntity): Long =
        catalogDao.insertNutritionSource(source.copy(id = 0))

    suspend fun updateNutritionSource(source: NutritionSourceEntity): Boolean =
        catalogDao.updateNutritionSource(source) == 1

    suspend fun deleteNutritionSource(source: NutritionSourceEntity): Boolean =
        catalogDao.deleteNutritionSource(source) == 1

    suspend fun addFood(
        food: FoodEntity,
        servings: List<FoodServingEntity> = emptyList(),
        aliases: List<FoodAliasEntity> = emptyList(),
    ): Long {
        validateNutrition(food.nutritionPer100g)
        return catalogDao.insertFoodWithDetails(food, servings, aliases)
    }

    suspend fun updateFood(food: FoodEntity): Boolean {
        validateNutrition(food.nutritionPer100g)
        return catalogDao.updateFood(food) == 1
    }

    suspend fun deleteFood(food: FoodEntity): Boolean = catalogDao.deleteFood(food) == 1
    suspend fun foodByBarcode(barcode: String): FoodEntity? = catalogDao.foodByBarcode(barcode.trim())

    suspend fun foodByIdentity(
        normalizedName: String,
        normalizedBrand: String?,
        country: String?,
    ): FoodEntity? =
        catalogDao.foodByIdentity(
            normalizedName = normalize(normalizedName),
            normalizedBrand = normalizedBrand?.let(::normalize),
            country = country,
        )

    /** Returns only validated web research that has not reached its 21-day refresh point. */
    suspend fun cachedFoodResearch(
        key: FoodAnalysisCacheKey,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): FoodAnalysis? {
        // Throttle expired-row cleanup so hot cache reads don't take a SQLite write lock every time.
        val lastPrune = lastResearchCachePruneMillis.get()
        if (nowEpochMillis - lastPrune >= RESEARCH_CACHE_PRUNE_INTERVAL_MILLIS &&
            lastResearchCachePruneMillis.compareAndSet(lastPrune, nowEpochMillis)
        ) {
            catalogDao.deleteExpiredResearchCache(nowEpochMillis)
        }
        val stored = catalogDao.freshResearchCache(key.storageKey(), nowEpochMillis) ?: return null
        return runCatching {
            researchCacheJson.decodeFromString<FoodAnalysis>(stored.analysisJson)
        }.getOrElse {
            catalogDao.deleteResearchCache(stored.cacheKey)
            null
        }
    }

    suspend fun servingForUnit(foodId: Long, normalizedUnit: String): FoodServingEntity? =
        catalogDao.servingForUnit(foodId, normalize(normalizedUnit))

    /** Estimates never enter this cache: only a successfully sourced web result can bypass search. */
    suspend fun cacheFoodResearch(
        key: FoodAnalysisCacheKey,
        analysis: FoodAnalysis,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!analysis.canPersistForResearchReuse()) return false
        catalogDao.upsertResearchCache(
            FoodResearchCacheEntity(
                cacheKey = key.storageKey(),
                analysisJson = researchCacheJson.encodeToString(analysis),
                storedAtEpochMillis = nowEpochMillis,
                expiresAtEpochMillis = foodResearchExpiry(nowEpochMillis),
            ),
        )
        return true
    }

    suspend fun addServing(serving: FoodServingEntity): Long {
        require(serving.amount > 0.0 && serving.grams > 0.0) { "Serving values must be positive" }
        return catalogDao.insertServing(serving.copy(id = 0))
    }

    suspend fun updateServing(serving: FoodServingEntity): Boolean {
        require(serving.amount > 0.0 && serving.grams > 0.0) { "Serving values must be positive" }
        return catalogDao.updateServing(serving) == 1
    }

    suspend fun deleteServing(serving: FoodServingEntity): Boolean =
        catalogDao.deleteServing(serving) == 1

    suspend fun addAlias(alias: FoodAliasEntity): Long =
        catalogDao.insertAlias(alias.copy(id = 0, normalizedAlias = normalize(alias.alias)))

    suspend fun deleteAlias(alias: FoodAliasEntity): Boolean = catalogDao.deleteAlias(alias) == 1

    suspend fun favorite(favorite: FavoriteFoodEntity): Long {
        require(favorite.typicalAmount > 0.0) { "Favorite amount must be positive" }
        require(favorite.typicalGrams == null || favorite.typicalGrams > 0.0) {
            "Favorite gram weight must be positive"
        }
        return catalogDao.upsertFavorite(favorite)
    }

    suspend fun unfavorite(foodId: Long): Boolean = catalogDao.deleteFavoriteForFood(foodId) > 0

    suspend fun addLog(log: FoodLogEntity): Long {
        validateLog(log)
        return logDao.insertLog(log.copy(id = 0))
    }

    suspend fun addLogs(logs: List<FoodLogEntity>): List<Long> {
        logs.forEach(::validateLog)
        return database.withTransaction { logDao.insertLogs(logs.map { it.copy(id = 0) }) }
    }

    /** A rewrite either replaces the entire old group or leaves it intact. */
    suspend fun saveLoggingRows(logs: List<FoodLogEntity>, replacedEntryId: Long? = null): List<Long> {
        require(logs.isNotEmpty()) { "At least one food log is required" }
        logs.forEach(::validateLog)
        return database.withTransaction {
            if (replacedEntryId == null) return@withTransaction logDao.insertLogs(logs.map { it.copy(id = 0) })
            val replaced = deleteLogsForUndo(replacedEntryId)
            check(replaced.isNotEmpty()) { "The food being rewritten no longer exists" }
            // Rewritten words still describe the photographed plate, so its photos stay with them.
            val plates = replaced.mapNotNull(FoodLogEntity::plateId).distinct()
            if (plates.size > 1) photoDao.movePhotos(plates.drop(1), plates.first())
            logDao.insertLogs(logs.map { it.copy(id = 0, plateId = it.plateId ?: plates.firstOrNull()) })
        }
    }

    val mealPhotos: Flow<List<MealPhotoEntity>> = photoDao.observePhotos()
    val referenceObjects: Flow<List<ReferenceObjectEntity>> = photoDao.observeReferenceObjects()

    suspend fun photosOfPlate(plateId: String): List<MealPhotoEntity> = photoDao.photosOfPlate(plateId)

    /** Adds photos to a plate. A plate keeps one photo of each role; returns the files replaced. */
    suspend fun addMealPhotos(photos: List<MealPhotoEntity>): List<String> = database.withTransaction {
        val replaced = photos.flatMap { photo ->
            photoDao.photosOfPlate(photo.plateId).filter { it.role == photo.role }
        }
        photoDao.deletePhotos(replaced.map(MealPhotoEntity::id))
        photoDao.insertPhotos(photos)
        replaced.map(MealPhotoEntity::fileName)
    }

    suspend fun loggedPlateIds(): List<String> = logDao.plateIds()

    suspend fun allMealPhotos(): List<MealPhotoEntity> = photoDao.photos()

    suspend fun deleteMealPhotos(ids: List<Long>) {
        ids.chunked(500).forEach { photoDao.deletePhotos(it) }
    }

    suspend fun setPlatePlace(plateId: String, place: String?) {
        photoDao.setPlace(plateId, place?.trim()?.takeIf(String::isNotBlank))
    }

    suspend fun saveReferenceObject(reference: ReferenceObjectEntity) {
        require(reference.isUsable()) { "A reference object needs a name and a size" }
        photoDao.upsertReferenceObjects(listOf(reference))
    }

    suspend fun deleteReferenceObject(id: Long): Boolean = photoDao.deleteReferenceObject(id) == 1

    suspend fun logsOfPlate(plateId: String): List<FoodLogEntity> = logDao.logsByPlateId(plateId)

    fun observeEntryGroup(entryGroupId: String): Flow<List<FoodLogEntity>> = logDao.observeEntryGroup(entryGroupId)

    /**
     * Takes leftovers off a plate, by log id and in each food's leftover unit. Foods without a
     * value, and foods whose eaten amount was set by hand, keep what they have.
     */
    suspend fun applyLeftovers(plateId: String, leftovers: Map<Long, Double>) = database.withTransaction {
        val now = System.currentTimeMillis()
        logDao.logsByPlateId(plateId).forEach { log ->
            val updated = leftovers[log.id]?.let { log.withLeftover(it, now) } ?: return@forEach
            validateLog(updated)
            logDao.updateLog(updated)
        }
    }

    /** Logs the plate as eaten up again. Returns the leftover photos that are now unused. */
    suspend fun clearLeftovers(plateId: String): List<String> = database.withTransaction {
        val now = System.currentTimeMillis()
        logDao.logsByPlateId(plateId).forEach { logDao.updateLog(it.withoutLeftover(now)) }
        val files = photoDao.photosOfPlate(plateId).filter { it.role == MealPhotoRole.LEFTOVER }
        photoDao.deletePhotosOfPlate(plateId, MealPhotoRole.LEFTOVER)
        files.map(MealPhotoEntity::fileName)
    }

    /** Deletes one plate with its foods. Returns the photo files that belonged to it. */
    suspend fun deletePlate(plateId: String): List<String> = database.withTransaction {
        logDao.deleteLogsByIds(logDao.logsByPlateId(plateId).map(FoodLogEntity::id))
        val photos = photoDao.photosOfPlate(plateId)
        photoDao.deletePhotos(photos.map(MealPhotoEntity::id))
        photos.map(MealPhotoEntity::fileName)
    }

    /** Corrects one food by hand; nutrition follows the amount and the source stays as it was. */
    suspend fun setAmountByHand(id: Long, amount: Double): Boolean = database.withTransaction {
        val log = logDao.log(id) ?: return@withTransaction false
        val updated = log.withAmountSetByHand(amount, System.currentTimeMillis())
        validateLog(updated)
        logDao.updateLog(updated) == 1
    }

    suspend fun updateLog(log: FoodLogEntity): Boolean {
        validateLog(log)
        return logDao.updateLog(log) == 1
    }

    suspend fun deleteLog(log: FoodLogEntity): Boolean = logDao.deleteLog(log) == 1
    suspend fun foodLog(id: Long): FoodLogEntity? = logDao.log(id)

    /** Every product sharing a meal group, so a detail view can show the whole meal. */
    suspend fun logsByEntryGroup(entryGroupId: String): List<FoodLogEntity> =
        logDao.logsByEntryGroupId(entryGroupId)

    /**
     * Corrects how much of an already logged food was actually eaten.
     *
     * Nutrition is linear in the amount, so the stored snapshot is rescaled deterministically
     * here rather than researched again: the verified per-amount values and the recorded source
     * stay exactly as they were. [newUnit] may differ from the logged unit as long as the two
     * are dimensionally compatible, so 0.3 kg can correct 300 g.
     */
    suspend fun updateLoggedAmount(
        id: Long,
        newAmount: Double,
        newUnit: String? = null,
        updatedAtEpochMillis: Long,
    ): Boolean = database.withTransaction {
        require(id > 0) { "Only a persisted food log can be edited" }
        val log = logDao.log(id) ?: return@withTransaction false
        val unit = newUnit?.takeIf(String::isNotBlank)?.trim() ?: log.unit
        val factor = PortionChangeValidator.calculateMultiplier(
            originalQuantity = log.amount,
            originalUnit = log.unit,
            newQuantity = newAmount,
            newUnit = unit,
        ) ?: throw IllegalArgumentException(
            "A ${log.unit} portion cannot be corrected with $unit",
        )
        val updated = log.copy(
            amount = newAmount,
            unit = unit,
            grams = log.grams?.times(factor),
            resolvedVolumeMl = log.resolvedVolumeMl?.times(factor),
            nutritionSnapshot = log.nutritionSnapshot.scaledBy(factor),
            updatedAtEpochMillis = updatedAtEpochMillis,
        )
        validateLog(updated)
        logDao.updateLog(updated) == 1
    }

    /**
     * Deletes one persisted log while returning the exact immutable row needed for inline Undo.
     * Reading and deleting share a transaction so the snapshot can never describe a different
     * revision than the row that was removed.
     */
    suspend fun deleteLogForUndo(id: Long): FoodLogEntity? = database.withTransaction {
        require(id > 0) { "Only a persisted food log can be deleted" }
        val snapshot = logDao.log(id) ?: return@withTransaction null
        check(logDao.deleteLogById(id) == 1) { "Food log changed before it could be deleted" }
        snapshot
    }

    /** Deletes every product in the visible menu row and returns all snapshots for Undo. */
    suspend fun deleteLogsForUndo(id: Long): List<FoodLogEntity> = database.withTransaction {
        require(id > 0) { "Only a persisted food log can be deleted" }
        val source = logDao.log(id) ?: return@withTransaction emptyList()
        val snapshots = source.entryGroupId
            ?.let { entryGroupId -> logDao.logsByEntryGroupId(entryGroupId) }
            ?.ifEmpty { listOf(source) }
            ?: listOf(source)
        val deleted = logDao.deleteLogsByIds(snapshots.map(FoodLogEntity::id))
        check(deleted == snapshots.size) {
            "Food log changed before it could be deleted"
        }
        snapshots
    }

    /** Restores an Undo snapshot with its original primary key and timestamps intact. */
    suspend fun restoreDeletedLog(log: FoodLogEntity): Boolean = database.withTransaction {
        require(log.id > 0) { "Only a persisted food log can be restored" }
        validateLog(log)
        val existing = logDao.log(log.id)
        if (existing != null) return@withTransaction existing == log
        logDao.insertLog(log) == log.id
    }

    /** Restores a complete menu snapshot atomically, preserving every original primary key. */
    suspend fun restoreDeletedLogs(logs: List<FoodLogEntity>): Boolean = database.withTransaction {
        if (logs.isEmpty()) return@withTransaction false
        logs.forEach { log ->
            require(log.id > 0) { "Only persisted food logs can be restored" }
            validateLog(log)
        }
        val existingById = logDao.logsByIds(logs.map(FoodLogEntity::id)).associateBy(FoodLogEntity::id)
        if (existingById.isNotEmpty()) {
            return@withTransaction existingById.size == logs.size &&
                logs.all { log -> existingById[log.id] == log }
        }
        val inserted = logDao.insertLogs(logs)
        check(inserted.size == logs.size && inserted.zip(logs).all { (id, log) -> id == log.id }) {
            "The deleted food could not be restored"
        }
        true
    }


    suspend fun deleteLog(id: Long): Boolean = logDao.deleteLogById(id) == 1

    suspend fun copyMeal(
        sourceLocalDate: String,
        sourceMealCategory: String,
        targetLocalDate: String,
        targetMealCategory: String = sourceMealCategory,
        targetStartEpochMillis: Long,
        targetZoneId: String,
    ): List<Long> {
        validateLocalDate(sourceLocalDate)
        validateLocalDate(targetLocalDate)
        ZoneId.of(targetZoneId)
        return logDao.copyMeal(
            sourceLocalDate,
            sourceMealCategory,
            targetLocalDate,
            targetMealCategory,
            targetStartEpochMillis,
            targetZoneId,
        )
    }

    suspend fun copyDay(
        sourceLocalDate: String,
        targetLocalDate: String,
        targetStartEpochMillis: Long,
        targetZoneId: String,
    ): List<Long> {
        validateLocalDate(sourceLocalDate)
        validateLocalDate(targetLocalDate)
        ZoneId.of(targetZoneId)
        return logDao.copyDay(
            sourceLocalDate,
            targetLocalDate,
            targetStartEpochMillis,
            targetZoneId,
        )
    }

    /**
     * Copies the rows behind a History selection onto [targetLocalDate].
     *
     * The counterpart of [copyDay] for a partial pick, and the reason the selection is expanded to
     * log ids before it gets here: the caller says which rows it wants, not which meal or day they
     * happened to come from.
     */
    suspend fun copyLogsToDate(
        logIds: List<Long>,
        targetLocalDate: String,
        targetStartEpochMillis: Long,
        targetZoneId: String,
    ): List<Long> {
        require(logIds.isNotEmpty()) { "Select at least one food" }
        validateLocalDate(targetLocalDate)
        ZoneId.of(targetZoneId)
        return logDao.copyLogsToDate(
            logIds = logIds,
            targetLocalDate = targetLocalDate,
            targetStartEpochMillis = targetStartEpochMillis,
            targetZoneId = targetZoneId,
        )
    }

    /** Every date with at least one entry up to [endLocalDate], newest first. */
    fun loggedDates(endLocalDate: String): Flow<List<LocalDate>> {
        validateLocalDate(endLocalDate)
        return logDao.observeLoggedDates(endLocalDate).map { dates ->
            dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        }
    }

    suspend fun saveMeal(meal: SavedMealEntity, items: List<SavedMealItemEntity>): Long {
        items.forEach { validateNutrition(it.nutritionSnapshot) }
        return mealDao.saveMeal(meal, items)
    }

    /** Captures the selected logs entirely in memory, then commits one normalized meal graph. */
    suspend fun saveLoggedMeal(request: SaveLoggedMealRequest): Long = database.withTransaction {
        require(request.name.isNotBlank()) { "A saved meal needs a name" }
        require(request.logIds.isNotEmpty()) { "Select at least one log" }
        val uniqueIds = request.logIds.distinct()
        val byId = logDao.logsByIds(uniqueIds).associateBy(FoodLogEntity::id)
        val logs = uniqueIds.map { id ->
            checkNotNull(byId[id]) { "Food log $id does not exist" }
        }
        val (meal, items) = savedMealFromLogs(
            name = request.name,
            normalizedName = request.normalizedName,
            notes = request.notes,
            defaultMealCategory = request.defaultMealCategory,
            createdAtEpochMillis = request.createdAtEpochMillis,
            logs = logs,
        )
        mealDao.saveMeal(meal, items)
    }

    suspend fun replaceMeal(meal: SavedMealEntity, items: List<SavedMealItemEntity>) {
        items.forEach { validateNutrition(it.nutritionSnapshot) }
        mealDao.replaceMeal(meal, items)
    }

    suspend fun deleteSavedMealById(id: Long): Boolean = mealDao.deleteMealById(id) == 1

    suspend fun deleteSavedMeal(meal: SavedMealEntity): Boolean = mealDao.deleteMeal(meal) == 1

    /** Expands immutable saved-item snapshots and inserts all resulting logs atomically. */
    suspend fun addSavedMealToLog(request: AddSavedMealToLogRequest): List<Long> {
        validateLocalDate(request.localDate)
        ZoneId.of(request.zoneId)
        require(request.mealCategory.isNotBlank()) { "A meal category is required" }
        return database.withTransaction {
            val saved = checkNotNull(mealDao.mealWithItems(request.savedMealId)) {
                "Saved meal ${request.savedMealId} does not exist"
            }
            val logs = saved.items.sortedBy { it.sortOrder }.mapIndexed { index, item ->
                FoodLogEntity(
                    foodId = item.foodId,
                    foodServingId = item.foodServingId,
                    entryGroupId = request.entryGroupId,
                    mealCategory = request.mealCategory,
                    displayNameSnapshot = item.displayNameSnapshot,
                    brandSnapshot = item.brandSnapshot,
                    amount = item.amount,
                    unit = item.unit,
                    grams = item.grams,
                    resolvedVolumeMl = item.resolvedVolumeMl,
                    resolutionSource = item.resolutionSource,
                    nutritionSnapshot = item.nutritionSnapshot,
                    sourceSnapshot = item.sourceSnapshot,
                    isEstimated = item.isEstimated,
                    inputMethod = "saved_meal",
                    notes = saved.meal.notes,
                    localDate = request.localDate,
                    loggedAtEpochMillis = request.startEpochMillis + index,
                    zoneId = request.zoneId,
                    createdAtEpochMillis = request.startEpochMillis,
                    updatedAtEpochMillis = request.startEpochMillis,
                )
            }
            val ids = logDao.insertLogs(logs)
            mealDao.markMealUsed(request.savedMealId, request.startEpochMillis)
            ids
        }
    }

    suspend fun addWeight(entry: WeightEntryEntity): Long {
        validateWeight(entry)
        return weightDao.insert(entry.copy(id = 0))
    }

    /** Returns every locally-authored weight that has not yet been acknowledged by Health Connect. */
    suspend fun pendingHealthConnectWeightSync(): List<WeightEntryEntity> =
        weightDao.pendingHealthConnectSync(source = HEALTH_CONNECT_WEIGHT_SOURCE)

    suspend fun importHealthConnectWeights(entries: List<WeightEntryEntity>): Int {
        if (entries.isEmpty()) return 0
        entries.forEach { entry ->
            validateWeight(entry)
            require(entry.source == HEALTH_CONNECT_WEIGHT_SOURCE) {
                "Imported Health Connect weights must use the Health Connect source"
            }
            require(!entry.externalId.isNullOrBlank()) {
                "Imported Health Connect weights require an external ID"
            }
        }
        return database.withTransaction {
            val unique = entries.distinctBy { it.externalId }
            val externalIds = unique.mapNotNull(WeightEntryEntity::externalId)
            val existing = externalIds.chunked(HEALTH_CONNECT_WEIGHT_LOOKUP_BATCH_SIZE)
                .flatMap { batch ->
                    weightDao.entriesByExternalIds(
                        source = HEALTH_CONNECT_WEIGHT_SOURCE,
                        externalIds = batch,
                    )
                }
            val changes = externalWeightChanges(unique, existing)
            if (changes.additions.isNotEmpty()) {
                weightDao.insertAll(changes.additions)
            }
            changes.updates.forEach { entry ->
                check(weightDao.update(entry) == 1) {
                    "Imported Health Connect weight ${entry.externalId} disappeared during sync"
                }
            }
            // The UI reports newly imported measurements; silent corrections are not new rows.
            changes.additions.size
        }
    }

    suspend fun markWeightHealthConnectSynced(
        id: Long,
        externalId: String,
        updatedAtEpochMillis: Long,
    ): Boolean {
        require(id > 0) { "A persisted weight ID is required" }
        require(externalId.isNotBlank()) { "A Health Connect record ID is required" }
        return weightDao.setExternalId(id, externalId, updatedAtEpochMillis) == 1
    }

    suspend fun updateWeight(entry: WeightEntryEntity): Boolean {
        validateWeight(entry)
        return weightDao.update(entry) == 1
    }

    suspend fun deleteWeight(entry: WeightEntryEntity): Boolean = weightDao.delete(entry) == 1

    suspend fun recordAiDebugEvent(event: AiDebugEventEntity): Long =
        debugDao.insert(event.copy(id = 0))

    fun aiDebugEvents(limit: Int = 100): Flow<List<AiDebugEventEntity>> =
        debugDao.observeLatest(validatedLimit(limit))

    suspend fun pruneAiDebugEvents(cutoffEpochMillis: Long): Int =
        debugDao.deleteOlderThan(cutoffEpochMillis)

    suspend fun recordAiUsageEvent(event: AiUsageEventEntity): Long =
        usageDao.insert(event.copy(id = 0))

    fun aiUsageEvents(sinceEpochMillis: Long? = null): Flow<List<AiUsageEventEntity>> =
        if (sinceEpochMillis == null) {
            usageDao.observeAll()
        } else {
            usageDao.observeSince(sinceEpochMillis)
        }

    fun allTimeExaCostUsd(): Flow<Double> = usageDao.observeAllTimeExaCostUsd()

    suspend fun clearAiUsageEvents(): Int = usageDao.clear()

    val allPendingFoodLogs: Flow<List<PendingFoodLogEntity>> = pendingLogDao.observeAll()

    fun pendingFoodLogs(localDate: String): Flow<List<PendingFoodLogEntity>> {
        validateLocalDate(localDate)
        return pendingLogDao.observeForDate(localDate)
    }

    suspend fun enqueuePendingFoodLog(entry: PendingFoodLogEntity): Long {
        validateLocalDate(entry.localDate)
        require(entry.inputText.isNotBlank()) { "A meal description is required" }
        return pendingLogDao.insert(entry.copy(id = 0))
    }

    suspend fun pendingFoodLogsByStatuses(statuses: List<String>): List<PendingFoodLogEntity> =
        pendingLogDao.listByStatuses(statuses)

    suspend fun pendingFoodLogById(id: Long): PendingFoodLogEntity? = pendingLogDao.getById(id)

    suspend fun updatePendingFoodLogState(
        id: Long,
        status: String,
        stageLabel: String?,
        errorMessage: String?,
        attemptCount: Int,
        updatedAtEpochMillis: Long = System.currentTimeMillis(),
    ): Boolean = pendingLogDao.updateState(
        id = id,
        status = status,
        stageLabel = stageLabel,
        errorMessage = errorMessage,
        attemptCount = attemptCount,
        updatedAtEpochMillis = updatedAtEpochMillis,
    ) == 1

    suspend fun updatePendingFoodLogStage(
        id: Long,
        stageLabel: String?,
        updatedAtEpochMillis: Long = System.currentTimeMillis(),
    ): Boolean = pendingLogDao.updateStage(
        id = id,
        stageLabel = stageLabel,
        updatedAtEpochMillis = updatedAtEpochMillis,
    ) == 1

    suspend fun deletePendingFoodLog(id: Long): Boolean = pendingLogDao.deleteById(id) == 1

    private fun validateProfile(profile: UserProfileEntity) {
        LocalDate.parse(profile.dateOfBirth)
        require(profile.startingWeightKg > 0.0) { "Starting weight must be positive" }
        require(profile.heightCm == null || profile.heightCm > 0.0) { "Height must be positive" }
        require(profile.targetWeightKg == null || profile.targetWeightKg > 0.0) {
            "Target weight must be positive"
        }
    }

    private fun validatePlan(plan: NutritionPlanEntity) {
        validateLocalDate(plan.effectiveFromLocalDate)
        require(plan.calorieTargetKcal > 0.0) { "Calorie target must be positive" }
        require(plan.proteinTargetGrams >= 0.0) { "Protein target cannot be negative" }
        require(plan.carbohydrateTargetGrams >= 0.0) { "Carbohydrate target cannot be negative" }
        require(plan.fatTargetGrams >= 0.0) { "Fat target cannot be negative" }
    }

    private fun validateLog(log: FoodLogEntity) {
        require(log.displayNameSnapshot.isNotBlank()) { "A food name is required" }
        // Only a food that came back untouched may have an amount of zero.
        fun allowed(value: Double) = value.isFinite() && (value > 0.0 || (value == 0.0 && log.servedJson != null))
        require(allowed(log.amount)) { "Logged amount must be positive" }
        require(log.resolvedVolumeMl == null || allowed(log.resolvedVolumeMl)) { "Resolved volume must be positive" }
        require(log.grams == null || allowed(log.grams)) { "Logged gram weight must be positive" }
        validateNutrition(log.nutritionSnapshot)
        validateLocalDate(log.localDate)
        ZoneId.of(log.zoneId)
    }

    private fun validateWeight(entry: WeightEntryEntity) {
        require(entry.weightKg > 0.0) { "Weight must be positive" }
        validateLocalDate(entry.localDate)
        ZoneId.of(entry.zoneId)
    }

    private fun validateNutrition(values: NutritionValues) {
        // Finite as well as non-negative: `>= 0.0` alone lets Infinity through, and one infinite
        // row turns every total it is summed into for good.
        require(values.caloriesKcal.isFinite() && values.caloriesKcal >= 0.0) { "Calories cannot be negative" }
        require(values.proteinGrams.isFinite() && values.proteinGrams >= 0.0) { "Protein cannot be negative" }
        require(values.carbohydrateGrams.isFinite() && values.carbohydrateGrams >= 0.0) { "Carbohydrates cannot be negative" }
        require(values.fatGrams.isFinite() && values.fatGrams >= 0.0) { "Fat cannot be negative" }
        require(values.fiberGrams == null || values.fiberGrams >= 0.0) { "Fiber cannot be negative" }
        require(values.sugarGrams == null || values.sugarGrams >= 0.0) { "Sugar cannot be negative" }
        require(values.saturatedFatGrams == null || values.saturatedFatGrams >= 0.0) {
            "Saturated fat cannot be negative"
        }
        require(values.sodiumMilligrams == null || values.sodiumMilligrams >= 0.0) {
            "Sodium cannot be negative"
        }
    }

    private fun validateDateRange(start: String, end: String) {
        val startDate = LocalDate.parse(start)
        val endDate = LocalDate.parse(end)
        require(!endDate.isBefore(startDate)) { "End date must not precede start date" }
    }

    private fun validateLocalDate(localDate: String) {
        LocalDate.parse(localDate)
    }

    // One definition for the search key of every name-shaped column, so the library search, the
    // alias table and saved meals cannot drift apart and split one name across two rows.
    private fun normalize(value: String): String = normalizeMealName(value)

    private fun validatedLimit(limit: Int): Int {
        require(limit in 1..500) { "Limit must be between 1 and 500" }
        return limit
    }

    companion object {
        fun create(context: Context): NomiRepository = NomiRepository(
            database = NomiDatabase.getInstance(context),
            appPreferencesStore = DataStoreAppPreferencesStore(context),
        )
    }
}
