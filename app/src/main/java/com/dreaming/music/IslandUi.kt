package com.dreaming.music

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private fun Color.mulA(f: Float) = copy(alpha = alpha * f)

@Composable
fun IslandRoot() {
    val h = Dm.hue.toFloat()
    val black = IslCfg.style == 3
    val dark = IslCfg.style == 1 || black || (IslCfg.style == 0 && Dm.dark)
    val c = remember(h, dark, black) { IslC(h, dark, black) }
    val pal = remember(h, dark) { Pal(h, dark) }
    val dens0 = LocalDensity.current
    val dens = remember(dens0.density) { Density(dens0.density, 1f) }
    CompositionLocalProvider(LocalPal provides pal, LocalDensity provides dens, LocalFnt provides IslFnt) { Box(Modifier.fillMaxSize()) { IslandBody(c) } }
}

/** Pembatas ruang lingkup rakit ulang (Box/Row bersifat inline sehingga tidak membatasinya). */
@Composable
private fun IslScope(content: @Composable () -> Unit) { content() }

private class Zone(val bw: Float, val nt: Float, val inW: Float, val chh: Float, val aL: Float, val aT: Float, val aS: Float)

@Composable
private fun IslandBody(c: IslC) {
    val den = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val hv = LocalView.current
    val scrW = LocalConfiguration.current.screenWidthDp.toFloat()
    val notchCfg = IslCfg.shape == 1
    val hidCfg = IslCfg.hid
    val tr = Lib.tr(Player.cur)
    val idle = tr == null
    val shown = Island.want()
    val greetReq = Island.greeting
    val ctl = remember { IslCtl(scope).also { it.scrW = scrW; it.init(notchCfg, hidCfg, idle, shown && !hidCfg) } }
    ctl.scrW = scrW
    ctl.tick = { hv.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }

    LaunchedEffect(Unit) { ctl.run() }
    LaunchedEffect(Unit) { ctl.winRest() }
    androidx.compose.runtime.DisposableEffect(ctl) {
        Island.onOutside = { if (ctl.st == "card" && !ctl.hid) { ctl.tick(); ctl.closeCard() } }
        onDispose { Island.onOutside = null }
    }
    LaunchedEffect(notchCfg) { ctl.reshape(notchCfg) }
    LaunchedEffect(hidCfg) { ctl.setHidden(hidCfg) }
    LaunchedEffect(idle) { ctl.applyIdle(idle) }
    LaunchedEffect(greetReq) { if (greetReq) ctl.startGreet() else if (ctl.greet) ctl.stopGreet() }
    LaunchedEffect(shown, greetReq) {
        if (greetReq) return@LaunchedEffect
        if (shown) { if (!ctl.hid && !ctl.greet) ctl.appear() } else if (!ctl.gone && !ctl.greet) ctl.leave(null)
    }

    // ---- lagu, posisi, lirik ----
    val trKey = (tr?.t ?: "") + "|" + (tr?.a ?: "")
    var lastKey by remember { mutableStateOf(trKey) }
    LaunchedEffect(trKey) {
        if (trKey != lastKey) { lastKey = trKey; if (tr != null) ctl.bump(); if (ctl.st == "card") ctl.swapKey = nowMs() }
    }
    val stc = ctl.st
    var clock by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(stc, shown) {
        while (shown) { if (stc == "card") withFrameMillis { } else delay(300); clock = SystemClock.uptimeMillis() }
    }
    val dur = Player.dur
    // posisi "sekarang" hanya dibaca oleh yang memerlukannya, supaya island tidak dirakit ulang utuh tiap detak jam
    val posAt = remember { longArrayOf(Long.MIN_VALUE, 0L) }
    fun posNow(): Long {
        val now = clock
        val pos = Player.pos
        if (posAt[0] != pos) { posAt[0] = pos; posAt[1] = SystemClock.uptimeMillis() }
        val raw = if (Player.playing) pos + max(0L, now - posAt[1]) else pos
        return if (dur > 0) min(raw, dur) else max(0L, raw)
    }
    val lines = if (tr != null) Lyr.get(tr) else emptyList()
    val kind = if (lines.isEmpty()) "none" else if (lines.any { it.t >= 0 }) "sync" else "plain"
    val timed = remember(lines) { lines.filter { it.t >= 0 }.sortedBy { it.t } }
    val off = if (tr != null) Lyr.off(tr) else 0L
    // berubah hanya saat baris lirik berganti
    val idx by remember(timed, kind, off, dur) {
        derivedStateOf { if (kind != "sync") -1 else { val x = posNow() + off; timed.indexOfLast { it.t <= x } } }
    }
    ctl.lyView = { if (kind == "none") "info" else "full" }
    LaunchedEffect(kind) {
        if (ctl.st == "card" && ctl.view != "line") { val w = if (kind == "none") "info" else "full"; if (w != ctl.view) ctl.setView(w) }
    }
    val playing = Player.playing
    LaunchedEffect(playing, ctl.greet) { ctl.flt.to(if (!playing && !ctl.greet) 1f else 0f, 300, CssEase) }

    // ---- geometri (semua dp, relatif terhadap #wrap) ----
    val notch = ctl.notch
    val hid = ctl.hid
    val nt = ctl.nt()
    val w = ctl.wrapW.v
    val hgt = ctl.wrapH.v
    val bw = if (hid || notch) 0f else c.bw
    val inW = max(0f, w - 2 * bw)
    val inH = max(0f, hgt - 2 * bw)
    val rad = ctl.rad.v
    val openP = ctl.openP.v
    val aL = lerpF(if (notch) 8f else 4f, 16f, openP)
    val aT = lerpF(if (notch) 5f else 3f, 16f + nt, openP)
    val aS = lerpF(if (notch) 24f else 26f, 58f, openP)
    val aR = lerpF(aS / 2f, 18f, openP)
    val chh = ctl.chh.v
    val zone by rememberUpdatedState(Zone(bw, nt, inW, chh, aL, aT, aS))
    val rbx = if (hid) rad else notchRbx(w, hgt)
    val cntShape = if (notch) RoundedCornerShape(0.dp, 0.dp, rbx.dp, rbx.dp) else RoundedCornerShape(max(0f, rad - bw).dp)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier.requiredSize(w.dp, hgt.dp)
                .graphicsLayer {
                    alpha = ctl.wrapO.v; compositingStrategy = CompositingStrategy.ModulateAlpha
                    if (!notch) { translationX = ctl.nudX.v * density; scaleX = ctl.nudS.v * ctl.pressS.v; scaleY = ctl.pressS.v }
                }
                .drawBehind {
                    val d = density
                    val hp = ctl.hidP.v
                    if (!notch) {
                        val shape = rrPath(0f, 0f, size.width, size.height, rad * d)
                        val sa = 1f - ctl.hidSh.v
                        if (sa > 0f) { cssShadow(c.glow.mulA(sa), shape, 6f * d, 18f * d); cssShadow(c.sh2.mulA(sa), shape, 1f * d, 3f * d) }
                        drawPath(shape, lerp(c.body, c.p, hp).mulA(if (hid) .9f else 1f))
                        if (bw > 0f) drawPath(rrPath(bw * d / 2f, bw * d / 2f, size.width - bw * d / 2f, size.height - bw * d / 2f, (rad - bw / 2f) * d), c.bd, style = Stroke(bw * d))
                    } else {
                        translate(left = -9f * d) {
                            // tumbuh dari / menyusut ke waterdrop: bentuk berubah mulus, warna dimulai hitam seperti lubang kamera
                            val mq = if (hid || ctl.st == "card") 1f else ctl.mp.v
                            val np = notchMorphPathDp(w, hgt, d, mq, scrW / 360f)
                            if (!hid) cssShadow(c.nsh.mulA(mq), np, 3f * d, 6f * d, outsideOnly = false)
                            val ck = ((mq - .2f) / .5f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
                            if (hp < 1f) drawPath(np, (if (mq < 1f) lerp(Color.Black, c.nb, ck) else c.nb).mulA(1f - hp))
                        }
                        if (hp > 0f) {
                            val r = rad * d
                            val gp = androidx.compose.ui.graphics.Path()
                            val z0 = androidx.compose.ui.geometry.CornerRadius.Zero
                            val zr = androidx.compose.ui.geometry.CornerRadius(r, r)
                            gp.addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, z0, z0, zr, zr))
                            drawPath(gp, c.p.mulA(.9f * hp))
                        }
                    }
                }
                .islGestures(ctl, den) { zone }
        ) {
            Box(Modifier.offset(bw.dp, bw.dp).requiredSize(inW.dp, inH.dp).clip(cntShape)) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        if (notch) { translationX = ctl.nudX.v * density; scaleX = ctl.nudS.v * ctl.pressS.v; scaleY = ctl.pressS.v }
                    }
                ) {
                    // ===== sampul =====
                    val cover = rememberCover(Covers.desc(tr), 192)
                    val gk = remember(ctl.greet) {
                        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                        if (hr in 4..10) "pagi" else if (hr in 11..14) "siang" else if (hr in 15..17) "sore" else "malam"
                    }
                    val aBg = if (ctl.greet) c.p else c.ph
                    Box(
                        Modifier.offset(aL.dp, aT.dp).fixed(aS.dp, aS.dp)
                            .graphicsLayer {
                                val s = ctl.artS.v * ctl.bumpS.v
                                scaleX = s; scaleY = s; rotationZ = ctl.bumpR.v; alpha = ctl.artO.v
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            }
                            .drawBehind {
                                val sh = ctl.artSh.v
                                if (sh > 0f) cssShadow(c.glow.mulA(sh), rrPath(0f, 0f, size.width, size.height, aR * density), 6f * density, 16f * density)
                            }
                            .clip(RoundedCornerShape(aR.dp))
                            .artFilter(ctl.flt.v)
                            .background(aBg)
                            .pointerInput(ctl.st) { if (ctl.st == "card") awaitEachGesture { awaitFirstDown(requireUnconsumed = false); val u = waitForUpOrCancellation(); if (u != null) { ctl.tick(); Island.openApp() } } },
                        contentAlignment = Alignment.Center
                    ) {
                        if (ctl.greet) IIc(when (gk) { "pagi" -> "sunrise"; "siang" -> "sun"; "sore" -> "sunset"; else -> "moon" }, 15f, Color.White)
                        else if (cover != null && !idle) Canvas(Modifier.fillMaxSize()) { drawCover(cover, 0f, 0f, size.width, size.height) }
                        else IIc("music", 8.68f, Color.White)
                    }
                    // ===== equalizer =====
                    val eqR = lerpF(14f, 20f, openP)
                    val eqT = lerpF(inH / 2f - 8f, 24f + nt, openP)
                    Box(
                        Modifier.offset((inW - eqR - 26f).dp, eqT.dp).fixed(26.dp, 16.dp)
                            .graphicsLayer { val s = ctl.eqS.v; scaleX = s; scaleY = s; alpha = ctl.eqO.v; compositingStrategy = CompositingStrategy.ModulateAlpha }
                    ) { EqBars(c.p, (playing && !idle) || ctl.greet) }
                    // ===== teks di pill: sapaan / judul / lirik (notch) =====
                    if (!ctl.openC && (notch || ctl.greet)) {
                        val gl = ctl.greet
                        val gnp = gl && !notch
                        val left = if (gnp) 36f else 40f
                        val right = if (gnp) 46f else 50f
                        val th = if (gnp) inH else 34f
                        val ly = kind == "sync" && playing && idx >= 0 && timed[idx].s.isNotEmpty()
                        val txt = if (idle) "Dreaming Music" else if (ly) timed[idx].s else tr?.t?.ifEmpty { "—" } ?: "—"
                        Box(
                            Modifier.offset(left.dp, 0.dp).fixed(max(1f, inW - left - right).dp, th.dp).clipToBounds()
                                .graphicsLayer { alpha = ctl.nttO.v; translationY = ctl.nttY.v * density; scaleX = ctl.nttS.v; scaleY = ctl.nttS.v },
                            contentAlignment = if (gl) Alignment.Center else Alignment.CenterStart
                        ) {
                            if (gl) GreetText("Selamat $gk!", c.tx, ctl.greetT0, ctl.appearing, max(1f, inW - left - right))
                            else {
                                val sw = rememberSwap((if (ly) "1" else "0") + txt, 300)
                                T(
                                    txt, 12.5f, Modifier.graphicsLayer { alpha = sw; translationY = (1f - sw) * 7f * density },
                                    color = if (ly) c.ly else c.tx, weight = 700, ls = .125f, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false
                                )
                            }
                        }
                    }
                    // ===== kartu terbuka =====
                    if (ctl.cardO.v > 0.001f || ctl.openC) {
                        Box(Modifier.offset(0.dp, nt.dp).fixed(inW.dp, chh.dp).graphicsLayer { alpha = ctl.cardO.v }) {
                            // ruang lingkup sendiri: saat kartu terbuka hanya isinya yang diperbarui tiap bingkai
                            IslScope { IslCard(c, ctl, tr, kind, lines, timed, idx, posNow(), dur, inW, chh) }
                        }
                    }
                }
            }
        }
        // ===== #hit: ketuk garis pegangan untuk memunculkan lagi =====
        if (hid) Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val d0 = awaitFirstDown(requireUnconsumed = false)
                    val u = waitForUpOrCancellation()
                    if (u != null && abs(u.position.x - d0.position.x) / density < 40f) { ctl.tick(); Island.hide(false) }
                }
            }
        )
    }
}

