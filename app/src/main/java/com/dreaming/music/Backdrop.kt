package com.dreaming.music

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.rememberGraphicsLayer

/**
 * `backdrop-filter: blur(var(--glb)) saturate(1.45)` sungguhan (html.gl .kn-nav/.kn-mini): isi di bawah panel
 * direkam ke satu layer lalu panel menggambar salinannya yang diburamkan (API 31+; di bawah itu hanya warna kaca).
 */
@Stable
class Backdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var tick by mutableIntStateOf(0)
    var n = 0
}

@Composable
fun rememberBackdrop(): Backdrop {
    val l = rememberGraphicsLayer()
    return remember { Backdrop(l) }
}

/** Tandai konten yang menjadi sumber blur (semua yang digambar di dalamnya, termasuk latar). */
fun Modifier.backdropSource(b: Backdrop): Modifier = this
    .onGloballyPositioned { b.origin = it.positionInRoot() }
    .drawWithContent {
        b.layer.record { this@drawWithContent.drawContent() }
        drawLayer(b.layer)
        b.n += 1
        b.tick = b.n   // hanya menulis state -> panel kaca ikut digambar ulang (tertinggal 1 frame)
    }

/** Gambar salinan buram backdrop untuk panel yang berada di [pos] (posisi root, px). */
fun DrawScope.drawBackdrop(b: Backdrop, bl: GraphicsLayer, pos: Offset, sigmaPx: Float, sat: Float = 1.45f) {
    if (Build.VERSION.SDK_INT < 31) return
    b.tick   // berlangganan: gambar ulang saat sumber berubah (mis. daftar digulir)
    val s = sigmaPx.coerceAtLeast(0.01f)
    bl.renderEffect = BlurEffect(s, s, TileMode.Clamp)
    bl.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(sat) })
    bl.clip = true
    bl.record {
        translate(-(pos.x - b.origin.x), -(pos.y - b.origin.y)) { drawLayer(b.layer) }
    }
    drawLayer(bl)
}
