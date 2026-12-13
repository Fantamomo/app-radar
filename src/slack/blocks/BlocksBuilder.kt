package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@BlockKitDsl
class BlocksBuilder {
    private val blocks = mutableListOf<JsonObject>()

    val size: Int get() = blocks.size

    fun add(block: JsonObject) {
        blocks += block
    }

    fun header(text: String, blockId: String? = null) = add(buildJsonObject {
        put("type", "header")
        blockId?.let { put("block_id", it) }
        put("text", plainText(text, BlockKitLimits.HEADER_TEXT))
    })

    fun divider() = add(buildJsonObject { put("type", "divider") })

    fun section(text: String? = null, blockId: String? = null, build: SectionBuilder.() -> Unit = {}) =
        add(SectionBuilder(text, blockId).apply(build).build())

    fun context(blockId: String? = null, build: ContextBuilder.() -> Unit) =
        add(ContextBuilder(blockId).apply(build).build())

    fun actions(blockId: String? = null, build: ActionsBuilder.() -> Unit) {
        val elements = ActionsBuilder().apply(build).elements
        if (elements.isEmpty()) return
        add(buildJsonObject {
            put("type", "actions")
            blockId?.let { put("block_id", it) }
            put("elements", JsonArray(elements.take(BlockKitLimits.ACTION_ELEMENTS)))
        })
    }

    fun image(url: String, altText: String, title: String? = null) = add(buildJsonObject {
        put("type", "image")
        put("image_url", url)
        put("alt_text", altText.ifEmpty { "image" }.truncate(BlockKitLimits.ALT_TEXT))
        title?.let { put("title", plainText(it, 2000)) }
    })

    fun richText(blockId: String? = null, build: RichTextBuilder.() -> Unit) = add(buildJsonObject {
        put("type", "rich_text")
        blockId?.let { put("block_id", it) }
        put("elements", JsonArray(RichTextBuilder().apply(build).elements))
    })

    /** Never more blocks than Slack accepts: the last one becomes a note that something was left out. */
    fun build(): JsonArray {
        if (blocks.size <= BlockKitLimits.MAX_BLOCKS) return JsonArray(blocks)
        val kept = blocks.take(BlockKitLimits.MAX_BLOCKS - 1)
        val leftOut = blocks.size - kept.size
        val note = ContextBuilder(null).apply { text("_${leftOut} more blocks were left out._") }.build()
        return JsonArray(kept + note)
    }
}