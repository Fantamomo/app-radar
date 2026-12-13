package com.fantamomo.slack.radar.slack

import com.fantamomo.slack.radar.slack.blocks.SlackMessage

sealed interface ReplyTarget {
    suspend fun show(message: SlackMessage)

    class Conversation(
        private val channel: String,
        private val threadTs: String? = null,
        private var ts: String? = null,
    ) : ReplyTarget {
        override suspend fun show(message: SlackMessage) {
            val current = ts
            if (current == null) {
                ts = SlackApi.postMessage(channel, message, threadTs)
            } else {
                SlackApi.updateMessage(channel, current, message)
            }
        }
    }

    class ResponseUrl(
        private val url: String,
        private val ephemeral: Boolean,
        private var replaceFirst: Boolean = false,
    ) : ReplyTarget {
        override suspend fun show(message: SlackMessage) {
            SlackApi.respond(url, message, ephemeral, replaceOriginal = replaceFirst)
            replaceFirst = true
        }
    }
}
