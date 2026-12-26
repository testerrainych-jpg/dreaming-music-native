package com.dreaming.music

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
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


/** Backdrop seluruh aplikasi; hanya terisi selama sebuah lembar (sheet) terbuka di mode kaca. */
val LocalAppBd = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Latar lembar bawah (sheet) mengikuti mode kaca: isi di belakang diburamkan sungguhan (API 31+), lalu diberi warna kaca,
 * tepi atas bercahaya. Di mode "Biasa" tetap solid [solid]. [prog] = kemajuan gerak naik (0..1) agar sampel blur
 * mengikuti posisi lembar yang sedang bergeser.
 */
@Composable
fun Modifier.glassSheet(top: Float, solid: Color, backdrop: Backdrop?, prog: () -> Float = { 1f }): Modifier {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(topStart = top.dp, topEnd = top.dp)
    if (!Dm.glass) return this.clip(shape).background(solid)
    val bdl = if (backdrop != null) rememberGraphicsLayer() else null
    val dens = LocalDensity.current.density
    val fill = pal.glBg((Dm.glassAlphaF() + .24f).coerceAtMost(.92f))
    val path = remember { Path() }
    return this.drawBehind {
        val r = top.dp.toPx()
        path.rewind()
        path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r), CornerRadius(r, r), CornerRadius.Zero, CornerRadius.Zero))
        clipPath(path) {
            if (backdrop != null && bdl != null) {
                val pos = Offset((Dm.rootW - size.width) / 2f, Dm.rootH - size.height + size.height * (1f - prog()))
                drawBackdrop(backdrop, bdl, pos, Dm.glassBlur * dens)
            }
            drawRect(fill)
        }
        drawPath(path, pal.glBd, style = Stroke(1.dp.toPx()))
    }.clip(shape)
}
