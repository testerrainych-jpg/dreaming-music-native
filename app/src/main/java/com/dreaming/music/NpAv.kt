package com.dreaming.music

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// =====================================================================================================
//  Komponen pemutar gaya Auvalys (dipakai layout Klasik dan Kartu Kaca).
//  Semua ukuran dikalikan [u]: 1u = 1dp pada layar rujukan setinggi/selebar 360dp (video referensi direkam 720 px).
// =====================================================================================================

private val AV_PATHS = mapOf(
    "play" to "M6.5 4.5v15L19.5 12z",
    "pause" to "M8.5 5.5v13M15.5 5.5v13",
    "rew" to "M12 6.5v11L4.5 12zM21 6.5v11L13.5 12z",
    "fwd" to "M12 6.5v11l7.5-5.5zM3 6.5v11L10.5 12z",
    "wave" to "M4 10.5v3M8 6.25v11.5M12 3.7v16.6M16 7.5v9M20 9.9v4.2",
    "more3" to "M6 12h.01M12 12h.01M18 12h.01",
    "morec" to "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8 12h.01M12 12h.01M16 12h.01",
    "slh" to "M3 6h8.8M16.2 6H21M3 12h3.8M11.2 12H21M3 18h10.8M18.2 18H21M14 3.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4zM9 9.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4zM16 15.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4z",
    "lyrx" to "M6 3h9a3 3 0 0 1 3 3v3M6 3a3 3 0 0 0-3 3v11a3 3 0 0 0 3 3h8M7.5 9h6M7.5 13h4M19.5 10.5v6M19.5 10.5l2.3 1.2M17.6 16.5a1.9 1.9 0 1 0 3.8 0 1.9 1.9 0 0 0-3.8 0z",
    "phones" to "M4.55 18.34L4.55 11.62C4.55 7.5 7.89 4.17 12 4.17C16.11 4.17 19.45 7.5 19.45 11.62L19.45 18.34M6.04 13.97L6.04 13.97C6.86 13.97 7.53 14.64 7.53 15.46L7.53 18.34C7.53 19.17 6.86 19.84 6.04 19.84L6.04 19.84C5.22 19.84 4.55 19.17 4.55 18.34L4.55 15.46C4.55 14.64 5.22 13.97 6.04 13.97zM17.96 13.97L17.96 13.97C18.78 13.97 19.45 14.64 19.45 15.46L19.45 18.34C19.45 19.17 18.78 19.84 17.96 19.84L17.96 19.84C17.14 19.84 16.47 19.17 16.47 18.34L16.47 15.46C16.47 14.64 17.14 13.97 17.96 13.97z",
    "spk" to "M7.82 3.1L16.18 3.1C17.25 3.1 18.11 3.96 18.11 5.03L18.11 18.97C18.11 20.04 17.25 20.9 16.18 20.9L7.82 20.9C6.75 20.9 5.89 20.04 5.89 18.97L5.89 5.03C5.89 3.96 6.75 3.1 7.82 3.1zM8.82 14.59C8.82 16.35 10.24 17.77 12 17.77C13.76 17.77 15.18 16.35 15.18 14.59C15.18 12.83 13.76 11.41 12 11.41C10.24 11.41 8.82 12.83 8.82 14.59z",
    "bars" to "M3.7 8h4.2v13.8H3.7zM9.9 2.2h4.2v19.6H9.9zM16.1 5.2h4.2v16.6h-4.2z",
    "volmin" to "M15.5 5L10.5 9H6.5v6h4l5 4z",
    "volmax" to "M3.5 8.5H7L12 4.5v15L7 15.5H3.5zM14.5 9a4 4 0 0 1 0 6M17 7a7 7 0 0 1 0 10M19.5 5a10 10 0 0 1 0 14",
    "avmoon" to "M20.34 14.82C19.25 18.26 15.34 21.21 12.12 20.82C7.01 20.65 3.57 16.47 3.66 11.88C3.79 6.93 7.46 3.32 11.34 3.14C9.29 6.02 9.46 9.83 11.56 12.54C13.18 15.89 21.29 15.99 19.84 14.7L20.34 14.82z",
    "avshare" to "M8.48 10.28L6.59 10.28C5.52 10.28 4.66 11.14 4.66 12.21L4.66 18.97C4.66 20.04 5.52 20.9 6.59 20.9L17.41 20.9C18.48 20.9 19.34 20.04 19.34 18.97L19.34 12.21C19.34 11.14 18.48 10.28 17.41 10.28L15.52 10.28M12 14.51L12 3.1M7.87 7.23L12 3.1L16.13 7.23",
    "queuen" to "M2.94 5.93L14.21 5.93M2.94 10.99L12.06 10.99M2.94 16.03L8.62 16.03M19.11 17.54L19.11 8.01M19.11 8.01L21.05 10.63"
)
/** Bagian ikon yang diisi penuh (bantalan headphone, titik speaker, kepala not). */
private val AV_FILL = mapOf(
    "volmin" to "M15.5 5L10.5 9H6.5v6h4l5 4z",
    "volmax" to "M3.5 8.5H7L12 4.5v15L7 15.5H3.5z",
    "bars" to "M3.7 8h4.2v13.8H3.7zM9.9 2.2h4.2v19.6H9.9zM16.1 5.2h4.2v16.6h-4.2z",
    "phones" to "M6.04 13.97L6.04 13.97C6.86 13.97 7.53 14.64 7.53 15.46L7.53 18.34C7.53 19.17 6.86 19.84 6.04 19.84L6.04 19.84C5.22 19.84 4.55 19.17 4.55 18.34L4.55 15.46C4.55 14.64 5.22 13.97 6.04 13.97zM17.96 13.97L17.96 13.97C18.78 13.97 19.45 14.64 19.45 15.46L19.45 18.34C19.45 19.17 18.78 19.84 17.96 19.84L17.96 19.84C17.14 19.84 16.47 19.17 16.47 18.34L16.47 15.46C16.47 14.64 17.14 13.97 17.96 13.97z",
    "spk" to "M9.83 7.41C9.83 8.61 10.8 9.58 12 9.58C13.2 9.58 14.17 8.61 14.17 7.41C14.17 6.21 13.2 5.24 12 5.24C10.8 5.24 9.83 6.21 9.83 7.41z",
    "queuen" to "M13.34 17.54C13.34 19.38 14.81 20.87 16.62 20.87C18.44 20.87 19.91 19.38 19.9 17.54C19.91 15.71 18.44 14.22 16.62 14.22C14.81 14.22 13.34 15.71 13.34 17.54z"
)
private val avCache = HashMap<String, Path>()
private val avFillCache = HashMap<String, Path>()

