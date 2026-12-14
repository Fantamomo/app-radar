package com.fantamomo.slack.radar.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object AppTable : Table("apps") {
    val id = varchar("id", 20)
    val name = varchar("name", 100)
    val lowerName = varchar("lower_name", 100)
    val botUserId = varchar("bot_user_id", 20)
        .nullable()
    val iconUrl = varchar("icon_url", 200)
        .nullable()
    val installed = bool("installed")
        .nullable()
    val firstSeenAt = timestamp("first_seen_at")
    val updatedAt = timestamp("updated_at")

    init {
        index(false, name)
        index(false, lowerName)
        index(true, botUserId)
    }

    override val primaryKey = PrimaryKey(id)
}