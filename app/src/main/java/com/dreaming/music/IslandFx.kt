package com.dreaming.music

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/** Kurva easing = variabel CSS island.html. */
object IE {
    val smooth = CubicBezierEasing(.22f, 1f, .36f, 1f)
    val spring = CubicBezierEasing(.22f, 1.18f, .34f, 1f)
    val ease = CubicBezierEasing(.3f, .7f, .2f, 1f)
    val pop = CubicBezierEasing(.3f, 1.32f, .5f, 1f)
    val ncur = CubicBezierEasing(.32f, .08f, .18f, .94f)
    val lcurN = CubicBezierEasing(.82f, .06f, .68f, .92f)
    val lcurP = CubicBezierEasing(.6f, 0f, .8f, .5f)
    val easeIn = CubicBezierEasing(.42f, 0f, 1f, 1f)
}

internal fun nowMs(): Long = System.nanoTime() / 1_000_000L

/**
 * Satu properti CSS yang bertransisi. `to()` = perubahan nilai target (mulai dari nilai saat ini, seperti browser),
 * `snap()` = loncat tanpa transisi. Dilangkahkan oleh satu loop frame di IslCtl.
 */
internal class Cv(init: Float, private val kick: () -> Unit) {
    var v by mutableFloatStateOf(init); private set
    var tgt = init; private set
    private var from = init
    private var t0 = 0L
    private var dur = 0
    private var dl = 0
    private var e: Easing = LinearEasing
    var running = false; private set

    fun snap(x: Float) { v = x; tgt = x; running = false }
    fun to(x: Float, ms: Int, e: Easing, delayMs: Int = 0) {
        if (x == tgt) return
        tgt = x; from = v; t0 = nowMs(); dur = ms; dl = delayMs; this.e = e; running = true
        kick()
    }
    fun step(now: Long): Boolean {
        if (!running) return false
        val t = now - t0 - dl
        if (t < 0) return true
        if (t >= dur) { v = tgt; running = false; return false }
        v = from + (tgt - from) * e.transform(t.toFloat() / dur)
        return true
    }
}

internal class IslC(h: Float, val dark: Boolean, val black: Boolean) {
    val p = hsl(h, 82f, 70f)
    val pd = hsl(h, 70f, 60f)
    val ch = if (black) Color.White.copy(alpha = .14f) else if (dark) hsl(h, 18f, 22f) else hsl(h, 90f, 91f)
    val bd = if (black) hsl(h, 50f, 75f, .28f) else if (dark) hsl(h, 18f, 25f) else hsl(h, 90f, 93f)
    val tx = if (black) Color.White else if (dark) hsl(h, 30f, 90f) else hsl(h, 25f, 28f)
    val body = if (black) Color(0xFF050304) else if (dark) hsl(h, 16f, 13.5f, .97f) else Color.White.copy(alpha = .97f)
    val mut = if (black) Color.White.copy(alpha = .5f) else if (dark) hsl(h, 30f, 90f, .5f) else hsl(h, 22f, 32f, .5f)
    val glow = if (black) hsl(h, 85f, 62f, .28f) else if (dark) hsl(h, 70f, 50f, .32f) else hsl(h, 80f, 70f, .34f)
    val nb = if (black) Color.Black else if (dark) hsl(h, 22f, 12f) else hsl(h, 100f, 98.5f)
    val nsh = if (black) Color.Transparent else if (dark) Color.Black.copy(alpha = .45f) else hsl(h, 70f, 45f, .28f)
    val sh2 = hsl(h, 40f, 30f, .18f)
    val ph = hsl(h, 85f, 80f)
    val bw = if (black) 1.5f else 2f
    val ly = if (dark || black) p else pd
}

/** Siluet notch (fungsi nshape pada versi web). w,h dalam dp; hasil dalam px. */
internal fun notchPathDp(w: Float, h: Float, d: Float): Path {
    val frx = 9f; val fry = 12f
    val ryf = min(fry, h * .42f); val rxf = ryf * frx / fry
    val s = ((h - 34f * .6f) / (34f * .4f)).coerceIn(0f, 1f)
    val rby = max(0f, min(30f, min(h * .41f, h - ryf - .5f)))
    val rbx = min(w / 2f, rby * (1f + 2.4f * (1f - s)))
    val xl = frx; val xr = frx + w
    val p = Path()
    p.moveTo((xl - rxf) * d, 0f)
    p.arcTo(Rect((xl - 2 * rxf) * d, 0f, xl * d, 2 * ryf * d), -90f, 90f, false)
    p.lineTo(xl * d, (h - rby) * d)
    p.arcTo(Rect(xl * d, (h - 2 * rby) * d, (xl + 2 * rbx) * d, h * d), 180f, -90f, false)
    p.lineTo((xr - rbx) * d, h * d)
    p.arcTo(Rect((xr - 2 * rbx) * d, (h - 2 * rby) * d, xr * d, h * d), 90f, -90f, false)
    p.lineTo(xr * d, ryf * d)
    p.arcTo(Rect(xr * d, 0f, (xr + 2 * rxf) * d, 2 * ryf * d), 180f, 90f, false)
    p.close()
    return p
}

/** --rbx milik #isl pada mode notch (dp). */
internal fun notchRbx(w: Float, h: Float): Float {
    val ryf = min(12f, h * .42f)
    val s = ((h - 34f * .6f) / (34f * .4f)).coerceIn(0f, 1f)
    val rby = max(0f, min(30f, min(h * .41f, h - ryf - .5f)))
    val rbx = min(w / 2f, rby * (1f + 2.4f * (1f - s)))
    return max(rbx, rby)
}

