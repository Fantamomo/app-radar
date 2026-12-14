package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.db.AppAnalyticsTable
import com.fantamomo.slack.radar.info.AboutInfoSource
import com.fantamomo.slack.radar.info.AnalyticsInfoSource
import com.fantamomo.slack.radar.info.PolicyInfoSource
import com.fantamomo.slack.radar.info.ProfileInfoSource
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.AppRequest
import com.fantamomo.slack.radar.slack.SlackApi
import com.fantamomo.slack.radar.slack.SlackClientApi
import com.fantamomo.slack.radar.slack.string
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.slf4j.LoggerFactory

// finds an app and collects the info about it from all sources
object AppInfoManager {

    private val logger = LoggerFactory.getLogger(AppInfoManager::class.java)

    // add a new source here, the sections are shown in this order
    private val sources: List<AppInfoSource> = listOf(
        ProfileInfoSource,
        PolicyInfoSource,
        AboutInfoSource,
        AnalyticsInfoSource
    )

    private const val MAX_CANDIDATES = 8

    sealed interface Lookup {
        data class Found(val info: AppInfo) : Lookup

        data class Candidates(val apps: List<Candidate>) : Lookup
        data object NotFound : Lookup
    }

    data class Candidate(val id: String, val name: String, val iconUrl: String?, val note: String?)

    private sealed interface Resolved {
        data class One(val app: AppInfoSource.App) : Resolved
        data class Many(val apps: List<Candidate>) : Resolved
    }

    suspend fun get(request: AppRequest, refresh: Boolean = false): Lookup =
        when (val resolved = resolve(request.simplify())) {
            null -> Lookup.NotFound
            is Resolved.Many -> Lookup.Candidates(resolved.apps)
            is Resolved.One -> Lookup.Found(collect(AppInfoSource.Request(resolved.app, refresh)))
        }

