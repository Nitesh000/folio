package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Banner art for the Codex categories, drawn in code like the rest of Folio's sketches (no image files, so nothing
 * added to the download): wavering ink lines gone over twice, with a wash of colour. One shared set for every book.
 * Scenes sit in a 250 × 100 box anchored to the right, leaving the left free for a title.
 */
enum class BannerArt { CHARACTERS, WORLD, GROUPS, POWERS, TECHNIQUES, ITEMS, CONCEPTS, NOTES }

private class Ink(
    private val scope: DrawScope,
    private val ink: Color,
    seed: Int,
) {
    private val random = Random(seed)
    private val u = scope.size.height / 100f
    private val left = scope.size.width - 250 * u

    private fun p(
        x: Float,
        y: Float,
    ) = Offset(left + x * u, y * u)

    private fun jitter() = (random.nextFloat() - 0.5f) * 1.4f

    fun line(
        vararg points: Pair<Float, Float>,
        close: Boolean = false,
        color: Color = ink,
        weight: Float = 1f,
    ) = path(points.toList(), close, color, weight)

    fun path(
        points: List<Pair<Float, Float>>,
        close: Boolean = false,
        color: Color = ink,
        weight: Float = 1f,
    ) {
        repeat(2) { pass ->
            val path = Path()
            val pts = if (close) points + points.first() else points
            pts.forEachIndexed { i, (x, y) ->
                val at = p(x + jitter(), y + jitter())
                if (i == 0) {
                    path.moveTo(at.x, at.y)
                } else {
                    val (px, py) = pts[i - 1]
                    val mid = p((px + x) / 2 + jitter(), (py + y) / 2 + jitter())
                    path.quadraticTo(mid.x, mid.y, at.x, at.y)
                }
            }
            scope.drawPath(
                path,
                color.copy(alpha = color.alpha * if (pass == 0) 0.85f else 0.4f),
                style = Stroke(width = (if (pass == 0) 1.5f else 1f) * weight * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }

    fun wash(
        color: Color,
        points: List<Pair<Float, Float>>,
        alpha: Float = 0.3f,
    ) {
        val path = Path()
        points.forEachIndexed { i, (x, y) ->
            val at = p(x + jitter() * 2, y + jitter() * 2)
            if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        path.close()
        scope.drawPath(path, color.copy(alpha = alpha))
    }

    fun ring(
        cx: Float,
        cy: Float,
        r: Float,
        from: Double = 0.0,
        to: Double = 2 * PI,
        steps: Int = 16,
    ): List<Pair<Float, Float>> =
        (0..steps).map { i ->
            val a = from + (to - from) * i / steps
            (cx + r * cos(a)).toFloat() to (cy + r * sin(a)).toFloat()
        }

    fun circle(
        cx: Float,
        cy: Float,
        r: Float,
        color: Color = ink,
        fill: Color? = null,
    ) {
        val pts = ring(cx, cy, r)
        fill?.let { wash(it, pts) }
        path(pts, color = color)
    }

    fun star(
        x: Float,
        y: Float,
        r: Float,
        color: Color,
    ) {
        line(x to y - r, x to y + r, color = color)
        line(x - r to y, x + r to y, color = color)
        line(x - r * 0.6f to y - r * 0.6f, x + r * 0.6f to y + r * 0.6f, color = color, weight = 0.6f)
        line(x - r * 0.6f to y + r * 0.6f, x + r * 0.6f to y - r * 0.6f, color = color, weight = 0.6f)
    }
}

private fun Ink.draw(
    art: BannerArt,
    accent: Color,
) {
    when (art) {
        BannerArt.CHARACTERS -> {
            fun bust(
                cx: Float,
                top: Float,
                r: Float,
                fill: Boolean,
            ) {
                val body =
                    listOf(cx - 2.3f * r to 104f, cx - 1.9f * r to top + 3.2f * r, cx - r to top + 2.4f * r, cx + r to top + 2.4f * r)
                val shoulders = body + listOf(cx + 1.9f * r to top + 3.2f * r, cx + 2.3f * r to 104f)
                if (fill) wash(accent, shoulders)
                path(shoulders)
                circle(cx, top + r, r, fill = if (fill) accent else null)
            }
            bust(148f, 36f, 11f, fill = false)
            bust(236f, 40f, 10f, fill = false)
            bust(192f, 16f, 15f, fill = true)
            star(118f, 22f, 5f, accent)
        }

        BannerArt.WORLD -> {
            circle(128f, 24f, 9f, color = accent, fill = accent)
            val range = listOf(96f to 92f, 132f to 50f, 152f to 66f, 184f to 22f, 214f to 60f, 230f to 44f, 262f to 92f)
            wash(accent, range, alpha = 0.18f)
            path(range)
            line(176f to 32f, 184f to 38f, 192f to 31f)
            line(224f to 50f, 230f to 54f, 236f to 50f)
            line(150f to 104f, 176f to 84f, 168f to 76f, 186f to 66f)
            // A little house by the river.
            line(204f to 92f, 204f to 78f, 212f to 70f, 220f to 78f, 220f to 92f)
            line(210f to 92f, 210f to 84f, 214f to 84f, 214f to 92f, weight = 0.7f)
        }

        BannerArt.GROUPS -> {
            wash(accent, listOf(150f to 44f, 220f to 44f, 220f to 100f, 150f to 100f), alpha = 0.16f)
            line(150f to 100f, 150f to 34f)
            line(220f to 100f, 220f to 34f)
            line(136f to 26f, 160f to 31f, 210f to 31f, 234f to 26f, weight = 1.4f)
            line(142f to 44f, 228f to 44f)
            line(185f to 31f, 185f to 44f)
            line(244f to 100f, 244f to 14f)
            val flag = listOf(244f to 14f, 270f to 21f, 244f to 30f)
            wash(accent, flag, alpha = 0.6f)
            path(flag, close = true, color = accent)
            line(112f to 100f, 112f to 40f)
            val small = listOf(112f to 40f, 130f to 46f, 112f to 52f)
            wash(accent, small, alpha = 0.4f)
            path(small, close = true, color = accent)
        }

        BannerArt.POWERS -> {
            val steps = ArrayList<Pair<Float, Float>>()
            var x = 108f
            var y = 94f
            steps += x to y
            repeat(5) {
                y -= 14f
                steps += x to y
                x += 24f
                steps += x to y
            }
            wash(accent, steps + listOf(x to 94f), alpha = 0.2f)
            path(steps + listOf(x to 94f), close = true)
            star(x + 6f, y - 16f, 8f, accent)
            star(x - 30f, y - 4f, 3.5f, accent)
            line(x - 4f to y - 6f, x + 2f to y - 12f, color = accent, weight = 0.6f)
        }

        BannerArt.TECHNIQUES -> {
            val swirl =
                (0..40).map { i ->
                    val a = i * 0.42
                    val r = 4f + i * 0.85f
                    (190f + r * cos(a)).toFloat() to (52f + r * sin(a)).toFloat()
                }
            path(swirl, color = accent, weight = 1.2f)
            line(116f to 90f, 248f to 12f)
            line(122f to 92f, 250f to 18f, weight = 0.5f)
            star(132f to 30f, 4f, accent)
            star(236f to 82f, 5f, accent)
        }

        BannerArt.ITEMS -> {
            // A sword, a gem and a little bottle.
            line(128f to 94f, 176f to 16f, weight = 1.2f)
            line(136f to 66f, 160f to 80f)
            line(124f to 102f, 132f to 88f, weight = 1.6f)
            val gem = ring(210f, 52f, 18f, from = -PI / 2, to = 3 * PI / 2, steps = 6)
            wash(accent, gem, alpha = 0.45f)
            path(gem, color = accent)
            line(192f to 46f, 228f to 46f, color = accent, weight = 0.6f)
            line(210f to 34f, 200f to 46f, 210f to 70f, 220f to 46f, 210f to 34f, color = accent, weight = 0.6f)
            val bottle = listOf(240f to 64f, 240f to 72f, 232f to 82f, 232f to 96f, 256f to 96f, 256f to 82f, 248f to 72f, 248f to 64f)
            wash(accent, bottle.drop(2), alpha = 0.3f)
            path(bottle)
            line(238f to 62f, 250f to 62f)
        }

        BannerArt.CONCEPTS -> {
            val sheet = listOf(124f to 32f, 228f to 32f, 228f to 82f, 124f to 82f)
            wash(accent, sheet, alpha = 0.14f)
            path(sheet, close = true)
            path(ring(124f, 57f, 25f, from = PI / 2, to = 3 * PI / 2, steps = 10))
            path(ring(228f, 57f, 25f, from = -PI / 2, to = PI / 2, steps = 10))
            circle(176f, 57f, 17f, color = accent)
            path(
                ring(176f, 48.5f, 8.5f, from = -PI / 2, to = PI / 2, steps = 8) +
                    ring(176f, 65.5f, 8.5f, from = -PI / 2, to = -3 * PI / 2, steps = 8),
                color = accent,
            )
            line(140f to 12f, 158f to 6f, 176f to 14f, 198f to 8f, weight = 0.6f, color = accent)
            listOf(140f to 12f, 158f to 6f, 176f to 14f, 198f to 8f).forEach { (sx, sy) -> star(sx, sy, 2.5f, accent) }
        }

        BannerArt.NOTES -> {
            val page = listOf(146f to 12f, 214f to 12f, 214f to 94f, 146f to 94f)
            wash(accent, page, alpha = 0.18f)
            path(page, close = true)
            for (row in 0 until 6) line(156f to 28f + row * 11f, (if (row == 5) 186f else 204f) to 28f + row * 11f, weight = 0.6f)
            line(222f to 90f, 252f to 22f, 258f to 26f, 228f to 92f, close = true)
            line(222f to 90f, 220f to 98f, 228f to 92f)
        }
    }
}

private fun Ink.star(
    at: Pair<Float, Float>,
    r: Float,
    color: Color,
) = star(at.first, at.second, r, color)

/** The art alone, for any box; it keeps to the right-hand side and scales with the height. */
@Composable
fun CodexArt(
    art: BannerArt,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) { Ink(this, ink, art.ordinal * 13 + 5).draw(art, accent) }
}

/** A category's banner: its art on a wash of the category's colour, with the title and a line below it. */
@Composable
fun CategoryBanner(
    art: BannerArt,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    height: Dp = 148.dp,
) {
    val (container, content) = portraitColors(title + "·")
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.horizontalGradient(listOf(container, container.copy(alpha = 0.75f)))),
    ) {
        CodexArt(art, content, accent, Modifier.fillMaxSize().padding(vertical = 10.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp).fillMaxWidth(0.55f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = content)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = content.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
