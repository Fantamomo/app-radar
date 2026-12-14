package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.db.AppChangeTable
import com.fantamomo.slack.radar.db.AppMetricTable
import com.fantamomo.slack.radar.db.AppSourceCacheTable
import com.fantamomo.slack.radar.db.AppTable
import com.fantamomo.slack.radar.model.KnownApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.*
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.r2dbc.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

object AppDataManager {
    private val logger: Logger = LoggerFactory.getLogger(AppDataManager::class.java)

    data class Cached(val data: JsonObject, val fetchedAt: Instant)

    data class Change(
        val appId: String,
        val source: String,
        val field: String,
        val oldValue: String?,
        val newValue: String?,
        val detectedAt: Instant
    ) {
        init {
            require(source.length <= 60) { "Source name must be 60 characters or less" }
            require(field.length <= 20) { "Field name must be 20 characters or less" }
        }
    }

    private val inFlight: ConcurrentMap<Pair<String, String>, Deferred<Cached?>> = ConcurrentHashMap()

    suspend fun fetch(
        appId: String,
        source: String,
        ttl: Duration,
        refresh: Boolean = false,
        facts: (JsonObject) -> Map<String, JsonElement?> = { emptyMap() },
        load: suspend () -> JsonObject?
    ): Cached? {
        val cached = read(appId, source)
        if (cached != null && !refresh && Clock.System.now() - cached.fetchedAt < ttl) return cached

        val key = appId to source
        val mine = CompletableDeferred<Cached?>()
        val running = inFlight.putIfAbsent(key, mine)
        if (running != null) return running.await()
        try {
            val fresh = load()?.let { data ->
                store(appId, source, data, facts(data))
                Cached(data, Clock.System.now())
            }
            val value = fresh ?: cached
            mine.complete(value)
            return value
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            if (e is CancellationException) {
                currentCoroutineContext().ensureActive()
            }
            throw e
        } finally {
            @Suppress("DeferredResultUnused")
            inFlight.remove(key)
        }
    }

    suspend fun read(appId: String, source: String): Cached? = DatabaseManager.transaction {
        AppSourceCacheTable
            .selectAll()
            .where { (AppSourceCacheTable.app eq appId) and (AppSourceCacheTable.sourceName eq source) }
            .firstOrNull()
            ?.let { Cached(it[AppSourceCacheTable.data], it[AppSourceCacheTable.fetchedAt]) }
    }

    suspend fun store(appId: String, source: String, data: JsonObject, facts: Map<String, JsonElement?>) {
        val now = Clock.System.now()

        @Suppress("UNCHECKED_CAST")
        val factsJson = JsonObject(facts.filterValues { it != null && it != JsonNull } as Map<String, JsonElement>)
        DatabaseManager.transaction {
            val old = AppSourceCacheTable
                .selectAll()
                .where { (AppSourceCacheTable.app eq appId) and (AppSourceCacheTable.sourceName eq source) }
                .firstOrNull()
                ?.get(AppSourceCacheTable.facts)

            AppSourceCacheTable.upsert {
                it[AppSourceCacheTable.app] = appId
                it[AppSourceCacheTable.sourceName] = source
                it[AppSourceCacheTable.data] = data
                it[AppSourceCacheTable.fetchedAt] = now
                it[AppSourceCacheTable.facts] = factsJson
            }

            if (old == null) return@transaction
            val changed = (old.keys + factsJson.keys).filter { old[it] != factsJson[it] }
            if (changed.isEmpty()) return@transaction
            AppChangeTable.batchInsert(changed, shouldReturnGeneratedValues = false) { fieldName ->
                this[AppChangeTable.app] = appId
                this[AppChangeTable.sourceName] = source

                this[AppChangeTable.field] = fieldName.take(100)
                this[AppChangeTable.oldValue] = old[fieldName]
                this[AppChangeTable.newValue] = factsJson[fieldName]
                this[AppChangeTable.detectedAt] = now
            }
        }
    }

    suspend fun rememberApp(
        id: String,
        name: String,
        botUserId: String? = null,
        iconUrl: String? = null,
        installed: Boolean? = null
    ) {
        val bow = Clock.System.now()
        val take = name.take(100)
        DatabaseManager.transaction {
            AppTable.upsert(
                onUpdateExclude = listOfNotNull(
                    AppTable.firstSeenAt,
                    AppTable.botUserId.takeIf { botUserId == null },
                    AppTable.iconUrl.takeIf { iconUrl == null },
                    AppTable.installed.takeIf { installed == null },
                )
            ) {
                it[AppTable.id] = id
                it[AppTable.name] = take
                it[AppTable.lowerName] = take.lowercase()
                it[AppTable.botUserId] = botUserId
                it[AppTable.iconUrl] = iconUrl
                it[AppTable.installed] = installed
                it[AppTable.firstSeenAt] = bow
                it[AppTable.updatedAt] = bow
            }
        }
    }

