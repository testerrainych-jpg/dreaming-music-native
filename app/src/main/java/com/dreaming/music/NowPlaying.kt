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
    fun show(t: () -> String, id: String = "x", body: @Composable ColumnScope.() -> Unit) { title = t; this.id = id; content = body; ver++ }
    fun close() { content = null; id = "" }
}

@Composable
fun KnItem(icon: String?, label: String, sub: String = "", dim: Boolean = false, tint: Color? = null, onClick: () -> Unit) =
    KnIt(label, sub, icon = icon, dim = dim, tint = tint, onClick = onClick)

@Composable
fun KnNote(t: String, modifier: Modifier = Modifier) { T(t, 12f, alpha = .7f, lh = 18f, modifier = modifier.fillMaxWidth().padding(4.dp)) }

@Composable
fun KnSheetHost() {
    val body = KnSh.content ?: return
    val pal = LocalPal.current
    BackHandler { KnSh.close() }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.88f).dp
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).plainClick { KnSh.close() }, contentAlignment = Alignment.BottomCenter) {
        // web: knSh() membuat ulang .kn-sh tiap dipanggil -> animasi `up .3s cubic-bezier(.2,.9,.3,1)` diputar ulang
        androidx.compose.runtime.key(KnSh.ver) {
            val vs = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
            val sst = rememberScrollState()
            androidx.compose.runtime.SideEffect { KnSh.ss = sst }
            androidx.compose.animation.AnimatedVisibility(
                visibleState = vs,
                enter = androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.CubicBezierEasing(.2f, .9f, .3f, 1f))) { it }
            ) {
                Column(
                    Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = maxH)
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(pal.wh).plainClick { }
                        .padding(top = 8.dp, bottom = 14.dp)
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 6.dp).size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(pal.tx.copy(alpha = .25f)))
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(KnSh.title(), 18f, weight = 700, modifier = Modifier.weight(1f))
                        KnIb("x", { KnSh.close() }, box = 36f, ic = 14f)
                    }
                    Column(Modifier.weight(1f, false).onSizeChanged { KnSh.vp = it.height }.verticalScroll(sst).padding(horizontal = 12.dp)) { body() }
                }
            }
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
    // #knp.pop { animation: knup .38s cubic-bezier(.2,.9,.3,1) } dari translateY(100%); menutup tanpa animasi
    val popY = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(Unit) { popY.animateTo(0f, tween(380, easing = androidx.compose.animation.core.CubicBezierEasing(.2f, .9f, .3f, 1f))) }
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = popY.value * size.height }.background(pal.bg)) {
        BoxWithConstraints(
            Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)
                .background(Brush.verticalGradient(0f to k1, .78f to k2, 1f to k2))
                .plainClick { }
        ) {
            val bgH = minOf(maxWidth.value, maxHeight.value * .56f, 520f)
            val compact = maxHeight.value <= 640f   // @media (max-height:640px)
            val compactW = maxWidth.value <= 350f   // @media (max-width:350px)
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
                    KnIb("down", { closeNowPlaying() }, box = 44f, ic = 14f, sw = 2.4f, tint = Color.White)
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
                        T(t.t, if (compact || compactW) 19f else 22f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(t.a + (if (t.al.isNotEmpty() && t.al != t.t) " · " + t.al else ""), 15f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    KnIb("heart", { toggleFav(t) }, box = 44f, ic = 14f, tint = if (t.f) accent else Color.White, fill = t.f)
                    KnIb("more", { trackMenuSheet(t) }, box = 44f, ic = 14f, sw = 3.4f, tint = Color.White)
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
                // kualitas
                // .kn-q: min-height 36 (border-box) termasuk padding-top 10
                Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 30.dp else 36.dp).padding(top = if (compact) 4.dp else 10.dp), contentAlignment = Alignment.Center) {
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
                val cs = if (compact) 46f else 52f
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(if (compactW) 4.dp else 10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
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
                // volume
                Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 2.dp).alpha(.9f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    KIc(if (Player.vol <= 0f) "vol0" else "vol1", 20f, Color.White)
                    KnSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, Modifier.weight(1f))
                    KIc("vol", 20f, Color.White)
                }
                // panel bawah
                Row(Modifier.fillMaxWidth().padding(start = if (compactW) 10.dp else 16.dp, end = if (compactW) 10.dp else 16.dp, top = 10.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(if (compactW) 6.dp else 10.dp)) {
                    PanBtn("lyr", "Lirik", Np.ly, Modifier.weight(1f), compact = compact, small = compactW) { Np.ly = !Np.ly }
                    PanBtn("queue", "Daftar putar", false, Modifier.weight(1f), compact = compact, small = compactW) { queueSheet() }
                    PanBtn("share", "Bagi link", false, Modifier.weight(1f), compact = compact, small = compactW) { shareSheet(t) }
                    val sb = Player.sleepTick.let { if (Player.sleepEot) "akhir" else if (Player.sleepEnd > 0) "${Math.ceil(Player.sleepLeftMs() / 60000.0).toInt()} mnt" else "" }
                    PanBtn("moon", "Waktu tidur", sb.isNotEmpty(), Modifier.weight(1f), badge = sb, compact = compact, small = compactW) { sleepSheet() }
                }
            }
        }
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

