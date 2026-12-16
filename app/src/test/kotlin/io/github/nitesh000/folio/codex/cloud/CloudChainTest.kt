package io.github.nitesh000.folio.codex.cloud

import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CloudChainTest {
    private val request = LlmRequest(system = null, prompt = "Chapter text", maxOutputTokens = 100)
    private var now = 1_000_000L
    private val chain = CloudChain { now }

    /** A provider that answers [answers] in turn (repeating the last), counting the requests it gets. */
    private class Fake(
        vararg answers: CloudEngine.Response,
    ) : CloudEngine.Http {
        private val queue = answers.toMutableList()
        var calls = 0

        @Synchronized
        override fun send(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): CloudEngine.Response {
            calls++
            return if (queue.size > 1) queue.removeAt(0) else queue.first()
        }
    }

    private fun ok(text: String) = CloudEngine.Response(200, """{"choices":[{"message":{"content":"$text"}}]}""", null)

    private val dailyQuota =
        CloudEngine.Response(
            429,
            """{"error":{"code":429,"message":"Quota exceeded for metric: generate_content_free_tier_requests, """ +
                """limit: 250, quotaId: GenerateRequestsPerDayPerProjectPerModel-FreeTier","status":"RESOURCE_EXHAUSTED"}}""",
            null,
        )
    private val badKey = CloudEngine.Response(401, """{"error":{"message":"Invalid API key"}}""", null)
    private val noCredit =
        CloudEngine.Response(
            429,
            """{"error":{"message":"You exceeded your current quota","type":"insufficient_quota"}}""",
            null,
        )

    private fun link(
        id: String,
        label: String = id,
        set: Boolean = true,
    ) = CloudChain.Link(id, label, if (set) CloudConfig(Protocol.OPENAI, "https://$id.example.com/v1", "m-$id", "k", rpm = 600) else null)

    /** Builds a chain engine whose providers answer through [fakes], by link id. */
    private fun engine(
        links: List<CloudChain.Link>,
        fakes: Map<String, Fake>,
        switches: MutableList<CloudChain.Switch>,
    ): ChainEngine {
        val byUrl = links.associate { it.config?.baseUrl to it.id }
        return ChainEngine(links, chain, { c -> CloudEngine(c, http = fakes.getValue(byUrl.getValue(c.baseUrl))) }) { switches += it }
    }

    @Test
    fun firstTwoFailAndTheThirdAnswers() =
        runTest {
            val links = listOf(link("gemini", "Gemini"), link("openrouter", "Fallback 1 · OpenRouter"), link("groq", "Fallback 2 · Groq"))
            val fakes = mapOf("gemini" to Fake(dailyQuota), "openrouter" to Fake(badKey), "groq" to Fake(ok("from groq")))
            val switches = mutableListOf<CloudChain.Switch>()
            val engine = engine(links, fakes, switches)

            assertEquals("from groq", engine.complete(request))

            // One notice per switch: Gemini to OpenRouter, then OpenRouter to Groq.
            assertEquals(listOf("gemini" to "openrouter", "openrouter" to "groq"), switches.map { it.from.id to it.to?.id })
            assertEquals(CloudChain.State.LIMITED, switches[0].why.state)
            assertEquals(CloudChain.State.ERROR, switches[1].why.state)

            // Later requests go straight to the provider that works, without knocking on the others again.
            assertEquals("from groq", engine.complete(request))
            assertEquals(1, fakes.getValue("gemini").calls)
            assertEquals(1, fakes.getValue("openrouter").calls)
            assertEquals(2, fakes.getValue("groq").calls)
            assertEquals(2, switches.size)
            assertEquals("groq", engine.current?.id)
        }

    @Test
    fun statusesForTheSettingsRows() =
        runTest {
            val links = listOf(link("a"), link("b"), link("c"), link("d", set = false))
            val fakes = mapOf("a" to Fake(dailyQuota), "b" to Fake(noCredit), "c" to Fake(ok("fine")))
            engine(links, fakes, mutableListOf()).complete(request)

            val a = chain.status(links[0])
            assertEquals(CloudChain.State.LIMITED, a.state)
            // Gemini's daily quota comes back at midnight Pacific.
            val back = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(a.until!!), ZoneId.of("America/Los_Angeles"))
            assertEquals(0, back.hour)
            assertEquals(CloudChain.State.NO_CREDIT, chain.status(links[1]).state)
            assertEquals(CloudChain.State.OK, chain.status(links[2]).state)
            assertEquals(CloudChain.State.NOT_SET_UP, chain.status(links[3]).state)
        }

    @Test
    fun theSameProviderMayAppearTwice() =
        runTest {
            // Same preset, two keys: the second answers when the first is at its limit.
            val first =
                CloudChain.Link(
                    "main",
                    "Gemini",
                    CloudConfig(Protocol.OPENAI, "https://one.example.com/v1", "m", "key-1", rpm = 600),
                )
            val second =
                CloudChain.Link(
                    "fb:x",
                    "Fallback 1 · Gemini",
                    CloudConfig(Protocol.OPENAI, "https://two.example.com/v1", "m", "key-2", rpm = 600),
                )
            val fakes = mapOf("main" to Fake(dailyQuota), "fb:x" to Fake(ok("second key")))
            val switches = mutableListOf<CloudChain.Switch>()
            assertEquals("second key", engine(listOf(first, second), fakes, switches).complete(request))
            assertEquals("fb:x", switches.single().to?.id)
        }

    @Test
    fun whenEveryProviderRestsCodexPausesUntilTheFirstReturns() =
        runTest {
            val links = listOf(link("a"), link("b"))
            val longWait = CloudEngine.Response(429, """{"error":{"message":"Please try again in 7m12.5s"}}""", null)
            val fakes = mapOf("a" to Fake(dailyQuota), "b" to Fake(longWait, ok("b again")))
            val switches = mutableListOf<CloudChain.Switch>()
            val engine = engine(links, fakes, switches)
            try {
                engine.complete(request)
                fail("expected every provider to be resting")
            } catch (e: CloudUnavailable) {
                assertTrue(e.temporary)
                assertTrue(e.message!!, e.message!!.startsWith("All 2 providers are resting"))
                // b said about seven minutes; that's sooner than a's midnight reset.
                assertEquals(chain.status(links[1]).until, e.resumeAt)
            }
            assertNull(switches.last().to)

            // Once b's wait is over it is asked again, and answers.
            now = chain.status(links[1]).until!! + 1
            assertEquals(CloudChain.State.OK, chain.status(links[1]).state)
            assertEquals("b again", engine.complete(request))
        }

    @Test
    fun noConnectionOrTheReadersOwnCapDoesNotSwitch() =
        runTest {
            val links = listOf(link("a"), link("b"))
            val capped =
                object : CloudEngine.Usage {
                    override fun beforeRequest(): Unit =
                        throw CloudUnavailable("Today's limit is used up.", true, kind = CloudUnavailable.Kind.OWN_LIMIT)

                    override fun recorded(tokens: Int) = Unit
                }
            val switches = mutableListOf<CloudChain.Switch>()
            val engine = ChainEngine(links, chain, { CloudEngine(it, capped, Fake(ok("never"))) }) { switches += it }
            try {
                engine.complete(request)
                fail("expected the reader's own cap")
            } catch (e: CloudUnavailable) {
                assertEquals(CloudUnavailable.Kind.OWN_LIMIT, e.kind)
            }
            assertTrue(switches.isEmpty())
            assertEquals(CloudChain.State.OK, chain.status(links[0]).state)
        }

    @Test
    fun manyRequestsFailingAtOnceMakeOneSwitch() =
        runTest {
            val links = listOf(link("a"), link("b"))
            val fakes = mapOf("a" to Fake(dailyQuota), "b" to Fake(ok("b")))
            val switches = mutableListOf<CloudChain.Switch>()
            val engine = engine(links, fakes, switches)
            val answers = engine.completeAll(List(6) { request }) { _, _ -> }
            assertEquals(List(6) { "b" }, answers)
            assertEquals(1, switches.size)
        }

    @Test
    fun changedSettingsGiveEveryProviderAnotherGo() =
        runTest {
            val links = listOf(link("a"), link("b"))
            engine(links, mapOf("a" to Fake(badKey), "b" to Fake(ok("b"))), mutableListOf()).complete(request)
            assertEquals(CloudChain.State.ERROR, chain.status(links[0]).state)
            assertNull(chain.status(links[0]).until)
            chain.reset()
            assertEquals(CloudChain.State.OK, chain.status(links[0]).state)
        }
}
