package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.*

@BlockKitDsl
class ActionsBuilder {
    internal val elements = mutableListOf<JsonObject>()

    fun element(element: JsonObject) {
        elements += element
    }

    fun button(
        text: String,
        actionId: String? = null,
        value: String? = null,
        url: String? = null,
        style: ButtonStyle = ButtonStyle.DEFAULT,
        confirm: JsonObject? = null,
    ) {
        val button = com.fantamomo.slack.radar.slack.blocks.button(text, actionId, value, url, style)
        elements += if (confirm != null) button.withConfirm(confirm) else button
    }

    fun overflow(actionId: String, options: List<OverflowOption>) {
        if (options.isEmpty()) return
        elements += buildJsonObject {
            put("type", "overflow")
            put("action_id", actionId)
            putJsonArray("options") {
                options.take(5).forEach { (val text, val value, val url) ->
                    addJsonObject {
                        put("text", plainText(text, 75))
                        put("value", value.truncate(150))
                        url?.let { put("url", it) }
                    }
                }
            }
        }
    }

    data class OverflowOption(val text: String, val value: String, val url: String? = null)
}

