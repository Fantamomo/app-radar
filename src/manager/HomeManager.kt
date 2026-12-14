package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.slack.*
import com.fantamomo.slack.radar.slack.blocks.SlackMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

object HomeManager {

    private val logger = LoggerFactory.getLogger(HomeManager::class.java)

    private const val MAX_RECENT = 10
    private const val MAX_CHANGES = 40

    private class Home {
        val lock = Mutex()
        var revision = 0
        var query: String? = null
        var body: SlackMessage? = null
        val recent = ArrayDeque<RadarHome.Recent>()
    }

    private val homes = ConcurrentHashMap<String, Home>()

    suspend fun onOpened(event: JsonObject) {
        if (event.string("tab") != "home") return
        val user = event.string("user") ?: return
        if (homes.containsKey(user) && event["view"] != null) return
        val home = homes.computeIfAbsent(user) { Home() }
        home.lock.withLock { publish(user, home) }
    }

    fun onAction(user: String, action: JsonObject, view: JsonObject) {
        val actionId = action.string("action_id")
        val home = homes.computeIfAbsent(user) { Home() }
        when {
            actionId == RadarHome.ACTION_QUERY -> search(user, home, action.string("value"), fromInput = true)
            actionId == RadarHome.ACTION_SEARCH -> search(user, home, typedQuery(view), fromInput = true)
            RadarHome.isRecentAction(actionId) -> search(user, home, action.string("value"), fromInput = false)
            actionId?.startsWith(RadarMessages.ACTION_PICK) == true -> search(user, home, action.string("value"), fromInput = false)
            actionId == RadarMessages.ACTION_REFRESH -> action.string("value")?.let { appId ->
                launch(user, home) {
                    home.body = SlackManager.lookup(appId, RequestContext(user, ephemeral = true, home = true, refresh = true))
                    publish(user, home)
                }
            }

            actionId == RadarHome.ACTION_CLEAR -> launch(user, home) {
                home.query = null
                home.body = null
                home.revision++
                publish(user, home)
            }
        }
    }

    private fun search(user: String, home: Home, rawQuery: String?, fromInput: Boolean) {
        val query = rawQuery?.trim().orEmpty()
        launch(user, home) {
            if (query.isEmpty()) {
                home.query = null
                home.body = null
                publish(user, home)
                return@launch
            }
            home.query = query
            if (!fromInput) home.revision++
            home.body = RadarMessages.loading(query)
            publish(user, home)

            val context = RequestContext(user, ephemeral = true, home = true)
            val [body, info] = SlackManager.lookupApp(query, context)
            home.body = body
            val item = RadarHome.Recent(query, info?.id, info?.name, info?.iconUrl)
            home.recent.removeAll { it.query == query || (item.appId != null && it.appId == item.appId) }
            home.recent.addFirst(item)
            while (home.recent.size > MAX_RECENT) home.recent.removeLast()
            publish(user, home)
        }
    }

    private fun typedQuery(view: JsonObject): String? =
        view["state"]?.jsonObject?.get("values")?.jsonObject?.values
            ?.firstNotNullOfOrNull { block -> block.jsonObject[RadarHome.ACTION_QUERY]?.jsonObject?.string("value") }

    private fun launch(user: String, home: Home, block: suspend () -> Unit) {
        App.scope.launch {
            try {
                home.lock.withLock { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error("Updating the Home tab of {} failed", user, e)
            }
        }
    }

    private suspend fun publish(user: String, home: Home) {
        val changes = if (home.body == null) recentChanges() else emptyList()
        SlackApi.publishHome(
            user,
            RadarHome.view(home.query, home.revision, home.recent.toList(), App.config.SLACK_COMMAND, home.body, changes),
        )
    }

    private suspend fun recentChanges(): List<RadarHome.RecentChange> = try {
        val changes = AppDataManager.recentChanges(MAX_CHANGES)
        val names = AppDataManager.names(changes.map { it.appId }.toSet())
        changes.map { RadarHome.RecentChange(it, names[it.appId] ?: it.appId) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn("Could not load the recent changes for the Home tab", e)
        emptyList()
    }
}
