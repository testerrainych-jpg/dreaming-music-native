package com.dreaming.music

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** hsl(h s% l%) seperti CSS. s dan l dalam persen. */
fun hsl(h: Float, s: Float, l: Float, a: Float = 1f): Color =
    Color.hsl(((h % 360f) + 360f) % 360f, (s / 100f).coerceIn(0f, 1f), (l / 100f).coerceIn(0f, 1f), a)

/** Palet warna = variabel CSS :root / html.dk pada versi web. */
class Pal(val h: Float, val dk: Boolean) {
    val p = hsl(h, 82f, 70f)
    val pd = hsl(h, 70f, 60f)
    val bg = if (dk) hsl(h, 22f, 10f) else hsl(h, 100f, 96f)
    private val chSolid = if (dk) hsl(h, 18f, 22f) else hsl(h, 90f, 91f)
    /** mode kaca: chip/kotak dalam dibuat bening supaya ikut tampak seperti kaca (bukan kotak solid di atas kaca) */
    private val chGlass = if (dk) Color(1f, 1f, 1f, .10f) else hsl(h, 60f, 50f, .10f)
    val ch: Color get() = if (Dm.glass) chGlass else chSolid
    val bd = if (dk) hsl(h, 18f, 25f) else hsl(h, 90f, 93f)
    val tx = if (dk) hsl(h, 30f, 90f) else hsl(h, 25f, 28f)
    val wh = if (dk) hsl(h, 18f, 15f) else Color.White
    val cw = if (dk) hsl(h, 16f, 15f, .72f) else Color(1f, 1f, 1f, .6f)
    val nb = if (dk) hsl(h, 16f, 13.5f, .94f) else Color(1f, 1f, 1f, .93f)
    val rb = hsl(h, 85f, 76f)
    val dot = hsl(h, 85f, 82f)
    val ab = if (dk) hsl(h, 14f, 25f) else hsl(h, 16f, 94f)
    val au = if (dk) hsl(h, 55f, 52f) else hsl(h, 72f, 67f)
    val inBg = if (dk) hsl(h, 18f, 28f, .7f) else Color(1f, 1f, 1f, 0.6f)
    val rowBg = if (dk) hsl(h, 18f, 30f, .35f) else Color(1f, 1f, 1f, 0.667f)
    val toastBg = tx
    val toastTx = if (dk) hsl(h, 25f, 9f) else Color.White
    /** kaca blur */
    fun glBg(alpha: Float): Color = if (dk) Color(14 / 255f, 19 / 255f, 32 / 255f, alpha) else Color(1f, 1f, 1f, alpha)
    val glBd = if (dk) Color(1f, 1f, 1f, .16f) else Color(1f, 1f, 1f, .6f)
    val shadow = hsl(h, 80f, 70f, .12f)
    val shadowStrong = hsl(h, 70f, 60f, .30f)
}

val LocalPal = compositionLocalOf { Pal(215f, true) }
