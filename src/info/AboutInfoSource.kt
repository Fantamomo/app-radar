package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.manager.AppDataManager
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.contribution
import com.fantamomo.slack.radar.slack.SlackClientApi
import com.fantamomo.slack.radar.slack.blocks.Card
import com.fantamomo.slack.radar.slack.blocks.TableCell
import com.fantamomo.slack.radar.slack.blocks.TagColor
import com.fantamomo.slack.radar.slack.string
import kotlinx.serialization.json.*

object AboutInfoSource : AppInfoSource {
    override val title: String = "Command and details"

    private const val METHOD = "apps.about.info"
    private const val MAX_CARDS = 10

    private fun facts(about: JsonObject): Map<String, JsonElement?> = mapOf(
        "Slash commands" to JsonArray(commands(about).map { JsonPrimitive(it.name) }),
        "Shortcuts" to JsonArray(shortcuts(about).map { (val name, val callbackId) -> JsonPrimitive("$name ($callbackId)") }),
        "MCP servers" to mcpServers(about).takeIf { it.isNotEmpty() }?.map { JsonPrimitive(it) }?.let(::JsonArray),
        "Categories" to JsonArray(categories(about).map { JsonPrimitive(it) }),
        "Privacy policy" to about["privacy_link"],
        "Long description" to JsonPrimitive(about.string("long_description")?.hashCode()),
    )

    override suspend fun load(request: AppInfoSource.Request): AppInfoSource.Contribution? {
        if (!SlackClientApi.isAvailable) return null
        val about = AppDataManager.fetch(request.app.id, METHOD, DETAILS_TTL, request.refresh, ::facts) {
            SlackClientApi.callOrNull(METHOD, mapOf("app_id" to request.app.id))
        }?.data ?: return null
        // apps.about.info leaves the slash commands out for some installed apps, apps.profile.get still has them
        val profileCommands = if (about.array("slash_commands").isNullOrEmpty()) {
            ProfileInfoSource.profile(request.copy(refresh = false))?.obj("commands")?.values.orEmpty()
                .filterIsInstance<JsonObject>()
                .mapNotNull {
                    Command(
                        it.string("name") ?: return@mapNotNull null,
                        it.string("usage"),
                        it.string("desc")
                    )
                }
                .sortedBy { it.name }
        } else emptyList()

        return contribution {
            name = about.string("name")
            description = about.string("description")
            if (about.flag("is_calls_app")) tags += AppInfo.Tag("Calls app", TagColor.INDIGO)
            if (about.flag("is_custom_integration")) tags += AppInfo.Tag("Custom integration (legacy)", TagColor.BROWN)

            val commands = commands(about).ifEmpty { profileCommands }
            val shortcuts = shortcuts(about)
            val all = commands.map { it.card() } + shortcuts.map { it.card() }
            when {
                all.isEmpty() -> {}
                all.size <= MAX_CARDS -> items += AppInfo.Item.Cards(all)
                else -> items += AppInfo.Item.Table(
                    "Slash commands and shortcuts",
                    listOf("Name", "Kind", "Usage or callback id", "Description"),
                    commands.map { (val name1 = name, val usage, val description1 = description) ->
                        listOf(
                            TableCell(name1),
                            TableCell("Slash command"),
                            TableCell(usage.orEmpty()),
                            TableCell(description1.orEmpty())
                        )
                    } +
                            shortcuts.map { (val name1 = name, val kind, val callbackId, val description1 = description) ->
                                listOf(
                                    TableCell(name1),
                                    TableCell(kind),
                                    TableCell(callbackId),
                                    TableCell(description1.orEmpty())
                                )
                            },
                )
            }
            if (commands.isNotEmpty() || shortcuts.isNotEmpty()) {
                fact("Slash commands", number(commands.size))
                fact("Shortcuts", number(shortcuts.size))
            }

            val mcp = mcpServers(about)
            if (mcp.isNotEmpty()) items += AppInfo.Item.Tags(
                "MCP servers",
                mcp.map { AppInfo.Tag(it, TagColor.INDIGO) })

            val categories = categories(about)
            if (categories.isNotEmpty()) items += AppInfo.Item.Tags("Categories", categories.map { AppInfo.Tag(it) })

            about.string("pricing_info")?.let { fact("Pricing", humanize(it)) }
            about.strings("supported_languages").takeIf { it.isNotEmpty() }
                ?.let { fact("Languages", it.joinToString(", ")) }
            about.string("support_email")?.let { fact("Support e-mail", it) }
            // for apps from other organizations home_workspace_id is our own workspace, so it is only shown for ours
            if (about.string("home_enterprise_id") != null) {
                fact(
                    "Created in",
                    listOfNotNull(
                        about.string("home_workspace_id"),
                        about.string("home_enterprise_id")
                    ).joinToString(" / ")
                )
            }

            about.string("long_description")?.takeIf { it != about.string("description") }?.let {
                items += AppInfo.Item.Paragraph("Long description", it.take(1500))
            }

            securityTable(about)?.let { items += it }

            link("Privacy policy", about.string("privacy_link"))
            link("Support", about.string("support_url"))
            link("Homepage", about.string("home_url"))
            link("Video", about.string("youtube_url"))
        }
    }

