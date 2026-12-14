package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

@BlockKitDsl
class RichTextElementsBuilder {
    internal val elements = mutableListOf<JsonObject>()

    fun text(
        text: String,
        bold: Boolean = false,
        italic: Boolean = false,
        code: Boolean = false,
        strike: Boolean = false
    ) {
        elements += buildJsonObject {
            put("type", "text")
            put("text", text)
            if (bold || italic || code || strike) {
                putJsonObject("style") {
                    if (bold) put("bold", true)
                    if (italic) put("italic", true)
                    if (code) put("code", true)
                    if (strike) put("strike", true)
                }
            }
        }
    }

    fun link(url: String, text: String? = null) {
        elements += buildJsonObject {
            put("type", "link")
            put("url", url)
            text?.let { put("text", it) }
        }
    }

    fun user(userId: String) {
        elements += buildJsonObject {
            put("type", "user")
            put("user_id", userId)
        }
    }

    /** A colored pill. Slack only renders it inside a `rich_text` block. */
    fun tag(text: String, color: TagColor = TagColor.GRAY, bold: Boolean = false) {
        elements += buildJsonObject {
            put("type", "tag")
            put("text", text)
            put("color", color.value)
            if (bold) putJsonObject("style") { put("bold", true) }
        }
    }

    fun channel(channelId: String) {
        elements += buildJsonObject {
            put("type", "channel")
            put("channel_id", channelId)
        }
    }

    fun emoji(name: String) {
        elements += buildJsonObject {
            put("type", "emoji")
            put("name", name)
        }
    }
}