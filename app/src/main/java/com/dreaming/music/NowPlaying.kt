package com.dreaming.music

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Np {
    var open by mutableStateOf(false)
    var ly by mutableStateOf(false)
    var toneH by mutableIntStateOf(-1)
    var toneS by mutableIntStateOf(38)
    /** warna bilah sistem saat pemutar penuh terbuka */
    /** warna tepi atas latar pemutar Klasik/Kartu Kaca (null = pakai nada sampul) */
    var edgeTone by mutableStateOf<Color?>(null)
    val barTone: Color get() = edgeTone ?: hsl((if (toneH >= 0) toneH else Dm.hue).toFloat(), toneS.toFloat(), 24f)
    /** kemajuan morph: 0 = kapsul, 1 = layar penuh. Dibaca hanya di fase gambar/tata letak (tanpa recomposition). */
    val g = androidx.compose.animation.core.Animatable(0f)
    /** pemutar terlihat (terbuka atau sedang bergerak) */
    val liveState = androidx.compose.runtime.derivedStateOf { open || g.value > .002f }
    /** kecepatan g (per detik) saat tarikan jari dilepas -> pegas penutupan melanjutkan gerak jari */
    var relVel = 0f
    var dragging by mutableStateOf(false)
    /** batas kapsul lagu & cakram sampulnya yang sedang tampil di layar (koordinat akar px), null bila tidak ada */
    var cap: androidx.compose.ui.geometry.Rect? = null
    var capThumb: androidx.compose.ui.geometry.Rect? = null
    /** asal animasi pembukaan terakhir (null = kapsul bawaan di dasar layar) */
    var src: androidx.compose.ui.geometry.Rect? = null
    var srcThumb: androidx.compose.ui.geometry.Rect? = null
    /** tujuan morph yang sedang berjalan (asal saat membuka, kapsul saat menutup) */
    var from: androidx.compose.ui.geometry.Rect? = null
    var fromThumb: androidx.compose.ui.geometry.Rect? = null
    /** pemutar sudah dirakit diam-diam di latar sehingga membuka tanpa kedip */
    var warm by mutableStateOf(false)
    var warming by mutableStateOf(false)
    /** hanya untuk uji: 0 = tanpa pemanasan, 1 = rakit saja (tanpa gambar), 2 = bawaan, 3 = seperti 2 tapi akar tetap berukuran penuh */
    @JvmField var warmMode = 2
    /** hanya untuk uji (bitmask): 1 bar sistem, 2 klip wadah, 4 klip sampul, 8 gradien sampul, 16 latar, 32 tahap konten */
    @JvmField var fx = 0

    fun fromRect(w: Float, h: Float, d: Float): androidx.compose.ui.geometry.Rect =
        from ?: androidx.compose.ui.geometry.Rect(12f * d, h - 142f * d, w - 12f * d, h - 84f * d)

    /** cakram sampul pada asal: yang dicatat kapsul, atau cakram kiri kapsul bawaan, atau seluruh elemen asal bila kecil/persegi */
    fun thumbRect(w: Float, h: Float, d: Float): androidx.compose.ui.geometry.Rect {
        val f = fromRect(w, h, d)
        fromThumb?.let { return it }
        if (f.width > f.height * 1.8f) {
            val s = 46f * d
            return androidx.compose.ui.geometry.Rect(f.left + 7f * d, f.center.y - s / 2f, f.left + 7f * d + s, f.center.y + s / 2f)
        }
        return f
    }

    /** geseran wadah (px) saat ditarik jari; 0 bila diam */
    var dragPx by mutableFloatStateOf(0f)
    var dragJob: kotlinx.coroutines.Job? = null

    /** Tarikan jari dilepas: tutup bila cukup jauh/cepat (lanjut mengecil ke kapsul), jika tidak kembali ke tempat dengan pegas. */
    fun release(scope: kotlinx.coroutines.CoroutineScope, vyPx: Float, density: Float) {
        dragging = false
        val dy = dragPx
        val h = Dm.rootH.coerceAtLeast(1f)
        val close = (dy > .16f * h || (vyPx > 900f * density && dy > 24f * density)) && !(vyPx < -700f * density)
        dragJob?.cancel()
        if (close) {
            closeNowPlaying()
            dragJob = scope.launch { androidx.compose.animation.core.animate(dy, 0f, vyPx, Motion.close()) { v, _ -> dragPx = v } }
        } else {
            dragJob = scope.launch { androidx.compose.animation.core.animate(dy, 0f, vyPx, Motion.settle()) { v, _ -> dragPx = v } }
        }
    }
}

