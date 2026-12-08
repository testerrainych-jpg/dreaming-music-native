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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Np {
    var open by mutableStateOf(false)
    var ly by mutableStateOf(false)
    var toneH by mutableIntStateOf(-1)
    var toneS by mutableIntStateOf(38)
    val barColor: Color? get() = if (open) hsl((if (toneH >= 0) toneH else Dm.hue).toFloat(), toneS.toFloat(), 24f) else null
}

fun openNowPlaying() { if (Lib.tr(Player.cur) != null) Np.open = true }
fun closeNowPlaying() { Np.open = false; KnSh.close() }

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
    val inf = rememberInfiniteTransition(label = "ks")
    val r by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), label = "r")
    Canvas(Modifier.size(sz.dp).graphicsLayer { rotationZ = r }) {
        val w = size.width * 0.13f
        drawArc(color.copy(alpha = .25f), 0f, 360f, false, Offset(w / 2, w / 2), GSize(size.width - w, size.height - w), style = Stroke(w))
        drawArc(color, 0f, 90f, false, Offset(w / 2, w / 2), GSize(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
fun KnSlider(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var wPx by remember { mutableStateOf(1f) }
    val tp = androidx.compose.ui.platform.LocalDensity.current.run { 14.dp.toPx() }
    fun setFrom(x: Float) { onChange(((x - tp / 2f) / (wPx - tp).coerceAtLeast(1f)).coerceIn(0f, 1f)) }
    val frac = value.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(32.dp).onSizeChanged { wPx = it.width.toFloat() }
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
    fun show(t: String, id: String = "x", body: @Composable ColumnScope.() -> Unit) = show({ t }, id, body)
    fun show(t: () -> String, id: String = "x", body: @Composable ColumnScope.() -> Unit) { title = t; this.id = id; content = body }
    fun close() { content = null; id = "" }
}

@Composable
fun KnItem(icon: String?, label: String, sub: String = "", dim: Boolean = false, tint: Color? = null, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).plainClick(onClick).padding(horizontal = 10.dp, vertical = 8.dp)
            .graphicsLayer { alpha = if (dim) .45f else 1f },
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) KIc(icon, 21f, tint ?: pal.tx.copy(alpha = .8f))
        Column(Modifier.weight(1f)) {
            T(label, 15f, weight = 600)
            if (sub.isNotEmpty()) T(sub, 12f, alpha = .65f, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

@Composable
fun KnNote(t: String) { T(t, 12f, alpha = .7f, lh = 18f, modifier = Modifier.padding(4.dp)) }

@Composable
fun KnSheetHost() {
    val body = KnSh.content ?: return
    val pal = LocalPal.current
    BackHandler { KnSh.close() }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).plainClick { KnSh.close() }, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxH)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(pal.wh).plainClick { }
                .padding(top = 8.dp, bottom = 14.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 6.dp).size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(pal.tx.copy(alpha = .25f)))
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(KnSh.title(), 18f, weight = 700, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(36.dp).tap { KnSh.close() }, contentAlignment = Alignment.Center) { KIc("x", 20f, pal.tx) }
            }
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) { body() }
        }
    }
}

// ---------- layar Sedang Diputar ----------
private val HI = 72f

