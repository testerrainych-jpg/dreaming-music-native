package com.dreaming.music

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private class IC(h: Float, val dark: Boolean, val black: Boolean) {
    val p = hsl(h, 82f, 70f)
    val pd = hsl(h, 70f, 60f)
    val ch = if (black) Color.White.copy(alpha = .14f) else if (dark) hsl(h, 18f, 22f) else hsl(h, 90f, 91f)
    val bd = if (black) hsl(h, 50f, 75f, .28f) else if (dark) hsl(h, 18f, 25f) else hsl(h, 90f, 93f)
    val tx = if (black) Color.White else if (dark) hsl(h, 30f, 90f) else hsl(h, 25f, 28f)
    val body = if (black) Color(0xFF050304) else if (dark) hsl(h, 16f, 13.5f, .97f) else Color.White.copy(alpha = .97f)
    val mut = if (black) Color.White.copy(alpha = .5f) else if (dark) hsl(h, 30f, 90f, .5f) else hsl(h, 22f, 32f, .5f)
    val glow = if (black) hsl(h, 85f, 62f, .28f) else if (dark) hsl(h, 70f, 50f, .32f) else hsl(h, 80f, 70f, .34f)
    val nb = if (black) Color.Black else if (dark) hsl(h, 22f, 12f) else hsl(h, 100f, 98.5f)
    val ph = hsl(h, 85f, 80f)
    val ly = if (dark || black) p else pd
}

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun ifm(ms: Long): String { val s = max(0L, ms / 1000); return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

/** Siluet notch: badan + bahu cekung kiri/kanan atas (sama dengan fungsi nshape pada versi web). Semua ukuran dalam px. */
private fun notchPath(w: Float, h: Float, d: Float): Path {
    val frx = 9f * d; val fry = 12f * d
    val ryf = min(fry, h * .42f); val rxf = ryf * frx / fry
    val s = ((h / d - 34f * .6f) / (34f * .4f)).coerceIn(0f, 1f)
    val rby = max(0f, min(30f * d, min(h * .41f, h - ryf - .5f)))
    val rbx = min(w / 2f, rby * (1f + 2.4f * (1f - s)))
    val xl = frx; val xr = frx + w
    val p = Path()
    p.moveTo(xl - rxf, 0f)
    p.arcTo(Rect(xl - 2 * rxf, 0f, xl, 2 * ryf), -90f, 90f, false)
    p.lineTo(xl, h - rby)
    p.arcTo(Rect(xl, h - 2 * rby, xl + 2 * rbx, h), 180f, -90f, false)
    p.lineTo(xr - rbx, h)
    p.arcTo(Rect(xr - 2 * rbx, h - 2 * rby, xr, h), 90f, -90f, false)
    p.lineTo(xr, ryf)
    p.arcTo(Rect(xr, 0f, xr + 2 * rxf, 2 * ryf), 180f, 90f, false)
    p.close()
    return p
}

private fun Modifier.fadeEdges(horizontal: Boolean, frac: Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val b = if (horizontal) Brush.horizontalGradient(0f to Color.Transparent, frac to Color.Black, (1f - frac) to Color.Black, 1f to Color.Transparent)
        else Brush.verticalGradient(0f to Color.Transparent, frac to Color.Black, (1f - frac) to Color.Black, 1f to Color.Transparent)
        drawRect(b, blendMode = BlendMode.DstIn)
    }

@Composable
fun IslandRoot() {
    val h = Dm.hue.toFloat()
    val black = IslCfg.style == 3
    val dark = IslCfg.style == 1 || black || (IslCfg.style == 0 && Dm.dark)
    val c = remember(h, dark, black) { IC(h, dark, black) }
    val pal = remember(h, dark) { Pal(h, dark) }
    val dens0 = LocalDensity.current
    val dens = remember(dens0.density) { Density(dens0.density, 1f) }
    CompositionLocalProvider(LocalPal provides pal, LocalDensity provides dens) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { IslandBody(c) } }
}

