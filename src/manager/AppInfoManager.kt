package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.db.AppAnalyticsTable
import com.fantamomo.slack.radar.info.AnalyticsInfoSource
import com.fantamomo.slack.radar.info.GeneralAppInfoSource
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.AppRequest
import com.fantamomo.slack.radar.slack.string
import io.ktor.client.request.*
import io.ktor.client.statement.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        AnalyticsInfoSource,
        GeneralAppInfoSource
    )

    // returns null if the app could not be found
    suspend fun get(request: AppRequest): AppInfo? {
        val app = resolve(request.simplify()) ?: return null
        // all sources are asked at the same time, a failing source is left out
        val sections = coroutineScope {
            sources.map { source ->
                async {
                    try {
                        source.load(app).takeIf { it.isNotEmpty() }?.let { AppInfo.Section(source.title, it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.error("Source '{}' failed for {}", source.title, app.id, e)
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
        return AppInfo(app.id, app.name, sections)
    }

    // turns any request into the app id and name
    private suspend fun resolve(request: AppRequest): AppInfoSource.App? = when (request) {
        is AppRequest.AppId -> AppInfoSource.App(request.id, findName(request.id) ?: request.id)
        is AppRequest.Name -> findByName(request.name)
        is AppRequest.BotId -> appOfBot(request.botId)
        is AppRequest.UserId -> slack("users.info", "user", request.userId)
            ?.get("user")?.jsonObject
            ?.let { user ->
                val profile = user["profile"]?.jsonObject ?: return@let null
                val botId = profile.string("bot_id") ?: return@let null
                // the bot user's own workspace is where bots.info finds the bot
                appOfBot(botId, user.string("team_id"))
                    // the profile already names the app, enough if bots.info fails
                    ?: profile.string("api_app_id")?.let { appId ->
                        AppInfoSource.App(appId, findName(appId) ?: profile.string("real_name") ?: appId)
                    }
            }
        // simplify() could not get an app id out of the link
        is AppRequest.MarketplaceLink -> null
    }

    // with an org-wide bot token Slack requires team_id here (missing_argument otherwise)
    private suspend fun appOfBot(botId: String, teamId: String? = null): AppInfoSource.App? {
        val team = teamId ?: App.config.SLACK_TEAM_ID
        if (team == null) logger.warn("No team id for bots.info of {}; set SLACK_TEAM_ID", botId)
        val bot = slack("bots.info", "bot", botId, team = team)?.get("bot")?.jsonObject ?: return null
        val appId = bot.string("app_id") ?: return null
        return AppInfoSource.App(appId, bot.string("name") ?: findName(appId) ?: appId)
    }

    // the newest name from the analytics
    private suspend fun findName(appId: String): String? = DatabaseManager.transaction {
        AppAnalyticsTable
            .selectAll()
            .where { AppAnalyticsTable.app eq appId }
            .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
            .limit(1)
            .firstOrNull()
            ?.get(AppAnalyticsTable.name)
    }

    private suspend fun findByName(name: String): AppInfoSource.App? = DatabaseManager.transaction {
        AppAnalyticsTable
            .selectAll()
            .where { AppAnalyticsTable.name.lowerCase() eq name.lowercase() }
            .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
            .limit(1)
            .firstOrNull()
            ?.let { AppInfoSource.App(it[AppAnalyticsTable.app], it[AppAnalyticsTable.name]) }
    }

    // a simple bot token call, returns null if Slack answers with an error
    private suspend fun slack(method: String, key: String, value: String, team: String? = null): JsonObject? {
        val response = SharedData.client.get("https://slack.com/api/$method") {
            bearerAuth(App.config.SLACK_BOT_TOKEN)
            if (team != null) parameter("team_id", team)
            parameter(key, value)
        }
        val json = SharedData.json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (json["ok"]?.jsonPrimitive?.booleanOrNull == true) return json
        logger.warn("Slack {} failed for {}: {} (arg: {})", method, value, json.string("error"), json.string("arg"))
        return null
    }
}
