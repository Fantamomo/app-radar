package com.fantamomo.slack.radar.model

// one place more information about an app comes from (the database, a Slack API, any other API).
interface AppInfoSource {

    val title: String

    suspend fun load(app: App): List<AppInfo.Field>

    data class App(val id: String, val name: String)
}
