package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.*

@BlockKitDsl
class BlocksBuilder(private val maxBlocks: Int = BlockKitLimits.MAX_BLOCKS) {
    private val blocks = mutableListOf<JsonObject>()
    private var charts = 0

    val size: Int get() = blocks.size

    fun add(block: JsonObject) {
        blocks += block
    }

    fun addAll(blocks: JsonArray) {
        blocks.forEach { this.blocks += it.jsonObject }
    }

    /**
     * A one line text input. With [dispatchOnEnter] pressing enter sends a `block_actions` with [actionId]
     * right away (the only way an input works outside of a modal, e.g. in the Home tab).
     */
    fun textInput(
        label: String,
        actionId: String,
        blockId: String? = null,
        placeholder: String? = null,
        initialValue: String? = null,
        hint: String? = null,
        dispatchOnEnter: Boolean = false,
    ) = add(buildJsonObject {
        put("type", "input")
        blockId?.let { put("block_id", it) }
        put("label", plainText(label, 2000))
        hint?.let { put("hint", plainText(it, 2000)) }
        if (dispatchOnEnter) put("dispatch_action", true)
        putJsonObject("element") {
            put("type", "plain_text_input")
            put("action_id", actionId)
            placeholder?.let { put("placeholder", plainText(it, 150)) }
            initialValue?.takeIf { it.isNotEmpty() }?.let { put("initial_value", it) }
            if (dispatchOnEnter) {
                putJsonObject("dispatch_action_config") {
                    putJsonArray("trigger_actions_on") { add("on_enter_pressed") }
                }
            }
        }
    })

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

    /** A chart; Slack allows only [BlockKitLimits.CHARTS_PER_MESSAGE] per message, later ones are left out. */
    fun chart(
        title: String,
        type: ChartType,
        categories: List<String>,
        series: List<ChartSeries>,
        xLabel: String? = null,
        yLabel: String? = null,
        blockId: String? = null,
    ): Boolean {
        if (charts >= BlockKitLimits.CHARTS_PER_MESSAGE || categories.isEmpty() || series.isEmpty()) return false
        charts++
        add(chartBlock(title, type, categories, series, xLabel, yLabel, blockId))
        return true
    }

    val chartsLeft: Int get() = BlockKitLimits.CHARTS_PER_MESSAGE - charts

    fun dataTable(caption: String, header: List<String>, rows: List<List<TableCell>>, pageSize: Int = 10, blockId: String? = null) {
        if (rows.isEmpty()) return
        add(dataTableBlock(caption, header, rows, pageSize, blockId))
    }

    fun table(header: List<String>, rows: List<List<TableCell>>, blockId: String? = null) {
        if (rows.isEmpty()) return
        add(tableBlock(header, rows, blockId = blockId))
    }

    fun carousel(cards: List<Card>, blockId: String? = null) {
        if (cards.isEmpty()) return
        add(carouselBlock(cards, blockId))
    }

    fun alert(text: String, level: AlertLevel = AlertLevel.DEFAULT, blockId: String? = null) =
        add(alertBlock(text, level, blockId = blockId))

    /**
     * A titled box around up to 10 [children]. Only the block types in [CONTAINER_CHILD_TYPES] may be inside,
     * anything else (charts, data tables, carousels) is put right after the box.
     */
    fun container(
        title: String,
        subtitle: String? = null,
        collapsible: Boolean = false,
        collapsed: Boolean = false,
        width: ContainerWidth = ContainerWidth.STANDARD,
        blockId: String? = null,
        build: BlocksBuilder.() -> Unit,
    ) {
        val inner = BlocksBuilder(Int.MAX_VALUE).also { it.charts = charts }.apply(build)
        charts = inner.charts
        val (inside, outside) = inner.blocks.partition { it["type"]?.jsonPrimitive?.content in CONTAINER_CHILD_TYPES }
        if (inside.isEmpty()) {
            header(title, blockId)
        } else {
            val children = if (inside.size <= BlockKitLimits.CONTAINER_CHILDREN) inside else
                inside.take(BlockKitLimits.CONTAINER_CHILDREN - 1) +
                    ContextBuilder(null).apply { text("${inside.size - BlockKitLimits.CONTAINER_CHILDREN + 1} more entries were left out.") }.build()
            add(containerBlock(title, children, subtitle, collapsible, collapsed, width, blockId))
        }
        outside.forEach(::add)
    }

    /** Never more blocks than Slack accepts: the last one becomes a note that something was left out. */
    fun build(): JsonArray {
        if (blocks.size <= maxBlocks) return JsonArray(blocks)
        val kept = blocks.take(maxBlocks - 1)
        val leftOut = blocks.size - kept.size
        val note = ContextBuilder(null).apply { text("_${leftOut} more blocks were left out._") }.build()
        return JsonArray(kept + note)
    }
}