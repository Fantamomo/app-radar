package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.db.AppAnalyticsTable
import com.fantamomo.slack.radar.manager.DatabaseManager
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfoSource
import kotlinx.coroutines.flow.firstOrNull
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.selectAll
import kotlin.time.Instant

// the newest day of the analytics we stored, also an example of how a source looks
object AnalyticsInfoSource : AppInfoSource {

    override val title = "Analytics"

    override suspend fun load(app: AppInfoSource.App): List<AppInfo.Field> {
        val row = DatabaseManager.transaction {
            AppAnalyticsTable
                .selectAll()
                .where { AppAnalyticsTable.app eq app.id }
                .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
                .limit(1)
                .firstOrNull()
        } ?: return emptyList()

        return with(AppAnalyticsTable) {
            listOf(
                AppInfo.Field("Day", row[startData].toString().substringBefore('T')),
                AppInfo.Field("Source", row[appSource]),
                AppInfo.Field("Active users", row[activeUsersAvg].toString()),
                AppInfo.Field("Messages sent", row[messagesSentAvg].toString()),
                AppInfo.Field("Last active", date(row[lastActiveDate])),
                AppInfo.Field("Last message sent", date(row[lastMessageSentDate])),
            )
        }
    }

    // 1970-01-01 means never (see AnalyticsManager)
    private fun date(instant: Instant) =
        if (instant.epochSeconds == 0L) "never" else instant.toString().substringBefore('T')
}
