package com.fantamomo.slack.radar.slack.blocks

/** Slack's limits, see https://docs.slack.dev/reference/block-kit/blocks */
object BlockKitLimits {
    const val MAX_BLOCKS = 50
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
}