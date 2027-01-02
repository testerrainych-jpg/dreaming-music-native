package com.dreaming.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// =====================================================================================================
//  Lembar "Tampilan pemutar" saat LANSKAP, disamakan dengan video acuan.
//  Semua ukuran memakai u = tinggi layar / 360 (u = 1 dp pada layar setinggi 360 dp).
// =====================================================================================================

private val LocalNpU = compositionLocalOf { 1f }
private val NpSheetBg = Color(0xFF191A1F)
private val NpSheetTx = Color(0xFFF0F1F6)

/** Bingkai lembar lanskap: lebar 640u, gelap pekat, mulai 32u dari atas; pegangan diam, isi menggulung. */
@Composable
internal fun NpWideFrame(sst: ScrollState, prog: () -> Float, swap: () -> Float, body: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val u = maxHeight.value / 360f
        val r = (36f * u).dp
        val shape = RoundedCornerShape(topStart = r, topEnd = r)
        Box(
            Modifier.width(minOf(maxWidth.value, 640f * u).dp).height((328f * u).dp)
                .graphicsLayer { translationY = size.height * (1f - prog()) }
                .clip(shape).background(NpSheetBg)
                .drawWithContent {
                    drawContent()
                    // garis tepi tipis yang terang di atas lalu memudar ke sisi
                    val rad = CornerRadius(36f * u * density)
                    val w = 1.5f
                    val p = Path().apply {
                        addRoundRect(RoundRect(w / 2, w / 2, size.width - w / 2, size.height + rad.y, topLeftCornerRadius = rad, topRightCornerRadius = rad))
                    }
                    drawPath(p, Brush.verticalGradient(0f to Color.White.copy(alpha = .28f), 1f to Color.White.copy(alpha = .03f), startY = 0f, endY = 110f * u * density), style = Stroke(w))
                }
                .plainClick { }
        ) {
            CompositionLocalProvider(LocalNpU provides u, LocalFnt provides InterFnt) {
                Column(
                    Modifier.fillMaxSize().padding(top = (20f * u).dp).onSizeChanged { KnSh.vp = it.height }
                        .verticalScroll(sst).graphicsLayer { alpha = swap() }
                ) { body() }
            }
            Box(Modifier.align(Alignment.TopCenter).padding(top = (8f * u).dp).size((36f * u).dp, (4.5f * u).dp).clip(CircleShape).background(Color.White.copy(alpha = .22f)))
        }
    }
}

/** Sampul bawaan (dipakai kartu bila lagu tak punya sampul) sebagai bitmap, agar gambar kecil tidak kosong. */
private fun npDefaultArt(): ImageBitmap {
    val bmp = ImageBitmap(240, 240)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bmp), Size(240f, 240f)) { drawDefaultCover() }
    return bmp
}

