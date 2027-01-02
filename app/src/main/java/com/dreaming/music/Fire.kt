package com.dreaming.music

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Warna api per tingkat streak: 0 jingga, 1 merah (30 hari), 2 biru (100), 3 ungu (200), 4 emas (300+). Daftar warna: atas -> bawah. */
class FirePal(val outer: List<Color>, val mid: List<Color>, val core: List<Color>, val glow: Color, val ember: Color, val icon: Color, val name: String)

object FireTheme {
    private fun c(v: Long) = Color(v)
    val tiers = listOf(
        FirePal(listOf(c(0xFFFF9A1F), c(0xFFE53900)), listOf(c(0xFFFFD54A), c(0xFFFF9800)), listOf(c(0xFFFFFFFF), c(0xFFFFE082)), c(0xFFFF7A00), c(0xFFFFC857), c(0xFFFF8A1F), "jingga"),
        FirePal(listOf(c(0xFFFF5A5A), c(0xFF8E0000)), listOf(c(0xFFFF9A7A), c(0xFFD50000)), listOf(c(0xFFFFF0F0), c(0xFFFF9C94)), c(0xFFFF2A2A), c(0xFFFF8A80), c(0xFFFF3B3B), "merah"),
        FirePal(listOf(c(0xFF4FB0FF), c(0xFF0B2A8F)), listOf(c(0xFF9AD2FF), c(0xFF1A78DA)), listOf(c(0xFFFFFFFF), c(0xFFB9E4FF)), c(0xFF2E9BFF), c(0xFF8FD0FF), c(0xFF3AA0FF), "biru"),
        FirePal(listOf(c(0xFFC26CD6), c(0xFF35086E)), listOf(c(0xFFE7B0F5), c(0xFF8E24AA)), listOf(c(0xFFFFFFFF), c(0xFFE6C3F0)), c(0xFFA83BD9), c(0xFFE0A8F4), c(0xFFB04FE0), "ungu"),
        FirePal(listOf(c(0xFFFFE066), c(0xFFB86B00)), listOf(c(0xFFFFF4A8), c(0xFFFFB300)), listOf(c(0xFFFFFFFF), c(0xFFFFF3C4)), c(0xFFFFC400), c(0xFFFFE9A0), c(0xFFFFC21A), "emas"),
    )
    /** api padam (streak 0) */
    val off = FirePal(listOf(c(0xFFB0B0B8), c(0xFF45454D)), listOf(c(0xFFCACAD0), c(0xFF63636B)), listOf(c(0xFFF0F0F2), c(0xFFA5A5AC)), c(0xFF777782), c(0xFFA0A0A8), c(0xFF8C8C96), "padam")

    fun of(tier: Int): FirePal = tiers[tier.coerceIn(0, tiers.size - 1)]
    fun tierName(tier: Int): String = when (tier) { 1 -> "merah"; 2 -> "biru"; 3 -> "ungu"; 4 -> "emas"; else -> "jingga" }
}

private class Tg(val dx: Float, val w: Float, val h: Float, val ph: Float, val sp: Float)

private val OUTER = listOf(Tg(-.36f, .34f, .50f, 0f, 1f), Tg(-.19f, .42f, .76f, 1.3f, 1.12f), Tg(0f, .58f, 1f, 2.1f, .92f), Tg(.2f, .42f, .72f, 3.4f, 1.2f), Tg(.37f, .32f, .46f, 4.2f, 1.06f))
private val MID = listOf(Tg(-.15f, .34f, .64f, .7f, 1.05f), Tg(0f, .48f, .86f, 1.9f, .95f), Tg(.16f, .32f, .58f, 3.1f, 1.15f))
private val CORE = listOf(Tg(-.05f, .34f, .56f, 2.4f, 1.1f), Tg(.06f, .30f, .46f, 4.0f, 1.2f))

private fun tongue(cx: Float, baseY: Float, w: Float, h: Float, sway: Float): Path {
    val path = Path()
    path.moveTo(cx - w * .5f, baseY)
    path.cubicTo(cx - w * .78f, baseY - h * .30f, cx - w * .22f + sway * .45f, baseY - h * .66f, cx + sway, baseY - h)
    path.cubicTo(cx + w * .22f + sway * .45f, baseY - h * .66f, cx + w * .78f, baseY - h * .30f, cx + w * .5f, baseY)
    path.close()
    return path
}

private fun hash(i: Int): Float { var x = i * 374761393 + 668265263; x = (x xor (x ushr 13)) * 1274126177; return ((x xor (x ushr 16)) and 0xFFFF) / 65535f }

