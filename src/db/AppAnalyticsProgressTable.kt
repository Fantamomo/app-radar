package com.fantamomo.slack.radar.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.date
import org.jetbrains.exposed.v1.datetime.timestamp

// stores for every day how far its analytics are loaded, so that no page is requested twice
object AppAnalyticsProgressTable : Table("app_analytics_progress") {
    val day = date("day")

    // the cursor of the next page to load, null once the day is finished
    val nextCursor = text("next_cursor").nullable()
    val finished = bool("finished")
    val updatedAt = timestamp("updated_at")

    override val primaryKey = PrimaryKey(day)
}
