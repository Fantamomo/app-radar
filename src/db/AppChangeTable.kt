package com.fantamomo.slack.radar.db

import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.json

object AppChangeTable : Table("app_change") {
    val id = integer("id")
        .autoIncrement()
    val app = varchar("app", 20)
    val sourceName = varchar("source", 60)
    val field = varchar("field", 100)

    val oldValue = json<JsonElement>("old_value", dbJson)
        .nullable()
    val newValue = json<JsonElement>("new_value", dbJson)
        .nullable()

    val detectedAt = timestamp("detected_at")

    init {
        index(false, app)
    }

    override val primaryKey = PrimaryKey(id)
}