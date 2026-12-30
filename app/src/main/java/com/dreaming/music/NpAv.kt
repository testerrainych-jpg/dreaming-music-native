package com.dreaming.music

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
    "wave" to "M4 10v4M8 6v12M12 3v18M16 8v8M20 11v2",
    "more3" to "M6 12h.01M12 12h.01M18 12h.01",
    "morec" to "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM8 12h.01M12 12h.01M16 12h.01",
    "slh" to "M3 6h8.8M16.2 6H21M3 12h3.8M11.2 12H21M3 18h10.8M18.2 18H21M14 3.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4zM9 9.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4zM16 15.8a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4z",
    "lyrx" to "M6 3h9a3 3 0 0 1 3 3v3M6 3a3 3 0 0 0-3 3v11a3 3 0 0 0 3 3h8M7.5 9h6M7.5 13h4M19.5 10.5v6M19.5 10.5l2.3 1.2M17.6 16.5a1.9 1.9 0 1 0 3.8 0 1.9 1.9 0 0 0-3.8 0z",
    "phones" to "M3 15v-3a9 9 0 0 1 18 0v3M3 15h2.5a1 1 0 0 1 1 1v3.5a1 1 0 0 1-1 1H5a2 2 0 0 1-2-2zM21 15h-2.5a1 1 0 0 0-1 1v3.5a1 1 0 0 0 1 1H19a2 2 0 0 0 2-2z",
    "spk" to "M7 2.5h10a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-15a2 2 0 0 1 2-2zM12 18a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM12 6.6v.01",
    "queuen" to "M3 6h13M3 11h13M3 16h7M19.5 11.5v7M19.5 11.5l2.5 1.5M17.6 18.5a1.9 1.9 0 1 0 3.8 0 1.9 1.9 0 0 0-3.8 0z"
)
private val avCache = HashMap<String, Path>()

