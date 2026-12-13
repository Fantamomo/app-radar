package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfo.Field.Kind
import com.fantamomo.slack.radar.slack.blocks.*
import kotlin.time.Clock

data class RequestContext(
    val requesterId: String?,
    val ephemeral: Boolean = false,
    val verb: String = "Requested",
)

object RadarMessages {

    const val ACTION_REFRESH = "radar_refresh"
    const val ACTION_SHARE = "radar_share"
    const val ACTION_LINKS = "radar_links"

    private const val MAX_LINK_BUTTONS = 2

    fun directoryUrl(appId: String) = "https://slack.com/apps/$appId"

    fun loading(query: String) = message("Looking up $query…") {
        section("Looking up *${query.truncate(200)}*…")
    }

    fun result(info: AppInfo, context: RequestContext): SlackMessage {
        val fields = info.sections.flatMap { it.fields }
        val icon = fields.firstOrNull { it.kind == Kind.IMAGE }
        val links = fields.filter { it.kind == Kind.LINK }
        val description = fields.firstOrNull { it.kind == Kind.LONG && it.label.equals("description", true) }

        val fallback = buildString {
            append("${info.name} (${info.id})")
            description?.let { append(": ${it.value}") }
        }

        return message(fallback) {
            header(info.name)

            section(
                buildString {
                    append("*<${directoryUrl(info.id)}|${info.name.escapeMrkdwn()}>* (`${info.id}`)")
                    description?.let { append("\n${it.value.escapeMrkdwn()}") }
                },
                blockId = "app_${info.id}",
            ) {
                accessory = icon?.let { imageElement(it.value, "${info.name} icon") }
            }

            requesterContext(context)

            if (info.sections.isEmpty()) {
                divider()
                section(":shrug: I found the app, but none of my sources know anything else about it yet.")
            }

            for (section in info.sections) {
                renderSection(section, skip = setOfNotNull(icon, description))
            }

            divider()
            actions(blockId = "app_actions") {
                button(
                    "Open in App Directory",
                    actionId = "open_directory",
                    url = directoryUrl(info.id),
                    style = ButtonStyle.PRIMARY,
                )
                links.take(MAX_LINK_BUTTONS).forEachIndexed { index, (val label, val value) ->
                    button(":link: $label", actionId = "link_$index", url = value)
                }
                if (links.size > MAX_LINK_BUTTONS) {
                    overflow(ACTION_LINKS, links.drop(MAX_LINK_BUTTONS).map {
                        ActionsBuilder.OverflowOption(it.label, it.label, it.value)
                    })
                }
                button("Refresh", actionId = ACTION_REFRESH, value = info.id)
                if (context.ephemeral) {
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

            context {
                text("Sources: ${info.sections.joinToString(", ") { it.title.escapeMrkdwn() }.ifEmpty { "none" }}")
            }
        }
    }

    private fun BlocksBuilder.renderSection(section: AppInfo.Section, skip: Set<AppInfo.Field>) {
        val fields = section.fields.filter { it !in skip }
        val short = fields.filter { it.kind == Kind.SHORT }
        val long = fields.filter { it.kind == Kind.LONG }
        val images = fields.filter { it.kind == Kind.IMAGE }
        if (short.isEmpty() && long.isEmpty() && images.isEmpty()) return

        divider()
        val title = "*${section.title.escapeMrkdwn()}*"
        val chunks = short.chunked(BlockKitLimits.SECTION_FIELDS)
        if (chunks.isEmpty()) {
            section(title)
        } else {
            chunks.forEachIndexed { index, chunk ->
                section(if (index == 0) title else null) {
                    chunk.forEach { field(it.label, it.value) }
                }
            }
        }
        long.forEach { section("*${it.label.escapeMrkdwn()}*\n${it.value.escapeMrkdwn()}") }
        if (images.isNotEmpty()) {
            context { images.forEach { image(it.value, it.label) } }
        }
    }

    fun notFound(query: String, context: RequestContext) = message("I couldn't find an app for $query") {
        section("I couldn't find an app for *${query.escapeMrkdwn().truncate(500)}*.")
        requesterContext(context)
        divider()
        usage()
    }

    fun error(query: String, context: RequestContext) = message("Something went wrong while looking up $query") {
        section(":warning: Something went wrong while looking up *${query.escapeMrkdwn().truncate(500)}*. Please try again in a moment.")
        requesterContext(context)
    }

    fun help(command: String?) = message("How to use app-radar") {
        header("app-radar")
        section("Give me a reference to a Slack app and I'll tell you everything I know about it.")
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
            )
        }
    }

    private fun BlocksBuilder.usage() {
        richText {
            paragraph { text("I understand any of these:", bold = true) }
            bulletList(
                { text("An app ID: "); text("A0123ABCDEF", code = true) },
                { text("A bot ID: "); text("B0123ABCDEF", code = true) },
                { text("A mention of the app's bot, or its user ID: "); text("U0123ABCDEF", code = true) },
                { text("A Slack Marketplace link: "); text("https://slack.com/marketplace/A0123ABCDEF-…", code = true) },
                { text("The app's name: "); text("Google Drive", code = true) },
            )
        }
    }

    private fun BlocksBuilder.requesterContext(context: RequestContext) {
        val requester = context.requesterId ?: return
        context {
            text("${context.verb} by <@$requester> (${slackDate(Clock.System.now().epochSeconds)})")
        }
    }
}
