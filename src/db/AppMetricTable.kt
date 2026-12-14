package com.fantamomo.slack.radar.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.date
import org.jetbrains.exposed.v1.datetime.timestamp

// one value per app, metric and day (e.g. how many channels the bot is in), for the history graphs
object AppMetricTable : Table("app_metric") {
    val app = varchar("app", 20)
    val name = varchar("name", 40)
    val day = date("day")

    val value = long("value")
    val recordedAt = timestamp("recorded_at")

    override val primaryKey = PrimaryKey(app, name, day)
}
