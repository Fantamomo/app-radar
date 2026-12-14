package com.fantamomo.slack.radar.manager

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppRequest
import com.fantamomo.slack.radar.slack.*
import com.fantamomo.slack.radar.slack.blocks.SlackMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory

/**
 * Every way to ask the bot about an app:
 *
 * | Where                                   | Answer                                   |
 * |-----------------------------------------|------------------------------------------|
 * | `/app-radar <app>` anywhere             | ephemeral, with a "Share in channel" button |
 * | DM to the bot                           | in the DM itself (not in a thread)        |
 * | top-level message in SLACK_MAIN_CHANNEL | in the message's thread                   |
 * | `@app-radar <app>` anywhere else        | in the thread (the existing one, if any)  |
 * | the search field in the Home tab        | in the Home tab (see [HomeManager])       |
 *
 * Mentions arrive twice (as `message` and as `app_mention`), so `message` ignores them outside of DMs.
 */
object SlackManager {

    private val logger = LoggerFactory.getLogger(SlackManager::class.java)

    fun register() {
        App.router.event("message") { handleMessage(it.event) }
        App.router.event("app_mention") { handleMention(it.event) }
        App.router.event("app_home_opened") { HomeManager.onOpened(it.event) }
        App.router.command(App.config.SLACK_COMMAND) { handleCommand(it.payload) }
        App.router.interaction("block_actions") { handleBlockActions(it.payload) }
    }

    private suspend fun handleMessage(event: JsonObject) {
        logger.debug("Handling message: {}", event)
        if (!isFromUser(event)) return
        val channel = event.string("channel") ?: return
        val ts = event.string("ts") ?: return
        val user = event.string("user")
        val text = event.string("text").orEmpty()
        val botMention = "<@${SlackApi.botUserId()}>"

        when {
            event.string("channel_type") == "im" -> {
                val threadId = event.string("thread_ts")
                answer(text, RequestContext(user), ReplyTarget.Conversation(channel, threadTs = threadId))
            }

            channel == App.config.SLACK_MAIN_CHANNEL -> {
                // replies in a thread are conversation; a mention there comes in as app_mention
                if (event.string("thread_ts") != null) return
                // app_mention answers this one
                if (botMention in text) return
                answer(text, RequestContext(user), ReplyTarget.Conversation(channel, threadTs = ts))
            }
        }
    }

    private suspend fun handleMention(event: JsonObject) {
        if (!isFromUser(event)) return
        val channel = event.string("channel") ?: return
        val ts = event.string("ts") ?: return
        val botMention = "<@${SlackApi.botUserId()}>"
        val query = event.string("text").orEmpty().replace(botMention, "")
        // keep a conversation in its existing thread, otherwise start one under the mention
        val threadTs = event.string("thread_ts") ?: ts
        answer(query, RequestContext(event.string("user")), ReplyTarget.Conversation(channel, threadTs))
    }

    private fun handleCommand(payload: JsonObject): JsonObject? {
        val responseUrl = payload.string("response_url") ?: return null
        val context = RequestContext(payload.string("user_id"), ephemeral = true)
        val target = ReplyTarget.ResponseUrl(responseUrl, ephemeral = true)
        val text = payload.string("text").orEmpty()
        App.scope.launch { answer(text, context, target) }
        return null
    }

    private fun handleBlockActions(payload: JsonObject): JsonObject? {
        val action = payload["actions"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val user = payload["user"]?.jsonObject?.string("id")
        val view = payload["view"]?.jsonObject
        if (view?.string("type") == "home") {
            HomeManager.onAction(user ?: return null, action, view)
            return null
        }
        val appId = action.string("value") ?: return null
        val container = payload["container"]?.jsonObject
        val ephemeral = container?.get("is_ephemeral")?.jsonPrimitive?.booleanOrNull == true
        val responseUrl = payload.string("response_url")
        val actionId = action.string("action_id").orEmpty()

        // the message the button is in is replaced by the answer
        fun replaceTarget(): ReplyTarget? = if (ephemeral) {
            // ephemeral messages can only be changed through their response_url
            responseUrl?.let { ReplyTarget.ResponseUrl(it, ephemeral = true, replaceFirst = true) }
        } else {
            val channel = container?.string("channel_id")
            val ts = container?.string("message_ts")
            if (channel != null && ts != null) ReplyTarget.Conversation(channel, ts = ts) else null
        }

        when {
            actionId == RadarMessages.ACTION_REFRESH -> {
                val target = replaceTarget() ?: return null
                App.scope.launch {
                    answer(appId, RequestContext(user, ephemeral, verb = "Refreshed", refresh = true), target, showLoading = false)
                }
            }

            actionId.startsWith(RadarMessages.ACTION_PICK) -> {
                val target = replaceTarget() ?: return null
                App.scope.launch { answer(appId, RequestContext(user, ephemeral), target) }
            }

            actionId == RadarMessages.ACTION_SHARE -> {
                responseUrl ?: return null
                App.scope.launch { share(appId, user, responseUrl) }
            }
        }
        // url buttons and the overflow menu also send block_actions; an empty ack is all they need
        return null
    }

    private suspend fun answer(
        rawQuery: String,
        context: RequestContext,
        target: ReplyTarget,
        showLoading: Boolean = true,
    ) {
        val query = rawQuery.trim()
        if (query.isEmpty() || query.equals("help", ignoreCase = true)) {
            target.show(RadarMessages.help(App.config.SLACK_COMMAND))
            return
        }
        if (showLoading) target.show(RadarMessages.loading(query))
        target.show(lookup(query, context))
    }

    suspend fun lookup(query: String, context: RequestContext): SlackMessage = lookupApp(query, context).first

    /** The answer, and the app if exactly one was found. */
    suspend fun lookupApp(query: String, context: RequestContext): Pair<SlackMessage, AppInfo?> =
        try {
            when (val result = AppInfoManager.get(AppRequest.parse(query), context.refresh)) {
                is AppInfoManager.Lookup.Found -> RadarMessages.result(result.info, context) to result.info
                is AppInfoManager.Lookup.Candidates -> RadarMessages.candidates(query, result.apps, context) to null
                AppInfoManager.Lookup.NotFound -> RadarMessages.notFound(query, context) to null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error("Lookup of '{}' failed", query, e)
            RadarMessages.error(query, context) to null
        }

    private suspend fun share(appId: String, user: String?, responseUrl: String) {
        val message = lookup(appId, RequestContext(user, ephemeral = false, verb = "Shared"))
        SlackApi.respond(responseUrl, message, ephemeral = false)
        try {
            SlackApi.respond(responseUrl, RadarMessages.loading(appId), deleteOriginal = true)
        } catch (e: SlackApiException) {
            logger.warn("Could not delete the ephemeral message after sharing {}", appId, e)
        }
    }

    private suspend fun isFromUser(event: JsonObject): Boolean {
        if (event["subtype"] != null) return false
        if (event["bot_id"] != null) return false
        if (event["hidden"]?.jsonPrimitive?.booleanOrNull == true) return false
        val user = event.string("user") ?: return false
        return user != SlackApi.botUserId()
    }
}