@Composable
internal fun AvIc(name: String, sz: Dp, tint: Color, modifier: Modifier = Modifier, sw: Float = 2f, fill: Boolean = false) {
    val path = avCache.getOrPut(name) { PathParser().parsePathString(AV_PATHS[name] ?: KnPaths.map[name] ?: "").toPath() }
    val solid = AV_FILL[name]?.let { d -> avFillCache.getOrPut(name) { PathParser().parsePathString(d).toPath() } }
    Canvas(modifier.size(sz)) {
        val sc = this.size.width / 24f
        scale(sc, sc, pivot = Offset.Zero) {
            if (fill) drawPath(path, tint)
            solid?.let { drawPath(it, tint) }
            drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Palang geser tipis (seek & volume): tanpa kenop, menebal saat disentuh. */
@Composable
internal fun AvSlider(
    value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, ink: Color, thick: Dp,
    modifier: Modifier = Modifier, touch: Dp = 24.dp, trackAlpha: Float = .28f, fillAlpha: Float = 1f,
    marks: List<Pair<Float, Float>> = emptyList()
) {
    var wPx by remember { mutableFloatStateOf(1f) }
    var held by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val th by animateDpAsState(if (held || dragging) thick * 1.7f else thick, tween(150), label = "avs")
    val onC by rememberUpdatedState(onChange)
    val onD by rememberUpdatedState(onDone)
    val frac = value.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(touch).onSizeChanged { wPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }, onTap = { onC((it.x / wPx).coerceIn(0f, 1f)); onD() })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; onC((it.x / wPx).coerceIn(0f, 1f)) },
                    onDragEnd = { dragging = false; onD() },
                    onDragCancel = { dragging = false; onD() },
                    onHorizontalDrag = { ch, _ -> ch.consume(); onC((ch.position.x / wPx).coerceIn(0f, 1f)) })
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxWidth().height(th).clip(CircleShape).background(ink.copy(alpha = trackAlpha))
            .drawBehind {
                // ruas terang: bagian lagu tanpa nyanyian (di belakang isian kemajuan)
                for ((a, b) in marks) drawRect(ink.copy(alpha = ink.alpha * .22f), Offset(a * size.width, 0f), Size((b - a) * size.width, size.height))
            }) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(ink.copy(alpha = ink.alpha * fillAlpha)))
        }
    }
}

