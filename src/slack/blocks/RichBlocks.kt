package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.*

enum class TagColor(val value: String) {
    GRAY("gray"),
    BROWN("brown"),
    PURPLE("purple"),
    INDIGO("indigo"),
    BLUE("blue"),
    GREEN("green"),
    YELLOW("yellow"),
    ORANGE("orange"),
    RED("red"),
}

enum class AlertLevel(val value: String) {
    DEFAULT("default"),
    INFO("info"),
    WARNING("warning"),
    ERROR("error"),
    SUCCESS("success"),
}

enum class ChartType(val value: String) { LINE("line"), BAR("bar"), AREA("area"), PIE("pie") }

enum class ContainerWidth(val value: String) { NARROW("narrow"), STANDARD("standard"), WIDE("wide"), FULL("full") }

data class TableCell(val text: String, val number: Double? = null) {
    companion object {
        fun of(value: Number) = TableCell("%,d".format(value.toLong()), value.toDouble())
    }
}

data class ChartSeries(val name: String, val values: List<Double>)

data class Card(
    val title: String? = null,
    val subtitle: String? = null,
    val body: String? = null,
    val subtext: String? = null,
    val iconUrl: String? = null,
    val buttons: List<JsonObject> = emptyList(),
    val mrkdwn: Boolean = false,
)

private fun text(value: String, max: Int, mrkdwn: Boolean) = if (mrkdwn) mrkdwn(value, max) else plainText(value, max)

private fun cellJson(cell: TableCell, maxChars: Int) = buildJsonObject {
    val shown = cell.text.ifEmpty { "-" }.truncate(maxChars)
    if (cell.number != null) {
        put("type", "raw_number")
        put("value", cell.number)
        put("text", shown)
    } else {
        put("type", "raw_text")
        put("text", shown)
    }
}

private fun fitRows(header: List<String>, rows: List<List<TableCell>>, maxRows: Int): Pair<List<String>, List<List<TableCell>>> {
    val columns = header.size.coerceIn(1, BlockKitLimits.TABLE_COLUMNS)
    val kept = rows.take(maxRows - 1).map { row -> List(columns) { row.getOrNull(it) ?: TableCell("-") } }
    return header.take(columns) to kept
}

private fun cellBudget(columns: Int, rows: Int, maxChars: Int) = (maxChars / ((rows + 1) * columns).coerceAtLeast(1)).coerceIn(8, 300)

fun tableBlock(header: List<String>, rows: List<List<TableCell>>, rightAlignNumbers: Boolean = true, blockId: String? = null): JsonObject {
    val [head, body] = fitRows(header, rows, BlockKitLimits.TABLE_ROWS)
    val budget = cellBudget(head.size, body.size, BlockKitLimits.TABLE_CHARS / 2)
    return buildJsonObject {
        put("type", "table")
        blockId?.let { put("block_id", it) }
        if (rightAlignNumbers) {
            putJsonArray("column_settings") {
                head.indices.forEach { column ->
                    val numeric = body.isNotEmpty() && body.all { it[column].number != null }
                    addJsonObject {
                        put("align", if (numeric) "right" else "left")
                        put("is_wrapped", !numeric)
                    }
                }
            }
        }
        putJsonArray("rows") {
            add(JsonArray(head.map { cellJson(TableCell(it), budget) }))
            body.forEach { row -> add(JsonArray(row.map { cellJson(it, budget) })) }
        }
    }
}

fun dataTableBlock(caption: String, header: List<String>, rows: List<List<TableCell>>, pageSize: Int = 10, blockId: String? = null): JsonObject {
    val [head, body] = fitRows(header, rows, BlockKitLimits.DATA_TABLE_ROWS)
    val budget = cellBudget(head.size, body.size, BlockKitLimits.DATA_TABLE_CHARS / 2)
    return buildJsonObject {
        put("type", "data_table")
        blockId?.let { put("block_id", it) }
        put("caption", caption.ifEmpty { "Table" }.truncate(200))
        put("page_size", pageSize.coerceIn(1, BlockKitLimits.DATA_TABLE_PAGE_SIZE))
        putJsonArray("rows") {
            add(JsonArray(head.map { cellJson(TableCell(it), budget) }))
            body.forEach { row -> add(JsonArray(row.map { cellJson(it, budget) })) }
        }
    }
}

