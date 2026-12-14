package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.slack.SlackClientApi.Session.ENTERPRISE
import com.fantamomo.slack.radar.slack.SlackClientApi.Session.WORKSPACE
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

object SlackClientApi {
    private val logger: Logger = LoggerFactory.getLogger(SlackClientApi::class.java)

    private const val MAX_RETRIES = 3
    private val KNOWN_SWITCH_ERRORS = mapOf(
        "team_is_restricted" to ENTERPRISE,
        "enterprise_is_restricted" to WORKSPACE,
        "not_an_enterprise" to ENTERPRISE
    )
    private val workingMethods: MutableMap<String, Pair<Session, AtomicInteger>> = mutableMapOf()

    enum class Session {
        ENTERPRISE,
        WORKSPACE
    }

    val isAvailable: Boolean
        get() = App.config.SLACK_CLIENT_COOKIE != null &&
                (App.config.SLACK_CLIENT_ENTERPRISE_TOKEN != null || App.config.SLACK_CLIENT_WORKSPACE_TOKEN != null)

    private fun token(session: Session): String? = when (session) {
        ENTERPRISE -> App.config.SLACK_CLIENT_ENTERPRISE_TOKEN
        WORKSPACE -> App.config.SLACK_CLIENT_WORKSPACE_TOKEN
    }

    suspend fun call(
        method: String,
        params: Map<String, String?> = emptyMap(),
        preferredSession: Session? = null
    ): JsonObject {
        val session = preferredSession?.takeIf { token(it) != null }
            ?: workingMethods[method]?.first
            ?: Session.entries.first { token(it) != null }
        val response = send(method, params, session)
        if (response["ok"]?.jsonPrimitive?.booleanOrNull == true) {
            (val first, val second) = workingMethods.computeIfAbsent(method) { session to AtomicInteger(0) }
            if (first != session) {
                if (second.addAndGet(-5) < 0) {
                    workingMethods[method] = (session to AtomicInteger(0))
                }
            } else {
                second.addAndGet(1)
            }
            return response
        }
        val error = response.string("error")
        val newSession = KNOWN_SWITCH_ERRORS[error]
        if (newSession != null && newSession != session && token(newSession) != null) {
            val newResponse = send(method, params, newSession)
            if (newResponse["ok"]?.jsonPrimitive?.booleanOrNull == true) {
                (val first, val second) = workingMethods.computeIfAbsent(method) { session to AtomicInteger(0) }
                if (first == session) {
                    if (second.addAndGet(-5) < 0) {
                        workingMethods[method] = (newSession to AtomicInteger(0))
                    }
                } else {
                    second.addAndGet(1)
                }
                return newResponse
            }
            val newError = newResponse.string("error")
            throw IllegalStateException("Failed to call $method: $newError")
        }
        throw IllegalStateException("Failed to call $method: $error")
    }

    suspend fun callOrNull(
        method: String,
        params: Map<String, String?> = emptyMap(),
        preferredSession: Session? = null
    ): JsonObject? {
        return try {
            call(method, params, preferredSession)
        } catch (e: Exception) {
            if (e is CancellationException) currentCoroutineContext().ensureActive()
            logger.error("Failed to call $method: $e")
            null
        }
    }

    private suspend fun send(
        method: String,
        params: Map<String, String?> = emptyMap(),
        session: Session
    ): JsonObject {
        val token = token(session) ?: throw IllegalStateException("No token found for session $session")
        for (attempt in 0..<MAX_RETRIES) {
            try {
                val response = SharedData.client.get("https://slack.com/api/$method") {
                    parameter("token", token)
                    for ((key, value) in params) {
                        parameter(key, value)
                    }

                    header(HttpHeaders.Cookie, "d=${App.config.SLACK_CLIENT_COOKIE}")
                }
                val bodyAsText = response.bodyAsText()
                val jsonObject = SharedData.json.parseToJsonElement(bodyAsText).jsonObject
                if (jsonObject["ok"]?.jsonPrimitive?.boolean == false) {
                    val error = jsonObject.string("error")
                    if (error in KNOWN_SWITCH_ERRORS) return jsonObject
                    if (error != "ratelimited") {
                        logger.error("Error calling Slack API method $method: $error")
                    } else {
                        val awaitTime =
                            (response.headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: (5L * attempt + 1)).seconds
                        logger.warn("Hit rate limit on $method, waiting $awaitTime seconds")
                        delay(awaitTime)
                    }
                    continue
                }
                return jsonObject
            } catch (e: Exception) {
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                logger.error("Error calling Slack API method $method", e)
            }
        }
        throw IllegalArgumentException("Failed to call Slack API method $method, after $MAX_RETRIES attempts")
    }
}