@Composable
internal fun AvChip(t: Track, u: Float, ink: Color) {
    val busy = Player.busy == t.id
    val txt = if (t.on) {
        if (busy) "Memuat audio\u2026" else if (t.err) "Gagal memuat" else t.qi.ifEmpty { "\u2014" }
    } else if (t.dev) "Perangkat" else "Lokal"
    Box(Modifier.clip(RoundedCornerShape((6 * u).dp)).background(ink.copy(alpha = .12f)).padding(horizontal = (8 * u).dp, vertical = (1f * u).dp)) {
        T(txt, 9f * u, color = ink, weight = 600, alpha = .85f, maxLines = 1)
    }
}

/** Seek + waktu (+ label kualitas di tengah bila [chip]). */
/**
 * Jeda tanpa nyanyian (baris kosong pada lirik tersinkron, 10 detik atau lebih, di tengah lagu) sebagai
 * pecahan 0..1 dari durasi, untuk ditandai di garis durasi.
 */
internal fun lyGapMarks(lines: List<LyLine>, dur: Long): List<Pair<Float, Float>> {
    if (dur <= 0L) return emptyList()
    val sync = lines.filter { it.t >= 0 }
    fun rest(l: LyLine) = l.s.all { it.isWhitespace() || it in "\u266a\u266b\u266c.\u2026\u2022" }
    val out = ArrayList<Pair<Float, Float>>()
    var i = 1
    while (i < sync.size) {
        if (!rest(sync[i])) { i++; continue }
        var j = i + 1
        while (j < sync.size && rest(sync[j])) j++
        if (j >= sync.size) break
        val a = sync[i].t; val b = sync[j].t
        if (b - a >= 10_000L && a < dur) out.add(a.toFloat() / dur to minOf(1f, b.toFloat() / dur))
        i = j
    }
    return out
}

@Composable
internal fun AvSeekBlock(t: Track?, u: Float, ink: Color, modifier: Modifier = Modifier, fs: Float = 10f, thick: Float = 5.5f, chip: Boolean = false, touch: Float = 16f, timeH: Float = 11f, gap: Float = 0f, inStart: Float = 0f, inEnd: Float = 0f, showMarks: Boolean = false) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val live = Np.liveState.value
    val dur = Player.dur
    val pos = if (live) Player.pos else 0L
    val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val durS by rememberUpdatedState(dur)
    val dr = drag
    val p = if (dr != null) (dr * dur).toLong() else pos
    val lines = if (showMarks && t != null) Lyr.get(t) else emptyList()
    val marks = remember(lines, dur) { lyGapMarks(lines, dur) }
    Column(modifier.fillMaxWidth()) {
        AvSlider(dr ?: frac, { drag = it }, {
            val dd = drag
            if (dd != null && durS > 0) Player.seekMs((dd * durS).toLong())
            drag = null
        }, ink, (thick * u).dp, touch = (touch * u).dp, marks = marks)
        if (gap > 0f) Spacer(Modifier.height((gap * u).dp))
        Row(Modifier.fillMaxWidth().padding(start = (inStart * u).dp, end = (inEnd * u).dp).heightIn(min = (timeH * u).dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            T(fm(p), fs * u, color = ink, weight = 700, alpha = .8f, maxLines = 1)
            if (chip && t != null) AvChip(t, u, ink)
            T("-" + fm(maxOf(0L, dur - p)), fs * u, color = ink, weight = 700, alpha = .8f, maxLines = 1)
        }
    }
}

@Composable
internal fun AvVolume(u: Float, ink: Color, modifier: Modifier = Modifier, gap: Float = 8f, ic: Float = 12f, thick: Float = 5.5f, touch: Float = 20f, solid: Boolean = false, gapEnd: Float = gap) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // [solid] = gaya kartu foto lanskap: ikon speaker berisi, bilah sedikit tembus pandang
        if (solid) AvIc("volmin", (ic * u).dp, ink.copy(alpha = .78f), sw = 1.2f)
        else AvIc(if (Player.vol <= 0f) "vol0" else "vol1", (ic * u).dp, ink.copy(alpha = .85f), sw = 2.4f)
        Spacer(Modifier.width((gap * u).dp))
        AvSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, ink, (thick * u).dp, Modifier.weight(1f), touch = (touch * u).dp, trackAlpha = .3f, fillAlpha = if (solid) .76f else 1f)
        Spacer(Modifier.width((gapEnd * u).dp))
        if (solid) AvIc("volmax", (ic * u).dp, ink.copy(alpha = .78f), sw = 1.5f)
        else AvIc("vol", ((ic + 2) * u).dp, ink.copy(alpha = .85f), sw = 2.4f)
    }
}