    suspend fun recordMetric(appId: String, name: String, value: Long) {
        val now = Clock.System.now()
        DatabaseManager.transaction {
            AppMetricTable.upsert {
                it[AppMetricTable.app] = appId
                it[AppMetricTable.name] = name
                it[AppMetricTable.day] = Clock.System.todayIn(TimeZone.UTC)
                it[AppMetricTable.value] = value
                it[AppMetricTable.recordedAt] = now
            }
        }
    }

    suspend fun readAll(source: String): Map<String, JsonObject> = DatabaseManager.transaction {
        AppSourceCacheTable.select(AppSourceCacheTable.app, AppSourceCacheTable.data)
            .where { AppSourceCacheTable.sourceName eq source }
            .map { it[AppSourceCacheTable.app] to it[AppSourceCacheTable.data] }
            .toList()
            .toMap()
    }

    suspend fun installedAppIds(): Set<String> = DatabaseManager.transaction {
        AppTable.select(AppTable.id)
            .where { AppTable.installed eq true }
            .map { it[AppTable.id] }
            .toList()
            .toSet()
    }

    suspend fun recordChange(appId: String, source: String, field: String, oldValue: String?, newValue: String?) {
        if (oldValue == newValue) return
        val now = Clock.System.now()
        DatabaseManager.transaction {
            AppChangeTable.insert {
                it[AppChangeTable.app] = appId
                it[AppChangeTable.sourceName] = source
                it[AppChangeTable.field] = field.take(100)
                it[AppChangeTable.oldValue] = oldValue?.let(::JsonPrimitive)
                it[AppChangeTable.newValue] = newValue?.let(::JsonPrimitive)
                it[AppChangeTable.detectedAt] = now
            }
        }
    }

    suspend fun recentChanges(limit: Int): List<Change> = DatabaseManager.transaction {
        AppChangeTable.selectAll()
            .orderBy(AppChangeTable.detectedAt, SortOrder.DESC)
            .limit(limit)
            .map {
                Change(
                    it[AppChangeTable.app],
                    it[AppChangeTable.sourceName],
                    it[AppChangeTable.field],
                    it[AppChangeTable.oldValue]?.let(::display),
                    it[AppChangeTable.newValue]?.let(::display),
                    it[AppChangeTable.detectedAt],
                )
            }
            .toList()
    }

    suspend fun names(appIds: Set<String>): Map<String, String> {
        if (appIds.isEmpty()) return emptyMap()
        return DatabaseManager.transaction {
            AppTable.select(AppTable.id, AppTable.name)
                .where { AppTable.id inList appIds }
                .map { it[AppTable.id] to it[AppTable.name] }
                .toList()
                .toMap()
        }
    }

    private fun display(value: JsonElement): String? = when (value) {
        is JsonNull -> null
        is JsonPrimitive -> value.content
        is JsonArray -> value.joinToString(", ") { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }
        is JsonObject -> value.toString()
    }

    suspend fun appByBotUser(botUserId: String): KnownApp? = DatabaseManager.transaction {
        AppTable.selectAll()
            .where { AppTable.botUserId eq botUserId }
            .firstOrNull()
            ?.let(::toKnownApp)
    }

    suspend fun knownApp(appId: String): KnownApp? = DatabaseManager.transaction {
        AppTable.selectAll()
            .where { AppTable.id eq appId }
            .firstOrNull()
            ?.let(::toKnownApp)
    }

    suspend fun findApps(name: String, limit: Int): List<KnownApp> {
        val lower = name.lowercase()
        return DatabaseManager.transaction {
            val exact = AppTable.selectAll()
                .where { AppTable.lowerName eq lower }
                .limit(limit)
                .map(::toKnownApp)
                .toList()
            if (exact.isNotEmpty()) return@transaction exact

            val pattern = "%$lower%"
            AppTable.selectAll()
                .where { AppTable.lowerName like pattern }
                .orderBy(AppTable.installed, SortOrder.DESC_NULLS_LAST)
                .limit(limit)
                .map(::toKnownApp)
                .toList()
        }
    }

    private fun toKnownApp(row: ResultRow) = KnownApp(
        row[AppTable.id],
        row[AppTable.name],
        row[AppTable.botUserId],
        row[AppTable.iconUrl],
        row[AppTable.installed],
        row[AppTable.firstSeenAt],
        row[AppTable.updatedAt],
    )
}