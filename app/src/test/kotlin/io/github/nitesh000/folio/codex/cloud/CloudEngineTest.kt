package io.github.nitesh000.folio.codex.cloud

import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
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