private suspend fun runAppear(ap: Animatable<Float, *>, rv: Animatable<Float, *>, notch: Boolean) {
    ap.snapTo(0f); rv.snapTo(0f)
    coroutineScope {
        launch { ap.animateTo(1f, tween(if (notch) 640 else 520, easing = if (notch) CubicBezierEasing(.32f, .08f, .18f, .94f) else CubicBezierEasing(.22f, 1f, .36f, 1f))) }
        delay(if (notch) 300L else 140L)
        rv.animateTo(1f, spring(.62f, 380f))
    }
}

private suspend fun runLeave(ap: Animatable<Float, *>, rv: Animatable<Float, *>) {
    rv.animateTo(0f, tween(240))
    ap.animateTo(0f, tween(460, easing = CubicBezierEasing(.6f, 0f, .8f, .5f)))
}

@Composable
private fun IslandBody(c: IC) {
    val den = LocalDensity.current.density
    val scrW = LocalConfiguration.current.screenWidthDp.toFloat()
    val notch = IslCfg.shape == 1
    val shown = Island.want()
    val greet = Island.greeting
    val hid = IslCfg.hid
    val tr = Lib.tr(Player.cur)
    val idle = tr == null
    var open by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf("line") }
    var touch by remember { mutableIntStateOf(0) }
    val ap = remember { Animatable(0f) }
    val rv = remember { Animatable(0f) }
    val nudge = remember { Animatable(0f) }
    val bump = remember { Animatable(1f) }

    LaunchedEffect(shown, greet) {
        open = false; view = "line"
        if (shown) {
            runAppear(ap, rv, notch)
            if (greet) {
                delay(3400)
                runLeave(ap, rv)
                Island.endGreet()
            }
        } else runLeave(ap, rv)
    }
    LaunchedEffect(tr?.id) { if (tr != null) { bump.snapTo(.82f); bump.animateTo(1f, spring(.45f, 380f)) } }
    LaunchedEffect(idle, hid, greet) { if (idle || hid || greet) { open = false; view = "line" } }
    LaunchedEffect(open, view, touch) {
        if (open) { delay(if (view == "line") 8000L else 16000L); open = false; view = "line" }
    }

    // ---- jam: posisi lagu yang mulus ----
    var clock by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(open, shown) {
        while (shown) {
            if (open) withFrameMillis { } else delay(300)
            clock = SystemClock.uptimeMillis()
        }
    }
    val stamp = remember(Player.pos) { SystemClock.uptimeMillis() }
    val dur = Player.dur
    val pRaw = if (Player.playing) Player.pos + max(0L, clock - stamp) else Player.pos
    val p = if (dur > 0) min(pRaw, dur) else pRaw

    // ---- lirik ----
    val lines = if (tr != null) Lyr.get(tr) else emptyList()
    val kind = if (lines.isEmpty()) "none" else if (lines.any { it.t >= 0 }) "sync" else "plain"
    val timed = remember(lines) { lines.filter { it.t >= 0 }.sortedBy { it.t } }
    val idx = if (kind == "sync") timed.indexOfLast { it.t <= p } else -1

    // ---- ukuran ----
    val pillW = if (notch) max(212f, min(268f, (scrW * .6f).roundToInt().toFloat())) else 196f
    val pillH = if (notch) 34f else 36f
    val nt = if (notch) 10f else 0f
    val cardW = max(280f, min(scrW - (if (notch) 30f else 24f), 372f))
    val innerH = if (view == "line") 212f else 352f
    val tw = if (hid) 44f else if (open) cardW else pillW
    val th = if (hid) 5f else if (open) innerH + nt else pillH
    val spec = tween<Float>(520, easing = CubicBezierEasing(.22f, 1f, .36f, 1f))
    val aw by animateFloatAsState(tw, spec, label = "aw")
    val ah by animateFloatAsState(th, spec, label = "ah")
    val openF by animateFloatAsState(if (open) 1f else 0f, spec, label = "of")
    val a = ap.value
    val sw0 = pillW * (if (notch) .34f else .5f)
    val sh0 = pillH * .62f
    val w = max(2f, lerpF(sw0, aw, a))
    val hv = max(2f, lerpF(sh0, ah, a))
    val rvs = rv.value.coerceIn(0f, 1.2f)
    val rva = rv.value.coerceIn(0f, 1f)
    val bodyA = min(1f, a * 3f)

    val padX = if (notch) 9f else 14f
    val padB = if (notch) 10f else 18f

    // ukuran jendela overlay mengikuti ukuran tujuan (membesar segera, mengecil setelah animasi selesai)
    val needW = if (hid) 96f else tw + (if (notch) 36f else 28f)
    val needH = if (hid) 22f else th + padB
    LaunchedEffect(needW, needH) {
        val cw = Island.winW; val chh = Island.winH
        Island.setWin(max(cw, needW), max(chh, needH))
        if (needW < cw || needH < chh) { delay(700); Island.setWin(needW, needH) }
    }

    if (hid) {
        // garis pegangan: ketuk untuk memunculkan lagi
        Box(
            Modifier.padding(horizontal = 0.dp).size(96.dp, 22.dp)
                .pointerInput(Unit) { detectTapGestures(onTap = { Island.hide(false) }) },
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                Modifier.graphicsLayer { alpha = .9f * bodyA }.size(44.dp, 5.dp)
                    .clip(if (notch) RoundedCornerShape(0.dp, 0.dp, 3.dp, 3.dp) else RoundedCornerShape(3.dp)).background(c.p)
            )
        }
        return
    }

    val shapeIsl = RoundedCornerShape(lerpF(18f, 30f, openF).dp)
    val rbDp = min(30f, hv * .41f)
    val bw = if (c.black) 1.5f else 2f
    val host = if (notch)
        Modifier.size((w + 18f).dp, hv.dp).drawBehind { drawPath(notchPath(w * den, hv * den, den), c.nb) }
    else
        Modifier.size(w.dp, hv.dp)
            .shadow(8.dp, shapeIsl, clip = false, ambientColor = c.glow, spotColor = c.glow)
            .clip(shapeIsl).background(c.body).border(bw.dp, c.bd, shapeIsl)

    val pillGestures = if (!open) Modifier
        .pointerInput(idle, greet) {
            detectTapGestures(
                onTap = { if (greet) Island.endGreet() else if (idle) Island.openApp() else { open = true; touch++ } },
                onLongPress = { if (!greet) Island.openApp() }
            )
        }
        .pointerInput(idle, greet) {
            var dx = 0f; var dy = 0f
            detectDragGestures(
                onDragStart = { dx = 0f; dy = 0f },
                onDrag = { _, d -> dx += d.x; dy += d.y },
                onDragEnd = {
                    if (greet) return@detectDragGestures
                    val ax = abs(dx) / den; val ay = abs(dy) / den
                    if (ax > 44f && ay < 34f && !idle) {
                        val nx = dx < 0
                        AppScope.launch { nudge.snapTo(if (nx) -14f * den else 14f * den); nudge.animateTo(0f, spring(.5f, 420f)) }
                        if (nx) Player.nx() else Player.pv()
                    } else if (dy / den < -14f && ax < 30f) Island.hide(true)
                }
            )
        } else Modifier

    Box(Modifier.padding(start = padX.dp, end = padX.dp, bottom = padB.dp)) {
        Box(host.graphicsLayer { alpha = bodyA }) {
            Box(
                Modifier.offset(x = (if (notch) 9f else 0f).dp).size(w.dp, hv.dp)
                    .then(if (notch) Modifier.clip(RoundedCornerShape(0.dp, 0.dp, rbDp.dp, rbDp.dp)) else Modifier.clip(RectangleShape))
                    .then(pillGestures)
            ) {
                Box(Modifier.fillMaxSize().offset { IntOffset(nudge.value.roundToInt(), 0) }) {
                    // ===== sampul =====
                    val aL = lerpF(if (notch) 8f else 4f, 16f, openF)
                    val aT = lerpF(if (notch) 5f else 3f, 16f + nt, openF)
                    val aS = lerpF(if (notch) 24f else 26f, 58f, openF)
                    val aR = lerpF(aS / 2f, 18f, openF)
                    val cover = rememberCover(Covers.desc(tr), 192)
                    val gk = remember(greet) {
                        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                        if (hr in 4..10) "pagi" else if (hr in 11..14) "siang" else if (hr in 15..17) "sore" else "malam"
                    }
                    Box(
                        Modifier.offset(aL.dp, aT.dp).size(aS.dp)
                            .graphicsLayer { scaleX = rvs * bump.value; scaleY = rvs * bump.value; alpha = rva }
                            .clip(RoundedCornerShape(aR.dp))
                            .background(if (greet) c.p else c.ph)
                            .pointerInput(open) { if (open) detectTapGestures(onTap = { Island.openApp() }) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (greet) KIc(when (gk) { "pagi" -> "sunrise"; "siang" -> "sun"; "sore" -> "sunset"; else -> "moon" }, aS * .6f, Color.White)
                        else if (cover != null && !idle) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = if (Player.playing) 1f else .85f }) { drawCover(cover, 0f, 0f, size.width, size.height) }
                        else KIc("music", aS * .55f, Color.White)
                    }
                    // ===== equalizer =====
                    val eqR = lerpF(14f, 20f, openF)
                    val eqCy = lerpF(hv.coerceAtMost(pillH) / 2f, 32f + nt, openF)
                    val eqOn = Player.playing || greet
                    Eq(
                        c, eqOn,
                        Modifier.align(Alignment.TopEnd).offset(x = (-eqR).dp, y = (eqCy - 8f).dp)
                            .graphicsLayer { val s = lerpF(1f, 1.25f, openF) * rvs; scaleX = s; scaleY = s; alpha = rva }
                    )
                    // ===== teks di pill: sapaan / judul / lirik =====
                    if ((notch || greet) && openF < .35f) {
                        val ly = kind == "sync" && Player.playing && idx >= 0 && timed[idx].s.isNotEmpty() && !greet
                        val txt = if (greet) "Selamat $gk!" else if (idle) "Dreaming Music" else if (ly) timed[idx].s else tr?.t ?: "—"
                        Box(
                            Modifier.offset(x = (if (greet && !notch) 36f else 40f).dp).size((w - (if (greet && !notch) 36f else 40f) - (if (greet && !notch) 46f else 50f)).coerceAtLeast(1f).dp, pillH.dp)
                                .graphicsLayer { alpha = rva * (1f - openF * 3f).coerceIn(0f, 1f) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (greet) GreetText(txt, c.tx)
                            else T(txt, 12.5f, color = if (ly) c.ly else c.tx, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                        }
                    }
                    // ===== kartu terbuka =====
                    if (open || openF > .02f) {
                        val ca = (if (open) ((openF - .25f) / .75f) else openF * openF).coerceIn(0f, 1f)
                        val cwPx = (cardW * den).roundToInt(); val chPx = (max(60f, hv - nt) * den).roundToInt()
                        Box(
                            Modifier.offset(y = nt.dp).fillMaxSize().graphicsLayer { alpha = ca }.layout { m, cons ->
                                val pl = m.measure(Constraints.fixed(cwPx, chPx))
                                layout(cons.maxWidth, cons.maxHeight) { pl.place(0, 0) }
                            }
                        ) {
                            CardUi(c, tr, cardW, max(60f, hv - nt), view, kind, lines, timed, idx, p, dur, { touch++ }, { view = it; touch++ }, { open = false; view = "line" })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GreetText(txt: String, color: Color) {
    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        for ((i, ch) in txt.withIndex()) {
            val an = remember(txt, i) { Animatable(0f) }
            LaunchedEffect(txt, i) { delay(80L + i * 30L); an.animateTo(1f, spring(.55f, 380f)) }
            BasicText(
                ch.toString(),
                Modifier.graphicsLayer { alpha = an.value.coerceIn(0f, 1f); translationY = (1f - an.value) * 7f * density; val s = lerpF(.7f, 1f, an.value); scaleX = s; scaleY = s },
                style = TextStyle(color = color, fontFamily = DmFont, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun Eq(c: IC, on: Boolean, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "eq")
    val durs = intArrayOf(900, 600, 1100, 750, 950)
    val hs = ArrayList<Float>()
    for (i in 0 until 5) {
        val v by tr.animateFloat(4f, 16f, infiniteRepeatable(tween(durs[i] / 2, delayMillis = 0, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "e$i")
        hs.add(if (on) v else 4f)
    }
    Row(modifier.size(26.dp, 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        for (i in 0 until 5) Box(Modifier.size(3.dp, hs[i].dp).clip(RoundedCornerShape(2.dp)).background(c.p))
    }
}

@Composable
private fun CardUi(
    c: IC, tr: Track?, cardW: Float, hgt: Float, view: String, kind: String, lines: List<LyLine>, timed: List<LyLine>, idx: Int,
    p: Long, dur: Long, touch: () -> Unit, setView: (String) -> Unit, close: () -> Unit
) {
    val den = LocalDensity.current.density
    val midH = if (view == "line") 28f else max(60f, hgt - 86f - 98f)
    Box(
        Modifier.fillMaxSize().pointerInput(view) {
            if (view == "line") {
                var dy = 0f; var dx = 0f
                detectDragGestures(onDragStart = { dy = 0f; dx = 0f }, onDrag = { _, d -> dy += d.y; dx += d.x },
                    onDragEnd = { if (dy / den < -38f && abs(dx) / den < 60f) close() })
            }
        }
    ) {
        // judul + artis
        Column(Modifier.offset(86.dp, 18.dp).size((cardW - 86f - 62f).dp, 54.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            T(tr?.t?.ifEmpty { "—" } ?: "—", 16f, color = c.tx, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            T(tr?.let { it.a.ifEmpty { it.al } } ?: "", 12f, color = c.mut, weight = 500, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
        }
        // tengah
        Box(Modifier.offset(16.dp, 86.dp).size((cardW - 32f).dp, midH.dp)) {
            if (view == "line") KaraokeLine(c, kind, timed, idx, p)
            else if (kind == "none" || view == "info") InfoPanel(c, kind)
            else LyricsFull(c, kind, lines, timed, idx, midH, touch)
        }
        // progress
        Box(Modifier.align(Alignment.BottomStart).offset(16.dp, (-62).dp).size((cardW - 32f).dp, 30.dp)) { ProgBar(c, p, dur, touch) }
        // kontrol
        Box(Modifier.align(Alignment.BottomStart).offset(12.dp, (-10).dp).size((cardW - 24f).dp, 50.dp)) {
            Box(Modifier.align(Alignment.CenterStart).offset(y = 0.dp).size(40.dp).tap(scale = .84f) { Island.openApp() }.clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                KIc("ext", 20f, c.pd)
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).tap(scale = .84f) { Player.pv(); touch() }.clip(CircleShape), contentAlignment = Alignment.Center) { KIc("prev", 22f, c.tx) }
                Box(Modifier.size(50.dp).tap(scale = .84f) { Player.tg(); touch() }.shadow(6.dp, CircleShape, clip = false, ambientColor = c.glow, spotColor = c.glow).clip(CircleShape).background(c.p), contentAlignment = Alignment.Center) {
                    KIc(if (Player.playing) "pause" else "play", 22f, Color.White, Modifier.offset(x = if (Player.playing) 0.dp else 1.dp))
                }
                Box(Modifier.size(46.dp).tap(scale = .84f) { Player.nx(); touch() }.clip(CircleShape), contentAlignment = Alignment.Center) { KIc("next", 22f, c.tx) }
            }
            Box(
                Modifier.align(Alignment.CenterEnd).size(40.dp).tap(scale = .84f) {
                    setView(if (view == "line") (if (kind == "none") "info" else "full") else "line")
                }.clip(RoundedCornerShape(14.dp)).background(if (view != "line") c.p else c.ch),
                contentAlignment = Alignment.Center
            ) { KIc("lyr", 20f, if (view != "line") Color.White else c.pd) }
        }
    }
}

@Composable
private fun ProgBar(c: IC, p: Long, dur: Long, touch: () -> Unit) {
    var drag by remember { mutableStateOf(false) }
    var dr by remember { mutableFloatStateOf(0f) }
    val frac = if (drag) dr else if (dur > 0) (p.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val ms = if (drag) (dr * dur).toLong() else p
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.offset(y = 5.dp).fillMaxWidth().height(20.dp)
                .pointerInput(dur) { detectTapGestures { o -> if (dur > 0) { Player.seekMs((o.x / size.width * dur).toLong()); touch() } } }
                .pointerInput(dur) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> if (dur > 0) { drag = true; dr = (o.x / size.width).coerceIn(0f, 1f) } },
                        onDragEnd = { if (drag) { Player.seekMs((dr * dur).toLong()); drag = false }; touch() },
                        onDragCancel = { drag = false }
                    ) { ch, _ -> dr = (ch.position.x / size.width).coerceIn(0f, 1f) }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val t = (if (drag) 9.dp else 5.dp).toPx()
                val cy = size.height / 2f
                drawRoundRect(c.ch, Offset(0f, cy - t / 2f), Size(size.width, t), CornerRadius(t / 2f))
                if (frac > 0f) drawRoundRect(c.p, Offset(0f, cy - t / 2f), Size(max(t, size.width * frac), t), CornerRadius(t / 2f))
                if (drag) {
                    val x = size.width * frac
                    drawCircle(c.p, 6.5.dp.toPx(), Offset(x, cy))
                    drawCircle(Color.White, 3.5.dp.toPx(), Offset(x, cy))
                }
            }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            T(ifm(ms), 10.5f, color = c.mut, weight = 600)
            T(if (dur > 0) "-" + ifm(max(0L, dur - ms)) else "-:--", 10.5f, color = c.mut, weight = 600)
        }
    }
}

@Composable
private fun KaraokeLine(c: IC, kind: String, timed: List<LyLine>, idx: Int, p: Long) {
    Box(Modifier.fillMaxSize().fadeEdges(true, .06f), contentAlignment = Alignment.CenterStart) {
        if (kind != "sync") {
            T(
                if (kind == "plain") "Lirik belum diberi waktu — ketuk ikon lirik" else "Belum ada lirik — ketuk ikon lirik untuk menambah",
                13f, color = c.mut, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false
            )
            return@Box
        }
        val txt = if (idx >= 0) timed[idx].s.ifEmpty { "♪" } else "♪"
        var tw by remember(txt) { mutableIntStateOf(0) }
        var cw by remember { mutableIntStateOf(0) }
        val pr = if (idx >= 0) {
            val t0 = timed[idx].t
            val nx = if (idx + 1 < timed.size) timed[idx + 1].t else -1L
            val chars = max(4, timed[idx].s.length)
            val gap = if (nx >= 0) nx - t0 else 6000L
            val est = min(7000f, max(1800f, chars * 130f))
            val span = if (gap <= 8000) max(500f, gap * .94f) else est
            ((p - t0) / span).coerceIn(0f, 1f)
        } else 0f
        val x = if (tw > cw && cw > 0) -max(0f, min((tw - cw).toFloat(), pr * tw - cw * .5f)) else 0f
        Box(Modifier.fillMaxSize().onSizeChanged { cw = it.width }) {
            Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).align(Alignment.CenterStart).offset { IntOffset(x.roundToInt(), 0) }) {
                BasicText(txt, style = TextStyle(color = c.mut, fontFamily = DmFont, fontSize = 15.sp, fontWeight = FontWeight.Bold), softWrap = false, maxLines = 1, onTextLayout = { tw = it.size.width })
                BasicText(
                    txt,
                    Modifier.drawWithClipFrac(pr),
                    style = TextStyle(color = c.tx, fontFamily = DmFont, fontSize = 15.sp, fontWeight = FontWeight.Bold), softWrap = false, maxLines = 1
                )
            }
        }
    }
}

private fun Modifier.drawWithClipFrac(f: Float): Modifier = this.drawWithContent {
    clipRect(right = size.width * f) { this@drawWithContent.drawContent() }
}

@Composable
private fun LyricsFull(c: IC, kind: String, lines: List<LyLine>, timed: List<LyLine>, idx: Int, midH: Float, touch: () -> Unit) {
    val den = LocalDensity.current.density
    val st = rememberLazyListState()
    val list = if (kind == "sync") timed else lines
    LaunchedEffect(idx, midH) {
        if (kind == "sync" && idx >= 0) {
            try { st.animateScrollToItem(idx + 1, -((midH / 2f - 20f) * den).toInt()) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        }
    }
    LazyColumn(Modifier.fillMaxSize().fadeEdges(false, .16f), st) {
        item { Spacer(Modifier.height((midH / 2f).dp)) }
        itemsIndexed(list) { i, l ->
            val on = kind == "sync" && i == idx
            val past = kind == "sync" && idx >= 0 && i < idx
            val plain = kind == "plain"
            Box(
                Modifier.fillMaxWidth().then(if (kind == "sync" && l.t >= 0) Modifier.pointerInput(l.t) { detectTapGestures { Player.seekMs(l.t); touch() } } else Modifier)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .graphicsLayer { transformOrigin = TransformOrigin(0f, .5f); val s = if (on) 1.07f else 1f; scaleX = s; scaleY = s; alpha = if (past) .75f else 1f }
            ) {
                T(
                    l.s.ifEmpty { "♪" }, if (plain) 14f else 16f,
                    color = if (plain) c.tx.copy(alpha = .85f) else if (on) c.ly else c.mut, weight = if (plain) 600 else 700, lh = if (plain) 19f else 21f
                )
            }
        }
        if (kind == "plain") item {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.height(36.dp).tap(scale = .9f) { Island.openLyrics() }.clip(RoundedCornerShape(18.dp)).background(c.ch).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
                ) { KIc("clock", 15f, c.pd); T("Atur timing", 13f, color = c.pd, weight = 600) }
            }
        }
        item { Spacer(Modifier.height((midH / 2f).dp)) }
    }
}

@Composable
private fun InfoPanel(c: IC, kind: String) {
    val q = Player.q
    val i = q.indexOf(Player.cur)
    val nx = if (Player.mode == 1 || q.size < 2 || i < 0) null else Lib.tr(q[(i + 1) % q.size])?.takeIf { it.id != Player.cur }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.ch).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(c.p), contentAlignment = Alignment.Center) { KIc("lyr", 21f, Color.White) }
            Column {
                T(if (kind == "plain") "Lirik belum diberi waktu" else "Belum ada lirik", 14f, color = c.tx, weight = 700)
                T(
                    if (kind == "plain") "Liriknya sudah ada. Atur timing-nya di app supaya tampil mengikuti lagu." else "Tambahkan lirik lalu atur waktunya baris demi baris di dalam app.",
                    11.5f, color = c.mut, weight = 500, lh = 15.5f
                )
            }
        }
        Row(
            Modifier.height(36.dp).tap(scale = .9f) { Island.openLyrics() }
                .shadow(5.dp, RoundedCornerShape(18.dp), clip = false, ambientColor = c.glow, spotColor = c.glow)
                .clip(RoundedCornerShape(18.dp)).background(c.p).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            KIc(if (kind == "plain") "clock" else "plus", 15f, Color.White)
            T(if (kind == "plain") "Atur timing" else "Tambah lirik", 13f, color = Color.White, weight = 600)
        }
        if (nx != null) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BERIKUTNYA", 10.5f, color = c.pd, weight = 700, ls = .8f)
            Column(Modifier.weight(1f)) {
                T(nx.t, 13f, color = c.tx, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(nx.a, 11f, color = c.mut, weight = 500, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