/** Gestur #isl (island.html): tekan, tekan lama 560 ms, geser kiri/kanan = lagu, geser atas = sembunyi / tutup kartu. */
private fun Modifier.islGestures(ctl: IslCtl, den: Float, zone: () -> Zone): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val id = down.id
        if (ctl.greet) {
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val ch = ev.changes.firstOrNull { it.id == id } ?: return@awaitEachGesture
                if (!ch.pressed) { ctl.endGreet(); return@awaitEachGesture }
            }
        }
        ctl.resetIdle()
        val z = zone()
        val x = down.position.x / den - z.bw
        val y = down.position.y / den - z.bw
        val cy = y - z.nt
        val inCard = ctl.st == "card"
        val swallow = inCard && ((x in 16f..(z.inW - 16f) && cy in (z.chh - 87f)..(z.chh - 67f)) ||
            (ctl.view == "full" && x in 16f..(z.inW - 16f) && cy in 86f..(z.chh - 98f)))
        val closeZ = inCard && ctl.view == "line" && ((cy in 18f..72f && x in 86f..(z.inW - 62f)) ||
            (x in z.aL..(z.aL + z.aS) && y in z.aT..(z.aT + z.aS)) || (x in 16f..(z.inW - 16f) && cy in 86f..114f))
        val onPill = ctl.st == "pill"
        var moved = false
        var done = false
        if (onPill) ctl.press(true)
        val t0 = nowMs()
        var last = down.position
        while (true) {
            val remain = 560L - (nowMs() - t0)
            val ev = if (onPill && !moved && !done && remain > 0) withTimeoutOrNull(remain) { awaitPointerEvent(PointerEventPass.Initial) } else awaitPointerEvent(PointerEventPass.Initial)
            if (ev == null) { done = true; ctl.press(false); ctl.tick(); Island.openApp(); continue }
            val ch = ev.changes.firstOrNull { it.id == id } ?: break
            last = ch.position
            if (!ch.pressed) break
            if (!moved && (abs(last.x - down.position.x) / den > 8f || abs(last.y - down.position.y) / den > 8f)) moved = true
        }
        if (onPill) ctl.press(false)
        if (done || swallow) return@awaitEachGesture
        val dx = (last.x - down.position.x) / den
        val dy = (last.y - down.position.y) / den
        if (onPill && ctl.st == "pill") {
            if (abs(dx) > 44f && abs(dy) < 34f) {
                ctl.tick(); ctl.nudge(if (dx < 0) -1 else 1)
                if (!ctl.idle) { if (dx < 0) Player.nx() else Player.pv() }
            } else if (dy < -14f && abs(dx) < 30f && moved) { ctl.tick(); Island.hide(true) }
            else if (!moved) ctl.openCard()
            return@awaitEachGesture
        }
        if (ctl.st == "card" && dy < -38f && abs(dx) < 60f && closeZ) { ctl.closeCard(); ctl.tick() }
    }
}

