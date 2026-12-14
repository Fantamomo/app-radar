package com.fantamomo.slack.radar.slack.blocks

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

fun blocks(maxBlocks: Int = BlockKitLimits.MAX_BLOCKS, build: BlocksBuilder.() -> Unit): JsonArray =
    BlocksBuilder(maxBlocks).apply(build).build()

fun message(text: String, build: BlocksBuilder.() -> Unit): SlackMessage =
    SlackMessage(text.truncate(BlockKitLimits.NOTIFICATION_TEXT), blocks(build = build))

/** Escapes `&`, `<` and `>` so user text can be put into mrkdwn without becoming a link or mention. */
fun String.escapeMrkdwn(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/** Cuts the text to [max] characters, ending with "..." if something was cut. */
fun String.truncate(max: Int): String = if (length <= max) this else take((max - 3).coerceAtLeast(0)) + "..."

/** `<!date^...>`: shown in the reader's own time zone. */
fun slackDate(epochSeconds: Long, format: String = "{date_short_pretty} at {time}", fallback: String = "a moment ago") =
    "<!date^$epochSeconds^$format|$fallback>"

fun plainText(text: String, max: Int = Int.MAX_VALUE, emoji: Boolean = true) = buildJsonObject {
    put("type", "plain_text")
    put("text", text.ifEmpty { " " }.truncate(max))
    put("emoji", emoji)
}

fun mrkdwn(text: String, max: Int = Int.MAX_VALUE) = buildJsonObject {
    put("type", "mrkdwn")
    put("text", text.ifEmpty { " " }.truncate(max))
}

fun imageElement(url: String, altText: String) = buildJsonObject {
    put("type", "image")
    put("image_url", url)
    put("alt_text", altText.ifEmpty { "image" }.truncate(BlockKitLimits.ALT_TEXT))
}

fun button(
    text: String,
    actionId: String? = null,
    value: String? = null,
    url: String? = null,
    style: ButtonStyle = ButtonStyle.DEFAULT,
    accessibilityLabel: String? = null,
) = buildJsonObject {
    put("type", "button")
    put("text", plainText(text, BlockKitLimits.BUTTON_TEXT))
    put("action_id", actionId ?: "url_${url.hashCode().toUInt()}")
    value?.let { put("value", it.truncate(BlockKitLimits.BUTTON_VALUE)) }
    url?.let { put("url", it) }
    style.value?.let { put("style", it) }
    accessibilityLabel?.let { put("accessibility_label", it.truncate(75)) }
}

/** A confirmation dialog for a button. */
fun confirm(title: String, text: String, confirm: String, deny: String = "Cancel") = buildJsonObject {
    put("title", plainText(title, 100))
    put("text", plainText(text, 300))
    put("confirm", plainText(confirm, 30))
    put("deny", plainText(deny, 30))
}

fun JsonObject.withConfirm(dialog: JsonObject) = JsonObject(this + ("confirm" to dialog))