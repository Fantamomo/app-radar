package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.manager.AppDataManager
import com.fantamomo.slack.radar.slack.blocks.*
import kotlinx.serialization.json.JsonArray

object RadarHome {

    const val ACTION_QUERY = "radar_home_query"
    const val ACTION_SEARCH = "radar_home_search"
    const val ACTION_CLEAR = "radar_home_clear"
    private const val ACTION_RECENT = "radar_home_recent_"

    private const val MAX_RECENT_BUTTONS = 25

    data class Recent(val query: String, val appId: String?, val name: String?, val iconUrl: String?)

    data class RecentChange(val change: AppDataManager.Change, val appName: String)

    fun isRecentAction(actionId: String?) = actionId?.startsWith(ACTION_RECENT) == true

    fun view(
        query: String?,
        revision: Int,
        recent: List<Recent>,
        command: String?,
        body: SlackMessage?,
        changes: List<RecentChange> = emptyList(),
    ): JsonArray = blocks(BlockKitLimits.MAX_VIEW_BLOCKS) {
        header("App Radar")
        textInput(
            label = "Look up an app",
            actionId = ACTION_QUERY,
            blockId = "home_query_$revision",
            placeholder = "App ID, bot ID, bot user, Marketplace link or name",
            initialValue = query,
            hint = "Press enter to search." + (command?.let { " Anywhere else in Slack: $it followed by the same." } ?: ""),
            dispatchOnEnter = true,
        )
        actions(blockId = "home_search") {
            button("Search", actionId = ACTION_SEARCH, style = ButtonStyle.PRIMARY)
            if (body != null || query != null) button("Clear", actionId = ACTION_CLEAR)
        }

        if (recent.isNotEmpty()) {
            context(blockId = "home_recent_label") { text("*Recent lookups*") }
            actions(blockId = "home_recent") {
                recent.take(MAX_RECENT_BUTTONS).forEachIndexed { index, item ->
                    button((item.name ?: item.query).truncate(75), actionId = "$ACTION_RECENT$index", value = item.appId ?: item.query)
                }
            }
        }

        divider()
        if (body != null) {
            addAll(body.blocks)
            return@blocks
        }

        if (changes.isEmpty()) {
            section("Search for an app above, or pick one of your recent lookups.")
            with(RadarMessages) { usage() }
            return@blocks
        }

        header("Recent changes")
        dataTable(
            "Changes App Radar noticed in apps",
            listOf("Noticed", "App", "What", "Before", "Now"),
            changes.map { (val change, val appName) ->
                listOf(
                    TableCell(change.detectedAt.toString().substringBefore('T')),
                    TableCell(appName),
                    TableCell(change.field),
                    TableCell(change.oldValue ?: "none"),
                    TableCell(change.newValue ?: "none"),
                )
            },
            blockId = "home_changes",
        )
    }
}