/** Membuka pemutar. [from] = batas kapsul/elemen asal agar pemutar "tumbuh" darinya; tanpa itu dipakai titik sentuh terakhir. */
fun openNowPlaying(from: androidx.compose.ui.geometry.Rect? = null) {
    if (Lib.tr(Player.cur) == null) return
    if (!Np.open) {
        val tap = Tr.recent()
        val dn = Dm.app.resources.displayMetrics.density
        Np.src = from ?: if (tap != null) androidx.compose.ui.geometry.Rect(tap.x - 28f * dn, tap.y - 28f * dn, tap.x + 28f * dn, tap.y + 28f * dn) else null
        Np.srcThumb = if (from != null && from == Np.cap) Np.capThumb else null
        Np.from = Np.src; Np.fromThumb = Np.srcThumb
    }
    Np.open = true
}
fun closeNowPlaying() {
    if (Np.open) {
        if (Np.cap != null) { Np.from = Np.cap; Np.fromThumb = Np.capThumb } else { Np.from = Np.src; Np.fromThumb = Np.srcThumb }
    }
    Np.open = false; KnSh.close()
}

// ---------- warna dominan cover (knTone) ----------
object Tone {
    private val cache = HashMap<String, Pair<Int, Int>?>()
    fun of(key: String, img: ImageBitmap): Pair<Int, Int>? {
        if (cache.containsKey(key)) return cache[key]
        val r: Pair<Int, Int>? = try {
            var b = img.asAndroidBitmap()
            if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
            val sm = Bitmap.createScaledBitmap(b, 24, 24, true)
            val px = IntArray(24 * 24)
            sm.getPixels(px, 0, 24, 0, 0, 24, 24)
            var R = 0.0; var G = 0.0; var B = 0.0; var W = 0.0
            for (p in px) {
                val r1 = (p shr 16) and 255; val g = (p shr 8) and 255; val b1 = p and 255
                val mx = maxOf(r1, g, b1); val mn = minOf(r1, g, b1)
                val s = if (mx > 0) (mx - mn).toDouble() / mx else 0.0
                val w = .15 + s * s * 3 + (if (mx in 41..234) .4 else 0.0)
                R += r1 * w; G += g * w; B += b1 * w; W += w
            }
            R /= W; G /= W; B /= W
            val mx = maxOf(R, G, B) / 255; val mn = minOf(R, G, B) / 255
            val l = (mx + mn) / 2; val dl = mx - mn
            var h = 0.0
            if (dl > 0) {
                h = if (mx * 255 == R) ((G - B) / 255 / dl) % 6 else if (mx * 255 == G) (B - R) / 255 / dl + 2 else (R - G) / 255 / dl + 4
                h = Math.round(h * 60).toDouble(); if (h < 0) h += 360
            }
            val s = if (dl > 0) dl / (1 - Math.abs(2 * l - 1)) else 0.0
            Pair(h.toInt(), Math.round(Math.min(.62, Math.max(.22, s)) * 100).toInt())
        } catch (e: Throwable) { null }
        if (cache.size > 60) cache.clear()
        cache[key] = r
        return r
    }
}

// ---------- ikon KN ----------
private val kPaths = HashMap<String, Path>()
private val KFILL = setOf("play", "pause", "prev", "next")

@Composable
fun KIc(name: String, sz: Float, tint: Color, modifier: Modifier = Modifier, sw: Float = 2f, fill: Boolean = false) {
    val path = kPaths.getOrPut(name) { PathParser().parsePathString(KnPaths.map[name] ?: "").toPath() }
    val f = fill || name in KFILL
    Canvas(modifier.size(sz.dp)) {
        val sc = size.width / 24f
        scale(sc, sc, pivot = Offset.Zero) {
            if (f) drawPath(path, tint)
            drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun KnSpin(sz: Float, color: Color) {
    // .kn-spin: border 2.5px solid currentColor + border-right-color transparent, putar .8s linear
    val inf = rememberInfiniteTransition(label = "ks")
    val r by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), label = "r")
    Canvas(Modifier.size(sz.dp).graphicsLayer { rotationZ = r }) {
        val w = 2.5.dp.toPx()
        drawArc(color, 45f, 270f, false, Offset(w / 2, w / 2), GSize(size.width - w, size.height - w), style = Stroke(w))
    }
}

@Composable
fun KnSlider(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, h: Float = 28f) {
    var wPx by remember { mutableStateOf(1f) }
    val tp = androidx.compose.ui.platform.LocalDensity.current.run { 14.dp.toPx() }
    fun setFrom(x: Float) { onChange(((x - tp / 2f) / (wPx - tp).coerceAtLeast(1f)).coerceIn(0f, 1f)) }
    val frac = value.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(h.dp).onSizeChanged { wPx = it.width.toFloat() }
            .pointerInput(Unit) { detectTapGestures(onTap = { setFrom(it.x); onDone() }) }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { setFrom(it.x) }, onDragEnd = { onDone() }, onDragCancel = { onDone() },
                    onHorizontalDrag = { ch, _ -> ch.consume(); setFrom(ch.position.x) })
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = .22f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Color.White))
        }
        Box(
            Modifier.offset { IntOffset(((wPx - tp) * frac).toInt(), 0) }.size(14.dp)
                .shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)
        )
    }
}

// ---------- sheet KN ----------
object KnSh {
    var content by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
    var title by mutableStateOf<() -> String>({ "" })
    var id by mutableStateOf("")
    var ver by mutableStateOf(0)
    var ss: androidx.compose.foundation.ScrollState? = null
    var vp = 0
    fun show(t: String, id: String = "x", body: @Composable ColumnScope.() -> Unit) = show({ t }, id, body)
    fun show(t: () -> String, id: String = "x", body: @Composable ColumnScope.() -> Unit) { Guard.note("sheet $id"); title = t; this.id = id; content = body; ver++ }
    fun close() { content = null; id = "" }
}

