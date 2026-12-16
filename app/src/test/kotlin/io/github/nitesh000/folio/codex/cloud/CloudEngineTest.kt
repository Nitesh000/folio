package io.github.nitesh000.folio.codex.cloud

import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

class CloudEngineTest {
    private val request = LlmRequest(system = "Be brief.", prompt = "Chapter text", maxOutputTokens = 100)

    private class Fake(
        val answers: MutableList<CloudEngine.Response>,
    ) : CloudEngine.Http {
        val sent = mutableListOf<Triple<String, Map<String, String>, String?>>()

        @Synchronized
        override fun send(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): CloudEngine.Response {
            sent += Triple(url, headers, body)
            return if (answers.size > 1) answers.removeAt(0) else answers.first()
        }
    }

    private fun ok(text: String) =
        CloudEngine.Response(200, """{"choices":[{"message":{"content":${quote(text)}}}],"usage":{"total_tokens":42}}""", null)

    private fun quote(s: String) = "\"" + s.replace("\"", "\\\"") + "\""

    private fun config(protocol: Protocol = Protocol.OPENAI) =
        CloudConfig(protocol, "https://api.example.com/v1/", "m-1", "secret", rpm = 600, parallel = 4)

    @Test
    fun openAiRequestCarriesKeyModelAndSystem() =
        runTest {
            val http = Fake(mutableListOf(ok("<think>hmm</think> {\"entities\":[]}")))
            val answer = CloudEngine(config(), http = http).complete(request)
            assertEquals("{\"entities\":[]}", answer)
            val (url, headers, body) = http.sent.single()
            assertEquals("https://api.example.com/v1/chat/completions", url)
            assertEquals("Bearer secret", headers["Authorization"])
            assertTrue(body!!.contains("\"model\":\"m-1\""))
            assertTrue(body.contains("\"role\":\"system\""))
            assertTrue(body.contains("\"max_tokens\":100"))
        }

    @Test
    fun anthropicUsesItsOwnFormat() =
        runTest {
            val http =
                Fake(
                    mutableListOf(
                        CloudEngine.Response(200, """{"content":[{"type":"text","text":"hello"}],"usage":{"input_tokens":5}}""", null),
                    ),
                )
            val answer = CloudEngine(config(Protocol.ANTHROPIC), http = http).complete(request)
            assertEquals("hello", answer)
            val (url, headers, body) = http.sent.single()
            assertEquals("https://api.example.com/v1/v1/messages", url)
            assertEquals("secret", headers["x-api-key"])
            assertEquals("2023-06-01", headers["anthropic-version"])
            assertTrue(body!!.contains("\"system\":\"Be brief.\""))
        }

    @Test
    fun rateLimitIsWaitedOutAndRetried() =
        runTest {
            val http = Fake(mutableListOf(CloudEngine.Response(429, "{}", 2), CloudEngine.Response(503, "", null), ok("done")))
            assertEquals("done", CloudEngine(config(), http = http).complete(request))
            assertEquals(3, http.sent.size)
        }

    @Test
    fun badKeyStopsAtOnceWithAClearMessage() =
        runTest {
            val http = Fake(mutableListOf(CloudEngine.Response(401, """{"error":{"message":"Invalid API key"}}""", null)))
            try {
                CloudEngine(config(), http = http).complete(request)
                fail("expected CloudUnavailable")
            } catch (e: CloudUnavailable) {
                assertFalse(e.temporary)
                assertTrue(e.message!!.contains("Invalid API key"))
                assertEquals(1, http.sent.size)
            }
        }

    @Test
    fun newerModelsGetMaxCompletionTokens() =
        runTest {
            val refusal =
                CloudEngine.Response(
                    400,
                    """{"error":{"message":"Unsupported parameter: 'max_tokens'. Use 'max_completion_tokens' instead."}}""",
                    null,
                )
            val http = Fake(mutableListOf(refusal, ok("fine")))
            assertEquals("fine", CloudEngine(config(), http = http).complete(request))
            assertTrue(
                http.sent
                    .last()
                    .third!!
                    .contains("max_completion_tokens"),
            )
        }

