package com.fantamomo.slack.radar

import java.io.File

/**
 * Config values come from the system environment first, then from a `.env` file.
 */
class Config private constructor(private val dotenv: Map<String, String>) {

    operator fun get(key: String): String? =
        System.getenv(key)?.takeIf { it.isNotBlank() } ?: dotenv[key]?.takeIf { it.isNotBlank() }

    fun require(key: String): String =
        get(key) ?: error("Missing config value '$key' (set it in the environment or in .env)")

    /** Bot token (xoxb-...) for calling the Web API. */
    val botToken: String get() = require("SLACK_BOT_TOKEN")

    /** App-level token (xapp-...). If set, Socket Mode is used. */
    val appToken: String? get() = get("SLACK_APP_TOKEN")

    /** Signing secret. If set, the HTTP endpoints under /slack are enabled. */
    val signingSecret: String? get() = get("SLACK_SIGNING_SECRET")

    companion object {
        fun load(path: String = ".env"): Config {
            val file = File(path)
            val values = if (file.isFile) parseDotenv(file.readLines()) else emptyMap()
            return Config(values)
        }

        private fun parseDotenv(lines: List<String>): Map<String, String> =
            lines.asSequence()
                .map { it.trim().removePrefix("export ").trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
                .associate { line ->
                    val key = line.substringBefore('=').trim()
                    val value = line.substringAfter('=').trim()
                    key to value.removeSurrounding("\"").removeSurrounding("'")
                }
    }
}