@Composable
fun KnItem(icon: String?, label: String, sub: String = "", dim: Boolean = false, tint: Color? = null, onClick: () -> Unit) =
    KnIt(label, sub, icon = icon, dim = dim, tint = tint, onClick = onClick)

@Composable
fun KnNote(t: String, modifier: Modifier = Modifier) { T(t, 12f, alpha = .7f, lh = 18f, modifier = modifier.fillMaxWidth().padding(4.dp)) }

@Composable
fun KnSheetHost() {
    val body = KnSh.content
    val pal = LocalPal.current
    // isi dipertahankan selama animasi menutup (KnSh.close() langsung mengosongkan content)
    var shown by remember { mutableStateOf(body) }
    var shownVer by remember { mutableIntStateOf(KnSh.ver) }
    var shownId by remember { mutableStateOf(KnSh.id) }
    val prog = remember { androidx.compose.animation.core.Animatable(0f) }
    val swap = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(body, KnSh.ver) {
        if (body != null) {
            val wasOpen = shown != null && prog.value > .9f
            shown = body; shownVer = KnSh.ver; shownId = KnSh.id
            // sheet sudah terbuka lalu isinya diganti: tukar isi dengan memudar singkat, tanpa memutar ulang gerak naik
            if (wasOpen) { swap.snapTo(0f); swap.animateTo(1f, tween(200, easing = Motion.Standard)) }
            else prog.animateTo(1f, Motion.sheetIn())
        } else if (shown != null) {
            prog.animateTo(0f, Motion.sheetOut())
            shown = null
        }
    }
    val b = shown ?: return
    BackHandler(enabled = body != null) { KnSh.close() }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    val bd = LocalAppBd.current
    // "Tampilan pemutar" saat lanskap punya bingkai sendiri (lebar dan gelap, seperti video acuan)
    val wide = shownId == "npview" && LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = (if (wide) .55f else if (Dm.glass) .3f else .4f) * prog.value) }.plainClick { KnSh.close() })
        androidx.compose.runtime.key(shownVer) {
            val sst = rememberScrollState()
            androidx.compose.runtime.SideEffect { KnSh.ss = sst }
            if (wide) NpWideFrame(sst, { prog.value }, { swap.value }) { b() }
            else Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxH)
                    .graphicsLayer { translationY = size.height * (1f - prog.value) }
                    .glassSheet(26f, pal.wh, bd) { prog.value }.plainClick { }
                    .padding(top = 8.dp, bottom = 14.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 6.dp).size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(pal.tx.copy(alpha = .25f)))
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(KnSh.title(), 18f, weight = 700, modifier = Modifier.weight(1f))
                    KnIb("x", { KnSh.close() }, box = 36f, ic = 14f)
                }
                Column(Modifier.weight(1f, false).onSizeChanged { KnSh.vp = it.height }.verticalScroll(sst).padding(horizontal = 12.dp).graphicsLayer { alpha = swap.value }) { b() }
            }
        }
        if (body == null) Box(Modifier.fillMaxSize().blockTouches())
    }
}

// ---------- layar Sedang Diputar ----------
private val HI = 72f

/** Geometri morph sampul: kotak/cakram asal -> kotak sampul akhir, sekaligus transformasi seragam kanvas sampul. */
private fun coverGeo(k: Float, w: Float, h: Float, d: Float, ox: Float, cw: Float, ch: Float, o: FloatArray) {
    val t = Np.thumbRect(w, h, d)
    val l = lerpF(t.left, ox, k); val tp = lerpF(t.top, 0f, k)
    val r = lerpF(t.right, ox + cw, k); val b = lerpF(t.bottom, ch, k)
    val s = maxOf((r - l) / cw, (b - tp) / ch)
    o[0] = l; o[1] = tp; o[2] = r; o[3] = b
    o[4] = (t.width / 2f) * (1f - smooth01(k))
    o[5] = s
    o[6] = (l + r) / 2f - ox - s * cw / 2f
    o[7] = (tp + b) / 2f - s * ch / 2f
}

/** Jarak geser isi pemutar (px) selama morph: sama dengan posisi tepi atas wadah; 0 saat terbuka penuh. */
fun npSlideY(w: Float, h: Float, d: Float): Float = Np.fromRect(w, h, d).top * (1f - Np.g.value.coerceIn(0f, 1f))