private val EQD = intArrayOf(900, 600, 1100, 750, 950)
private val EQL = intArrayOf(0, -200, -500, -100, -400)

@Composable
private fun EqBars(color: Color, on: Boolean) {
    val t0 = remember(on) { nowMs() }
    val t = remember(on) { mutableLongStateOf(t0) }
    LaunchedEffect(on) { if (on) while (true) { withFrameMillis { t.longValue = nowMs() } } }
    // digambar langsung di fase gambar: tidak ada rakit-ulang/tata-letak per frame saat lagu diputar
    Canvas(Modifier.fillMaxSize()) {
        val bw = 3.dp.toPx()
        val gap = (size.width - 5f * bw) / 4f
        val rad = minOf(2.dp.toPx(), bw / 2f)
        val now = t.longValue
        for (i in 0 until 5) {
            val h = if (!on) 4f else {
                val ph = ((now - t0 - EQL[i]).mod(EQD[i].toLong())).toFloat() / EQD[i]
                if (ph < .5f) 4f + 12f * CssEaseInOut.transform(ph / .5f) else 16f - 12f * CssEaseInOut.transform((ph - .5f) / .5f)
            }
            val hp = h.dp.toPx()
            drawRoundRect(color, Offset(i * (bw + gap), size.height - hp), androidx.compose.ui.geometry.Size(bw, hp), androidx.compose.ui.geometry.CornerRadius(rad, rad))
        }
    }
}