@Composable
fun NowPlayingHost() {
    if (!Np.open) return
    val t = Lib.tr(Player.cur)
    if (t == null) { Np.open = false; return }
    val pal = LocalPal.current
    BackHandler { closeNowPlaying() }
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
    val lyA by animateFloatAsState(if (Np.ly) .14f else 1f, tween(400), label = "ly")
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        BoxWithConstraints(
            Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)
                .background(Brush.verticalGradient(0f to k1, .78f to k2, 1f to k2))
                .plainClick { }
        ) {
            val bgH = minOf(maxWidth.value, maxHeight.value * .56f, 520f)
            Canvas(Modifier.fillMaxWidth().height(bgH.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = lyA }) {
                if (big != null) drawCover(big, 0f, 0f, size.width, size.height) else drawDefaultCover()
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .38f), .3f to Color.Transparent, 1f to Color.Transparent))
                drawRect(Brush.verticalGradient(0f to Color.Black, .52f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
            Column(Modifier.fillMaxSize()) {
                // header
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 8.dp, end = 8.dp, top = 6.dp).swipeDown { closeNowPlaying() },
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(44.dp).tap { closeNowPlaying() }, contentAlignment = Alignment.Center) { KIc("down", 22f, Color.White, sw = 2.4f) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        T("Sedang diputar", 12f, color = Color.White, alpha = .75f, align = TextAlign.Center)
                        T(Player.from.ifEmpty { "Pustaka" }, 15f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, align = TextAlign.Center)
                    }
                    Spacer(Modifier.size(44.dp))
                }
                // panggung (lirik)
                Box(Modifier.weight(1f).heightIn(min = 8.dp).fillMaxWidth().then(if (Np.ly) Modifier else Modifier.swipeDown { closeNowPlaying() })) {
                    if (Np.ly) LyricsPane(t)
                }
                // meta
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(t.t, 19f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(t.a + (if (t.al.isNotEmpty() && t.al != t.t) " · " + t.al else ""), 15f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    Box(Modifier.size(44.dp).tap { toggleFav(t) }, contentAlignment = Alignment.Center) { KIc("heart", 22f, if (t.f) accent else Color.White, fill = t.f) }
                    Box(Modifier.size(44.dp).tap { trackMenuSheet(t) }, contentAlignment = Alignment.Center) { KIc("more", 22f, Color.White, sw = 3.4f) }
                }
                // seekbar
                var drag by remember { mutableStateOf<Float?>(null) }
                val dur = Player.dur
                val frac = if (dur > 0) (Player.pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
                val shown = drag ?: frac
                val p = if (drag != null) (drag!! * dur).toLong() else Player.pos
                Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 8.dp)) {
                    KnSlider(shown, { drag = it }, {
                        val dd = drag
                        if (dd != null && dur > 0) Player.seekMs((dd * dur).toLong())
                        drag = null
                    })
                    Row(Modifier.fillMaxWidth().offset(y = (-4).dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        T(fm(p), 12f, color = Color.White, alpha = .75f)
                        T("-" + fm(maxOf(0L, dur - p)), 12f, color = Color.White, alpha = .75f)
                    }
                }
                // kualitas
                Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 30.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.height(26.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = .14f)).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val busy = Player.busy == t.id
                        if (t.on) {
                            if (busy) { KnSpin(11f, Color.White); T("Memuat audio…", 12f, color = Color.White, weight = 600) }
                            else if (t.err) T("Gagal memuat · ketuk ▶ untuk coba lagi", 12f, color = Color.White, weight = 600)
                            else T(t.qi.ifEmpty { "—" }, 12f, color = Color.White, weight = 600)
                        } else T(if (t.dev) "Perangkat" else "Lokal", 12f, color = Color.White, weight = 600)
                    }
                }
                // kontrol
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    CtlBtn(onClick = { Player.toggleShuffle() }) { KIc("shuffle", 24f, if (Player.mode == 1) accent else Color.White.copy(alpha = .9f)) }
                    CtlBtn(onClick = { Player.pv() }) { KIc("prev", 24f, Color.White.copy(alpha = .9f)) }
                    val busy = Player.busy == t.id
                    val pl = Player.playing && !busy
                    Box(Modifier.size(64.dp).tap { if (!busy) Player.tg() }.clip(RoundedCornerShape(26.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                        if (busy) KnSpin(28f, Color(0xFF111111)) else KIc(if (pl) "pause" else "play", 34f, Color(0xFF111111))
                    }
                    CtlBtn(onClick = { Player.nx() }) { KIc("next", 24f, Color.White.copy(alpha = .9f)) }
                    CtlBtn(onClick = { Player.cycleRepeat() }) {
                        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                            KIc("repeat", 24f, if (Player.mode == 2 || Player.ra) accent else Color.White.copy(alpha = .9f))
                            if (Player.mode == 2) Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 9.dp).clip(RoundedCornerShape(6.dp)).background(accent).padding(horizontal = 3.dp)) {
                                T("1", 9f, color = Color(0xFF111111), weight = 700, lh = 12f)
                            }
                        }
                    }
                }
                // volume
                Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIc(if (Player.vol <= 0f) "vol0" else "vol1", 20f, Color.White.copy(alpha = .9f))
                    KnSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, Modifier.weight(1f))
                    KIc("vol", 20f, Color.White.copy(alpha = .9f))
                }
                // panel bawah
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanBtn("lyr", "Lirik", Np.ly, Modifier.weight(1f)) { Np.ly = !Np.ly }
                    PanBtn("queue", "Daftar putar", false, Modifier.weight(1f)) { queueSheet() }
                    PanBtn("share", "Bagi link", false, Modifier.weight(1f)) { shareSheet(t) }
                    val sb = Player.sleepTick.let { if (Player.sleepEot) "akhir" else if (Player.sleepEnd > 0) "${Math.ceil(Player.sleepLeftMs() / 60000.0).toInt()} mnt" else "" }
                    PanBtn("moon", "Waktu tidur", sb.isNotEmpty(), Modifier.weight(1f), badge = sb) { sleepSheet() }
                }
            }
        }
    }
}