/** Isi pemutar sudah tertata penuh sejak awal dan hanya meluncur (tanpa tata ulang); memudar tepat di ujung dekat kapsul. */
fun Modifier.npSlide(): Modifier = this.graphicsLayer {
    val k = Np.g.value
    if (k >= 1f || Np.fx and 32 != 0) return@graphicsLayer
    translationY = npSlideY(size.width, size.height, density)
    alpha = win(k, 0f, .16f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

@Composable
fun NowPlayingHost() {
    // kapsul <-> pemutar: wadah tumbuh dari batas kapsul sampai memenuhi layar (dan sebaliknya) memakai pegas tanpa pantulan;
    // sampul = elemen bersama (cakram kapsul -> sampul besar); isi pemutar ikut meluncur bersama tepi atas wadah (npSlide).
    val g = Np.g
    val scope = rememberCoroutineScope()
    val t = Lib.tr(Player.cur)
    LaunchedEffect(Np.open) {
        if (Np.open) {
            // pemutar belum dirakit (atau panel lirik perlu dirakit): biarkan frame berat lewat dulu agar tidak memakan durasi animasi
            if (!Np.warm || Np.ly) { withFrameNanos { }; withFrameNanos { } }
            g.animateTo(1f, Motion.open())
        } else {
            val v = Np.relVel; Np.relVel = 0f
            g.animateTo(0f, Motion.close(), initialVelocity = v)
        }
    }
    // pemanasan: rakit pemutar diam-diam setelah ada lagu & gambar sekali (hampir transparan) supaya pembukaan pertama tidak tersendat
    LaunchedEffect(t != null) {
        if (t != null && !Np.warm && Np.warmMode != 0) {
            delay(1600)
            Np.warm = true
            if (Np.warmMode >= 2) {
                Np.warming = true
                repeat(4) { withFrameNanos { } }
                Np.warming = false
            }
        }
    }
    if (t == null) { if (Np.open) Np.open = false; return }
    if (!Np.warm && !Np.liveState.value) return
    val pal = LocalPal.current
    BackHandler(enabled = Np.open) { closeNowPlaying() }
    val d = Covers.desc(t)
    val big = rememberCover(d, 640)
    LaunchedEffect(d, big, Dm.hue) {
        val key = d.ifEmpty { "default" }
        val tn = withContext(Dispatchers.Default) { Tone.of(key, big ?: defaultCoverImage(64)) }
        if (tn != null) { Np.toneH = tn.first; Np.toneS = tn.second } else { Np.toneH = -1; Np.toneS = 38 }
    }
    val hh = (if (Np.toneH >= 0) Np.toneH else Dm.hue).toFloat()
    val ss = Np.toneS.toFloat()
    val k1 = if (Np.toneH >= 0) hsl(hh, ss, 24f) else hsl(Dm.hue.toFloat(), 38f, 24f)
    val k2 = if (Np.toneH >= 0) hsl(hh, maxOf(18f, ss - 10f), 8f) else hsl(Dm.hue.toFloat(), 40f, 9f)
    val accent = hsl(Dm.hue.toFloat(), 90f, 72f)
    val lyAS = animateFloatAsState(if (Np.ly) .14f else 1f, tween(400), label = "ly")
    val gf = remember { { Np.g.value } }
    val geoA = remember { FloatArray(8) }
    val geoB = remember { FloatArray(8) }
    val geoC = remember { FloatArray(8) }
    BoxWithConstraints(
        Modifier.fillMaxSize().then(if (Np.warmMode == 3) Modifier else Modifier.zeroWhen { !Np.liveState.value }).npDismiss(scope).npHold()
    ) {
        val dn = androidx.compose.ui.platform.LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val wDpAll = maxWidth.value
        val hDpAll = maxHeight.value
        val colW = minOf(maxWidth.value, 520f)
        val bgH = minOf(colW, maxHeight.value * .56f, 520f)
        val compact = maxHeight.value <= 640f   // @media (max-height:640px)
        val compactW = colW <= 350f             // @media (max-width:350px)
        val colWpx = colW * dn
        val bgHpx = bgH * dn
        val oxPx = (wPx - colWpx) / 2f
        val topScrim = remember { Brush.verticalGradient(0f to Color.Black.copy(alpha = .38f), .3f to Color.Transparent, 1f to Color.Transparent) }
        val plainBg = Dm.npBg == 1
        val kA = if (plainBg) mixC(k1, k2, .45f) else k1
        val kB = if (plainBg) mixC(k1, k2, .45f) else k2
        val fadeBrush = remember(kA, kB, bgHpx, hPx) {
            val fs = floatArrayOf(.52f, .68f, .84f, 1f)
            Brush.verticalGradient(
                0f to mixC(kA, kB, 0f).copy(alpha = 0f),
                *Array(fs.size) { i ->
                    val f = fs[i]
                    f to mixC(kA, kB, ((f * bgHpx) / (.78f * hPx)).coerceIn(0f, 1f)).copy(alpha = (f - .52f) / .48f)
                }
            )
        }
        val endC = remember(kA, kB, bgHpx, hPx) { mixC(kA, kB, ((bgHpx) / (.78f * hPx)).coerceIn(0f, 1f)) }
        val bgBrush = remember(kA, kB, colWpx) { Brush.verticalGradient(0f to kA, .78f to kB, 1f to kB) }
        // peredupan halaman di belakang (kedalaman): ikut kemajuan wadah, memudar saat ditarik turun
        Box(Modifier.fillMaxSize().drawBehind {
            val a = .34f * win(g.value, 0f, .85f) * (1f - (Np.dragPx / (.55f * size.height)).coerceIn(0f, 1f))
            if (a > .004f) drawRect(Color.Black, alpha = a)
        })
        // wadah: persegi bundar yang tumbuh dari kapsul; ditarik jari = bergeser turun + mengecil sedikit + sudut membulat
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (!Np.liveState.value) { alpha = if (Np.warming) .012f else 0f; return@graphicsLayer }
                val k = g.value
                val f = Np.fromRect(size.width, size.height, density)
                // seperti acuan: dari kapsul, wadah hampir langsung selebar layar dan mencapai dasar layar, lalu tepi atasnya naik
                val wide = f.width > size.width * .6f
                val early = smooth01(k / .15f); val late = 1f - win(k, .6f, 1f)
                val m = 4.5f * density
                val l = if (wide) lerpF(f.left, minOf(m, f.left), early) * late else f.left * (1f - k)
                val r = if (wide) size.width - lerpF(size.width - f.right, minOf(m, size.width - f.right), early) * late else f.right + (size.width - f.right) * k
                val tp = f.top * (1f - k)
                val b = lerpF(f.bottom, size.height, if (wide) early else k)
                val dk = (Np.dragPx / (.55f * size.height)).coerceIn(0f, 1f)
                val rad = lerpF(f.height / 2f, 30f * density, early) * (1f - win(k, .88f, 1f)) + 30f * density * minOf(1f, dk * 3f)
                if (Np.fx and 2 == 0) { shape = RRectShape(l, tp, r, b, rad); clip = true }
                if (dk > 0f) {
                    transformOrigin = TransformOrigin(.5f, 0f)
                    translationY = Np.dragPx
                    val sc = 1f - .07f * dk
                    scaleX = sc; scaleY = sc
                }
            }.plainClick { }
        ) {
            if (Dm.npLayout != 0) NpAlt(t, big, k1, k2, accent, gf, Dm.npLayout, wDpAll, hDpAll)
            else {
            // latar: warna dasar + gradien nada sampul; memudar masuk selagi wadah tumbuh
            Box(Modifier.fillMaxSize().drawBehind {
                val a = win(g.value, 0f, .1f)
                if (a > .003f && Np.fx and 16 == 0) {
                    drawRect(pal.bg, alpha = a)
                    drawRect(bgBrush, topLeft = Offset(oxPx, 0f), size = GSize(colWpx, size.height), alpha = a)
                }
            })
            // sampul: dipotong ke kotak (cakram -> persegi penuh) yang ikut tumbuh; kanvas sampul berukuran akhir diskalakan seragam
            Box(Modifier.fillMaxSize().graphicsLayer {
                coverGeo(g.value, wPx, hPx, dn, oxPx, colWpx, bgHpx, geoA)
                if (Np.fx and 4 == 0) { shape = RRectShape(geoA[0], geoA[1], geoA[2], geoA[3], geoA[4]); clip = true }
            }) {
                Canvas(
                    Modifier.offset { IntOffset(oxPx.toInt(), 0) }.size(colW.dp, bgH.dp).graphicsLayer {
                        coverGeo(g.value, wPx, hPx, dn, oxPx, colWpx, bgHpx, geoB)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = geoB[5]; scaleY = geoB[5]
                        translationX = geoB[6]; translationY = geoB[7]
                        clip = true   // potong tepat di batas kanvas: pembulatan Int pada drawCover tidak boleh menyisakan garis 1 px
                    }
                ) {
                    val k = g.value
                    val lyA = lyAS.value
                    coverGeo(k, wPx, hPx, dn, oxPx, colWpx, bgHpx, geoC)
                    val s = geoC[5]; val ty = geoC[7]
                    if (big != null) drawCover(big, 0f, 0f, size.width, size.height, alpha = lyA)
                    else if (lyA < 1f) {
                        val pt = androidx.compose.ui.graphics.Paint().apply { alpha = lyA }
                        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), pt)
                        drawDefaultCover()
                        drawContext.canvas.restore()
                    } else drawDefaultCover()
                    val ov = win(k, 0f, .45f)
                    if (ov > .003f && Np.fx and 8 == 0) {
                        // peredam atas + pudar bawah ke warna latar. Kuas statis (dibuat sekali); hanya alpha yang berubah per bingkai,
                        // sehingga bayangan gradien di GPU dipakai ulang (gradien baru tiap bingkai membuat tekstur baru -> patah-patah)
                        drawRect(topScrim, alpha = ov * lyA)
                        drawRect(fadeBrush, alpha = ov)
                        // baris piksel terakhir kanvas (pembulatan ukuran) tidak boleh menyisakan sampul yang belum memudar
                        drawRect(endC, Offset(0f, size.height - 2f * dn), GSize(size.width, 4f * dn), alpha = ov)
                    }
                }
            }
            Box(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter).npSlide()) {
                Column(Modifier.fillMaxSize()) {
                    NpHeader(Modifier)
                    // panggung (lirik)
                    Box(Modifier.weight(1f).heightIn(min = 8.dp).fillMaxWidth()) {
                        if (Np.ly && Np.liveState.value) LyricsPane(t)
                        else if (Dm.npLyCover != 0 && Np.liveState.value) NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
                    }
                    NpMeta(t, compact, compactW, accent, Modifier)
                    NpSeek(compact, Modifier)
                    NpQuality(t, compact, Modifier)
                    NpControls(t, compact, compactW, accent, Modifier)
                    // volume
                    Row(
                        Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 2.dp).alpha(.9f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        KIc(if (Player.vol <= 0f) "vol0" else "vol1", 20f, Color.White)
                        KnSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, Modifier.weight(1f))
                        KIc("vol", 20f, Color.White)
                    }
                    NpPanel(t, compact, compactW, Modifier)
                }
            }
            }
        }
    }
}

