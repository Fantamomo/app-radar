package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.slack.blocks.BlockKitCompat
import com.fantamomo.slack.radar.slack.blocks.BlockKitLimits
import com.fantamomo.slack.radar.slack.blocks.SlackMessage
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory

class SlackApiException(val method: String, val error: String?) : Exception("Slack $method failed: $error")

object SlackApi {
    private val logger = LoggerFactory.getLogger(SlackApi::class.java)

    private val utf8Json = ContentType.Application.Json.withParameter("charset", "utf-8")

    suspend fun call(method: String, body: JsonObject): JsonObject {
        val response = SharedData.client.post("https://slack.com/api/$method") {
            bearerAuth(App.config.SLACK_BOT_TOKEN)
            setBody(TextContent(body.toString(), utf8Json))
        }
        val json = SharedData.json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (json["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            throw SlackApiException(method, json.string("error"))
        }
        json["response_metadata"]?.jsonObject?.get("warnings")?.let { logger.warn("Slack {} warnings: {}", method, it) }
        return json
    }

    suspend fun read(method: String, params: Map<String, String?>): JsonObject? {
        val response = SharedData.client.get("https://slack.com/api/$method") {
            bearerAuth(App.config.SLACK_BOT_TOKEN)
            params.forEach { (key, value) -> if (value != null) parameter(key, value) }
        }
        val json = SharedData.json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (json["ok"]?.jsonPrimitive?.booleanOrNull == true) return json
        logger.info("Slack {} failed ({}): {}", method, params, json.string("error"))
        return null
    }

    suspend fun postMessage(channel: String, message: SlackMessage, threadTs: String? = null): String =
        withCompat(message.blocks) { blocks ->
            call("chat.postMessage", buildJsonObject {
                put("channel", channel)
                threadTs?.let { put("thread_ts", it) }
                putMessage(message.copy(blocks = blocks))
            }).string("ts")!!
        }

    suspend fun updateMessage(channel: String, ts: String, message: SlackMessage) = withCompat(message.blocks) { blocks ->
        call("chat.update", buildJsonObject {
            put("channel", channel)
            put("ts", ts)
            putMessage(message.copy(blocks = blocks))
        })
        Unit
    }

    suspend fun publishHome(userId: String, blocks: JsonArray) = withCompat(blocks, BlockKitLimits.MAX_VIEW_BLOCKS) { compatible ->
        call("views.publish", buildJsonObject {
            put("user_id", userId)
            putJsonObject("view") {
                put("type", "home")
                put("callback_id", "radar_home")
                put("blocks", compatible)
            }
        })
        Unit
    }

    private suspend fun <T> withCompat(
        blocks: JsonArray,
        maxBlocks: Int = BlockKitLimits.MAX_BLOCKS,
        send: suspend (JsonArray) -> T,
    ): T =
        try {
            send(blocks)
        } catch (e: SlackApiException) {
            if (!e.isInvalidBlocks() || !BlockKitCompat.usesNewBlocks(blocks)) throw e
            logger.warn("Slack refused the blocks ({}), sending the classic version: {}", e.error, blocks)
            send(BlockKitCompat.downgrade(blocks, maxBlocks))
        }

    private fun SlackApiException.isInvalidBlocks() = error?.contains("invalid_blocks") == true

    suspend fun respond(
        responseUrl: String,
        message: SlackMessage,
        ephemeral: Boolean = true,
        replaceOriginal: Boolean = false,
        deleteOriginal: Boolean = false,
    ) = withCompat(message.blocks) { blocks ->
        val response = SharedData.client.post(responseUrl) {
            setBody(TextContent(buildJsonObject {
                put("response_type", if (ephemeral) "ephemeral" else "in_channel")
                if (replaceOriginal) put("replace_original", true)
                if (deleteOriginal) put("delete_original", true)
                putMessage(message.copy(blocks = blocks))
            }.toString(), utf8Json))
        }
        val body = response.bodyAsText()
        val error = runCatching { SharedData.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?.takeIf { it["ok"]?.jsonPrimitive?.booleanOrNull == false }?.string("error")
        if (!response.status.isSuccess() || error != null) {
            throw SlackApiException("response_url", error ?: "${response.status}: $body")
        }
    }

    private fun JsonObjectBuilder.putMessage(message: SlackMessage) {
        put("text", message.text)
        put("blocks", message.blocks)
        // links would otherwise unfurl into big previews
        put("unfurl_links", false)
        put("unfurl_media", false)
    }

    private val botUserIdLock = Mutex()
    private var cachedBotUserId: String? = null

    suspend fun botUserId(): String {
        cachedBotUserId?.let { return it }
        return botUserIdLock.withLock {
            cachedBotUserId
                ?: (runCatching { SharedData.botUserId }.getOrNull()
                ?: call("auth.test", JsonObject(emptyMap())).string("user_id")!!)
                .also { cachedBotUserId = it }
        }
    }
}