/** Gambar kecil pilihan tampilan: latar sampul lagu yang diburamkan + tata letak mini, seperti video. */
private fun DrawScope.drawNpThumbWide(i: Int, on: Boolean, u: Float, cover: ImageBitmap?, soft: ImageBitmap?) {
    val k = u * density   // 1u dalam piksel
    val w = size.width; val h = size.height
    val rad = (if (i == 2) 12f else 9f) * k
    val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(rad))) }
    fun white(a: Float) = Color.White.copy(alpha = a)
    fun bar(x: Float, y: Float, bw: Float, bh: Float, a: Float) =
        drawRoundRect(white(a), Offset(x * k, y * k), Size(bw * k, bh * k), CornerRadius(bh * k / 2))
    fun dot(cx: Float, cy: Float, cr: Float, a: Float) = drawCircle(white(a), cr * k, Offset(cx * k, cy * k))
    fun art(x: Float, y: Float, s: Float) {
        val off = IntOffset((x * k).roundToInt(), (y * k).roundToInt())
        val sz = IntSize((s * k).roundToInt(), (s * k).roundToInt())
        if (cover != null) {
            val side = minOf(cover.width, cover.height)
            drawImage(cover, IntOffset((cover.width - side) / 2, (cover.height - side) / 2), IntSize(side, side), off, sz, filterQuality = FilterQuality.Medium)
        } else drawRect(white(.16f), Offset(x * k, y * k), Size(s * k, s * k))
    }
    clipPath(clip) {
        if (soft != null) {
            // penuhi bingkai tanpa mengubah perbandingan sampul
            val sc = maxOf(w / soft.width, h / soft.height)
            val dw = (soft.width * sc).roundToInt(); val dh = (soft.height * sc).roundToInt()
            drawImage(soft, IntOffset.Zero, IntSize(soft.width, soft.height), IntOffset(((w - dw) / 2).roundToInt(), ((h - dh) / 2).roundToInt()), IntSize(dw, dh), filterQuality = FilterQuality.Medium)
            drawRect(Color.Black.copy(alpha = .30f))
        } else drawRect(Color(0xFF3A3742))
        when (i) {
            0 -> {
                art(5f, 8f, 44f)
                bar(5f, 58f, 22f, 2.4f, .95f); bar(5f, 62.4f, 14f, 2f, .55f); bar(5f, 69.4f, 44f, 1.4f, .5f)
                dot(18.5f, 78.4f, 1.5f, .75f); dot(27f, 78.4f, 2.5f, 1f); dot(35.5f, 78.4f, 1.5f, .75f)
            }
            1 -> {
                art(6f, 6.5f, 41.5f)
                bar(54.5f, 16.2f, 24f, 2.4f, .95f); bar(54.5f, 20.8f, 16f, 1.6f, .55f); bar(54.5f, 27.8f, 35f, 1.4f, .55f)
                dot(65.2f, 36.3f, 1.3f, .7f); dot(71.9f, 36.3f, 2f, 1f); dot(78.6f, 36.3f, 1.3f, .7f)
            }
            else -> {
                drawRoundRect(white(.34f), Offset(9.4f * k, 8f * k), Size(27.5f * k, 44f * k), CornerRadius(4f * k))
                drawRoundRect(white(.55f), Offset(9.4f * k, 8f * k), Size(27.5f * k, 44f * k), CornerRadius(4f * k), style = Stroke(1f * k))
                art(12.4f, 11.4f, 21.3f)
                bar(16.2f, 36.2f, 14f, 1.4f, .95f); bar(15f, 40.6f, 16.3f, 1f, .38f)
                dot(18f, 46f, .95f, .7f); dot(23f, 46f, 1.65f, 1f); dot(28f, 46f, .95f, .7f)
                bar(53f, 9.2f, 21.8f, 4.4f, .38f)
                bar(53f, 23.8f, 28f, 1.6f, .45f); bar(53f, 28.4f, 34f, 2.5f, 1f); bar(53f, 34.3f, 24f, 1.6f, .4f)
                for (n in 0 until 5) dot(55.4f + n * 8.8f, 48.4f, 2.5f, .32f)
            }
        }
    }
    if (on) drawRoundRect(Color.White.copy(alpha = .92f), Offset(1.1f * k, 1.1f * k), Size(w - 2.2f * k, h - 2.2f * k), CornerRadius(rad - 1.1f * k), style = Stroke(2.2f * k))
}

@Composable
private fun NpWideDivider() {
    val u = LocalNpU.current
    Box(Modifier.fillMaxWidth().padding(horizontal = (28f * u).dp).height((.5f * u).dp).background(Color.White.copy(alpha = .085f)))
}

@Composable
private fun NpGap(v: Float) = Spacer(Modifier.height((v * LocalNpU.current).dp))