    private suspend fun collect(request: AppInfoSource.Request): AppInfo {
        (val id, val name1 = name) = request.app
        val parts = coroutineScope {
            sources.map { source ->
                async {
                    try {
                        source.load(request)?.let { source to it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.error("Source '{}' failed for {}", source.title, id, e)
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val contributions = parts.map { it.second }
        val name = contributions.firstNotNullOfOrNull { it.name } ?: name1
        if (contributions.isNotEmpty()) AppDataManager.rememberApp(id, name)
        return AppInfo(
            id = id,
            name = name,
            iconUrl = contributions.firstNotNullOfOrNull { it.iconUrl },
            description = contributions.firstNotNullOfOrNull { it.description },
            tags = contributions.flatMap { it.tags }.distinctBy { it.text },
            links = contributions.flatMap { it.links }.distinctBy { it.url.trimEnd('/') },
            sections = parts
                .filter { [_, part] -> part.items.isNotEmpty() }
                .map { [source, part] -> AppInfo.Section(source.title, part.items.toList(), part.subtitle, part.collapsed) },
        )
    }

    // turns any request into the app id and name
    private suspend fun resolve(request: AppRequest): Resolved? = when (request) {
        is AppRequest.AppId -> Resolved.One(AppInfoSource.App(request.id, findName(request.id) ?: request.id))
        is AppRequest.Name -> findByName(request.name)
        is AppRequest.BotId -> appOfBot(request.botId)?.let(Resolved::One)
        is AppRequest.UserId -> appOfUser(request.userId)?.let(Resolved::One)
        // simplify() could not get an app id out of the link
        is AppRequest.MarketplaceLink -> null
    }

    private suspend fun appOfUser(userId: String): AppInfoSource.App? {
        AppDataManager.appByBotUser(userId)?.let { return AppInfoSource.App(it.id, it.name) }
        val user = SlackApi.read("users.info", mapOf("user" to userId))?.get("user")?.jsonObject ?: return null
        val profile = user["profile"]?.jsonObject ?: return null
        val botId = profile.string("bot_id") ?: return null
        // the bot user's own workspace is where bots.info finds the bot
        return appOfBot(botId, user.string("team_id"))
            // the profile already names the app, enough if bots.info fails
            ?: profile.string("api_app_id")?.let { appId ->
                AppInfoSource.App(appId, findName(appId) ?: profile.string("real_name") ?: appId)
            }
    }

    // with an org-wide bot token Slack requires team_id here (missing_argument otherwise)
    private suspend fun appOfBot(botId: String, teamId: String? = null): AppInfoSource.App? {
        val team = teamId ?: App.config.SLACK_TEAM_ID
        val bot = SlackApi.read("bots.info", mapOf("bot" to botId, "team_id" to team))?.get("bot")?.jsonObject
        bot?.string("app_id")?.let { appId -> return AppInfoSource.App(appId, bot.string("name") ?: findName(appId) ?: appId) }
        // some bot records only resolve with the org session; apps.profile.get accepts any bot id of an app
        if (!SlackClientApi.isAvailable) return null
        val profile = SlackClientApi.callOrNull("apps.profile.get", mapOf("bot" to botId), SlackClientApi.Session.ENTERPRISE)
            ?.get("app_profile") as? JsonObject ?: return null
        val appId = profile.string("id") ?: return null
        return AppInfoSource.App(appId, profile.string("name") ?: appId)
    }

    private suspend fun findName(appId: String): String? =
        AppDataManager.knownApp(appId)?.name ?: DatabaseManager.transaction {
            AppAnalyticsTable
                .selectAll()
                .where { AppAnalyticsTable.app eq appId }
                .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
                .limit(1)
                .firstOrNull()
                ?.get(AppAnalyticsTable.name)
        }

    private suspend fun findByName(name: String): Resolved? {
        val known = AppDataManager.findApps(name, MAX_CANDIDATES)
        val exact = known.filter { it.name.equals(name, ignoreCase = true) }
        when {
            exact.size == 1 -> return Resolved.One(AppInfoSource.App(exact[0].id, exact[0].name))
            exact.size > 1 -> return Resolved.Many(exact.map { Candidate(it.id, it.name, it.iconUrl, installedNote(it.installed)) })
            known.size == 1 -> return Resolved.One(AppInfoSource.App(known[0].id, known[0].name))
        }

        val analytics = DatabaseManager.transaction {
            AppAnalyticsTable
                .selectAll()
                .where { AppAnalyticsTable.name.lowerCase() eq name.lowercase() }
                .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
                .limit(1)
                .firstOrNull()
                ?.let { AppInfoSource.App(it[AppAnalyticsTable.app], it[AppAnalyticsTable.name]) }
        }
        if (analytics != null) return Resolved.One(analytics)

        val searched = search(name)
        searched.singleOrNull { it.name.equals(name, ignoreCase = true) }?.let { return Resolved.One(AppInfoSource.App(it.id, it.name)) }

        val candidates = (known.map { Candidate(it.id, it.name, it.iconUrl, installedNote(it.installed)) } + searched)
            .distinctBy { it.id }
            .take(MAX_CANDIDATES)
        return when (candidates.size) {
            0 -> null
            1 -> Resolved.One(AppInfoSource.App(candidates[0].id, candidates[0].name))
            else -> Resolved.Many(candidates)
        }
    }

    private fun installedNote(installed: Boolean?) = when (installed) {
        true -> "Installed"
        false -> "No longer installed"
        null -> null
    }

    private suspend fun search(query: String): List<Candidate> {
        if (!SlackClientApi.isAvailable) return emptyList()
        val apps = SlackClientApi.callOrNull("admin.apps.search", mapOf("query" to query), SlackClientApi.Session.WORKSPACE)
            ?.get("apps") as? JsonArray ?: return emptyList()
        return apps.mapNotNull { element ->
            val app = element as? JsonObject ?: return@mapNotNull null
            val id = app.string("id") ?: return@mapNotNull null
            val name = app.string("name") ?: id
            AppDataManager.rememberApp(id, name)
            val note = when (app.string("developer_type")) {
                "internal" -> "Internal app"
                "third_party" -> "Marketplace"
                else -> null
            }
            Candidate(id, name, (app["icons"] as? JsonObject)?.string("image_192"), note)
        }
    }
}
