package io.github.nitesh000.folio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/**
 * Small pencil-sketch illustrations for empty pages, drawn in code (no image files): ink lines that wobble a
 * little and are gone over twice, with a wash of the accent colour, the way a quick drawing in a notebook looks.
 */
private class Sketch(
    private val scope: DrawScope,
    private val ink: Color,
    seed: Int,
) {
    private val random = Random(seed)
    private val u = scope.size.minDimension / 100f

    private fun p(
        x: Float,
        y: Float,
    ) = Offset(x * u + (scope.size.width - 100 * u) / 2, y * u + (scope.size.height - 100 * u) / 2)

    private fun jitter() = (random.nextFloat() - 0.5f) * 1.6f

    /** A slightly wavering pencil line through the points (in a 100 × 100 box), drawn twice. */
    fun line(
        vararg points: Pair<Float, Float>,
        close: Boolean = false,
        color: Color = ink,
    ) {
        repeat(2) { pass ->
            val path = Path()
            val pts = if (close) points.toList() + points.first() else points.toList()
            pts.forEachIndexed { i, (x, y) ->
                val at = p(x + jitter(), y + jitter())
                if (i == 0) {
                    path.moveTo(at.x, at.y)
                } else {
                    val (px, py) = pts[i - 1]
                    val mid = p((px + x) / 2 + jitter() * 1.5f, (py + y) / 2 + jitter() * 1.5f)
                    path.quadraticTo(mid.x, mid.y, at.x, at.y)
                }
            }
            scope.drawPath(
                path,
                color.copy(alpha = color.alpha * if (pass == 0) 0.9f else 0.45f),
                style = Stroke(width = (if (pass == 0) 1.6f else 1.1f) * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    /** A loose wash of colour, like a marker that doesn't quite stay inside the lines. */
    fun wash(
        color: Color,
        vararg points: Pair<Float, Float>,
    ) {
        val path = Path()
        points.forEachIndexed { i, (x, y) ->
            val at = p(x + jitter() * 2, y + jitter() * 2)
            if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        path.close()
        scope.drawPath(path, color.copy(alpha = 0.28f))
    }
}

@Composable
private fun SketchCanvas(
    size: Dp,
    seed: Int,
    draw: Sketch.(accent: Color) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(size)) { Sketch(this, ink, seed).draw(accent) }
}

/** A shelf with a few leaning books and an empty gap: the empty library. */
@Composable
fun SketchShelf(size: Dp = 168.dp) =
    SketchCanvas(size, seed = 7) { accent ->
        wash(accent, 18f to 30f, 30f to 30f, 30f to 78f, 18f to 78f)
        wash(accent.copy(alpha = 0.6f), 44f to 40f, 54f to 37f, 64f to 76f, 54f to 79f)
        line(18f to 30f, 30f to 30f, 30f to 78f, 18f to 78f, close = true)
        line(21f to 38f, 27f to 38f)
        line(21f to 68f, 27f to 68f)
        line(31f to 36f, 41f to 36f, 41f to 78f, 31f to 78f, close = true)
        line(44f to 40f, 54f to 37f, 64f to 76f, 54f to 79f, close = true)
        line(8f to 80f, 92f to 80f)
        line(8f to 84f, 92f to 84f)
        // A little sparkle where the next book goes.
        line(78f to 52f, 78f to 64f)
        line(72f to 58f, 84f to 58f)
    }

/** An open book with a few stars over it: a Codex with nothing in it yet. */
@Composable
fun SketchOpenBook(size: Dp = 168.dp) =
    SketchCanvas(size, seed = 11) { accent ->
        wash(accent, 14f to 40f, 50f to 48f, 86f to 40f, 86f to 78f, 50f to 86f, 14f to 78f)
        line(14f to 40f, 32f to 38f, 50f to 48f, 50f to 86f, 32f to 76f, 14f to 78f, close = true)
        line(50f to 48f, 68f to 38f, 86f to 40f, 86f to 78f, 68f to 76f, 50f to 86f)
        line(22f to 50f, 42f to 54f)
        line(22f to 58f, 42f to 62f)
        line(22f to 66f, 38f to 69f)
        line(58f to 54f, 78f to 50f)
        line(58f to 62f, 78f to 58f)
        listOf(30f to 18f, 52f to 10f, 72f to 20f).forEach { (x, y) ->
            line(x to y - 5f, x to y + 5f, color = accent)
            line(x - 5f to y, x + 5f to y, color = accent)
        }
    }

/** A notepad with a pencil: no highlights or notes yet. */
@Composable
fun SketchNotepad(size: Dp = 140.dp) =
    SketchCanvas(size, seed = 23) { accent ->
        wash(accent, 22f to 16f, 72f to 16f, 72f to 86f, 22f to 86f)
        line(22f to 16f, 72f to 16f, 72f to 86f, 22f to 86f, close = true)
        line(30f to 30f, 64f to 30f)
        line(30f to 40f, 64f to 40f)
        line(30f to 50f, 56f to 50f)
        line(30f to 60f, 48f to 60f)
        line(62f to 76f, 86f to 46f, 92f to 50f, 68f to 80f, close = true)
        line(62f to 76f, 60f to 84f, 68f to 80f)
    }
