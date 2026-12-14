package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.manager.AppDataManager
import com.fantamomo.slack.radar.model.AppInfo.Item
import com.fantamomo.slack.radar.model.AppInfo.Tag
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.contribution
import com.fantamomo.slack.radar.slack.SlackClientApi
import com.fantamomo.slack.radar.slack.blocks.TagColor
import com.fantamomo.slack.radar.slack.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/* Example answer (shortened):
 * ```
 * {"app_profile": {"id": "A0CQ50PB669", "name": "User Group Controller", "developer_name": null, "desc": "...",
 *   "commands": {"/usergroups": {...}}, "config_url": "https://.../services/B0CQA4230BC",
 *   "is_directory_published": false, "installation_summary": "<@U0CNPMCEXGA> added ... to this workspace.",
 *   "is_installed": true, "owner_ids": [], "org_status": "org_installed", "date_installed": 1796670568,
 *   "bot_user": {"id": "U0CQC64HU5P", "memberships_count": 4},
 *   "auth": {"created_by": "U0CNPMCEXGA", "date_created": "1796670569", "scopes": ["chat:write", ...]},
 *   "app_home_metadata": {"home_tab_enabled": false, "messages_tab_enabled": true}, "icons": {...}}}
 * ```
 */
object ProfileInfoSource : AppInfoSource {

    override val title = "Installation"

    const val METHOD = "apps.profile.get"
    const val METRIC_CHANNELS = "bot_channels"

    suspend fun profile(request: AppInfoSource.Request): JsonObject? {
        if (!SlackClientApi.isAvailable) return null
        return AppDataManager.fetch(request.app.id, METHOD, PROFILE_TTL, request.refresh, ::facts) {
            SlackClientApi.callOrNull(METHOD, mapOf("app" to request.app.id), SlackClientApi.Session.ENTERPRISE)
                ?.obj("app_profile")
                ?.also { remember(it) }
        }?.data
    }

    private suspend fun remember(profile: JsonObject) {
        val id = profile.string("id") ?: return
        AppDataManager.rememberApp(
            id,
            profile.string("name") ?: id,
            botUserId = profile.obj("bot_user")?.string("id"),
            iconUrl = profile.obj("icons")?.string("image_192"),
        )
        profile.obj("bot_user")?.prim("memberships_count")?.longOrNull?.let { AppDataManager.recordMetric(id, METRIC_CHANNELS, it) }
    }

    private fun facts(profile: JsonObject): Map<String, JsonElement?> = mapOf(
        "Name" to profile.prim("name"),
        "Description" to profile.prim("desc"),
        "Developer" to profile.prim("developer_name"),
        "Installed" to JsonPrimitive(yesNo(profile.flag("is_installed"))),
        "Availability" to profile.text("org_status")?.let(::orgStatus)?.let(::JsonPrimitive),
        "Installed by" to profile.obj("auth")?.text("created_by")?.let(::JsonPrimitive),
        "Installed on" to profile.long("date_installed")?.takeIf { it > 0 }?.let(::JsonPrimitive),
        "Granted bot scopes" to profile.obj("auth")?.strings("scopes")?.let(::factList),
        "Slash commands" to profile.obj("commands")?.keys?.let(::factList),
        "Bot user" to profile.obj("bot_user")?.text("id")?.let(::JsonPrimitive),
        "In the Marketplace" to JsonPrimitive(yesNo(profile.flag("is_directory_published"))),
        "Slack certified" to JsonPrimitive(yesNo(profile.flag("is_certified"))),
        "Collaborators" to profile.strings("owner_ids").takeIf { it.isNotEmpty() }?.let(::factList),
    )

    override suspend fun load(request: AppInfoSource.Request): AppInfoSource.Contribution? {
        val profile = profile(request) ?: return null
        val auth = profile.obj("auth")
        val botUser = profile.obj("bot_user")
        val installed = profile.flag("is_installed")

        return contribution {
            name = profile.text("name")
            iconUrl = profile.obj("icons")?.text("image_192")
            description = profile.text("desc")

            tags += if (installed) Tag("Installed", TagColor.GREEN) else Tag("Not installed", TagColor.GRAY)
            if (profile.flag("is_certified")) tags += Tag("Slack certified", TagColor.BLUE)
            if (profile.flag("is_directory_published")) tags += Tag("Marketplace", TagColor.PURPLE)
            else if (profile.flag("is_distributed")) tags += Tag("Distributed, not in the Marketplace", TagColor.YELLOW)
            if (profile.flag("is_external")) tags += Tag("Other organization", TagColor.ORANGE)
            if (profile.flag("is_slack_integration")) tags += Tag("Built by Slack", TagColor.BLUE)
            if (profile.flag("is_workflow_app")) tags += Tag("Workflow app", TagColor.INDIGO)
            if (profile.flag("is_ai_app")) tags += Tag("AI app", TagColor.INDIGO)
            if (profile.flag("is_agent_app")) tags += Tag("Agent", TagColor.INDIGO)
            if (profile.flag("is_search_app")) tags += Tag("Search app", TagColor.INDIGO)
            if (profile.flag("is_xoxa_app")) tags += Tag("Workspace app (legacy)", TagColor.BROWN)

            fact("Developer", profile.text("developer_name"))
            fact("Availability", profile.text("org_status")?.let(::orgStatus))
            botUser?.text("id")?.let { fact("Bot user", "<@$it>", mrkdwn = true) }
            botUser?.long("memberships_count")?.let { fact("Channels with the bot", number(it)) }
            auth?.text("created_by")?.let { fact("Installed by", "<@$it>", mrkdwn = true) }
            profile.long("date_installed")?.takeIf { it > 0 }?.let { fact("Installed on", date(it, "{date_long}"), mrkdwn = true) }
            auth?.long("date_created")?.takeIf { it > 0 }?.let { fact("Last authorized", date(it, "{date_long}"), mrkdwn = true) }
            profile.obj("app_home_metadata")?.let { home ->
                val tabs = buildList {
                    if (home.flag("home_tab_enabled")) add("Home")
                    if (home.flag("messages_tab_enabled")) add(if (home.flag("messages_tab_read_only_enabled")) "Messages (read only)" else "Messages")
                }
                fact("App Home tabs", tabs.joinToString(", ").ifEmpty { "none" })
            }
            val owners = profile.strings("owner_ids")
            if (owners.isNotEmpty()) fact("Collaborators", owners.take(10).joinToString(" ") { "<@$it>" }, mrkdwn = true)

            profile.text("installation_summary")?.let { items += Item.Paragraph(null, it, mrkdwn = true) }

            link("Website", profile.text("url"))
            link("Support", profile.text("support_url"))
            link("Video", profile.text("youtube_url"))
            link("Configuration", profile.text("config_url"))
        }
    }

    fun orgStatus(status: String) = when (status) {
        "workspace_only" -> "This workspace only"
        "org_installed" -> "Installed for the whole organization"
        "org_ready" -> "Can be installed for the whole organization"
        "org_wide" -> "Whole organization"
        else -> humanize(status)
    }

}