@Composable
internal fun AvIc(name: String, sz: Dp, tint: Color, modifier: Modifier = Modifier, sw: Float = 2f, fill: Boolean = false) {
    val path = avCache.getOrPut(name) { PathParser().parsePathString(AV_PATHS[name] ?: KnPaths.map[name] ?: "").toPath() }
    Canvas(modifier.size(sz)) {
        val sc = this.size.width / 24f
        scale(sc, sc, pivot = Offset.Zero) {
            if (fill) drawPath(path, tint)
            drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Palang geser tipis (seek & volume): tanpa kenop, menebal saat disentuh. */
@Composable
internal fun AvSlider(
    value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, ink: Color, thick: Dp,
    modifier: Modifier = Modifier, touch: Dp = 24.dp, trackAlpha: Float = .28f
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
        Box(Modifier.fillMaxWidth().height(th).clip(CircleShape).background(ink.copy(alpha = trackAlpha))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(ink))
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
@Composable
internal fun AvSeekBlock(t: Track?, u: Float, ink: Color, modifier: Modifier = Modifier, fs: Float = 10f, thick: Float = 5.5f, chip: Boolean = false, touch: Float = 16f, timeH: Float = 11f, gap: Float = 0f) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val live = Np.liveState.value
    val dur = Player.dur
    val pos = if (live) Player.pos else 0L
    val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val durS by rememberUpdatedState(dur)
    val dr = drag
    val p = if (dr != null) (dr * dur).toLong() else pos
    Column(modifier.fillMaxWidth()) {
        AvSlider(dr ?: frac, { drag = it }, {
            val dd = drag
            if (dd != null && durS > 0) Player.seekMs((dd * durS).toLong())
            drag = null
        }, ink, (thick * u).dp, touch = (touch * u).dp)
        if (gap > 0f) Spacer(Modifier.height((gap * u).dp))
        Row(Modifier.fillMaxWidth().heightIn(min = (timeH * u).dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            T(fm(p), fs * u, color = ink, weight = 700, alpha = .8f, maxLines = 1)
            if (chip && t != null) AvChip(t, u, ink)
            T("-" + fm(maxOf(0L, dur - p)), fs * u, color = ink, weight = 700, alpha = .8f, maxLines = 1)
        }
    }
}

@Composable
internal fun AvVolume(u: Float, ink: Color, modifier: Modifier = Modifier, gap: Float = 8f, ic: Float = 12f, thick: Float = 5.5f, touch: Float = 20f) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((gap * u).dp)) {
        AvIc(if (Player.vol <= 0f) "vol0" else "vol1", (ic * u).dp, ink.copy(alpha = .85f), sw = 2.4f)
        AvSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, ink, (thick * u).dp, Modifier.weight(1f), touch = (touch * u).dp, trackAlpha = .3f)
        AvIc("vol", ((ic + 2) * u).dp, ink.copy(alpha = .85f), sw = 2.4f)
    }
}

/** Tombol putar/pause polos + mundur/maju. [full] = dengan tombol lirik dan pengaturan tampilan di kedua ujung. */
@Composable
internal fun AvTransport(
    t: Track, u: Float, ink: Color, accent: Color, full: Boolean, modifier: Modifier = Modifier,
    play: Float = 44f, skip: Float = 40f, side: Float = 22f, box: Float = 46f
) {
    val busy = Player.busy == t.id
    val pl = Player.playing && !busy
    val ci = Player.q.indexOf(Player.cur)
    val prevDim = ci <= 0
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (full) Arrangement.SpaceBetween else Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (full) Box(Modifier.size((box * u).dp).tap(scale = .9f) { Np.ly = !Np.ly }, contentAlignment = Alignment.Center) {
            AvIc("lyrx", (side * u).dp, if (Np.ly) accent else ink, sw = 1.9f)
        }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { Player.pv() }, contentAlignment = Alignment.Center) {
            AvIc("rew", (skip * u).dp, ink.copy(alpha = if (prevDim) .42f else .95f), sw = 1.8f, fill = true)
        }
        Box(Modifier.size((box * 1.15f * u).dp).tap(scale = .92f) { if (!busy) Player.tg() }, contentAlignment = Alignment.Center) {
            if (busy) KnSpin(24f * u, ink) else AvIc(if (pl) "pause" else "play", (play * u).dp, ink, sw = if (pl) 4.6f else 3.2f, fill = !pl)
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
    val pad = 2.5f
    val iw = (w - 2 * pad) / 2f
    val x by animateDpAsState(((if (tab == 0) 0f else iw) * u).dp, tween(240), label = "avt")
    Box(
        modifier.width((w * u).dp).height((h * u).dp).clip(CircleShape).background(Color.Black.copy(alpha = .34f)).border((1 * u).dp, Color.White.copy(alpha = .22f), CircleShape)
            .padding((pad * u).dp)
    ) {
        Box(Modifier.offset(x = x).width((iw * u).dp).fillMaxHeight().clip(CircleShape).background(Color.White))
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
        T("A", 9f * u, color = Color.White, weight = 700, alpha = .9f, lh = 18f * u)
        T("A", 15f * u, color = Color.White, weight = 700, alpha = .9f, lh = 18f * u)
    }
}

/** Deretan ikon di dasar kolom kanan (lanskap) / bawah kartu (potret). */
@Composable
internal fun AvIconRow(t: Track, u: Float, modifier: Modifier = Modifier, ic: Float = 19f, box: Float = 40f, lyric: Boolean = false, accent: Color = Color.White) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (lyric) Box(Modifier.size((box * u).dp).tap(scale = .9f) { Np.ly = !Np.ly }, contentAlignment = Alignment.Center) { AvIc("lyrx", (ic * u).dp, if (Np.ly) accent else Color.White, sw = 1.8f) }
        val sb = if (Np.liveState.value) Player.sleepTick.let { Player.sleepEot || Player.sleepEnd > 0 } else false
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { sleepSheet() }, contentAlignment = Alignment.Center) { AvIc("moon", (ic * u).dp, if (sb) accent else Color.White, sw = 1.8f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { eqSheet() }, contentAlignment = Alignment.Center) { AvIc("phones", (ic * u).dp, if (Eq.active) accent else Color.White, sw = 1.8f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { outputSheet() }, contentAlignment = Alignment.Center) { AvIc("spk", (ic * u).dp, Color.White, sw = 1.8f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { shareSheet(t) }, contentAlignment = Alignment.Center) { AvIc("share", (ic * u).dp, Color.White, sw = 1.8f) }
        Box(Modifier.size((box * u).dp).tap(scale = .9f) { queueSheet() }, contentAlignment = Alignment.Center) { AvIc("queuen", (ic * u).dp, Color.White, sw = 1.8f) }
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
