package io.github.nitesh000.folio.codex.cloud

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** When a provider can be asked again, as its answer says, and whether a refusal is a used-up quota. */
object RetryHints {
    /** A quota that waiting a few seconds won't fix. */
    enum class Quota {
        /** Today's requests or tokens are used up. */
        DAILY,

        /** The account is out of credit or over its plan. */
        CREDIT,
    }

    /**
     * Seconds to wait, from Retry-After (seconds or an HTTP date) or else the reset headers providers send
     * (OpenAI, Groq and others: x-ratelimit-reset-*, "1m30s"; Anthropic: anthropic-ratelimit-*-reset, a time).
     */
    fun fromHeaders(
        header: (String) -> String?,
        now: Long = System.currentTimeMillis(),
    ): Long? {
        header("Retry-After")?.trim()?.takeIf { it.isNotEmpty() }?.let { v ->
            v.toDoubleOrNull()?.let { return seconds(it) }
            runCatching { ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
                .getOrNull()
                ?.let { return untilSeconds(it, now) }
        }
        val waits =
            listOf("x-ratelimit-reset-requests", "x-ratelimit-reset-tokens").mapNotNull { h -> header(h)?.let(::duration) } +
                ANTHROPIC_RESETS.mapNotNull { h ->
                    header(h)?.let { v -> runCatching { untilSeconds(Instant.parse(v.trim()).toEpochMilli(), now) }.getOrNull() }
                }
        return waits.maxOrNull()
    }

    /** Seconds to wait, from the answer's text: Gemini's "retryDelay": "36s", or "Please try again in 7m12s". */
    fun fromBody(body: String): Long? = (RETRY_DELAY.find(body) ?: TRY_AGAIN.find(body))?.groupValues?.get(1)?.let(::duration)

    /** Whether [body] says a daily quota or the account's credit is used up. */
    fun quota(
        code: Int,
        body: String,
    ): Quota? {
        if (code !in QUOTA_CODES) return null
        val b = body.lowercase()
        return when {
            code == 402 || CREDIT.any { it in b } -> Quota.CREDIT
            DAILY.any { it in b } -> Quota.DAILY
            else -> null
        }
    }

    /** Start of the next day in [zone]. Google's daily quotas reset at midnight Pacific time. */
    fun nextDay(
        now: Long,
        zone: ZoneId,
    ): Long =
        ZonedDateTime
            .ofInstant(Instant.ofEpochMilli(now), zone)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

    /** "1m30s", "6m0s", "120ms", "36.5s", "1h" → whole seconds, rounded up. */
    fun duration(text: String): Long? {
        val parts = DURATION.findAll(text.trim()).toList()
        if (parts.isEmpty()) return text.trim().toDoubleOrNull()?.let(::seconds)
        val total =
            parts.sumOf { m ->
                val n = m.groupValues[1].toDouble()
                when (m.groupValues[2]) {
                    "ms" -> n / 1000
                    "h" -> n * 3600
                    "m" -> n * 60
                    else -> n
                }
            }
        return seconds(total)
    }

    private fun seconds(s: Double): Long =
        kotlin.math
            .ceil(s)
            .toLong()
            .coerceAtLeast(0)

    private fun untilSeconds(
        at: Long,
        now: Long,
    ): Long = ((at - now + 999) / 1000).coerceAtLeast(0)

    private val QUOTA_CODES = setOf(400, 402, 403, 429)
    private val CREDIT =
        listOf(
            "insufficient_quota",
            "exceeded your current quota",
            "credit balance",
            "insufficient credit",
            "insufficient balance",
            "out of credit",
            "billing",
        )
    private val DAILY = listOf("per day", "perday", "daily", "(rpd)", "(tpd)")
    private val ANTHROPIC_RESETS =
        listOf(
            "anthropic-ratelimit-requests-reset",
            "anthropic-ratelimit-tokens-reset",
            "anthropic-ratelimit-input-tokens-reset",
            "anthropic-ratelimit-output-tokens-reset",
        )
    private val DURATION = Regex("(\\d+(?:\\.\\d+)?)(ms|h|m|s)")
    private val RETRY_DELAY = Regex("\"retryDelay\"\\s*:\\s*\"([0-9.]+s)\"")
    private val TRY_AGAIN = Regex("(?i)try again in ((?:\\d+(?:\\.\\d+)?(?:ms|h|m|s))+)")
}
