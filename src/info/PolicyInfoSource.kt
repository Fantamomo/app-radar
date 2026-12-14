package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.manager.AppDataManager
import com.fantamomo.slack.radar.manager.AppDirectoryManager
import com.fantamomo.slack.radar.model.AppInfo.Tag
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.contribution
import com.fantamomo.slack.radar.slack.blocks.TagColor
import com.fantamomo.slack.radar.slack.string
import kotlinx.serialization.json.JsonObject

object PolicyInfoSource : AppInfoSource {

    override val title = "Org policy"

    override suspend fun load(request: AppInfoSource.Request): AppInfoSource.Contribution? {
        val id = request.app.id
        val decision = AppDataManager.read(id, AppDirectoryManager.APPROVAL)
        val directory = AppDataManager.read(id, AppDirectoryManager.DIRECTORY)
        if (decision == null && directory == null) return null

        return contribution {
            decision?.data?.let { entry ->
                when (entry.string(AppDirectoryManager.STATUS_KEY)) {
                    AppDirectoryManager.APPROVED -> tags += Tag("Approved", TagColor.GREEN)
                    AppDirectoryManager.RESTRICTED -> tags += Tag("Restricted", TagColor.RED)
                    else -> fact("Org decision", "None (an earlier decision was taken back)")
                }
                entry.obj("last_resolved_by")?.text("actor_id")?.let { fact("Decision by", "<@$it>", mrkdwn = true) }
                entry.long("date_updated")?.takeIf { it > 0 }?.let { fact("Decided on", date(it, "{date_long}"), mrkdwn = true) }
                entry.array("scopes")
                    ?.mapNotNull { (it as? JsonObject)?.text("name") }
                    ?.distinct()?.sorted()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { fact("Approved scopes", it.joinToString(", ")) }
            }
            directory?.data?.let { app ->
                val bot = app.strings("declared_bot_scopes").sorted()
                val user = app.strings("declared_user_scopes").sorted()
                if (bot.isNotEmpty()) fact("Declared bot scopes", bot.joinToString(", "))
                if (user.isNotEmpty()) fact("Declared user scopes", user.joinToString(", "))
                app.prim("socket_mode_enabled")?.let { fact("Socket Mode", yesNo(app.flag("socket_mode_enabled"))) }
                app.prim("is_mcp_enabled")?.let { fact("MCP enabled", yesNo(app.flag("is_mcp_enabled"))) }
            }
            val synced = listOfNotNull(decision?.fetchedAt, directory?.fetchedAt).max()
            subtitle = "Synced " + synced.toString().take(16).replace('T', ' ') + " UTC"
            collapsed = true
        }
    }
}
