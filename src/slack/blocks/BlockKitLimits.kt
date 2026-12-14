package com.fantamomo.slack.radar.slack.blocks

/** Slack's limits, see https://docs.slack.dev/reference/block-kit/blocks */
object BlockKitLimits {
    const val MAX_BLOCKS = 50
    const val MAX_VIEW_BLOCKS = 100
    const val HEADER_TEXT = 150
    const val SECTION_TEXT = 3000
    const val SECTION_FIELDS = 10
    const val FIELD_TEXT = 2000
    const val CONTEXT_ELEMENTS = 10
    const val BUTTON_TEXT = 75
    const val BUTTON_VALUE = 2000
    const val ACTION_ELEMENTS = 25
    const val ALT_TEXT = 2000
    const val NOTIFICATION_TEXT = 3000

    // the blocks added in 2026, see https://docs.slack.dev/reference/block-kit/blocks
    const val CONTAINER_CHILDREN = 10
    const val CONTAINER_TITLE = 150
    const val CHARTS_PER_MESSAGE = 2
    const val CHART_TITLE = 50
    const val CHART_LABEL = 20
    const val CHART_SERIES = 12
    const val CHART_POINTS = 20
    const val CARDS_PER_CAROUSEL = 10
    const val CARD_TITLE = 150
    const val CARD_BODY = 200
    const val CARD_BUTTONS = 3
    const val ALERT_TEXT = 200
    const val TABLE_ROWS = 100
    const val TABLE_COLUMNS = 20
    const val TABLE_CHARS = 10_000
    const val DATA_TABLE_ROWS = 201
    const val DATA_TABLE_CHARS = 20_000
    const val DATA_TABLE_PAGE_SIZE = 100
}