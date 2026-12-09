package com.fantamomo.slack.radar

import io.ktor.server.application.*

fun main(args: Array<String>) {
    io.ktor.server.netty.EngineMain.main(args)
}

fun Application.module() {
    val config = Config.load()

    val router = SlackRouter(this).apply {
        // Register handlers here, e.g.
        // event("app_home_opened") { request -> ... }
        // command("/radar") { request -> buildJsonObject { put("text", "Hi") } }
    }

    // HTTP endpoints (enabled when SLACK_SIGNING_SECRET is set)
    configureRouting(config, router)

    // Socket Mode (enabled when SLACK_APP_TOKEN is set)
    config.appToken?.let { SocketModeClient(it, router).start(this) }

    if (config.appToken == null && config.signingSecret == null) {
        log.warn("Neither SLACK_APP_TOKEN nor SLACK_SIGNING_SECRET is set: no Slack requests will be received")
    }
}
