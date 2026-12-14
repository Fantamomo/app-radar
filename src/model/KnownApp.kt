package com.fantamomo.slack.radar.model

import kotlin.time.Instant

data class KnownApp(
    val id: String,
    val name: String,
    val botUserId: String?,
    val iconUrl: String?,
    val installed: Boolean?,
    val firstSeenAt: Instant,
    val lastUpdatedAt: Instant,
)