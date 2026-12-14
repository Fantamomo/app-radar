package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.*

object BlockKitCompat {

    private val NEW_TYPES = setOf("container", "data_visualization", "data_table", "table", "carousel", "card", "alert")

    fun usesNewBlocks(blocks: JsonArray): Boolean = blocks.any { block ->
        val obj = block.jsonObject
        obj.type in NEW_TYPES || obj.toString().contains("\"type\":\"tag\"")
    }

    fun downgrade(blocks: JsonArray, maxBlocks: Int = BlockKitLimits.MAX_BLOCKS): JsonArray =
        JsonArray(blocks.flatMap { downgrade(it.jsonObject) }.take(maxBlocks))

    private fun downgrade(block: JsonObject): List<JsonObject> = when (block.type) {
        "container" -> buildList {
            val title = block["title"]?.jsonObject?.string("text")
            if (title != null) add(section("*${title.escapeMrkdwn()}*"))
            block["child_blocks"]?.jsonArray.orEmpty().forEach { addAll(downgrade(it.jsonObject)) }
        }

        "data_visualization" -> emptyList()

        "data_table", "table" -> listOfNotNull(tableAsText(block))
        "carousel" -> block["elements"]?.jsonArray.orEmpty().flatMap { downgrade(it.jsonObject) }
        "card" -> listOfNotNull(card(block), block["actions"]?.jsonArray?.takeIf { it.isNotEmpty() }?.let { buttons ->
            buildJsonObject {
                put("type", "actions")
                put("elements", buttons)
            }
        })
        "alert" -> listOf(context(block["text"]?.jsonObject?.string("text").orEmpty()))
        "rich_text" -> listOf(withoutTags(block))
        else -> listOf(block)
    }

    private fun withoutTags(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.map(::withoutTags))
        is JsonObject -> if (element.type == "tag") buildJsonObject {
            put("type", "text")
            put("text", "[${element.string("text").orEmpty()}]")
            putJsonObject("style") { put("bold", true) }
        } else JsonObject(element.mapValues { withoutTags(it.value) })

        else -> element
    }

    private fun withoutTags(block: JsonObject) = withoutTags(block as JsonElement).jsonObject

    private fun tableAsText(block: JsonObject): JsonObject? {
        val rows = block["rows"]?.jsonArray?.map { row -> row.jsonArray.map { cellText(it.jsonObject) } } ?: return null
        if (rows.isEmpty()) return null
        val caption = block.string("caption")?.let { "*${it.escapeMrkdwn()}*\n" }.orEmpty()
        val text = rows.drop(1).joinToString("\n") { row ->
            row.mapIndexed { index, cell ->
                val label = rows.first().getOrNull(index)
                if (index == 0) "*${cell.escapeMrkdwn()}*" else "${label?.escapeMrkdwn() ?: ""}: ${cell.escapeMrkdwn()}"
            }.joinToString("  |  ")
        }
        return section(caption + text)
    }

    private fun cellText(cell: JsonObject): String = when (cell.type) {
        "raw_text", "raw_number" -> cell.string("text") ?: cell["value"]?.jsonPrimitive?.contentOrNull.orEmpty()
        "action_cell" -> cell["fallback"]?.jsonObject?.let(::cellText).orEmpty()
        else -> cell.toString().let { Regex("\"text\":\"([^\"]*)\"").findAll(it).joinToString("") { m -> m.groupValues[1] } }
    }

    private fun card(card: JsonObject): JsonObject {
        fun part(key: String) = card[key]?.jsonObject?.let { t ->
            val text = t.string("text").orEmpty()
            if (t.string("type") == "mrkdwn") text else text.escapeMrkdwn()
        }
        val text = listOfNotNull(part("title")?.let { "*$it*" }, part("subtitle"), part("body"), part("subtext")?.let { "_${it}_" })
            .joinToString("\n")
        return buildJsonObject {
            put("type", "section")
            put("text", mrkdwn(text, BlockKitLimits.SECTION_TEXT))
            card["icon"]?.let { put("accessory", it) }
        }
    }

    private fun section(text: String) = buildJsonObject {
        put("type", "section")
        put("text", mrkdwn(text, BlockKitLimits.SECTION_TEXT))
    }

    private fun context(text: String) = ContextBuilder(null).apply { text(text) }.build()

    private val JsonObject.type get() = this["type"]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull
}
