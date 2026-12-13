package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@BlockKitDsl
class SectionBuilder(private val text: String?, private val blockId: String?) {
    private val fields = mutableListOf<JsonObject>()

    var accessory: JsonObject? = null

    fun field(text: String) {
        fields += mrkdwn(text, BlockKitLimits.FIELD_TEXT)
    }

    /** A bold label above its value. */
    fun field(label: String, value: String) = field("*${label.escapeMrkdwn()}*\n${value.escapeMrkdwn()}")

    internal fun build(): JsonObject {
        require(text != null || fields.isNotEmpty()) { "A section needs a text or fields" }
        return buildJsonObject {
            put("type", "section")
            blockId?.let { put("block_id", it) }
            text?.let { put("text", mrkdwn(it, BlockKitLimits.SECTION_TEXT)) }
            if (fields.isNotEmpty()) put("fields", JsonArray(fields.take(BlockKitLimits.SECTION_FIELDS)))
            accessory?.let { put("accessory", it) }
        }
    }
}