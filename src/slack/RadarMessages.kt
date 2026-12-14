package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.manager.AppInfoManager
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfo.Item
import com.fantamomo.slack.radar.slack.blocks.*
import kotlin.time.Clock

data class RequestContext(
    val requesterId: String?,
    val ephemeral: Boolean = false,
    val verb: String = "Requested",
    val home: Boolean = false,
    val refresh: Boolean = false,
)

object RadarMessages {

    const val ACTION_REFRESH = "radar_refresh"
    const val ACTION_SHARE = "radar_share"
    const val ACTION_LINKS = "radar_links"
    const val ACTION_PICK = "radar_pick"

    private const val MAX_LINK_BUTTONS = 2

    private const val SMALL_TABLE_ROWS = 8

    fun directoryUrl(appId: String) = "https://slack.com/apps/$appId"

    fun loading(query: String) = message("Looking up $query") {
        context { text("Looking up *${query.escapeMrkdwn().truncate(200)}* ...") }
    }

    fun result(info: AppInfo, context: RequestContext): SlackMessage {
        val fallback = buildString {
            append("${info.name} (${info.id})")
            info.description?.let { append(": ${it.truncate(300)}") }
        }

        return message(fallback) {
            header(info.name)
            section(
                buildString {
                    append("`${info.id}`  <${directoryUrl(info.id)}|View in the App Directory>\n")
                    append(info.description?.escapeMrkdwn()?.truncate(1500) ?: "_No description._")
                },
                blockId = "app_${info.id}",
            ) {
                accessory = info.iconUrl?.let { imageElement(it, "${info.name} icon") }
            }

            if (info.tags.isNotEmpty()) {
                richText(blockId = "app_tags") { paragraph { tags(info.tags) } }
            }

            if (info.sections.isEmpty()) {
                section("App Radar found the app, but none of its sources know anything else about it yet.")
            }
            info.sections.forEachIndexed { index, part -> renderSection(part, "s$index") }

            divider()
            actions(blockId = "app_actions") {
                button("App Directory", actionId = "open_directory", url = directoryUrl(info.id), style = ButtonStyle.PRIMARY)
                info.links.take(MAX_LINK_BUTTONS).forEachIndexed { index, (label, url) ->
                    button(label, actionId = "link_$index", url = url)
                }
                if (info.links.size > MAX_LINK_BUTTONS) {
                    overflow(ACTION_LINKS, info.links.drop(MAX_LINK_BUTTONS).map {
                        ActionsBuilder.OverflowOption(it.label, it.label, it.url)
                    })
                }
                button("Refresh", actionId = ACTION_REFRESH, value = info.id)
                if (context.ephemeral && !context.home) {
                    button(
                        "Share in channel",
                        actionId = ACTION_SHARE,
                        value = info.id,
                        confirm = confirm(
                            title = "Share ${info.name.truncate(80)}?",
                            text = "Everyone in this conversation will see the info about this app.",
                            confirm = "Share",
                        ),
                    )
                }
            }
            footer(context, info.sections.map { it.title })
        }
    }

    private fun BlocksBuilder.renderSection(part: AppInfo.Section, id: String) {
        container(
            title = part.title,
            subtitle = part.subtitle,
            collapsible = part.collapsed,
            collapsed = part.collapsed,
            blockId = id,
        ) {
            val facts = part.items.filterIsInstance<Item.Fact>()
            facts.chunked(BlockKitLimits.SECTION_FIELDS).forEachIndexed { index, chunk ->
                section(blockId = "${id}_facts_$index") {
                    chunk.forEach { field("*${it.label.escapeMrkdwn()}*\n${shown(it.value, it.mrkdwn)}") }
                }
            }
            part.items.forEachIndexed { index, item ->
                val itemId = "${id}_$index"
                when (item) {
                    is Item.Fact -> {}
                    is Item.Paragraph -> section(
                        (item.label?.let { "*${it.escapeMrkdwn()}*\n" } ?: "") + shown(item.text, item.mrkdwn).truncate(2800),
                        blockId = itemId,
                    )

                    is Item.Tags -> richText(blockId = itemId) {
                        paragraph {
                            text(item.label, bold = true)
                            text("\n")
                            tags(item.tags)
                        }
                    }

                    is Item.Notes -> richText(blockId = itemId) {
                        paragraph { text(item.label, bold = true) }
                        bulletList(item.notes.map { (val tag, val text) ->
                            {
                                tag(tag.text, tag.color)
                                text(" ")
                                withInlineCode(text)
                            }
                        })
                    }

                    is Item.Table -> if (item.rows.size <= SMALL_TABLE_ROWS) {
                        table(item.header, item.rows, blockId = itemId)
                    } else {
                        dataTable(item.caption, item.header, item.rows, pageSize = 10, blockId = itemId)
                    }

                    is Item.Chart -> chart(item.title, item.type, item.categories, item.series, item.xLabel, item.yLabel, blockId = itemId)
                    is Item.Cards -> carousel(item.cards, blockId = itemId)
                }
            }
        }
    }