/** Pilihan berbentuk kapsul: jalur gelap, penanda abu yang bergeser. */
@Composable
private fun NpWideSeg(labels: List<String>, sel: Int, onSel: (Int) -> Unit) {
    val u = LocalNpU.current
    val x by animateFloatAsState(sel.toFloat(), tween(260, easing = Motion.Standard), label = "npseg")
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = (28f * u).dp).height((30.5f * u).dp).clip(CircleShape).background(Color(0xFF38393D)).padding((2f * u).dp)
    ) {
        val cell = maxWidth / labels.size
        Box(Modifier.offset(x = cell * x).width(cell).height((26.5f * u).dp).clip(CircleShape).background(Color(0xFF5E5F64)))
        Row(Modifier.fillMaxSize()) {
            for ((i, l) in labels.withIndex())
                Box(Modifier.weight(1f).height((26.5f * u).dp).plainClick { onSel(i) }, contentAlignment = Alignment.Center) {
                    T(l, 11f * u, color = NpSheetTx, weight = 600, maxLines = 1)
                }
        }
    }
}

/** Sakelar lebar 64×28 dengan kepala berbentuk kapsul 40×24. */
@Composable
private fun NpWideSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val u = LocalNpU.current
    val x by animateFloatAsState(if (on) 22f else 2f, tween(220, easing = Motion.Standard), label = "npsw")
    val bg by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "npswbg")
    Box(
        Modifier.size((64f * u).dp, (28f * u).dp).plainClick { onChange(!on) }.clip(CircleShape)
            .background(androidx.compose.ui.graphics.lerp(Color(0xFF3A3B40), Color(0xFF2DD057), bg))
    ) {
        Box(Modifier.offset((x * u).dp, (2f * u).dp).size((40f * u).dp, (24f * u).dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun NpWideSwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val u = LocalNpU.current
    Row(Modifier.fillMaxWidth().height((53f * u).dp).padding(horizontal = (28f * u).dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 13.5f * u, color = NpSheetTx, weight = 500, modifier = Modifier.weight(1f), maxLines = 1)
        NpWideSwitch(on, onChange)
    }
}

@Composable
private fun NpWideNote(text: String) {
    val u = LocalNpU.current
    Box(Modifier.fillMaxWidth().heightIn(min = (14f * u).dp).padding(horizontal = (28f * u).dp), contentAlignment = Alignment.CenterStart) {
        T(text, 11f * u, color = NpSheetTx, alpha = .55f, lh = 14f * u)
    }
}

@Composable
private fun NpWideLabel(text: String) {
    val u = LocalNpU.current
    Box(Modifier.fillMaxWidth().height((39f * u).dp).padding(start = (28f * u).dp), contentAlignment = Alignment.CenterStart) {
        T(text, 13.5f * u, color = NpSheetTx, weight = 600, modifier = Modifier.offset(y = (1.5f * u).dp), maxLines = 1)
    }
}

/** Isi lembar saat lanskap. */
@Composable
internal fun NpViewWide() {
    val u = LocalNpU.current
    fun d(v: Float) = (v * u).dp
    fun save() { Dm.saveSettings() }
    val t = Lib.tr(Player.cur)
    val own = if (t != null) rememberCover(Covers.desc(t), 200) else null
    val fallback = remember { npDefaultArt() }
    val cover = own ?: fallback
    val soft = remember(cover) { NpPhoto.softOf(cover, 18) }

    Box(Modifier.fillMaxWidth().height(d(40f)).padding(start = d(28f)), contentAlignment = Alignment.CenterStart) {
        T("Tampilan pemutar", 22f * u, color = NpSheetTx, weight = 700, maxLines = 1)
    }
    NpGap(19f)
    Row(Modifier.fillMaxWidth().padding(horizontal = d(18f))) {
        for ((i, lab) in listOf("Tegak", "Klasik", "Kartu Kaca").withIndex()) {
            val on = Dm.npLayout == i
            Column(Modifier.weight(1f).tap(scale = .96f) { Dm.npLayout = i; save() }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(d(96f)), contentAlignment = Alignment.Center) {
                    val tw = when (i) { 0 -> 54.4f; 1 -> 95f; else -> 102f }
                    val th = when (i) { 0 -> 95.6f; 1 -> 54f; else -> 59f }
                    Canvas(Modifier.size(d(tw), d(th))) { drawNpThumbWide(i, on, u, cover, soft) }
                }
                NpGap(8f)
                Box(Modifier.height(d(28f)), contentAlignment = Alignment.Center) { T(lab, 12f * u, color = NpSheetTx, weight = 600, align = TextAlign.Center, maxLines = 1) }
                NpGap(2f)
                Box(
                    Modifier.size(d(24f)).clip(CircleShape).background(if (on) NpSheetTx else Color.Transparent)
                        .border(d(1.5f), if (on) NpSheetTx else Color.White.copy(alpha = .5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { if (on) KIc("check", 14f * u, NpSheetBg, sw = 2.6f) }
            }
        }
    }
    NpGap(24.5f)
    NpWideDivider()

    if (Dm.npLayout != 2) {
        NpWideLabel("Latar pemutar")
        NpWideSeg(listOf("Kabut sampul", "Warna polos"), Dm.npBg) { Dm.npBg = it; save() }
        NpGap(13f)
        NpWideDivider()
        NpWideLabel("Kata di sampul")
        NpWideSeg(listOf("Mati", "Baris sekarang", "Dengan baris berikut"), Dm.npLyCover) { Dm.npLyCover = it; save() }
        NpGap(16f)
        return
    }

    NpWideLabel("Latar kartu")
    NpGap(.5f)
    NpWideSeg(listOf("Sampul", "Foto sendiri"), Dm.npCardBg) { v ->
        if (v == 1 && !NpPhoto.has) NpPhoto.pick() else { Dm.npCardBg = v; save() }
    }
    if (Dm.npCardBg == 1 && NpPhoto.has) {
        Row(Modifier.fillMaxWidth().height(d(57f)).padding(start = d(28f)), verticalAlignment = Alignment.CenterVertically) {
            T("Ganti foto", 13f * u, color = NpSheetTx, weight = 600, modifier = Modifier.tap(scale = .95f) { NpPhoto.pick() }, maxLines = 1)
            Spacer(Modifier.width(d(17f)))
            T("Hapus foto", 13f * u, color = NpSheetTx, weight = 600, modifier = Modifier.tap(scale = .95f) { NpPhoto.clear() }, maxLines = 1)
        }
        NpGap(4f)
    } else NpGap(13f)

    if (NpPhoto.has) {
        NpWideDivider()
        val pr = NpPhoto.prog
        val cfg = LocalConfiguration.current
        val msg = if (pr < 0 && Dm.npDepth) {
            val v = NpPhoto.view(cfg.screenWidthDp.toFloat() / cfg.screenHeightDp)
            NpPhoto.note.ifEmpty { v.msg }
        } else ""
        NpWideSwitchRow("Efek kedalaman", Dm.npDepth) { v ->
            Dm.npDepth = v; save()
            if (v) { if (NpPhoto.fg == null) NpPhoto.startDepth() } else NpPhoto.dropDepth()
        }
        if (pr >= 0) {
            Row(Modifier.fillMaxWidth().padding(horizontal = d(28f)), verticalAlignment = Alignment.CenterVertically) {
                T("${NpPhoto.stage}… $pr%", 11f * u, color = NpSheetTx, alpha = .7f, modifier = Modifier.weight(1f))
                T("Lewati", 12f * u, color = NpSheetTx, weight = 700, modifier = Modifier.tap { NpPhoto.skip() }.padding(d(4f)))
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = d(28f)).height(d(3f)).clip(CircleShape).background(Color.White.copy(alpha = .15f))) {
                Box(Modifier.fillMaxWidth(pr / 100f).height(d(3f)).clip(CircleShape).background(NpSheetTx))
            }
            NpGap(8f)
        } else if (msg.isNotEmpty()) {
            NpWideNote(msg)
            NpGap(13.5f)
        } else if (!Dm.npDepth) NpGap(0f)
    }
    NpWideDivider()
    NpWideSwitchRow("Gerak 3D", Dm.np3d) { Dm.np3d = it; save() }
    // hanya bila HP sama sekali tidak punya sensor gerak: beri tahu, agar sakelarnya tidak terlihat rusak
    if (NpTilt.kind() == "none") NpWideNote(NpTilt.hint())
    NpGap(16f)
}