    @Test
    fun chaptersGoInParallelAndComeBackInOrder() =
        runTest {
            val counter = AtomicInteger()
            val http =
                CloudEngine.Http { _, _, _, body ->
                    val n = Regex("Chapter (\\d+)").find(body!!)!!.groupValues[1]
                    counter.incrementAndGet()
                    ok("answer $n")
                }
            val requests = (1..6).map { request.copy(prompt = "Chapter $it") }
            val answers = CloudEngine(config(), http = http).completeAll(requests)
            assertEquals((1..6).map { "answer $it" }, answers)
            assertEquals(6, counter.get())
        }

    @Test
    fun dailyLimitStopsRequests() =
        runTest {
            var used = 0
            val usage =
                object : CloudEngine.Usage {
                    override fun beforeRequest() {
                        if (used >= 1) throw CloudUnavailable("limit", temporary = true)
                        used++
                    }

                    override fun recorded(tokens: Int) = Unit
                }
            val engine = CloudEngine(config(), usage, Fake(mutableListOf(ok("one"))))
            assertEquals("one", engine.complete(request))
            try {
                engine.complete(request)
                fail("expected the daily limit")
            } catch (e: CloudUnavailable) {
                assertTrue(e.temporary)
            }
        }

    private suspend fun refusal(
        code: Int,
        body: String,
        retryAfter: Long? = null,
    ): CloudUnavailable {
        val http = Fake(mutableListOf(CloudEngine.Response(code, body, retryAfter), ok("too soon")))
        try {
            CloudEngine(config(), http = http).complete(request)
        } catch (e: CloudUnavailable) {
            assertEquals("asked once, not retried", 1, http.sent.size)
            assertTrue(e.temporary)
            return e
        }
        fail("expected CloudUnavailable")
        error("unreachable")
    }

    @Test
    fun usedUpDailyQuotaStopsAtOnceUntilMidnightPacific() =
        runTest {
            // Gemini: no Retry-After, a per-day quota in the message.
            val body =
                """{"error":{"code":429,"message":"Quota exceeded for metric: generate_content_free_tier_requests, """ +
                    """limit: 250, quotaId: GenerateRequestsPerDayPerProjectPerModel-FreeTier","status":"RESOURCE_EXHAUSTED"}}"""
            val now = System.currentTimeMillis()
            val e = refusal(429, body)
            val midnight = RetryHints.nextDay(now, ZoneId.of("America/Los_Angeles"))
            assertTrue("resumes ${e.resumeAt} vs $midnight", e.resumeAt!! in midnight..midnight + 120_000)
        }

    @Test
    fun dailyQuotaWithAHintResumesWhenTheProviderSays() =
        runTest {
            // Groq: tokens per day, with Retry-After.
            val now = System.currentTimeMillis()
            val e = refusal(429, """{"error":{"message":"Rate limit reached on tokens per day (TPD): Limit 100000"}}""", 754)
            assertTrue(e.resumeAt!! in now + 754_000..now + 760_000)
        }

    @Test
    fun outOfCreditStopsAndChecksAgainLater() =
        runTest {
            val now = System.currentTimeMillis()
            val openAi = refusal(429, """{"error":{"message":"You exceeded your current quota","type":"insufficient_quota"}}""")
            assertTrue(openAi.resumeAt!! in now + CloudEngine.CREDIT_RECHECK..now + CloudEngine.CREDIT_RECHECK + 60_000)
            assertTrue(openAi.message!!.contains("out of credit"))
            refusal(402, """{"error":{"message":"Insufficient credits"}}""")
            refusal(400, """{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low"}}""")
        }