/** web: touchstart/touchend -> dy > 90 && |dx| < 70 && durasi < 900 ms (tidak mengonsumsi sentuhan). */
fun Modifier.swipeDown(onClose: () -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        val x0 = down.position.x
        val y0 = down.position.y
        val t0 = down.uptimeMillis
        var fx = x0
        var fy = y0
        var ft = t0
        var up = false
        while (true) {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            fx = ch.position.x; fy = ch.position.y; ft = ch.uptimeMillis
            if (!ch.pressed) { up = true; break }
        }
        if (up && fy - y0 > 90.dp.toPx() && kotlin.math.abs(fx - x0) < 70.dp.toPx() && ft - t0 < 900L) onClose()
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

// ---------- timer tidur ----------
fun sleepSheet() {
    KnSh.show("Waktu tidur", "sleep") {
        val pal = LocalPal.current
        Player.sleepTick
        val on = Player.sleepEnd > 0 || Player.sleepEot
        if (on) Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(hsl(pal.h, 60f, 60f, .16f)).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            T(if (Player.sleepEot) "Berhenti di akhir lagu" else "Berhenti dalam " + fm(Player.sleepLeftMs()), 14f, weight = 700, modifier = Modifier.weight(1f))
            // web: `#kn-sl button{font:inherit}` mengalahkan font-size 13px/600 -> 14px/500 putih
            Box(Modifier.height(32.dp).tap { Player.clearSleep(); KnSh.close(); Ov.toast("Timer tidur dimatikan") }.clip(RoundedCornerShape(16.dp)).background(pal.p).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                T("Matikan", 14f, color = Color.White, weight = 500, maxLines = 1, softWrap = false)
            }
        }
        for (m in listOf(5, 10, 15, 30, 45, 60)) KnIt("$m menit", icon = "clock") { Player.setSleep(m); KnSh.close(); Ov.toast("Timer tidur: $m menit 🌙") }
        KnIt("Akhir lagu ini", "Berhenti setelah lagu selesai", icon = "music") { Player.setSleepEot(); KnSh.close(); Ov.toast("Musik berhenti setelah lagu ini 🌙") }
        var cv by remember { mutableStateOf("") }
        val fl = Flow()
        KnLabel("Atur sendiri (menit)", fl.m(8f, 2f))
        KnIn(cv, { cv = it.filter { c -> c.isDigit() }.take(3) }, fl.m(4f, 8f), placeholder = "mis. 20",
            keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        KnRw {
            KnBtn("Mulai timer", {
                val v = cv.toIntOrNull() ?: 0
                if (v in 1..720) { Player.setSleep(v); KnSh.close(); Ov.toast("Timer tidur: $v menit 🌙") } else Ov.toast("Isi 1–720 menit")
            }, Modifier.weight(1f))
        }
    }
}

// ---------- menu lagu ----------
fun trackMenuSheet(t: Track) {
    KnSh.show(t.t, "tm") {
        if (t.on) KnIt(if (t.sv) "Hapus dari pustaka" else "Simpan ke pustaka", icon = if (t.sv) "trash" else "heart") { KnSh.close(); Online.save(t, !t.sv) }
        KnIt("Tambah ke playlist", icon = "pl") { playlistSheet(t) }
        KnIt("Cari artis", icon = "search") { KnSh.close(); openSearch(Online.split(t).second.ifEmpty { t.a }) }
        KnIt("Edit info lagu", icon = "edit") { KnSh.close(); editTrackSheet(t) }
        KnIt("Sumber lirik", icon = "lyr") { lyricsSourceSheet() }
        val lk = if (t.on) Online.anyLink(t) else ""
        if (lk.isNotEmpty()) KnIt("Salin link", icon = "link") { Ov.toast(if (Online.copy(lk)) "Link disalin \u2713" else "Gagal menyalin link") }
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
