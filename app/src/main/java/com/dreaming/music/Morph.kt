package com.dreaming.music

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** Titik sentuh terakhir (koordinat akar) — dipakai sebagai asal animasi transisi bila pemicunya tidak mengirim posisi sendiri. */
object Tr {
    var tapX = -1f
    var tapY = -1f
    var tapT = 0L

    fun recent(maxMs: Long = 1500L): Offset? =
        if (tapX >= 0f && SystemClock.uptimeMillis() - tapT < maxMs) Offset(tapX, tapY) else null
}

/** Merekam posisi tekan pertama tanpa mengonsumsi kejadian (dipasang di akar aplikasi). */
fun Modifier.trackTaps(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Press) {
                val c = e.changes.firstOrNull()
                if (c != null) { Tr.tapX = c.position.x; Tr.tapY = c.position.y; Tr.tapT = SystemClock.uptimeMillis() }
            }
        }
    }
}

fun smooth01(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

/** Persegi bundar [l,t,r,b] dengan radius sudut seragam [rad] (px). Lingkaran = persegi dengan rad = sisi/2: dipotong lewat jalur cepat RRect (bukan Path). */
class RRectShape(private val l: Float, private val t: Float, private val r: Float, private val b: Float, private val rad: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rr = rad.coerceIn(0f, minOf(r - l, b - t) / 2f)
        return Outline.Rounded(RoundRect(l, t, r, b, CornerRadius(rr, rr)))
    }
}

/** Lingkaran yang membesar dari titik (cx, cy) — dipakai membuka halaman musik dari tombol Cari. */
fun RevealShape(cx: Float, cy: Float, r: Float): Shape = RRectShape(cx - r, cy - r, cx + r, cy + r, r)
