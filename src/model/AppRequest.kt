package com.fantamomo.slack.radar.model

import com.fantamomo.slack.radar.utils.removeSurrounding
import io.ktor.http.*

sealed interface AppRequest {

    fun simplify(): AppRequest = this

    data class AppId(val id: String) : AppRequest
    data class BotId(val botId: String) : AppRequest
    data class UserId(val userId: String) : AppRequest
    data class Name(val name: String) : AppRequest
    data class MarketplaceLink(val link: String) : AppRequest {

        override fun simplify(): AppRequest {
            val url = parseUrl(link) ?: return this
            if (!url.host.endsWith("slack.com")) return this
            val path = url.encodedPath.removePrefix("/")
            if (!path.startsWith("marketplace/A", ignoreCase = true)) return this
            val appSegment = path.removePrefix("marketplace/")
            val appId = appSegment.substringBefore('-')
            return AppId(appId)
        }
    }

    companion object {
        private val APP_ID = Regex("A[A-Z0-9]{6,}")
        private val BOT_ID = Regex("B[A-Z0-9]{6,}")
        private val USER_ID = Regex("[UW][A-Z0-9]{6,}")

        /**
         * Turns the text of a message into a request, e.g. `A0123ABCD`, `<@U0123ABCD>`, a marketplace link or a name.
         * Slack wraps mentions and links in `<...>`, links can also carry a label: `<https://...|label>`.
         */
        @Suppress("HttpUrlsUsage")
        fun parse(text: String): AppRequest {
            val trimmed = text.trim()
            val inner = trimmed
                .removeSurrounding('<' to '>', '*' to '*', '`' to '`', '_' to '_', '~' to '~')
                .substringBefore('|')
            return when {
                inner.startsWith("@") -> UserId(inner.removePrefix("@"))
                inner.startsWith("http://") || inner.startsWith("https://") -> MarketplaceLink(inner)
                APP_ID.matches(trimmed) -> AppId(trimmed)
                BOT_ID.matches(trimmed) -> BotId(trimmed)
                USER_ID.matches(trimmed) -> UserId(trimmed)
                else -> Name(trimmed)
            }.simplify()
        }
    }
}