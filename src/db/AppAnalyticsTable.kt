package com.fantamomo.slack.radar.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object AppAnalyticsTable : Table("app_analytics") {
    val app = varchar("app", 20)
    val name = varchar("name", 100)

    val startData = timestamp("start_data")
    val endData = timestamp("end_data")

    // called appSource because source is already used as a property in ColumnSet
    val appSource = varchar("source", 20)

    val firstMessageSentDate = timestamp("first_message_sent_date")
    val lastMessageSentDate = timestamp("last_message_sent_date")
    val firstActiveDate = timestamp("first_active_date")
    val lastActiveDate = timestamp("last_active_date")
    val firstAutomationDate = timestamp("first_automation_date")
    val lastAutomationDate = timestamp("last_automation_date")

    val memberReadsAvg = integer("member_reads_avg")
    val memberReadsMin = integer("member_reads_min")
    val memberReadsMax = integer("member_reads_max")

    val activeUsersAvg = integer("active_users_avg")
    val activeUsersMin = integer("active_users_min")
    val activeUsersMax = integer("active_users_max")

    val messagesReadAvg = integer("messages_read_avg")
    val messagesReadMin = integer("messages_read_min")
    val messagesReadMax = integer("messages_read_max")

    val actionsTakenAvg = integer("actions_taken_avg")
    val actionsTakenMin = integer("actions_taken_min")
    val actionsTakenMax = integer("actions_taken_max")

    val memberAutomationsAvg = integer("member_automations_avg")
    val memberAutomationsMin = integer("member_automations_min")
    val memberAutomationsMax = integer("member_automations_max")

    val messagesSentAvg = integer("messages_sent_avg")
    val messagesSentMin = integer("messages_sent_min")
    val messagesSentMax = integer("messages_sent_max")

    val automationsExecutedAvg = integer("automations_executed_avg")
    val automationsExecutedMin = integer("automations_executed_min")
    val automationsExecutedMax = integer("automations_executed_max")

    val messagesConsumedAvg = integer("messages_consumed_avg")

    val messagesConsumedWebAvg = integer("messages_consumed_web_avg")

    val messagesConsumedDiscoveryAvg = integer("messages_consumed_discovery_avg")

    val messagesConsumedEventsAvg = integer("messages_consumed_events_avg")

    val messagesConsumedRealTimeSearchAvg = integer("messages_consumed_real_time_search_avg")

    val messagesConsumedAdminOversightAvg = integer("messages_consumed_admin_oversight_avg")

    val filesConsumedAvg = integer("files_consumed_avg")

    init {
        index(false, app)
        index(false, startData)
        index(false, endData)
    }

    override val primaryKey = PrimaryKey(app, startData, endData)
}