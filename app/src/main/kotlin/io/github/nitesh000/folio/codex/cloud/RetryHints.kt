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
                listOfNotNull(header("x-ratelimit-reset")?.let { resetValue(it, now) }) +
                ANTHROPIC_RESETS.mapNotNull { h ->
                    header(h)?.let { v -> runCatching { untilSeconds(Instant.parse(v.trim()).toEpochMilli(), now) }.getOrNull() }
                }
        return waits.maxOrNull()
    }

    /** Seconds to wait, from the answer's text: Gemini's "retryDelay": "36s", or "Please try again in 7m12s". */
    fun fromBody(body: String): Long? = (RETRY_DELAY.find(body) ?: TRY_AGAIN.find(body))?.groupValues?.get(1)?.let(::duration)

    /**
     * Whether [body] says a daily quota or the account's credit is used up; null for an ordinary "slow down".
     * Gemini words every quota refusal as "You exceeded your current quota, please check your plan and billing",
     * the per-minute one included, so those words count as credit only when nothing names a per-minute limit.
     */
    fun quota(
        code: Int,
        body: String,
    ): Quota? {
        if (code !in QUOTA_CODES) return null
        val b = body.lowercase()
        return when {
            DAILY.any { it in b } -> Quota.DAILY
            code == 402 || CREDIT.any { it in b } -> Quota.CREDIT
            PER_MINUTE.any { it in b } -> null
            MAYBE_CREDIT.any { it in b } -> Quota.CREDIT
            else -> null
        }
    }

    /** x-ratelimit-reset: an epoch time in milliseconds or seconds (OpenRouter), or seconds to wait. */
    private fun resetValue(
        v: String,
        now: Long,
    ): Long? {
        val n = v.trim().toDoubleOrNull() ?: return duration(v)
        return when {
            n > 1e12 -> untilSeconds(n.toLong(), now)
            n > 1e9 -> untilSeconds((n * 1000).toLong(), now)
            else -> seconds(n)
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
            "credit balance",
            "insufficient credit",
            "insufficient balance",
            "out of credit",
        )

    /** Credit words that Gemini also uses for its per-minute limits. */
    private val MAYBE_CREDIT = listOf("exceeded your current quota", "billing")
    private val PER_MINUTE = listOf("per minute", "perminute", "per-minute", "(rpm)", "(tpm)")
    private val DAILY = listOf("per day", "perday", "per-day", "per_day", "daily", "(rpd)", "(tpd)")
    private val ANTHROPIC_RESETS =
        listOf(
            "anthropic-ratelimit-requests-reset",
            "anthropic-ratelimit-tokens-reset",
            "anthropic-ratelimit-input-tokens-reset",
            "anthropic-ratelimit-output-tokens-reset",
        )
    private val DURATION = Regex("(\\d+(?:\\.\\d+)?)(ms|h|m|s)")
    private val RETRY_DELAY = Regex("\"retryDelay\"\\s*:\\s*\"([0-9.]+s)\"")
    private val TRY_AGAIN = Regex("(?i)(?:try again|retry) in ((?:\\d+(?:\\.\\d+)?(?:ms|h|m|s))+)")
}
