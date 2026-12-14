package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.*

@BlockKitDsl
class RichTextBuilder {
    internal val elements = mutableListOf<JsonObject>()

    fun paragraph(build: RichTextElementsBuilder.() -> Unit) {
        elements += buildJsonObject {
            put("type", "rich_text_section")
            put("elements", JsonArray(RichTextElementsBuilder().apply(build).elements))
        }
    }

    fun quote(build: RichTextElementsBuilder.() -> Unit) {
        elements += buildJsonObject {
            put("type", "rich_text_quote")
            put("elements", JsonArray(RichTextElementsBuilder().apply(build).elements))
        }
    }

    fun code(text: String) {
        elements += buildJsonObject {
            put("type", "rich_text_preformatted")
            putJsonArray("elements") { addJsonObject { put("type", "text"); put("text", text) } }
        }
    }

    fun bulletList(vararg items: RichTextElementsBuilder.() -> Unit) = list("bullet", items.toList())

    fun bulletList(items: List<RichTextElementsBuilder.() -> Unit>) = list("bullet", items)

    fun orderedList(vararg items: RichTextElementsBuilder.() -> Unit) = list("ordered", items.toList())

    private fun list(style: String, items: List<RichTextElementsBuilder.() -> Unit>) {
        elements += buildJsonObject {
            put("type", "rich_text_list")
            put("style", style)
            putJsonArray("elements") {
                items.forEach { item ->
                    addJsonObject {
                        put("type", "rich_text_section")
                        put("elements", JsonArray(RichTextElementsBuilder().apply(item).elements))
                    }
                }
            }
        }
    }
}