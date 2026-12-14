package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.slack.blocks.slackDate
import kotlinx.serialization.json.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

internal val PROFILE_TTL = 2.hours
internal val DETAILS_TTL = 4.hours

internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
internal fun JsonObject.array(name: String): JsonArray? = this[name] as? JsonArray
internal fun JsonObject.prim(name: String): JsonPrimitive? = this[name] as? JsonPrimitive
internal fun JsonObject.flag(name: String): Boolean = (this[name] as? JsonPrimitive)?.booleanOrNull == true
internal fun JsonObject.strings(key: String) = array(key).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

internal fun number(value: Number) = "%,d".format(value.toLong())

internal fun yesNo(value: Boolean) = if (value) "Yes" else "No"

internal fun date(epochSeconds: Long, format: String = "{date_short_pretty}") =
    slackDate(epochSeconds, format, Instant.fromEpochSeconds(epochSeconds).toString().substringBefore('T'))

internal fun date(instant: Instant, format: String = "{date_short_pretty}") = date(instant.epochSeconds, format)

internal fun humanize(value: String) = value.replace('_', ' ').replaceFirstChar { it.uppercase() }

internal fun JsonObject.text(name: String): String? = prim(name)?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun JsonObject.long(name: String): Long? = prim(name)?.let { it.longOrNull ?: it.contentOrNull?.trim()?.toLongOrNull() }

internal fun factList(values: Collection<String>): JsonArray = JsonArray(values.sorted().map(::JsonPrimitive))