@Composable
private fun CtlBtn(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(46.dp).tap(onClick = onClick), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun PanBtn(icon: String, label: String, on: Boolean, modifier: Modifier, badge: String = "", onClick: () -> Unit) {
    val badgeC = hsl(Dm.hue.toFloat(), 90f, 76f)
    Box(
        modifier.heightIn(min = 50.dp).tap(onClick = onClick).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (on) .26f else .12f)).padding(horizontal = 2.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            KIc(icon, 21f, Color.White)
            T(label, 10f, color = Color.White, weight = 600, align = TextAlign.Center, lh = 11.5f, maxLines = 2)
        }
        if (badge.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(top = 0.dp, end = 6.dp)) { T(badge, 10f, color = badgeC, weight = 700) }
    }
}

fun Modifier.swipeDown(onClose: () -> Unit): Modifier = this.pointerInput(Unit) {
    var total = 0f
    var sx = 0f
    detectVerticalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = { if (total > 90.dp.toPx()) onClose(); total = 0f },
        onDragCancel = { total = 0f },
        onVerticalDrag = { _, dy -> total += dy }
    )
}

// ---------- antrean ----------
fun queueSheet() {
    if (Lib.tr(Player.cur) == null) return
    KnSh.show({ "Daftar putar · ${Player.qver.let { Player.q.size }} lagu" }, "queue") {
        val pal = LocalPal.current
        val ver = Player.qver
        val ids = Player.q.filter { Lib.tr(it) != null }.take(300)
        val ci = ids.indexOf(Player.cur)
        if (ids.isEmpty()) KnNote("Antrean kosong.")
        for ((k, i) in ids.withIndex()) {
            val t = Lib.tr(i) ?: continue
            val on = i == Player.cur
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) hsl(Dm.hue.toFloat(), 60f, 60f, .16f) else Color.Transparent)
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
                    if (ci >= 0 && k > ci + 1) Box(Modifier.size(36.dp).tap {
                        val nq = ArrayList(Player.q); nq.remove(i); val c = nq.indexOf(Player.cur); nq.add(c + 1, i); Player.q = nq; Ov.toast("Diputar berikutnya ✓")
                    }, contentAlignment = Alignment.Center) { KIc("up", 17f, pal.tx.copy(alpha = .7f)) }
                    Box(Modifier.size(36.dp).tap { val nq = ArrayList(Player.q); nq.remove(i); Player.q = nq }, contentAlignment = Alignment.Center) { KIc("x", 17f, pal.tx.copy(alpha = .7f)) }
                }
            }
        }
        if (ids.size > 1) Btn("Kosongkan antrean berikutnya", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val k = Player.q.indexOf(Player.cur)
            Player.q = if (k >= 0) ArrayList(Player.q.take(k + 1)) else arrayListOf(Player.cur)
            Ov.toast("Antrean dikosongkan")
        }
    }
}