    private data class Command(val name: String, val usage: String?, val description: String?) {
        fun card() =
            Card(title = name, subtitle = usage, body = description ?: "No description.", subtext = "Slash command")
    }

    private data class Shortcut(val name: String, val kind: String, val callbackId: String, val description: String?) {
        fun card() = Card(
            title = name,
            subtitle = kind,
            body = description ?: "No description.",
            subtext = "Callback id: $callbackId"
        )
    }

    private fun commands(about: JsonObject) = about.array("slash_commands").orEmpty()
        .filterIsInstance<JsonObject>()
        .mapNotNull {
            Command(
                it.string("name") ?: return@mapNotNull null,
                it.string("usage_hint"),
                it.string("description")
            )
        }
        .sortedBy { it.name }

    private fun shortcuts(about: JsonObject) = about.obj("shortcuts")?.values.orEmpty()
        .flatMap { (it as? JsonArray).orEmpty() }
        .filterIsInstance<JsonObject>()
        .map {
            Shortcut(
                it.string("name") ?: "Unnamed",
                if (it.string("type") == "message_action") "Message shortcut" else "Global shortcut",
                it.string("callback_id").orEmpty(),
                it.string("description"),
            )
        }
        .sortedBy { it.name }

    private fun mcpServers(about: JsonObject) = about.array("mcp_servers").orEmpty().mapNotNull {
        when (it) {
            is JsonObject -> it.string("name") ?: it.string("url") ?: it.string("id")
            is JsonPrimitive -> it.contentOrNull
            else -> null
        }
    }

    private fun categories(about: JsonObject): List<String> = about.array("categories").orEmpty()
        .mapNotNull { (it as? JsonObject)?.string("name") }

    // the Marketplace security and compliance questionnaire, about 45 questions with Slack's internal keys
    private fun securityTable(about: JsonObject): AppInfo.Item.Table? {
        val answers = about.obj("security_compliance")?.entries.orEmpty().mapNotNull { (key, value) ->
            val answer = when (value) {
                is JsonPrimitive -> value.contentOrNull?.takeIf { it.isNotBlank() }
                is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ")
                    .ifBlank { null }

                else -> null
            } ?: return@mapNotNull null
            listOf(TableCell(question(key)), TableCell(answer))
        }
        if (answers.isEmpty()) return null
        return AppInfo.Item.Table("Security and compliance questionnaire", listOf("Question", "Answer"), answers)
    }

    private fun question(key: String) = humanize(
        key.removePrefix("security_").removePrefix("cert_comply_").removePrefix("company_")
            .replace("hipaa", "HIPAA").replace("sso", "SSO").replace("url", "URL").replace("gdpr", "GDPR")
    )
}