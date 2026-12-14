package com.fantamomo.slack.radar.data

import kotlin.io.path.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.useLines

/**
 * Config values come from the system environment first, then from a `.env` file.
 */
@Suppress("PropertyName")
class Config private constructor(private val dotenv: Map<String, String>) {

    operator fun get(key: String): String? =
        System.getenv(key)?.takeIf { it.isNotBlank() } ?: dotenv[key]?.takeIf { it.isNotBlank() }

    fun require(key: String): String =
        get(key) ?: error("Missing config value '$key' (set it in the environment or in .env)")

    /** Bot token (xoxb-...) for calling the Web API. */
    val SLACK_BOT_TOKEN: String get() = require("SLACK_BOT_TOKEN")

    val SLACK_USER_TOKEN: String? get() = get("SLACK_USER_TOKEN")

    /** App-level token (xapp-...). If set, Socket Mode is used. */
    val SLACK_APP_TOKEN: String? get() = get("SLACK_APP_TOKEN")

    /** Signing secret. If set, the HTTP endpoints under /slack are enabled. */
    val SLACK_SIGNING_SECRET: String? get() = get("SLACK_SIGNING_SECRET")

    val SLACK_CLIENT_COOKIE: String? get() = get("SLACK_CLIENT_COOKIE")

    val SLACK_CLIENT_WORKSPACE_TOKEN: String? get() = get("SLACK_CLIENT_WORKSPACE_TOKEN")

    val SLACK_CLIENT_ENTERPRISE_TOKEN: String? get() = get("SLACK_CLIENT_ENTERPRISE_TOKEN")

    val SLACK_TEAM_ID: String? get() = get("SLACK_TEAM_ID")

    /** Channel id: every top-level message there is a lookup, answered in its thread. */
    val SLACK_MAIN_CHANNEL: String? get() = get("SLACK_MAIN_CHANNEL")

    /** The slash command, as configured in the Slack app (manifest.json). */
    val SLACK_COMMAND: String get() = get("SLACK_COMMAND") ?: "/app-radar"

    /** HTTP port. Knot sets PORT from `run.port`. */
    val PORT: Int get() = get("PORT")?.toIntOrNull() ?: 8080

    /** `dev` or `prod` on Knot, `local` when run from the IDE. */
    val ENVIRONMENT: String get() = get("KNOT_ENV") ?: "local"

    /**
     * R2DBC URL. POSTGRES_URL wins if set (e.g. in .env for local runs),
     * otherwise it is built from the PG* variables Knot sets with `[database] enabled = true`.
     */
    val POSTGRES_URL: String
        get() = get("POSTGRES_URL")
            ?: "r2dbc:postgresql://${require("PGHOST")}:${get("PGPORT") ?: "5432"}/${require("PGDATABASE")}"

    val POSTGRES_USER: String get() = get("POSTGRES_USER") ?: require("PGUSER")
    val POSTGRES_PASSWORD: String get() = get("POSTGRES_PASSWORD") ?: require("PGPASSWORD")

    companion object {
        fun load(path: String = ".env"): Config {
            val file = Path(path)
            val values = if (file.isRegularFile()) file.useLines { parseDotenv(it) } else emptyMap()
            return Config(values)
        }

        private fun parseDotenv(lines: Sequence<String>): Map<String, String> =
            lines
                .map { line ->
                    line
                        .trim()
                        .removePrefix("export ")
                        // a little more efficient (end is already trimmed)
                        .trimStart()
                }
                .filter { line ->
                    line.isNotEmpty() &&
                            !line.startsWith("#") &&
                            '=' in line
                }
                .associate { line ->
                    val key = line.substringBefore('=').trim()
                    val value = line.substringAfter('=').trim()
                    key to value.removeSurrounding("\"").removeSurrounding("'")
                }
    }
}
