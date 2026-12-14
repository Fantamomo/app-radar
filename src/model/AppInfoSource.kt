package com.fantamomo.slack.radar.model

/** One place information about an app comes from (the database, a Slack API, any other API). */
interface AppInfoSource {

    val title: String

    /** Returns null if the source knows nothing about the app. */
    suspend fun load(request: Request): Contribution?

    data class App(val id: String, val name: String)

    data class Request(val app: App, val refresh: Boolean = false)

    class Contribution {
        var name: String? = null
        var iconUrl: String? = null
        var description: String? = null
        var subtitle: String? = null
        var collapsed: Boolean = false
        val tags = mutableListOf<AppInfo.Tag>()
        val links = mutableListOf<AppInfo.Link>()
        val items = mutableListOf<AppInfo.Item>()

        fun fact(label: String, value: String?, mrkdwn: Boolean = false) {
            if (!value.isNullOrBlank()) items += AppInfo.Item.Fact(label, value, mrkdwn)
        }

        fun link(label: String, url: String?) {
            if (!url.isNullOrBlank() && (url.startsWith("https://") || url.startsWith("http://"))) links += AppInfo.Link(label, url)
        }

        fun isEmpty() = items.isEmpty() && tags.isEmpty() && links.isEmpty() &&
            name == null && iconUrl == null && description == null
    }
}

inline fun contribution(build: AppInfoSource.Contribution.() -> Unit): AppInfoSource.Contribution? =
    AppInfoSource.Contribution().apply(build).takeUnless { it.isEmpty() }
