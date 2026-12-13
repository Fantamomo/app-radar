package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonArray

data class SlackMessage(val text: String, val blocks: JsonArray)