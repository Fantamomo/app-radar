package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@BlockKitDsl
class ContextBuilder(private val blockId: String?) {
    private val elements = mutableListOf<JsonObject>()

    fun text(text: String) {
        elements += mrkdwn(text, 3000)
    }

    fun image(url: String, altText: String) {
        elements += imageElement(url, altText)
    }

    internal fun build() = buildJsonObject {
        put("type", "context")
        blockId?.let { put("block_id", it) }
        put("elements", JsonArray(elements.ifEmpty { listOf(mrkdwn(" ")) }.take(BlockKitLimits.CONTEXT_ELEMENTS)))
    }
}