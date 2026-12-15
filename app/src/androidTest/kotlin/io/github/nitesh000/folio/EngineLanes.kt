package io.github.nitesh000.folio

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nitesh000.codex.extract.Chunk
import io.github.nitesh000.codex.extract.ExtractionParser
import io.github.nitesh000.codex.extract.ExtractionResult
import io.github.nitesh000.codex.extract.Prompts
import io.github.nitesh000.folio.llama.LlamaEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The real llama.cpp engine on a device: the same passages read one at a time and two side by side must all
 * come back as Codex JSON, and side by side must not be slower. Needs a small GGUF model; run with
 * `-e model /data/local/tmp/model.gguf` (see .github/workflows/engine.yml). Skipped without one.
 */
@RunWith(AndroidJUnit4::class)
class EngineLanes {
    private val passages =
        listOf(
            listOf(
                "Lin Feng was a servant boy in Green Stone Village.",
                "Every morning he carried water for the Zhao family, whose son mocked him.",
            ),
            listOf(
                "Elder Mo Yan of the Azure Cloud Sect arrived on a white crane.",
                "She tested the village children and chose Lin Feng, to everyone's surprise.",
            ),
            listOf(
                "At the sect, Lin Feng reached the first stage of Qi Condensation within a month.",
                "His friend Su Mei, a fellow outer disciple, warned him about Senior Brother Han.",
            ),
            listOf(
                "Han Tao, the strongest outer disciple, challenged Lin Feng to a duel on the Sword Platform.",
                "Lin Feng lost, but he learned the Flowing Cloud Palm by watching Han Tao fight.",
            ),
        )

    @Test
    fun lanesAnswerTheSameWork() =
        runBlocking {
            val path = InstrumentationRegistry.getArguments().getString("model")
            assumeTrue("no model given", path != null && File(path).exists())
            val model = File(path!!)
            val requests =
                passages.mapIndexed { i, p -> Prompts.extraction(Chunk(i, 0, p), "Chapter ${i + 1}", emptyList(), 400) }

            suspend fun run(lanes: Int): Pair<List<String>, Long> =
                LlamaEngine(model, contextTokens = 2048, threads = 4, lanes = lanes).use { engine ->
                    engine.complete(requests.first()) // load and warm the shared instructions
                    val order = mutableListOf<Int>()
                    val start = SystemClock.elapsedRealtime()
                    val out = engine.completeAll(requests) { i, _ -> synchronized(order) { order += i } }
                    val ms = SystemClock.elapsedRealtime() - start
                    assertEquals("every answer reported once", requests.indices.toSet(), order.toSet())
                    out to ms
                }

            val (one, oneMs) = run(1)
            val (two, twoMs) = run(2)
            val same = one.indices.count { one[it] == two[it] }
            val report =
                "1 lane: ${oneMs}ms, 2 lanes: ${twoMs}ms (${"%.2f".format(oneMs.toDouble() / twoMs)}x); " +
                    "$same of ${one.size} answers identical"
            File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "engine.txt")
                .writeText(report + "\n\n" + one.indices.joinToString("\n\n") { "#$it\n1: ${one[it]}\n2: ${two[it]}" })
            for ((i, text) in (one + two).withIndex()) {
                assertTrue("answer $i is not Codex JSON: $text", ExtractionParser.parse(text) != ExtractionResult.EMPTY)
            }
            assertTrue("two lanes slower than one: $report", twoMs <= oneMs * 11 / 10)
        }
}