private val blurs = HashMap<Int, BlurMaskFilter>()

/** CSS blur(B px) = gaussian sigma B/2; BlurMaskFilter.radius = (sigma-.5)/.57735 */
private fun cssBlur(bPx: Float): BlurMaskFilter? {
    val sigma = bPx / 2f
    if (sigma <= .5f) return null
    val r = (sigma - .5f) / .57735f
    return blurs.getOrPut((r * 10f).toInt()) { BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL) }
}

/** box-shadow: 0 dy blur color -- bagian di luar bentuk saja (seperti CSS). Semua parameter dalam px. */
internal fun DrawScope.cssShadow(color: Color, shape: Path, dyPx: Float, blurPx: Float, outsideOnly: Boolean = true) {
    if (color.alpha <= 0f) return
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.color = color.toArgb()
    paint.maskFilter = cssBlur(blurPx)
    val drawIt = {
        drawIntoCanvas { c ->
            c.nativeCanvas.save()
            c.nativeCanvas.translate(0f, dyPx)
            c.nativeCanvas.drawPath(shape.asAndroidPath(), paint)
            c.nativeCanvas.restore()
        }
    }
    if (outsideOnly) clipPath(shape, ClipOp.Difference) { drawIt() } else drawIt()
}

internal fun rrPath(l: Float, t: Float, r: Float, b: Float, rx: Float): Path {
    val p = Path()
    val rad = min(rx, min((r - l) / 2f, (b - t) / 2f)).coerceAtLeast(0f)
    p.addRoundRect(RoundRect(l, t, r, b, CornerRadius(rad, rad)))
    return p
}

internal fun Modifier.fadeEdgesFx(horizontal: Boolean, frac: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val b = if (horizontal) Brush.horizontalGradient(0f to Color.Transparent, frac to Color.Black, (1f - frac) to Color.Black, 1f to Color.Transparent)
        else Brush.verticalGradient(0f to Color.Transparent, frac to Color.Black, (1f - frac) to Color.Black, 1f to Color.Transparent)
        drawRect(b, blendMode = BlendMode.DstIn)
    }

/** filter: saturate(1-.3t) brightness(1-.04t) -- redup saat lagu tidak diputar. t 0..1 */
internal fun Modifier.artFilter(t: Float): Modifier = if (t <= 0f) this else this.drawWithContent {
    val m = ColorMatrix()
    m.setToSaturation(1f - .3f * t)
    val b = 1f - .04f * t
    m.timesAssign(ColorMatrix(floatArrayOf(b, 0f, 0f, 0f, 0f, 0f, b, 0f, 0f, 0f, 0f, 0f, b, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    val pt = Paint().apply { colorFilter = ColorFilter.colorMatrix(m) }
    drawIntoCanvas { c ->
        c.saveLayer(Rect(Offset.Zero, size), pt)
        drawContent()
        c.restore()
    }
}

/** Set ikon island.html (path berbeda dari set ikon app pada beberapa ikon: chat, moon). */
private val IP = mapOf(
    "play" to "M7 4l13 8-13 8z", "pause" to "M6 4h4v16H6zM14 4h4v16h-4z", "prev" to "M6 5h2v14H6zM20 5v14L9 12z", "next" to "M16 5h2v14h-2zM4 5v14l11-7z",
    "music" to "M9 18V5l12-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM21 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z",
    "chat" to "M21 12a8 8 0 0 1-11.5 7.2L3 21l1.8-5.5A8 8 0 1 1 21 12zM8.5 10h7M8.5 13.5h4.5",
    "ext" to "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3",
    "sun" to "M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM12 1v2M12 21v2M4.22 4.22l1.42 1.42M18.36 18.36l1.42 1.42M1 12h2M21 12h2M4.22 19.78l1.42-1.42M18.36 5.64l1.42-1.42",
    "sunrise" to "M17 18a5 5 0 0 0-10 0M12 2v7M4.22 10.22l1.42 1.42M1 18h2M21 18h2M18.36 11.64l1.42-1.42M23 22H1M8 6l4-4 4 4",
    "sunset" to "M17 18a5 5 0 0 0-10 0M12 9V2M4.22 10.22l1.42 1.42M1 18h2M21 18h2M18.36 11.64l1.42-1.42M23 22H1M16 5l-4 4-4-4",
    "moon" to "M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z",
    "plus" to "M12 5v14M5 12h14", "clock" to "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2"
)
private val IPP = HashMap<String, Path>()
private val IF = setOf("play", "pause", "prev", "next")

@Composable
internal fun IIc(name: String, sz: Float, tint: Color, modifier: Modifier = Modifier) {
    val path = IPP.getOrPut(name) { PathParser().parsePathString(IP[name] ?: "").toPath() }
    val f = name in IF
    Canvas(modifier.size(sz.dp)) {
        scale(size.width / 24f, size.width / 24f, pivot = Offset.Zero) {
            if (f) drawPath(path, tint)
            else drawPath(path, tint, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}


/**
 * Seperti `requiredSize`, tetapi isi tidak digeser ke tengah bila induk lebih kecil (CSS: kotak absolut menempel di kiri-atas dan
 * terpotong oleh induk). Ukuran yang dilaporkan ke induk dibatasi oleh constraint, isi tetap diukur penuh.
 */
internal fun Modifier.fixed(w: Dp, h: Dp): Modifier = layout { m, cons ->
    val pl = m.measure(Constraints.fixed(max(0, w.roundToPx()), max(0, h.roundToPx())))
    layout(pl.width.coerceIn(cons.minWidth, cons.maxWidth), pl.height.coerceIn(cons.minHeight, cons.maxHeight)) { pl.place(0, 0) }
}