@Composable
private fun GreetText(txt: String, color: Color, t0: Long, appearing: Boolean, avail: Float) {
    var now by remember { mutableLongStateOf(nowMs()) }
    val tm = rememberTextMeasurer()
    val den = LocalDensity.current.density
    val st = TextStyle(fontFamily = DmFont, fontSize = 13.sp, fontWeight = FontWeight(700)).fine()
    val spW = remember { (tm.measure("a a", st).size.width - tm.measure("aa", st).size.width) / den }
    // web: tiap huruf = <i> inline-block (tanpa kerning antar huruf); span punya overflow:hidden + text-overflow:ellipsis
    val ws = remember(txt) { txt.map { ch -> if (ch == ' ') spW else tm.measure(ch.toString(), st).size.width / den } }
    val ellW = remember { tm.measure("…", st).size.width / den }
    val total = ws.sum()
    var shown = txt.length
    var ell = false
    if (total > avail + .01f) {
        var acc = ellW; var k = 0
        while (k < txt.length && acc + ws[k] <= avail) { acc += ws[k]; k++ }
        shown = k; ell = true
    }
    LaunchedEffect(t0, appearing) {
        while (!appearing && nowMs() - t0 < 80L + 30L * txt.length + 700L) { withFrameMillis { now = nowMs() } }
        now = nowMs()
    }
    Row(Modifier.then(if (ell) Modifier.fixed(avail.dp, 40.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        for ((i, ch) in txt.withIndex()) {
            if (i >= shown) break
            val u = if (appearing) -1f else (now - t0 - (80L + 30L * i)) / 620f
            val e = IE.pop.transform(u.coerceIn(0f, 1f))
            val a = if (u < 0f) 0f else e.coerceIn(0f, 1f)
            val mod = Modifier.graphicsLayer { alpha = a; translationY = (1f - e) * 7f * density; val s = .7f + .3f * e; scaleX = s; scaleY = s }
            if (ch == ' ') Spacer(Modifier.width(spW.dp))
            else Box(mod) { T(ch.toString(), 13f, color = color, weight = 700, softWrap = false) }
        }
        if (ell) T("…", 13f, color = color, weight = 700, softWrap = false)
    }
}