@Composable
internal fun NpMeta(t: Track, compact: Boolean, compactW: Boolean, accent: Color, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(t.t, if (compact || compactW) 19f else 22f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T(t.a + (if (t.al.isNotEmpty() && t.al != t.t) " · " + t.al else ""), 15f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        KnIb("heart", { toggleFav(t) }, box = 44f, ic = 14f, tint = if (t.f) accent else Color.White, fill = t.f)
        KnIb("more", { trackMenuSheet(t) }, box = 44f, ic = 14f, sw = 3.4f, tint = Color.White)
    }
}

/** Seekbar: ruang lingkup sendiri; posisi diputar hanya dibaca saat pemutar terlihat (tidak merakit ulang saat tersembunyi). */
@Composable
internal fun NpSeek(compact: Boolean, modifier: Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val live = Np.liveState.value
    val dur = Player.dur
    val pos = if (live) Player.pos else 0L
    val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shown = drag ?: frac
    val p = if (drag != null) (drag!! * dur).toLong() else pos
    Column(modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 8.dp)) {
        KnSlider(shown, { drag = it }, {
            val dd = drag
            if (dd != null && dur > 0) Player.seekMs((dd * dur).toLong())
            drag = null
        }, h = if (compact) 20f else 28f)
        // .tm{margin-top:-4px}: ikut mengurangi tinggi tata letak (offset saja tidak cukup)
        Row(Modifier.fillMaxWidth().layout { m, c ->
            val pl = m.measure(c); val up = 4.dp.roundToPx()
            layout(pl.width, pl.height - up) { pl.place(0, -up) }
        }, horizontalArrangement = Arrangement.SpaceBetween) {
            T(fm(p), 12f, color = Color.White, alpha = .75f)
            T("-" + fm(maxOf(0L, dur - p)), 12f, color = Color.White, alpha = .75f)
        }
    }
}

