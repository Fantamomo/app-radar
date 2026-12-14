package com.fantamomo.slack.radar.data

import com.fantamomo.slack.radar.utils.oneTimeSetProperty
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.http.*
import kotlinx.serialization.json.Json

object SharedData {
    val client by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    followRedirects(true)
                }
            }
        }
    }

    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    var appId by oneTimeSetProperty<String>()
    var botUserId by oneTimeSetProperty<String>()
    var botId by oneTimeSetProperty<String>()
    var slackOrgName by oneTimeSetProperty<String>()
    var slackOrgUrl by oneTimeSetProperty<Url>()
    var enterpriseId by oneTimeSetProperty<String>()

    var rawDCookie by oneTimeSetProperty<Boolean>()
    var validClientTokens by oneTimeSetProperty<Boolean>()
}