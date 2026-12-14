package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.info.factList
import com.fantamomo.slack.radar.slack.SlackClientApi
import com.fantamomo.slack.radar.slack.string
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime

object AppDirectoryManager {
    private val logger = LoggerFactory.getLogger(AppDirectoryManager::class.java)

    const val DIRECTORY = "admin.apps.installed.list"

    const val APPROVAL = "admin.apps.decision"

    const val STATUS_KEY = "radar_status"
    const val APPROVED = "Approved"
    const val RESTRICTED = "Restricted"
    const val NONE = "none"

    private const val MAX_PAGES = 200

    suspend fun run() {
        if (!SlackClientApi.isAvailable) {
            logger.warn("Slack client is not available, the app directory is not synced")
            return
        }
        // to not overload the boot
        delay(1.minutes)
        while (true) {
            val duration = measureTime {
                try {
                    sync()
                } catch (e: Exception) {
                    if (e is CancellationException) currentCoroutineContext().ensureActive()
                    logger.error("Syncing the app directory failed", e)
                }
            }
            // we sync every 30 minutes
            delay(30.minutes - duration)
        }
    }

    suspend fun sync() {
        syncInstalled()
        syncDecisions()
    }

    private suspend fun syncInstalled() {
        val before = AppDataManager.installedAppIds()
        val seen = HashSet<String>()
        var added = 0
        val complete = forEachEntry(DIRECTORY, "apps", emptyMap(), SlackClientApi.Session.WORKSPACE) { app ->
            val id = app.string("id") ?: return@forEachEntry
            if (!seen.add(id)) return@forEachEntry
            val name = app.string("name") ?: id
            AppDataManager.rememberApp(id, name, iconUrl = (app["icons"] as? JsonObject)?.string("image_192"), installed = true)
            AppDataManager.store(id, DIRECTORY, JsonObject(app - "icons"), directoryFacts(app))
            if (before.isNotEmpty() && id !in before) {
                added++
                AppDataManager.recordChange(id, DIRECTORY, "Installed", "No", "Yes")
            }
        }
        if (seen.isEmpty()) {
            logger.warn("{} returned no apps, not syncing the installed apps", DIRECTORY)
            return
        }
        if (!complete) {
            logger.warn("{} could not be read completely ({} apps seen), not looking for removed apps", DIRECTORY, seen.size)
            return
        }
        val removed = before - seen
        for (id in removed) {
            val name = AppDataManager.knownApp(id)?.name ?: id
            AppDataManager.rememberApp(id, name, installed = false)
            AppDataManager.recordChange(id, DIRECTORY, "Installed", "Yes", "No")
        }
        logger.info("Synced {} installed apps ({} new, {} removed)", seen.size, added, removed.size)
    }

    private fun directoryFacts(app: JsonObject): Map<String, JsonElement?> {
        fun list(key: String) = factList((app[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull })
        fun yesNo(key: String) = (app[key] as? JsonPrimitive)?.booleanOrNull?.let { JsonPrimitive(if (it) "Yes" else "No") }
        return mapOf(
            "Name" to app.string("name")?.let(::JsonPrimitive),
            "Declared bot scopes" to list("declared_bot_scopes"),
            "Declared user scopes" to list("declared_user_scopes"),
            "Socket Mode" to yesNo("socket_mode_enabled"),
            "MCP enabled" to yesNo("is_mcp_enabled"),
            "Marketplace approved" to yesNo("is_app_directory_approved"),
        )
    }

    private suspend fun syncDecisions() {
        val enterpriseId = SlackClientApi.callOrNull("auth.test", preferredSession = SlackClientApi.Session.WORKSPACE)
            ?.string("enterprise_id")
        if (enterpriseId == null) {
            logger.warn("The client session is not part of an enterprise, the app decisions are not synced")
            return
        }
        val params = mapOf("enterprise_id" to enterpriseId)
        val previous = AppDataManager.readAll(APPROVAL).filterValues { it.string(STATUS_KEY) != NONE }.keys
        val current = HashSet<String>()
        val counts = HashMap<String, Int>()
        var complete = true
        for ([status, method, key] in listOf(
            Triple(APPROVED, "admin.apps.approved.list", "approved_apps"),
            Triple(RESTRICTED, "admin.apps.restricted.list", "restricted_apps"),
        )) {
            complete = complete and forEachEntry(method, key, params, SlackClientApi.Session.WORKSPACE) { entry ->
                val app = entry["app"] as? JsonObject ?: return@forEachEntry
                val id = app.string("id") ?: return@forEachEntry
                current += id
                counts.merge(status, 1, Int::plus)
                app.string("name")?.let { AppDataManager.rememberApp(id, it) }
                val stored = JsonObject(entry + (STATUS_KEY to JsonPrimitive(status)))
                AppDataManager.store(id, APPROVAL, stored, decisionFacts(stored))
            }
        }
        if (!complete) {
            logger.warn("The app decisions could not be read completely, not looking for withdrawn decisions")
            return
        }
        val none = buildJsonObject { put(STATUS_KEY, NONE) }
        for (id in previous - current) {
            AppDataManager.store(id, APPROVAL, none, decisionFacts(none))
        }
        logger.info("Synced {} approved and {} restricted apps", counts[APPROVED] ?: 0, counts[RESTRICTED] ?: 0)
    }

    private fun decisionFacts(entry: JsonObject): Map<String, JsonElement?> = mapOf(
        "Org decision" to entry.string(STATUS_KEY)?.let(::JsonPrimitive),
        "Decision by" to (entry["last_resolved_by"] as? JsonObject)?.string("actor_id")?.let(::JsonPrimitive),
        "Approved scopes" to (entry["scopes"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.string("name") }
            ?.distinct()
            ?.let(::factList),
    )

    private suspend fun forEachEntry(
        method: String,
        key: String,
        params: Map<String, String>,
        session: SlackClientApi.Session,
        block: suspend (JsonObject) -> Unit,
    ): Boolean {
        var cursor: String? = null
        val cursors = HashSet<String>()
        repeat(MAX_PAGES) {
            val page = try {
                SlackClientApi.call(method, params + mapOf("limit" to "200", "cursor" to cursor), session)
            } catch (e: Exception) {
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                logger.warn("{} failed", method, e)
                return false
            }
            for (entry in (page[key] as? JsonArray).orEmpty()) {
                if (entry is JsonObject) block(entry)
            }
            cursor = (page["response_metadata"] as? JsonObject)?.string("next_cursor")?.takeIf { it.isNotBlank() }
            val next = cursor ?: return true
            if (!cursors.add(next)) {
                logger.warn("{} returned the same cursor twice, stopping", method)
                return false
            }
            delay(500.milliseconds)
        }
        logger.warn("{} has more than {} pages, stopping", method, MAX_PAGES)
        return false
    }
}