@Composable
internal fun NpQuality(t: Track, compact: Boolean, modifier: Modifier) {
    // .kn-q: min-height 36 (border-box) termasuk padding-top 10
    Box(modifier.fillMaxWidth().heightIn(min = if (compact) 30.dp else 36.dp).padding(top = if (compact) 4.dp else 10.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.height(26.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = .14f)).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val busy = Player.busy == t.id
            if (t.on) {
                if (busy) { KnSpin(11f, Color.White); T("Memuat audio…", 12f, color = Color.White, weight = 600) }
                else if (t.err) T("Gagal memuat · ketuk ▶ untuk coba lagi", 12f, color = Color.White, weight = 600)
                else T(t.qi.ifEmpty { "—" }, 12f, color = Color.White, weight = 600)
            } else T(if (t.dev) "Perangkat" else "Lokal", 12f, color = Color.White, weight = 600)
        }
    }
}

@Composable
internal fun NpControls(t: Track, compact: Boolean, compactW: Boolean, accent: Color, modifier: Modifier) {
    val cs = if (compact) 46f else 52f
    Row(modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(if (compactW) 4.dp else 10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        CtlBtn(cs, { Player.toggleShuffle() }) { KIc("shuffle", 24f, if (Player.mode == 1) accent else Color.White, modifier = Modifier.alpha(if (Player.mode == 1) 1f else .9f)) }
        CtlBtn(cs, { Player.pv() }) { KIc("prev", 24f, Color.White, modifier = Modifier.alpha(.9f)) }
        val busy = Player.busy == t.id
        val pl = Player.playing && !busy
        var ppHeld by remember { mutableStateOf(false) }
        val ps = if (compact) 64f else 76f
        Box(Modifier.size(ps.dp).tap(onHold = { ppHeld = it }) { if (!busy) Player.tg() }.clip(RoundedCornerShape(26.dp)).background(if (ppHeld) Color(0xFFE6E6E6) else Color.White), contentAlignment = Alignment.Center) {
            if (busy) KnSpin(34f, Color(0xFF111111)) else KIc(if (pl) "pause" else "play", 34f, Color(0xFF111111))
        }
        CtlBtn(cs, { Player.nx() }) { KIc("next", 24f, Color.White, modifier = Modifier.alpha(.9f)) }
        CtlBtn(cs, { Player.cycleRepeat() }) {
            val on = Player.mode == 2 || Player.ra
            KIc("repeat", 24f, if (on) accent else Color.White, modifier = Modifier.alpha(if (on) 1f else .9f))
            if (Player.mode == 2) Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 9.dp).clip(RoundedCornerShape(6.dp)).background(accent).padding(horizontal = 3.dp)) {
                T("1", 9f, color = Color(0xFF111111), weight = 700, lh = 12f)
            }
        }
    }
}