/** Tombol putar/pause polos + mundur/maju. [full] = dengan tombol lirik dan pengaturan tampilan di kedua ujung. */
@Composable
internal fun AvTransport(
    t: Track, u: Float, ink: Color, accent: Color, full: Boolean, modifier: Modifier = Modifier,
    play: Float = 44f, skip: Float = 40f, side: Float = 22f, box: Float = 46f, spread: Boolean = false, playDx: Float = 0f
) {
    val busy = Player.busy == t.id
    val pl = Player.playing && !busy
    val ci = Player.q.indexOf(Player.cur)
    val prevDim = ci <= 0
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (full || spread) Arrangement.SpaceBetween else Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (full) Box(Modifier.size((box * u).dp).tap(scale = .9f) { Np.ly = !Np.ly }, contentAlignment = Alignment.Center) {
            AvIc("lyrx", (side * u).dp, if (Np.ly) accent else ink, sw = 1.9f)
        }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { Player.pv() }, contentAlignment = Alignment.Center) {
            AvIc("rew", (skip * u).dp, ink.copy(alpha = if (prevDim) .42f else .95f), sw = 1.8f, fill = true)
        }
        Box(Modifier.size((box * 1.15f * u).dp).tap(scale = .92f) { if (!busy) Player.tg() }, contentAlignment = Alignment.Center) {
            if (busy) KnSpin(24f * u, ink) else AvIc(if (pl) "pause" else "play", (play * u).dp, ink, Modifier.offset(x = (playDx * u).dp), sw = if (pl) 4.6f else 3.2f, fill = !pl)
        }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { Player.nx() }, contentAlignment = Alignment.Center) {
            AvIc("fwd", (skip * u).dp, ink.copy(alpha = .95f), sw = 1.8f, fill = true)
        }
        if (full) Box(Modifier.size((box * u).dp).tap(scale = .9f) { npViewSheet() }, contentAlignment = Alignment.Center) {
            AvIc("slh", (side * u).dp, ink, sw = 1.9f)
        }
    }
}

@Composable
internal fun AvHeart(t: Track, u: Float, ink: Color, accent: Color, bg: Color, d: Float = 46f, ic: Float = 20f) {
    Box(Modifier.size((d * u).dp).clip(CircleShape).background(bg).tap(scale = .9f) { toggleFav(t) }, contentAlignment = Alignment.Center) {
        KIc("heart", ic * u, if (t.f) accent else ink, sw = 2f, fill = t.f)
    }
}

/** Kapsul tiga ikon: radio/keluaran, bagikan, lainnya. */
@Composable
internal fun AvPill(t: Track, u: Float, ink: Color, bg: Color, h: Float = 46f, w: Float = 134f, ic: Float = 20f) {
    Row(Modifier.width((w * u).dp).height((h * u).dp).clip(CircleShape).background(bg), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight().tap(scale = .9f) { outputSheet() }, contentAlignment = Alignment.Center) { AvIc("radio", (ic * u).dp, ink, sw = 1.9f) }
        Box(Modifier.weight(1f).fillMaxHeight().tap(scale = .9f) { shareSheet(t) }, contentAlignment = Alignment.Center) { AvIc("share", (ic * u).dp, ink, sw = 1.9f) }
        Box(Modifier.weight(1f).fillMaxHeight().tap(scale = .9f) { trackMenuSheet(t) }, contentAlignment = Alignment.Center) { AvIc("more3", (ic * u).dp, ink, sw = 3.2f) }
    }
}

@Composable
internal fun AvHandle(u: Float, modifier: Modifier = Modifier) {
    Box(modifier.width((72 * u).dp).height((22 * u).dp).tap(scale = .96f) { closeNowPlaying() }, contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = (6 * u).dp).width((36 * u).dp).height((4 * u).dp).clip(CircleShape).background(Color.White.copy(alpha = .55f)))
    }
}

