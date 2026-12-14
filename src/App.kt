package com.fantamomo.slack.radar

import com.fantamomo.slack.radar.app.module
import com.fantamomo.slack.radar.data.Config
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.manager.AnalyticsManager
import com.fantamomo.slack.radar.manager.AppDirectoryManager
import com.fantamomo.slack.radar.manager.DatabaseManager
import com.fantamomo.slack.radar.manager.SlackManager
import com.fantamomo.slack.radar.slack.SlackRouter
import com.fantamomo.slack.radar.slack.SocketModeClient
import com.fantamomo.slack.radar.utils.maskSlackToken
import com.fantamomo.slack.radar.utils.newChildScope
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.time.Clock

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

        SlackManager.register()

        launch { startServer() }
        if (appToken != null) {
            launch {
                SocketModeClient(appToken, router)
                    .run()
            }
        }

        launch { AnalyticsManager.run() }
        launch { AppDirectoryManager.run() }
    }

    private suspend fun startServer() = withContext(CoroutineName("server")) {
        val server = embeddedServer(Netty, port = config.PORT, host = "0.0.0.0") {
            module()
        }
        server.startSuspend(wait = true)
    }

    private suspend fun checkTokens(): Boolean = coroutineScope {
        require(config.SLACK_BOT_TOKEN.startsWith("xoxb-")) { "A bot token must start with xoxb-" }
//        require(config.SLACK_USER_TOKEN.startsWith("xoxp-")) { "A user token must start with xoxp-" }
        require(config.SLACK_CLIENT_ENTERPRISE_TOKEN?.run { isEmpty() || startsWith("xoxc-") } != false) { "A client token must start with xoxc-" }
        require(config.SLACK_CLIENT_WORKSPACE_TOKEN?.run { isEmpty() || startsWith("xoxc-") } != false) { "A client token must start with xoxc-" }
        require(config.SLACK_CLIENT_COOKIE?.run { isEmpty() || startsWith("xoxd-") } != false) { "A session cookie must start with xoxd-" }

        val start = Clock.System.now()

        logger.info("Checking tokens")
        val slackBotToken = async {
            checkToken(
                config.SLACK_BOT_TOKEN,
                mapOf(
                    "chat:write" to "For sending messages in the log/review channel and to the users",
                    "commands" to "Required for registering and receiving slash commands",
                    "im:history" to "For receiving direct messages",
                    "channel:history" to "For receiving public channel messages"
                ),
            )
        }

//        val slackUserToken = async {
//            checkToken(
//                config.SLACK_USER_TOKEN,
//                mapOf(
//                    "admin.apps:read" to "For receiving app requests events",
//                    "admin.apps:write" to "For approving/restricting/canceling app requests"
//                )
//            )
//        }

        val slackAppToken = config.SLACK_APP_TOKEN?.ifBlank { null }?.let {
            async {
                checkToken(
                    it,
                    mapOf(
                        "connections:write" to "Required when using Socket Mode"
                    )
                )
            }
        }

        val slackEnterpriseToken = config.SLACK_CLIENT_WORKSPACE_TOKEN?.ifBlank { null }?.let {
            async {
                checkToken(
                    it,
                    null,
                    dCookie = config.SLACK_CLIENT_COOKIE
                )
            }
        }

        val slackWorkspaceToken = config.SLACK_CLIENT_WORKSPACE_TOKEN?.ifBlank { null }?.let {
            async {
                checkToken(
                    it,
                    null,
                    dCookie = config.SLACK_CLIENT_COOKIE
                )
            }
        }

        val botResponse = slackBotToken.await() ?: return@coroutineScope false
//        val userResponse = slackUserToken.await() ?: return@coroutineScope false
        val appResponse = slackAppToken?.await()
        val clientEnterpriseResponse = slackEnterpriseToken?.await()
        val clientWorkspaceResponse = slackWorkspaceToken?.await()

        val duration = Clock.System.now() - start
        logger.info("Checked tokens in $duration")

        val botEnterpriseId = (botResponse["enterprise_id"] as? JsonPrimitive)?.contentOrNull
//        val userEnterpriseId = (userResponse["enterprise_id"] as? JsonPrimitive)?.contentOrNull
        val clientEnterpriseId = (clientEnterpriseResponse?.get("enterprise_id") as? JsonPrimitive)?.contentOrNull

//        if (botEnterpriseId != userEnterpriseId) {
//            logger.error("User token ($userEnterpriseId) is from a different enterprise than the bot token ($botEnterpriseId)")
//            return@coroutineScope false
//        }
        if (botEnterpriseId != clientEnterpriseId && clientEnterpriseResponse != null) {
            logger.error("Client token ($clientEnterpriseId) is from a different enterprise than the bot token ($botEnterpriseId)")
            return@coroutineScope false
        }
        SharedData.validClientTokens = clientEnterpriseResponse != null
        if (botEnterpriseId == null) {
            // we should never get here because Slack does not allow non-enterprise apps to access our required scopes
            logger.error("App is not installed in an enterprise organisation")
            return@coroutineScope false
        }

        val botEnterpriseInstalled = (botResponse["is_enterprise_install"] as? JsonPrimitive)?.booleanOrNull
//        val userEnterpriseInstalled = (userResponse["is_enterprise_install"] as? JsonPrimitive)?.booleanOrNull

//        if (botEnterpriseInstalled != true || userEnterpriseInstalled != true) {
//            logger.error("App is not installed at the org level")
//            return@coroutineScope false
//        }

        SharedData.enterpriseId = botEnterpriseId
        val orgUrl = (botResponse["url"] as? JsonPrimitive)?.contentOrNull?.let { Url(it) }
        if (orgUrl == null) {
            logger.error("Could not find org url in response $botResponse")
            return@coroutineScope false
        }
        SharedData.slackOrgUrl = orgUrl
        val team = (botResponse["team"] as? JsonPrimitive)?.contentOrNull
        if (team == null) {
            logger.error("Could not find team in response $botResponse")
            return@coroutineScope false
        }
        SharedData.slackOrgName = team
        val botId = (botResponse["bot_id"] as? JsonPrimitive)?.contentOrNull
        if (botId == null) {
            logger.error("Could not find bot id in response $botResponse")
            return@coroutineScope false
        }
        SharedData.botId = botId
        val botUserId = (botResponse["user_id"] as? JsonPrimitive)?.contentOrNull
        if (botUserId == null) {
            logger.error("Could not find bot user id in response $botResponse")
            return@coroutineScope false
        }
        SharedData.botUserId = botUserId
//        val userId = (userResponse["user_id"] as? JsonPrimitive)?.contentOrNull
//        if (userId == null) {
//            logger.error("Could not find user id in response $botResponse")
//            return@coroutineScope false
//        }
//        SharedData.authorizedUserId = userId
//        val userName = (userResponse["user"] as? JsonPrimitive)?.contentOrNull
//        if (userName == null) {
//            logger.error("Could not find user name in response $botResponse")
//            return@coroutineScope false
//        }
//        SharedData.authorizedUserName = userName
        val appId = (appResponse?.get("app_id") as? JsonPrimitive)?.contentOrNull
        if (appId == null) {
            logger.error("Could not find app id in response $appResponse")
            return@coroutineScope false
        }
        SharedData.appId = appId

        runCatching { SharedData.rawDCookie = false }

        return@coroutineScope true
    }

    private suspend fun checkToken(
        token: String,
        requiredScopes: Map<String, String>?,
        dCookie: String? = null,
        // scopes some features use, the program works without them
        optionalScopes: Map<String, String> = emptyMap(),
        onScopes: (List<String>) -> Unit = {}
    ): JsonObject? {
        val (jsonObject, response) = checkToken(token, dCookie = dCookie) ?: return null
        if (requiredScopes == null) return jsonObject
        @Suppress("UastIncorrectHttpHeaderInspection")
        val scopeHeaders = response.headers["x-oauth-scopes"] // slack returns all granted scopes in this header
        if (scopeHeaders == null) {
            logger.error("No scope headers found for token $token")
            return null
        }
        val scopes = scopeHeaders.split(",").map { it.trim() }
        onScopes(scopes)
        val missingScopes = requiredScopes.keys.filter { it !in scopes }
        if (missingScopes.isNotEmpty()) {
            val scopeSummary = missingScopes.joinToString(", ") { scope ->
                scope + (requiredScopes[scope]?.let { " ($it)" } ?: "")
            }
            logger.error("Token ${maskSlackToken(token)} is missing required scopes: $scopeSummary")
            return null
        }
        val missingOptional = optionalScopes.keys.filter { it !in scopes }
        if (missingOptional.isNotEmpty()) {
            // not a problem, the features that need them are disabled (they are enabled once the app is reinstalled)
            logger.info("Token ${maskSlackToken(token)} does not have the optional scopes: " +
                    missingOptional.joinToString(", ") { "$it (${optionalScopes[it]})" })
        }
        val unnecessaryScopes = scopes
            .filter { it !in requiredScopes && it !in optionalScopes }
            .filter { it != "identify" } // ignore identify, because every user token has it
        if (unnecessaryScopes.isNotEmpty()) {
            logger.warn("Token ${maskSlackToken(token)} " +
                    "has unnecessary scopes: ${unnecessaryScopes.joinToString(", ")}")
            logger.warn("Please remove unnecessary scopes from the token, to follow the least privilege principle.")
        }
        return jsonObject
    }

    private suspend fun checkToken(
        token: String,
        dCookie: String?,
        rawTry: Boolean = false
    ): Pair<JsonObject, HttpResponse>? {
        try {
            val response = SharedData.client.get("https://slack.com/api/auth.test") {
                bearerAuth(token)
                if (dCookie != null) {
                    if (rawTry) {
                        header("Cookie", "d=$dCookie")
                    } else {
                        cookie("d", dCookie)
                    }
                }
            }
            val text = response.bodyAsText()
            val jsonObject = SharedData.json.parseToJsonElement(text).jsonObject
            if ((jsonObject["ok"] as? JsonPrimitive)?.booleanOrNull != true) {
                val error = (jsonObject["error"] as? JsonPrimitive)?.contentOrNull
                if (dCookie != null && !rawTry && error == "invalid_auth") {
                    logger.warn("Invalid auth error, retrying with raw Cookie header")
                    // if you straight copy the dCookie from the network tab, it might not work because it is URL encoded,
                    // but the cookie function which we use to pass the cookie to the server, also encodes it,
                    // so now it is encoded two times and the server will reject it,
                    // for that reason we try again with the raw Cookie header
                    return checkToken(token, dCookie = dCookie, rawTry = true)
                }
                logger.error("Failed to check token ${maskSlackToken(token)}: ${error ?: jsonObject}")
                return null
            }
            if (dCookie != null) runCatching { SharedData.rawDCookie = rawTry }
            return jsonObject to response
        } catch (e: Exception) {
            if (e is CancellationException) currentCoroutineContext().ensureActive()
            logger.error("Failed to check token ${maskSlackToken(token)}", e)
            return null
        }
    }
}