@Composable
internal fun NpPanel(t: Track, compact: Boolean, compactW: Boolean, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(start = if (compactW) 10.dp else 16.dp, end = if (compactW) 10.dp else 16.dp, top = 10.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(if (compactW) 6.dp else 10.dp)) {
        PanBtn("lyr", "Lirik", Np.ly, Modifier.weight(1f), compact = compact, small = compactW) { Np.ly = !Np.ly }
        PanBtn("queue", "Daftar putar", false, Modifier.weight(1f), compact = compact, small = compactW) { queueSheet() }
        PanBtn("share", "Bagi link", false, Modifier.weight(1f), compact = compact, small = compactW) { shareSheet(t) }
        val sb = if (Np.liveState.value) Player.sleepTick.let { if (Player.sleepEot) "akhir" else if (Player.sleepEnd > 0) "${Math.ceil(Player.sleepLeftMs() / 60000.0).toInt()} mnt" else "" } else ""
        PanBtn("moon", "Waktu tidur", sb.isNotEmpty(), Modifier.weight(1f), badge = sb, compact = compact, small = compactW) { sleepSheet() }
    }
}

/** `.kn-ctl button`: bulat 52 (46 saat tinggi <= 640), :active = latar putih .14 + skala .86 */
@Composable
private fun CtlBtn(size: Float, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    var held by remember { mutableStateOf(false) }
    Box(
        Modifier.size(size.dp).tap(onHold = { held = it }, onClick = onClick).clip(CircleShape).background(if (held) Color.White.copy(alpha = .14f) else Color.Transparent),
        contentAlignment = Alignment.Center, content = content
    )
}

/** `.kn-pan button`: min-height 60 (50), padding 6 2, kolom gap 3, 11px/600 lh 1.15, radius 18; `.on` .26, :active .2 */
@Composable
private fun PanBtn(icon: String, label: String, on: Boolean, modifier: Modifier, badge: String = "", compact: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    val badgeC = hsl(Dm.hue.toFloat(), 90f, 76f)
    var held by remember { mutableStateOf(false) }
    Box(
        modifier.heightIn(min = if (compact) 50.dp else 60.dp).tap(onHold = { held = it }, onClick = onClick).clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (held) .2f else if (on) .26f else .12f)).padding(horizontal = 2.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            KIc(icon, 21f, Color.White)
            T(label, if (small) 10f else 11f, color = Color.White, weight = 600, align = TextAlign.Center, lh = if (small) 11.5f else 12.65f, maxLines = 2)
        }
        if (badge.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp)) { T(badge, 10f, color = badgeC, weight = 700) }
    }
}

/**
 * Tarik turun untuk menutup (di induk yang tidak ikut bergeser, jadi posisi jari stabil). Hanya bila sentuhan dimulai di bagian atas
 * (kepala + panggung; saat lirik tampil hanya kepala) dan gerakannya dominan vertikal ke bawah; tombol/slider di bawahnya tetap berfungsi.
 * Selama ditarik wadah mengikuti jari 1:1; saat dilepas: cukup jauh/cepat -> menutup ke kapsul, jika tidak kembali dengan pegas.
 */
fun Modifier.npDismiss(scope: kotlinx.coroutines.CoroutineScope): Modifier = this.pointerInput(Unit) {
    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        val zone = if (Np.ly) 70.dp.toPx() else size.height * .5f
        if (!Np.open || down.position.y > zone) return@awaitEachGesture
        tracker.resetTracking(); tracker.addPosition(down.uptimeMillis, down.position)
        var drag = false
        var base = Np.dragPx
        val y0 = down.position.y
        val x0 = down.position.x
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!ch.pressed) { if (drag) Np.release(scope, tracker.calculateVelocity().y, density); break }
            val dy = ch.position.y - y0
            if (!drag) {
                if (ch.isConsumed) break
                val dx = kotlin.math.abs(ch.position.x - x0)
                if (dy > slop && dy > dx) { drag = true; Np.dragJob?.cancel(); Np.dragging = true; base = Np.dragPx - (dy - slop) }
                else if (kotlin.math.abs(dy) > slop || dx > slop) break
            }
            if (drag) {
                ch.consume()
                tracker.addPosition(ch.uptimeMillis, ch.position)
                Np.dragPx = (base + dy - slop).coerceIn(0f, .55f * size.height + 0f)
            }
        }
    }
}

/**
 * Tahan layar (di area kosong: panggung sampul / latar, bukan kontrol) ±0,55 dtk tanpa bergeser = buka "Tampilan pemutar"
 * (Tegak / Klasik / Kartu Kaca), seperti di video referensi. Tidak menelan sentuhan lain; setelah terbuka sisa gestur ditelan
 * supaya lepas jari tidak memicu ketukan di bawahnya.
 */