/** Kapsul "Setelah ini" di dasar: sampul lagu berikut, judul, acak & ulangi. */
@Composable
internal fun AvNextBar(u: Float, accent: Color, modifier: Modifier = Modifier) {
    val ver = Player.qver
    val ci = Player.q.indexOf(Player.cur)
    val nx = remember(ver, ci, Player.cur) { Player.q.getOrNull(ci + 1)?.let { Lib.tr(it) } }
    Row(
        modifier.fillMaxWidth().height((47 * u).dp).clip(CircleShape).background(Color.White.copy(alpha = .11f)).tap(scale = .98f) { queueSheet() }.padding(start = (11 * u).dp, end = (6 * u).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size((28 * u).dp).clip(RoundedCornerShape((6 * u).dp)).background(Color.White.copy(alpha = .1f))) { if (nx != null) TrackCover(nx, 96, Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).padding(start = (10 * u).dp, end = (8 * u).dp)) {
            T("Setelah ini", 9f * u, color = Color.White, alpha = .6f, maxLines = 1)
            T(nx?.t ?: "Tidak ada lagu berikutnya", 10f * u, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.width(1.dp).height((24 * u).dp).background(Color.White.copy(alpha = .14f)))
        Box(Modifier.size((44 * u).dp).tap(scale = .9f) { Player.toggleShuffle() }, contentAlignment = Alignment.Center) {
            AvIc("shuffle", (20 * u).dp, if (Player.mode == 1) accent else Color.White, sw = 2f)
        }
        Box(Modifier.size((44 * u).dp).tap(scale = .9f) { Player.cycleRepeat() }, contentAlignment = Alignment.Center) {
            AvIc("repeat", (20 * u).dp, if (Player.mode == 2 || Player.ra) accent else Color.White, sw = 2f)
        }
    }
}

/** Tab "Lirik | Berikutnya" (kapsul gelap, penanda putih bergeser). */
@Composable
internal fun AvTabs(u: Float, tab: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier, w: Float = 139f, h: Float = 28f, fs: Float = 10.5f) {
    val pad = 1f
    val iw = (w - 2 * pad) / 2f
    val x by animateDpAsState(((if (tab == 0) 0f else iw) * u).dp, tween(240), label = "avt")
    Box(
        modifier.width((w * u).dp).height((h * u).dp).softShadow((h / 2f * u).dp, Color.Black.copy(alpha = .3f), (4 * u).dp, (2 * u).dp)
            .clip(CircleShape).background(Color.Black.copy(alpha = .3f)).border((1 * u).dp, Brush.horizontalGradient(listOf(Color.White.copy(alpha = .5f), Color.White.copy(alpha = .26f))), CircleShape)
            .padding((pad * u).dp)
    ) {
        Box(Modifier.offset(x = x).width((iw * u).dp).fillMaxHeight().clip(CircleShape).background(Color(0xFFF7F8FA)))
        Row(Modifier.fillMaxSize()) {
            for ((i, lab) in listOf("Lirik", "Berikutnya").withIndex()) {
                Box(Modifier.weight(1f).fillMaxHeight().tap(scale = .96f) { onTab(i) }, contentAlignment = Alignment.Center) {
                    T(lab, fs * u, color = if (tab == i) Color(0xFF111111) else Color.White, weight = 700, maxLines = 1)
                }
            }
        }
    }
}

object NpAA {
    /** 0 = kecil, 1 = sedang, 2 = besar */
    var lvl by mutableFloatStateOf(0f)
    private var loaded = false
    fun load() { if (!loaded) { loaded = true; lvl = (Dm.str("npaa", "0").toFloatOrNull() ?: 0f).coerceIn(0f, 2f) } }
    fun next() { lvl = (lvl + 1f) % 3f; Dm.putStr("npaa", lvl.toString()) }
    val k: Float get() = when (lvl.toInt()) { 1 -> 1.16f; 2 -> 1.36f; else -> 1f }
}

@Composable
internal fun AvAA(u: Float, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { NpAA.load() }
    Row(modifier.height((30 * u).dp).tap(scale = .9f) { NpAA.next() }.padding(horizontal = (6 * u).dp), verticalAlignment = Alignment.Bottom) {
        T("A", 8.4f * u, color = Color.White, weight = 600, alpha = .92f, lh = 18f * u)
        T("A", 14f * u, color = Color.White, weight = 600, alpha = .92f, lh = 18f * u)
    }
}

/** Deretan ikon di dasar kolom kanan (lanskap) / bawah kartu (potret). */
@Composable
internal fun AvIconRow(t: Track, u: Float, modifier: Modifier = Modifier, ic: Float = 19f, box: Float = 40f, lyric: Boolean = false, accent: Color = Color.White) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (lyric) Box(Modifier.size((box * u).dp).tap(scale = .9f) { Np.ly = !Np.ly }, contentAlignment = Alignment.Center) { AvIc("lyrx", (ic * u).dp, if (Np.ly) accent else Color.White, sw = 1.8f) }
        val sb = if (Np.liveState.value) Player.sleepTick.let { Player.sleepEot || Player.sleepEnd > 0 } else false
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { sleepSheet() }, contentAlignment = Alignment.Center) { AvIc("avmoon", (ic * u).dp, if (sb) accent else Color.White, sw = 2.04f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { eqSheet() }, contentAlignment = Alignment.Center) { AvIc("phones", (ic * u).dp, if (Eq.active) accent else Color.White, sw = 2.03f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { outputSheet() }, contentAlignment = Alignment.Center) { AvIc("spk", (ic * u).dp, Color.White, sw = 2.02f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { shareSheet(t) }, contentAlignment = Alignment.Center) { AvIc("avshare", (ic * u).dp, Color.White, sw = 2.03f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { queueSheet() }, contentAlignment = Alignment.Center) { AvIc("queuen", (ic * u).dp, Color.White, sw = 2.2f) }
    }
}

/** Lirik bergulir gaya Auvalys: rata kiri, baris sekarang tegas, lainnya redup dan makin buram. */
@Composable
internal fun AvLyrics(t: Track, u: Float, modifier: Modifier = Modifier) {
    val L = Lyr.get(t)
    LaunchedEffect(t.id) { Lyr.track(t) }
    LaunchedEffect(Unit) { NpAA.load() }
    val sync = remember(L) { L.filter { it.t >= 0 && it.s.isNotBlank() } }
    if (sync.isEmpty()) { Box(modifier) { LyricsPane(t) }; return }
    val idx by remember(sync) {
        derivedStateOf {
            val pos = Player.pos + Lyr.off(t)
            var k = -1
            for (i in sync.indices) { if (sync[i].t <= pos + 120) k = i else break }
            k
        }
    }
    val ls = rememberLazyListState()
    LaunchedEffect(idx, sync) { if (idx >= 0) ls.animateScrollToItem(idx) else ls.scrollToItem(0) }
    val aa = NpAA.k
    BoxWithConstraints(modifier) {
        val half = maxHeight * .5f
        Box(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, .14f to Color.Black, .86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = PaddingValues(top = half * .52f, bottom = half * 1.2f)) {
                itemsIndexed(sync) { i, ln ->
                    val d = kotlin.math.abs(i - idx)
                    val a = when (d) { 0 -> .92f; 1 -> .5f; 2 -> .34f; 3 -> .24f; else -> .16f }
                    Box(
                        Modifier.fillMaxWidth().plainClick { Player.seekMs(ln.t) }.padding(vertical = (12.75f * u).dp)
                            .then(if (d > 0) Modifier.blur((minOf(d, 4) * 1.1f * u).dp) else Modifier)
                    ) {
                        T(ln.s, 13f * u * aa, color = Color.White, weight = if (d == 0) 700 else 600, lh = 17.5f * u * aa, alpha = a)
                    }
                }
            }
        }
    }
}

/** Daftar "Berikutnya" bergaya kolom kanan. */
@Composable
internal fun AvNextList(u: Float, modifier: Modifier = Modifier) {
    val ver = Player.qver
    val ci = Player.q.indexOf(Player.cur)
    val next = remember(ver, ci, Player.cur) { Player.q.drop(ci + 1).mapNotNull { Lib.tr(it) }.take(12) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (next.isEmpty()) T("Tidak ada lagu berikutnya.", 12f * u, color = Color.White, alpha = .7f, modifier = Modifier.padding(vertical = (10 * u).dp))
        for (n in next) {
            Row(
                Modifier.fillMaxWidth().tap(scale = .97f) { Player.play(n.id) }.padding(vertical = (5 * u).dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((9 * u).dp)
            ) {
                Box(Modifier.size((30 * u).dp).clip(RoundedCornerShape((6 * u).dp)).background(Color.White.copy(alpha = .12f))) { TrackCover(n, 96, Modifier.fillMaxSize()) }
                Column(Modifier.weight(1f)) {
                    T(n.t, 11f * u, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(n.a, 9.5f * u, color = Color.White, alpha = .62f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