/**
 * Api besar yang berkobar: tiga lapis lidah api (luar, tengah, inti) bergoyang tak beraturan + cahaya berdenyut + percikan.
 * [tier] 0..4 memilih warna; [lit] = false menampilkan api padam (kecil, abu-abu, tanpa percikan).
 */
@Composable
fun FireView(tier: Int, modifier: Modifier = Modifier, lit: Boolean = true) {
    val pal = if (lit) FireTheme.of(tier) else FireTheme.off
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var t0 = -1L
        var last = 0L
        // 30 gambar per detik sudah mulus untuk kobaran api; diam selama transisi pemutar agar morph tidak terbebani
        while (true) withFrameNanos { if (t0 < 0) t0 = it; if (it - last >= 30_000_000L && !Np.g.isRunning) { last = it; clock.floatValue = (it - t0) / 1_000_000_000f } }
    }
    Canvas(modifier) {
        val t = clock.floatValue
        val W = size.width; val H = size.height
        val cx = W / 2f
        val base = H * .93f
        val k = if (lit) 1f else .52f
        val fh = H * .80f * k
        val fw = W * .66f * (if (lit) 1f else .8f)
        val pulse = .5f + .5f * sin(t * 3.1f)
        // cahaya
        drawCircle(Brush.radialGradient(listOf(pal.glow.copy(alpha = (if (lit) .40f else .16f) + .10f * pulse), Color.Transparent), Offset(cx, base - fh * .38f), fh * .95f), fh * .95f, Offset(cx, base - fh * .38f))
        // bara di dasar
        drawOval(Brush.radialGradient(listOf(pal.glow.copy(alpha = .55f), Color.Transparent), Offset(cx, base), fw * .62f), Offset(cx - fw * .62f, base - fh * .05f), androidx.compose.ui.geometry.Size(fw * 1.24f, fh * .10f))
        fun layer(list: List<Tg>, cols: List<Color>, hs: Float, ws: Float, alpha: Float) {
            val br = Brush.verticalGradient(cols, startY = base - fh * hs, endY = base)
            for (g in list) {
                val flick = 1f + .075f * sin(2f * PI.toFloat() * (.85f * t * g.sp + g.ph)) + .04f * sin(2f * PI.toFloat() * (2.3f * t * g.sp + g.ph * 2f))
                val w = g.w * fw * ws
                val h = g.h * fh * hs * flick
                val sway = w * .42f * sin(2f * PI.toFloat() * (.52f * t * g.sp + g.ph)) + w * .12f * sin(2f * PI.toFloat() * (1.7f * t + g.ph))
                drawPath(tongue(cx + g.dx * fw * ws, base, w, h, sway), br, alpha = alpha)
            }
        }
        layer(OUTER, pal.outer, 1f, 1f, 1f)
        layer(MID, pal.mid, .74f, .78f, .96f)
        layer(CORE, pal.core, .46f, .58f, .96f)
        // percikan
        if (lit) {
            val n = 16
            for (i in 0 until n) {
                val sp = .28f + hash(i * 7 + 1) * .34f
                val q = (t * sp + hash(i * 13 + 5)) % 1f
                val drift = (hash(i * 3 + 9) - .5f) * 2f
                val x = cx + drift * fw * .42f * q + sin(t * 2.2f + i) * fw * .05f * q
                val y = base - fh * (.2f + 1.05f * q)
                val r = (1.2f + hash(i * 5 + 2) * 2.6f) * (1f - q) * (W / 170f).coerceIn(.7f, 2.2f)
                if (r > .2f) drawCircle(pal.ember.copy(alpha = (1f - q) * .95f), r, Offset(x, y))
            }
            if (tier >= 4) {
                // kilau emas
                for (i in 0 until 6) {
                    val ph = (t * .55f + hash(i * 11 + 3)) % 1f
                    val a = (1f - abs(ph * 2f - 1f)).coerceIn(0f, 1f)
                    val x = cx + (hash(i * 17 + 4) - .5f) * W * .95f
                    val y = base - fh * (.15f + .95f * hash(i * 19 + 6))
                    val s = (4f + 7f * a) * (W / 170f).coerceIn(.7f, 2f)
                    drawLine(pal.ember.copy(alpha = a), Offset(x - s, y), Offset(x + s, y), 2.2f)
                    drawLine(pal.ember.copy(alpha = a), Offset(x, y - s), Offset(x, y + s), 2.2f)
                }
            }
        }
    }
}

/** Ikon api kecil berwarna sesuai tingkat. */
@Composable
fun FlameIcon(tier: Int, sz: Float, lit: Boolean = true, modifier: Modifier = Modifier) {
    val c = if (lit) FireTheme.of(tier).icon else FireTheme.off.icon
    KIc("flame", sz, c, modifier, sw = 1.6f, fill = true)
}
