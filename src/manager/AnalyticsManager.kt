package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.db.AppAnalyticsProgressTable
import com.fantamomo.slack.radar.db.AppAnalyticsTable
import io.ktor.client.request.*
import io.ktor.client.statement.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.IntegerColumnType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.batchUpsert
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import org.slf4j.LoggerFactory
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.measureTime

// loads the app analytics from slack and stores them in the database
object AnalyticsManager {

    private val logger = LoggerFactory.getLogger(AnalyticsManager::class.java)

    private const val MAX_ATTEMPTS = 5
    private val INTERVAL = 5.hours
    private val REQUEST_DELAY = 2.seconds

    // these columns are set by hand, all the others are derived from their name
    private val keyColumns = with(AppAnalyticsTable) { setOf(app, name, appSource, startData, endData) }

    // loads the missing analytics every 5 hours, never returns
    suspend fun run() {
        while (true) {
            val duration = measureTime {
                try {
                    load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.error("Failed to load the analytics, trying again in the next run", e)
                }
            }
            delay(INTERVAL - duration)
        }
    }

    // every day is requested on its own, days which are already finished are skipped
    suspend fun load() {
        val [startDate, endDate] = getDataRange()
        val finished = DatabaseManager.transaction {
            AppAnalyticsProgressTable
                .selectAll()
                .where { AppAnalyticsProgressTable.finished eq true }
                .map { it[AppAnalyticsProgressTable.day] }
                .toList()
                .toSet()
        }
        val days = generateSequence(startDate) { it.plus(1, DateTimeUnit.DAY) }
            .takeWhile { it <= endDate }
            .filter { it !in finished }
            .toList()
        logger.info("Loading the analytics of {} days ({} - {})", days.size, startDate, endDate)

        for (day in days) {
            // a failing day must not stop the other days, it will be continued in the next run
            try {
                loadDay(day)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error("Failed to load the analytics of {}", day, e)
            }
            delay(REQUEST_DELAY)
        }
    }

    private suspend fun loadDay(day: LocalDate) {
        val savedCursor = DatabaseManager.transaction {
            AppAnalyticsProgressTable
                .selectAll()
                .where { AppAnalyticsProgressTable.day eq day }
                .map { it[AppAnalyticsProgressTable.nextCursor] }
                .firstOrNull()
        }

        var cursor = savedCursor
        var page = try {
            getPage(day, cursor)
        } catch (e: SlackException) {
            if (savedCursor == null) throw e
            // probably the cursor has expired
            logger.warn("Could not continue {} ({}), starting the day again", day, e.error)
            delay(REQUEST_DELAY)
            cursor = null
            getPage(day, cursor)
        }

        // only one page is kept at a time, all pages together do not fit in the heap
        var count = 0
        while (true) {
            val apps = page.apps
            if (apps.isEmpty() && cursor == null) {
                // not marked as finished, so it is requested again in the next run
                logger.info("Slack has no analytics for {} yet", day)
                return
            }

            // the same cursor again means there are no more pages
            val next = page.nextCursor.takeIf { it != cursor }
            savePage(day, apps, next)
            count += apps.size
            if (next == null) break

            delay(REQUEST_DELAY)
            cursor = next
            page = getPage(day, cursor)
        }
        logger.info("Saved the analytics of {} apps for {}", count, day)
    }

    private suspend fun getDataRange(): Pair<LocalDate, LocalDate> {
        val json = call("https://slack.com/api/admin.analytics.getAvailableDateRange") {
            parameter("type", "apps")
        }
        return Pair(
            LocalDate.parse(json.getValue("start_date").jsonPrimitive.content),
            LocalDate.parse(json.getValue("end_date").jsonPrimitive.content),
        )
    }

    private suspend fun getPage(day: LocalDate, cursor: String?): Page {
        val json = call("https://hackclub.enterprise.slack.com/api/admin.analytics.getAppsAnalytics") {
            parameter("start_date", day.toString())
            parameter("end_date", day.toString())
            parameter("cursor_mark", cursor) // null is not sent
        }
        return Page(
            apps = json["apps_analytics"]?.jsonArray.orEmpty().map { it.jsonObject },
            nextCursor = json["next_cursor_mark"]?.jsonPrimitive?.contentOrNull?.ifBlank { null },
        )
    }

    // saves the apps and the progress in one transaction, so they can not get out of sync
    private suspend fun savePage(day: LocalDate, apps: List<JsonObject>, next: String?) = DatabaseManager.transaction {
        if (apps.isNotEmpty()) {
            val time = startOfDay(day)
            saveApps(apps, time, time)
        }
        AppAnalyticsProgressTable.upsert {
            it[AppAnalyticsProgressTable.day] = day
            it[nextCursor] = next
            it[finished] = next == null
            it[updatedAt] = Clock.System.now()
        }
    }

    private suspend fun saveApps(apps: List<JsonObject>, start: Instant, end: Instant) {
        AppAnalyticsTable.batchUpsert(apps, shouldReturnGeneratedValues = false) { json ->
            this[AppAnalyticsTable.app] = json.getValue("id").jsonPrimitive.content
            this[AppAnalyticsTable.name] = json.getValue("name").jsonPrimitive.content.take(100)
            this[AppAnalyticsTable.appSource] = json.getValue("source").jsonPrimitive.content
            this[AppAnalyticsTable.startData] = start
            this[AppAnalyticsTable.endData] = end

            for (column in AppAnalyticsTable.columns - keyColumns) {
                @Suppress("UNCHECKED_CAST")
                if (column.columnType is IntegerColumnType) {
                    // "member_reads_avg" is stored in the json as "member_reads": { "avg": 0 }
                    val stats = json.getValue(column.name.substringBeforeLast('_')).jsonObject
                    val value = stats.getValue(column.name.substringAfterLast('_')).jsonPrimitive
                    this[column as Column<Int>] = value.double.roundToInt()
                } else {
                    val value = json.getValue(column.name).jsonPrimitive
                    // -1 means never, saved as 1970-01-01
                    this[column as Column<Instant>] = Instant.fromEpochSeconds(value.long.coerceAtLeast(0))
                }
            }
        }
    }

    private suspend fun call(url: String, block: HttpRequestBuilder.() -> Unit): JsonObject {
        repeat(MAX_ATTEMPTS) {
            val response = SharedData.client.get(url) {
                header("Cookie", "d=${App.config.SLACK_CLIENT_COOKIE}")
                parameter("token", App.config.SLACK_CLIENT_ENTERPRISE_TOKEN)
                parameter("team_id", App.config.SLACK_TEAM_ID)
                block()
            }
            val json = SharedData.json.parseToJsonElement(response.bodyAsText()).jsonObject
            if (json["ok"]?.jsonPrimitive?.booleanOrNull == true) return json

            val error = json["error"]?.jsonPrimitive?.contentOrNull
            if (error != "ratelimited") throw SlackException(url, error)

            val wait = (response.headers["Retry-After"]?.toLongOrNull() ?: 30).seconds
            logger.warn("Rate limited by Slack, waiting {}", wait)
            delay(wait)
        }
        error("Slack request to $url failed: still rate limited after $MAX_ATTEMPTS attempts")
    }

    private fun startOfDay(day: LocalDate): Instant = day.atStartOfDayIn(TimeZone.UTC)

    private class Page(val apps: List<JsonObject>, val nextCursor: String?)

    private class SlackException(url: String, val error: String?) : Exception("Slack request to $url failed: $error")
}