fun chartBlock(
    title: String,
    type: ChartType,
    categories: List<String>,
    series: List<ChartSeries>,
    xLabel: String? = null,
    yLabel: String? = null,
    blockId: String? = null,
): JsonObject {
    val keep = categories.size.coerceAtMost(BlockKitLimits.CHART_POINTS)
    val labels = categories.takeLast(keep).map { it.truncate(BlockKitLimits.CHART_LABEL) }
    return buildJsonObject {
        put("type", "data_visualization")
        blockId?.let { put("block_id", it) }
        put("title", title.truncate(BlockKitLimits.CHART_TITLE))
        putJsonObject("chart") {
            put("type", type.value)
            if (type == ChartType.PIE) {
                val values = series.firstOrNull()?.values.orEmpty().takeLast(keep)
                putJsonArray("segments") {
                    labels.zip(values).filter { it.second > 0 }.take(BlockKitLimits.CHART_SERIES).forEach { (label, value) ->
                        addJsonObject { put("label", label); put("value", value) }
                    }
                }
                return@putJsonObject
            }
            putJsonArray("series") {
                series.take(BlockKitLimits.CHART_SERIES).forEach { s ->
                    addJsonObject {
                        put("name", s.name.truncate(BlockKitLimits.CHART_LABEL))
                        putJsonArray("data") {
                            labels.zip(s.values.takeLast(keep)).forEach { (label, value) ->
                                addJsonObject { put("label", label); put("value", value) }
                            }
                        }
                    }
                }
            }
            putJsonObject("axis_config") {
                put("categories", JsonArray(labels.map(::JsonPrimitive)))
                xLabel?.let { put("x_label", it.truncate(BlockKitLimits.CHART_TITLE)) }
                yLabel?.let { put("y_label", it.truncate(BlockKitLimits.CHART_TITLE)) }
            }
        }
    }
}

fun cardBlock(card: Card, blockId: String? = null) = buildJsonObject {
    put("type", "card")
    blockId?.let { put("block_id", it) }
    card.iconUrl?.let { put("icon", imageElement(it, card.title ?: "icon")) }
    // a card needs at least a title, a body, an image or buttons
    put("title", text(card.title ?: card.body ?: " ", BlockKitLimits.CARD_TITLE, card.mrkdwn))
    card.subtitle?.takeIf { it.isNotBlank() }?.let { put("subtitle", text(it, BlockKitLimits.CARD_TITLE, card.mrkdwn)) }
    card.body?.takeIf { it.isNotBlank() && card.title != null }?.let { put("body", text(it, BlockKitLimits.CARD_BODY, card.mrkdwn)) }
    card.subtext?.takeIf { it.isNotBlank() }?.let { put("subtext", text(it, BlockKitLimits.CARD_BODY, card.mrkdwn)) }
    if (card.buttons.isNotEmpty()) put("actions", JsonArray(card.buttons.take(BlockKitLimits.CARD_BUTTONS)))
}

fun carouselBlock(cards: List<Card>, blockId: String? = null) = buildJsonObject {
    put("type", "carousel")
    blockId?.let { put("block_id", it) }
    putJsonArray("elements") {
        cards.take(BlockKitLimits.CARDS_PER_CAROUSEL).forEachIndexed { index, card ->
            add(cardBlock(card, blockId?.let { "${it}_$index" }))
        }
    }
}

fun alertBlock(text: String, level: AlertLevel = AlertLevel.DEFAULT, mrkdwn: Boolean = true, blockId: String? = null) = buildJsonObject {
    put("type", "alert")
    blockId?.let { put("block_id", it) }
    put("level", level.value)
    put("text", text(text, BlockKitLimits.ALERT_TEXT, mrkdwn))
}

fun containerBlock(
    title: String,
    children: List<JsonObject>,
    subtitle: String? = null,
    collapsible: Boolean = false,
    collapsed: Boolean = false,
    width: ContainerWidth = ContainerWidth.STANDARD,
    blockId: String? = null,
) = buildJsonObject {
    put("type", "container")
    blockId?.let { put("block_id", it) }
    put("title", plainText(title, BlockKitLimits.CONTAINER_TITLE))
    subtitle?.let { put("subtitle", plainText(it, BlockKitLimits.CONTAINER_TITLE)) }
    if (width != ContainerWidth.STANDARD) put("width", width.value)
    if (collapsible) {
        put("is_collapsible", true)
        if (collapsed) put("default_collapsed", true)
    } else {
        put("has_header_divider", true)
    }
    put("child_blocks", JsonArray(children.take(BlockKitLimits.CONTAINER_CHILDREN)))
}

val CONTAINER_CHILD_TYPES = setOf(
    "actions", "context", "divider", "file", "header",
    "image", "input", "layout", "rich_text", "section", "table", "video",
)