// ---------- timer tidur ----------
fun sleepSheet() {
    KnSh.show("Waktu tidur", "sleep") {
        val pal = LocalPal.current
        Player.sleepTick
        val on = Player.sleepEnd > 0 || Player.sleepEot
        if (on) Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(hsl(Dm.hue.toFloat(), 60f, 60f, .16f)).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            T(if (Player.sleepEot) "Berhenti di akhir lagu" else "Berhenti dalam " + fm(Player.sleepLeftMs()), 14f, weight = 700, modifier = Modifier.weight(1f))
            Box(Modifier.height(32.dp).tap { Player.clearSleep(); KnSh.close(); Ov.toast("Timer tidur dimatikan") }.clip(RoundedCornerShape(16.dp)).background(pal.p).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                T("Matikan", 13f, color = Color.White, weight = 600)
            }
        }
        for (m in listOf(5, 10, 15, 30, 45, 60)) KnItem("clock", "$m menit") { Player.setSleep(m); KnSh.close(); Ov.toast("Timer tidur: $m menit 🌙") }
        KnItem("music", "Akhir lagu ini", "Berhenti setelah lagu selesai") { Player.setSleepEot(); KnSh.close(); Ov.toast("Musik berhenti setelah lagu ini 🌙") }
        var cv by remember { mutableStateOf("") }
        T("Atur sendiri (menit)", 12f, alpha = .7f, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
        Field(cv, { cv = it.filter { c -> c.isDigit() }.take(3) }, placeholder = "mis. 20", keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        Btn("Mulai timer", k = BtnK.Sheet, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val v = cv.toIntOrNull() ?: 0
            if (v in 1..720) { Player.setSleep(v); KnSh.close(); Ov.toast("Timer tidur: $v menit 🌙") } else Ov.toast("Isi 1–720 menit")
        }
    }
}

// ---------- menu lagu ----------
fun trackMenuSheet(t: Track) {
    KnSh.show(t.t, "tm") {
        if (t.on) KnItem(if (t.sv) "trash" else "heart", if (t.sv) "Hapus dari pustaka" else "Simpan ke pustaka") {
            KnSh.close(); if (t.sv) Online.delete(t) else { t.sv = true; Lib.onlineVer++; Lib.save(); Ov.toast("Disimpan ke Pustaka › Online ✓") }
        }
        KnItem("pl", "Tambah ke playlist") { playlistSheet(t) }
        KnItem("search", "Cari artis") { KnSh.close(); openSearch(Online.split(t).second.ifEmpty { t.a }) }
        KnItem("edit", "Edit info lagu") { KnSh.close(); editTrackSheet(t) }
        KnItem("lyr", "Sumber lirik") { lyricsSourceSheet() }
        val lk = if (t.on) Online.anyLink(t) else ""
        if (lk.isNotEmpty()) KnItem("link", "Salin link") { Online.copy(lk) }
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
        for (p in Lib.playlists) KnItem("list", p.name, "${p.ids.size} lagu" + (if (p.ids.contains(t.id)) " · sudah ada" else "")) { add(p) }
        var n by remember { mutableStateOf("") }
        T("Playlist baru", 12f, alpha = .7f, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
        Field(n, { n = it }, placeholder = "Nama playlist")
        Btn("Buat & tambahkan", k = BtnK.Sheet, icon = "plus", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val nm = n.trim()
            if (nm.isEmpty()) { Ov.toast("Isi nama playlist"); return@Btn }
            val p = Playlist(System.currentTimeMillis(), nm); Lib.playlists.add(p); add(p)
        }
    }
}

// ---------- komponen yang disambungkan di tahap lirik/online ----------
@Composable
fun LyricsPane(t: Track) {
    T("Lirik belum tersedia", 15f, color = Color.White, alpha = .9f, align = TextAlign.Center, modifier = Modifier.fillMaxSize().padding(30.dp))
}

fun lyricsSourceSheet() { Ov.toast("Sumber lirik segera hadir") }
fun shareSheet(t: Track) { Ov.toast("Bagi link segera hadir") }
