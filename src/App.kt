package com.fantamomo.slack.radar

import com.fantamomo.slack.radar.app.module
import com.fantamomo.slack.radar.data.Config
import com.fantamomo.slack.radar.manager.DatabaseManager
import com.fantamomo.slack.radar.slack.SlackRouter
import com.fantamomo.slack.radar.slack.SocketModeClient
import com.fantamomo.slack.radar.utils.newChildScope
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import kotlinx.coroutines.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory

object App {

    private val logger: Logger = LoggerFactory.getLogger(App::class.java)

    val scope = CoroutineScope(
        Dispatchers.Default +
                SupervisorJob() +
                CoroutineName("App") +
                CoroutineExceptionHandler { context, throwable ->
                    logger.error("Uncaught exception in coroutine scope ($context)", throwable)
                }
    )

    val router = SlackRouter(scope.newChildScope("slack-router"))

    val config = Config.load()

    suspend fun start() {
        val job = scope.launch {
            run()
        }
        job.join()
    }

    private suspend fun run() = coroutineScope {
        val appToken = config.SLACK_APP_TOKEN
        if (appToken == null && config.SLACK_SIGNING_SECRET == null) {
            logger.warn("Neither SLACK_APP_TOKEN nor SLACK_SIGNING_SECRET is set: no Slack requests will be received")
        }

        logger.info("Starting app-radar (environment: {})", config.ENVIRONMENT)
        DatabaseManager.init()

        launch { startServer() }
        if (appToken != null) {
            launch {
                SocketModeClient(appToken, router)
                    .run()
            }
        }
    }

    private suspend fun startServer() = withContext(CoroutineName("server")) {
        val server = embeddedServer(Netty, port = config.PORT, host = "0.0.0.0") {
            module()
        }
        server.startSuspend(wait = true)
    }
}