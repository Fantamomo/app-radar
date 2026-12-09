package com.fantamomo.slack.radar.app

import com.fantamomo.slack.radar.App
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.module() {
    // Health check for Knot ([run.health] path)
    routing {
        get("/healthz") { call.respondText("ok") }
    }

    // HTTP endpoints (enabled when SLACK_SIGNING_SECRET is set)
    configureRouting(App.config, App.router)
}