fun Modifier.npHold(): Modifier = this.pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        val w = size.width.toFloat(); val h = size.height.toFloat()
        if (!Np.open || Np.dragging || Np.g.value < .98f || KnSh.content != null) return@awaitEachGesture
        val land = w > h
        val x = down.position.x; val y = down.position.y
        val zone = if (land) (x in (w * .30f)..(w * .62f) && y in (h * .10f)..(h * .88f)) else (y in (h * .10f)..(h * .56f) && !Np.ly)
        if (!zone) return@awaitEachGesture
        var held = true
        val ended = withTimeoutOrNull(550L) {
            var done = false
            while (!done) {
                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == down.id }
                if (ch == null || !ch.pressed || ch.isConsumed || (ch.position - down.position).getDistance() > slop || ev.changes.size > 1) done = true
            }
            true
        }
        if (ended != null) held = false
        if (held) {
            try { Dm.act?.window?.decorView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } catch (e: Throwable) { }
            npViewSheet()
            while (true) {
                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
        }
    }
}

// ---------- antrean ----------
fun queueSheet() {
    if (Lib.tr(Player.cur) == null) return
    // web: judul dibuat sekali saat dibuka (tidak ikut berubah saat lagu dihapus dari antrean)
    KnSh.show("Daftar putar · ${Player.q.size} lagu", "queue") {
        val pal = LocalPal.current
        val ver = Player.qver
        val ids = Player.q.filter { Lib.tr(it) != null }.take(300)
        val ci = ids.indexOf(Player.cur)
        val cpos = remember { intArrayOf(-1, 0) }
        // web: baris yang sedang diputar di-scrollIntoView({block:'center'}) sekali saat dibuka
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            val ss = KnSh.ss
            if (ss != null && cpos[0] >= 0 && KnSh.vp > 0) ss.scrollTo((cpos[0] + cpos[1] / 2 - KnSh.vp / 2).coerceAtLeast(0))
        }
        if (ids.isEmpty()) KnNote("Antrean kosong.")
        else KnRw {
            KnBtn("Acak", { Player.toggleShuffle() }, Modifier.weight(1f), ghost = Player.mode != 1, icon = "shuffle")
            KnBtn(if (Player.mode == 2) "Ulangi satu" else "Ulangi", { Player.cycleRepeat() }, Modifier.weight(1f), ghost = !(Player.mode == 2 || Player.ra), icon = "repeat")
        }
        for ((k, i) in ids.withIndex()) {
            val t = Lib.tr(i) ?: continue
            val on = i == Player.cur
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) hsl(pal.h, 60f, 60f, .16f) else Color.Transparent)
                    .then(if (on) Modifier.onGloballyPositioned { c -> cpos[0] = c.positionInParent().y.toInt(); cpos[1] = c.size.height } else Modifier)
                    .plainClick { if (!on) Player.play(i) }.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
                    KIc("music", 22f, pal.pd)
                    TrackCover(t, 96, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f)) {
                    T(t.t, 15f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(t.a, 12.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                if (!on) {
                    if (ci >= 0 && k > ci + 1) KnIb("up", {
                        val nq = ArrayList(Player.q); nq.remove(i); val c = nq.indexOf(Player.cur); nq.add(c + 1, i); Player.q = nq; Ov.toast("Diputar berikutnya ✓")
                    }, box = 36f, ic = 14f, alpha = .7f)
                    KnIb("x", { val nq = ArrayList(Player.q); nq.remove(i); Player.q = nq }, box = 36f, ic = 14f, alpha = .7f)
                }
            }
        }
        if (ids.size > 1) KnRw {
            KnBtn("Kosongkan antrean berikutnya", {
                val k = Player.q.indexOf(Player.cur)
                Player.q = if (k >= 0) ArrayList(Player.q.take(k + 1)) else arrayListOf(Player.cur)
                Ov.toast("Antrean dikosongkan")
            }, Modifier.weight(1f), ghost = true)
        }
    }
}

fun playlistSheet(t: Track) {
    fun add(p: Playlist) {
        if (!p.ids.contains(t.id)) p.ids.add(t.id)
        if (t.on) { t.sv = true; Lib.onlineVer++ }
        KnSh.close(); Lib.save(); Ov.toast("Ditambahkan ke ${p.name} ✓")
    }
    KnSh.show("Tambah ke playlist", "pl") {
        if (Lib.playlists.isEmpty()) KnNote("Belum ada playlist. Buat satu di bawah.")
        for (p in Lib.playlists) KnIt(p.name, "${p.ids.size} lagu" + (if (p.ids.contains(t.id)) " · sudah ada" else ""), icon = "list") { add(p) }
        var n by remember { mutableStateOf("") }
        val fl = Flow()
        KnLabel("Playlist baru", fl.m(8f, 2f))
        KnIn(n, { n = it }, fl.m(4f, 8f), placeholder = "Nama playlist")
        KnRw {
            KnBtn("Buat & tambahkan", {
                val nm = n.trim()
                if (nm.isEmpty()) Ov.toast("Isi nama playlist")
                else { val p = Playlist(System.currentTimeMillis(), nm); Lib.playlists.add(p); add(p) }
            }, Modifier.weight(1f), icon = "plus")
        }
    }
}
