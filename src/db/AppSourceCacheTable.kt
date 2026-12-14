package com.fantamomo.slack.radar.db

import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.json

object AppSourceCacheTable : Table("app_source_cache") {
    val app = varchar("app", 20)
    val sourceName = varchar("source_name", 60)

    val fetchedAt = timestamp("fetched_at")

    val data = json<JsonObject>("data", dbJson)
    val facts = json<JsonObject>("facts", dbJson)

    override val primaryKey = PrimaryKey(app, sourceName)
}