    private fun RichTextElementsBuilder.tags(tags: List<AppInfo.Tag>) {
        tags.forEachIndexed { index, tag ->
            if (index > 0) text(" ")
            tag(tag.text, tag.color)
        }
    }

    private fun RichTextElementsBuilder.withInlineCode(text: String) {
        text.split('`').forEachIndexed { index, part ->
            if (part.isNotEmpty()) text(part, code = index % 2 == 1)
        }
    }

    private fun shown(value: String, mrkdwn: Boolean) = if (mrkdwn) value else value.escapeMrkdwn()

    fun candidates(query: String, apps: List<AppInfoManager.Candidate>, context: RequestContext) =
        message("Several apps match $query") {
            section("Several apps match *${query.escapeMrkdwn().truncate(200)}*. Which one do you mean?")
            carousel(apps.map { app ->
                Card(
                    title = app.name,
                    subtitle = app.id,
                    subtext = app.note,
                    iconUrl = app.iconUrl,
                    buttons = listOf(button("Look up", actionId = "${ACTION_PICK}_${app.id}", value = app.id)),
                )
            }, blockId = "candidates")
            requesterContext(context)
        }

    fun notFound(query: String, context: RequestContext) = message("No app found for $query") {
        val text = "No app found for *${query.escapeMrkdwn().truncate(500)}*."
        if (context.home) alert(text, AlertLevel.WARNING) else section(text)
        requesterContext(context)
        divider()
        usage()
    }

    fun error(query: String, context: RequestContext) = message("Looking up $query failed") {
        val text = "Looking up *${query.escapeMrkdwn().truncate(150)}* failed. Please try again in a moment."
        if (context.home) alert(text, AlertLevel.ERROR) else section(text)
        requesterContext(context)
    }

    fun help(command: String?) = message("How to use App Radar") {
        header("App Radar")
        section("Give me a reference to a Slack app and I will show you everything I know about it.")
        usage()
        divider()
        richText {
            paragraph { text("Where you can ask me", bold = true) }
            bulletList(
                {
                    if (command != null) {
                        text(command, code = true)
                        text(" followed by a reference, anywhere (only you see the answer)")
                    } else {
                        text("With the slash command, anywhere (only you see the answer)")
                    }
                },
                { text("In a direct message to me") },
                { text("By mentioning me in any channel, I answer in the thread") },
                { text("In my Home tab") },
            )
        }
    }

    fun BlocksBuilder.usage() {
        richText {
            paragraph { text("I understand any of these:", bold = true) }
            bulletList(
                { text("An app ID: "); text("A0123ABCDEF", code = true) },
                { text("A bot ID: "); text("B0123ABCDEF", code = true) },
                { text("A mention of the app's bot, or its user ID: "); text("U0123ABCDEF", code = true) },
                { text("A Slack Marketplace link: "); text("https://slack.com/marketplace/A0123ABCDEF-name", code = true) },
                { text("The app's name, or a part of it: "); text("Google Drive", code = true) },
            )
        }
    }

    private fun BlocksBuilder.requesterContext(context: RequestContext) {
        if (context.home) return
        val requester = context.requesterId ?: return
        context {
            text("${context.verb} by <@$requester>, ${slackDate(Clock.System.now().epochSeconds)}")
        }
    }

    private fun BlocksBuilder.footer(context: RequestContext, sources: List<String>) {
        context(blockId = "app_footer") {
            if (!context.home) context.requesterId?.let { text("${context.verb} by <@$it>") }
            text(slackDate(Clock.System.now().epochSeconds))
            text("Data from: ${sources.joinToString(", ") { it.escapeMrkdwn() }.ifEmpty { "none" }}")
        }
    }
}
