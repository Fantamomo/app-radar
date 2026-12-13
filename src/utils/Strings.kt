package com.fantamomo.slack.radar.utils

import kotlin.random.Random

private const val CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

/**
 * Generates a random string with the specified length using characters from the configured character set.
 *
 * @param length the number of characters to generate.
 * @return a random string containing the requested number of characters, or an empty string if length is not positive.
 */
fun randomString(length: Int): String = (1..length)
    .map { CHARS[Random.nextInt(CHARS.length)] }
    .joinToString("")


/**
 * Masks sensitive portions of a Slack token while preserving enough structure to identify its type
 * and selected leading or trailing characters.
 *
 * Blank tokens are represented as a not-set placeholder. For non-blank tokens, the token is split
 * by hyphens and each segment is masked according to its position and token prefix.
 *
 * @param token the Slack token to mask.
 * @return the masked token, or "<not set>" if the supplied token is blank.
 */
fun maskSlackToken(token: String): String {
    if (token.isBlank()) return "<not set>"

    val segments = token.split("-")

    return segments.mapIndexed { index, segment ->
        when {
            index == 0 -> segment

            index == 1 && segments[0] == "xapp" -> segment

            index == 2 || (index == 1 && segments[0] != "xapp") ->
                segment.take(4) + "*".repeat((segment.length - 4).coerceAtLeast(0))

            index == segments.lastIndex ->
                "*".repeat((segment.length - 4).coerceAtLeast(0)) + segment.takeLast(4)

            else -> "*".repeat(segment.length)
        }
    }.joinToString("-")
}

private val SLACK_TOKEN_REGEX = Regex("""\bxox[a-z]-[A-Za-z0-9%/+=._-]+|\bxapp-[A-Za-z0-9-]+""")

/**
 * Masks every Slack token (`xox?-...`, `xapp-...`) inside a text, e.g. a log message which is shown in Slack.
 */
fun maskSlackTokens(text: String): String = SLACK_TOKEN_REGEX.replace(text) { maskSlackToken(it.value) }

@JvmName("removeSurroundingStrings")
fun String.removeSurrounding(vararg pairs: Pair<String, String>): String {
    var start = 0
    var end = length

    while (start < end) {
        var changed = false

        for ([prefix, suffix] in pairs) {
            if (prefix.isEmpty() && suffix.isEmpty()) continue

            val remaining = end - start

            if (
                prefix.length <= remaining &&
                suffix.length <= remaining - prefix.length &&
                startsWith(prefix, start) &&
                startsWith(suffix, end - suffix.length)
            ) {
                start += prefix.length
                end -= suffix.length
                changed = true
            }
        }

        if (!changed) break
    }

    return if (start == 0 && end == length) this
    else substring(start, end)
}

@JvmName("removeSurroundingChars")
fun String.removeSurrounding(vararg pairs: Pair<Char, Char>): String {
    var start = 0
    var end = length

    while (end - start >= 2) {
        var changed = false

        for ([prefix, suffix] in pairs) {
            if (end - start < 2) break

            if (this[start] == prefix && this[end - 1] == suffix) {
                start++
                end--
                changed = true
            }
        }

        if (!changed) break
    }

    return if (start == 0 && end == length) this
    else substring(start, end)
}