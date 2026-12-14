package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.db.AppAnalyticsTable
import com.fantamomo.slack.radar.manager.DatabaseManager
import com.fantamomo.slack.radar.model.AppInfo.Item
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.model.contribution
import com.fantamomo.slack.radar.slack.blocks.ChartSeries
import com.fantamomo.slack.radar.slack.blocks.ChartType
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.selectAll
import kotlin.time.Instant

// the analytics of the last days we stored (see AnalyticsManager): totals and the active users per day
object AnalyticsInfoSource : AppInfoSource {

    override val title = "Usage"

    private const val DAYS = 30

    // a chart takes at most 20 points
    private const val CHART_DAYS = 20

    override suspend fun load(request: AppInfoSource.Request): AppInfoSource.Contribution? {
        // newest first
        val rows = DatabaseManager.transaction {
            AppAnalyticsTable
                .selectAll()
                .where { AppAnalyticsTable.app eq request.app.id }
                .orderBy(AppAnalyticsTable.endData, SortOrder.DESC)
                .limit(DAYS)
                .toList()
        }
        if (rows.isEmpty()) return null
        val latest = rows.first()
        val period = "${rows.size} days"

        fun sum(column: Column<Int>) = rows.sumOf { it[column].toLong() }

        return with(AppAnalyticsTable) {
            contribution {
                name = latest[AppAnalyticsTable.name]
                subtitle = "Slack's app analytics, last $period"

                fact("Active users, latest day", number(latest[activeUsersAvg]))
                fact("Active users, average", number(rows.map { it[activeUsersAvg] }.average().toLong()))
                fact("Active users, peak", number(rows.maxOf { it[activeUsersMax] }))
                fact("Messages sent", number(sum(messagesSentAvg)))
                fact("Messages read", number(sum(messagesReadAvg)))
                fact("Actions taken", number(sum(actionsTakenAvg)))
                sum(automationsExecutedAvg).takeIf { it > 0 }?.let { fact("Automations run", number(it)) }
                sum(filesConsumedAvg).takeIf { it > 0 }?.let { fact("Files read", number(it)) }
                // first dates are the same on every row; the oldest row still has them if a newer one does not
                rows.firstNotNullOfOrNull { it[firstActiveDate].orNull() }?.let { fact("First active", date(it), mrkdwn = true) }
                fact("Last active", latest[lastActiveDate].orNull()?.let { date(it) } ?: "Never", mrkdwn = true)
                fact("Last message sent", latest[lastMessageSentDate].orNull()?.let { date(it) } ?: "Never", mrkdwn = true)
                fact("Data source", humanize(latest[appSource]))

                val days = rows.take(CHART_DAYS).reversed()
                if (days.size > 1) {
                    items += Item.Chart(
                        "Active users per day",
                        ChartType.LINE,
                        days.map { it[startData].toString().substring(5, 10) },
                        listOf(
                            ChartSeries("Active users", days.map { it[activeUsersAvg].toDouble() }),
                            ChartSeries("Peak", days.map { it[activeUsersMax].toDouble() }),
                        ),
                        xLabel = "Day (UTC)",
                        yLabel = "Users",
                    )
                }
            }
        }
    }

    // 1970-01-01 means never (see AnalyticsManager)
    private fun Instant.orNull() = takeIf { it.epochSeconds > 0 }
}