    @Test
    fun geminiPerMinuteLimitIsWaitedOutNotTakenForCredit() =
        runTest {
            // Gemini's real wording for its per-minute limit mentions quota and billing.
            val body =
                """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details. """ +
                    """* Quota exceeded for metric: generate_content_free_tier_requests, limit: 10\nPlease retry in 3.4s.",""" +
                    """"status":"RESOURCE_EXHAUSTED","details":[{"violations":[{"quotaId":""" +
                    """"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]},{"retryDelay":"3s"}]}}"""
            assertEquals(null, RetryHints.quota(429, body))
            val http = Fake(mutableListOf(CloudEngine.Response(429, body, null), ok("after the wait")))
            assertEquals("after the wait", CloudEngine(config(), http = http).complete(request))
            assertEquals(2, http.sent.size)
        }

    @Test
    fun geminiDailyQuotaInItsRealWordingWaitsForTheReset() =
        runTest {
            val body =
                """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details.",""" +
                    """"details":[{"violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}]}}"""
            assertEquals(RetryHints.Quota.DAILY, RetryHints.quota(429, body))
            val now = System.currentTimeMillis()
            val e = refusal(429, body)
            val midnight = RetryHints.nextDay(now, ZoneId.of("America/Los_Angeles"))
            assertTrue(e.resumeAt!! in midnight..midnight + 120_000)
            assertTrue(e.message!!.contains("daily limit"))
        }

    @Test
    fun openRouterFreeModelsPerDay() {
        assertEquals(
            RetryHints.Quota.DAILY,
            RetryHints.quota(429, """{"error":{"message":"Rate limit exceeded: free-models-per-day","code":429}}"""),
        )
        val now = 1_800_000_000_000L
        val h: (String) -> String? = { k -> if (k.equals("x-ratelimit-reset", true)) (now + 3_600_000).toString() else null }
        assertEquals(3600L, RetryHints.fromHeaders(h, now))
        val secs: (String) -> String? = { k -> if (k.equals("x-ratelimit-reset", true)) "12" else null }
        assertEquals(12L, RetryHints.fromHeaders(secs, now))
    }

    @Test
    fun longRateLimitWaitStopsInsteadOfHolding() =
        runTest {
            val now = System.currentTimeMillis()
            val e = refusal(429, """{"error":{"message":"Please try again in 7m12.5s"}}""")
            assertTrue(e.resumeAt!! in now + 433_000..now + 440_000)
            // A short one is still waited out in place (rateLimitIsWaitedOutAndRetried).
        }

    @Test
    fun retryHintsFromHeaders() {
        val now = 1_800_000_000_000L

        fun h(vararg pairs: Pair<String, String>): (String) -> String? = { k -> pairs.firstOrNull { it.first.equals(k, true) }?.second }
        assertEquals(30L, RetryHints.fromHeaders(h("Retry-After" to "30"), now))
        val date =
            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
                .format(
                    java.time.Instant
                        .ofEpochMilli(now + 90_000)
                        .atZone(java.time.ZoneOffset.UTC),
                )
        assertEquals(90L, RetryHints.fromHeaders(h("Retry-After" to date), now))
        assertEquals(360L, RetryHints.fromHeaders(h("x-ratelimit-reset-requests" to "1.5s", "x-ratelimit-reset-tokens" to "6m0s"), now))
        val at =
            java.time.Instant
                .ofEpochMilli(now + 42_000)
                .toString()
        assertEquals(42L, RetryHints.fromHeaders(h("anthropic-ratelimit-tokens-reset" to at), now))
        assertEquals(null, RetryHints.fromHeaders(h(), now))
        assertEquals(1L, RetryHints.duration("120ms"))
        assertEquals(90L, RetryHints.duration("1m30s"))
        assertEquals(37L, RetryHints.fromBody(""" "retryDelay": "36.2s" """))
    }

    @Test
    fun everyPresetIsUsable() {
        assertEquals(
            Providers.all.size,
            Providers.all
                .map { it.id }
                .toSet()
                .size,
        )
        for (p in Providers.all.filter { it.id != "custom" }) {
            assertTrue(p.id, p.baseUrl.startsWith("https://") || (p.local && p.baseUrl.startsWith("http://")))
            assertTrue(p.id, p.model.isNotBlank() && p.rpm > 0)
        }
    }
}
