package com.dreaming.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun KaraokeLine(c: IslC, kind: String, timed: List<LyLine>, idx: Int, p: Long) {
    val tm = rememberTextMeasurer()
    val dim = kind != "sync"
    val txt = if (kind == "sync") (if (idx >= 0) timed[idx].s.ifEmpty { "♪" } else "♪")
    else if (kind == "plain") "Lirik belum diberi waktu — ketuk ikon lirik" else "Belum ada lirik — ketuk ikon lirik untuk menambah"
    val fs = if (dim) 13f else 15f
    val fw = if (dim) 600 else 700
    val tw = remember(txt, dim) { tm.measure(txt, TextStyle(fontFamily = DmFont, fontSize = fs.sp, fontWeight = FontWeight(fw)).fine()).size.width }
    var cw by remember { mutableIntStateOf(0) }
    val sw = rememberSwap("$kind|$idx|$txt", 320)
    val pr = if (kind == "sync" && idx >= 0) {
        val t0 = timed[idx].t
        val nx = if (idx + 1 < timed.size) timed[idx + 1].t else -1L
        val chars = max(4, timed[idx].s.length)
        val gap = if (nx >= 0) nx - t0 else 6000L
        val est = min(7000f, max(1800f, chars * 130f))
        val span = if (gap <= 8000) max(500f, gap * .94f) else est
        ((p - t0) / span).coerceIn(0f, 1f)
    } else 0f
    val x = if (!dim && tw > cw && cw > 0) -max(0f, min((tw - cw).toFloat(), pr * tw - cw * .5f)) else 0f
    Box(Modifier.fillMaxSize().fadeEdgesFx(true, .06f).onSizeChanged { cw = it.width }) {
        Box(
            Modifier.align(Alignment.CenterStart).wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer { alpha = sw; translationY = (1f - sw) * 7f * density; translationX = x }
        ) {
            T(txt, fs, color = c.mut, weight = fw, lh = 28f, maxLines = 1, softWrap = false)
            if (!dim) T(
                txt, fs, Modifier.drawWithContent { clipRect(right = size.width * pr) { this@drawWithContent.drawContent() } },
                color = c.tx, weight = fw, lh = 28f, maxLines = 1, softWrap = false
            )
        }
    }
}

private suspend fun centerItem(st: LazyListState, i: Int, jump: Boolean) {
    if (st.layoutInfo.visibleItemsInfo.none { it.index == i }) { st.scrollToItem(i); withFrameNanos { } }
    val it = st.layoutInfo.visibleItemsInfo.firstOrNull { f -> f.index == i } ?: return
    val delta = it.offset + it.size / 2f - st.layoutInfo.viewportSize.height / 2f
    if (jump) st.scrollBy(delta) else st.animateScrollBy(delta, tween(380, easing = CssEase))
}

@Composable
internal fun LyricsFull(c: IslC, ctl: IslCtl, kind: String, lines: List<LyLine>, timed: List<LyLine>, idx: Int) {
    val den = LocalDensity.current.density
    val st = rememberLazyListState()
    var hPx by remember { mutableIntStateOf(0) }
    var prevIdx by remember { mutableIntStateOf(-2) }
    var lastReq by remember { mutableLongStateOf(0L) }
    val list = if (kind == "sync") timed else lines
    LaunchedEffect(st.isScrollInProgress) { if (st.isScrollInProgress) ctl.resetIdle() }
    LaunchedEffect(idx, ctl.centerReq, hPx) {
        if (kind != "sync" || idx < 0 || hPx <= 0) return@LaunchedEffect
        val jump = prevIdx == -2 || ctl.centerReq != lastReq
        lastReq = ctl.centerReq; prevIdx = idx
        try { centerItem(st, idx + 1, jump) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { }
    }
    val half = (hPx / den / 2f).dp
    LazyColumn(Modifier.fillMaxSize().onSizeChanged { hPx = it.height }.fadeEdgesFx(false, .16f), st) {
        item { Spacer(Modifier.height(half)) }
        itemsIndexed(list) { i, l ->
            val on = kind == "sync" && i == idx
            val past = kind == "sync" && idx >= 0 && i < idx
            val plain = kind == "plain"
            val col by animateColorAsState(if (plain) c.tx else if (on) c.pd else c.mut, tween(300, easing = CssEase), label = "lc")
            val sc by animateFloatAsState(if (on) 1.07f else 1f, tween(350, easing = IE.spring), label = "ls")
            val al by animateFloatAsState(if (plain) .85f else if (past) .75f else 1f, tween(300, easing = CssEase), label = "la")
            Box(
                Modifier.fillMaxWidth()
                    .then(if (kind == "sync" && l.t >= 0) Modifier.pointerInput(l.t) { detectTapGestures { ctl.tick(); Player.seekMs(l.t); ctl.resetIdle() } } else Modifier)
                    .graphicsLayer { transformOrigin = TransformOrigin(0f, .5f); scaleX = sc; scaleY = sc; alpha = al }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                T(l.s.ifEmpty { "♪" }, if (plain) 14f else 16f, color = col, weight = if (plain) 600 else 700, lh = if (plain) 18.2f else 20.8f)
            }
        }
        if (kind == "plain") item {
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.height(36.dp).islTap { ctl.tick(); Island.openLyrics() }.clip(RoundedCornerShape(18.dp)).background(c.ch).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
                ) { IIc("clock", 13f, c.pd); T("Atur timing", 13f, color = c.pd, weight = 600) }
            }
        }
        item { Spacer(Modifier.height(half)) }
    }
}

@Composable
internal fun InfoPanel(c: IslC, ctl: IslCtl, kind: String) {
    val q = Player.q
    val i = q.indexOf(Player.cur)
    val nx = if (Player.mode == 1 || q.size < 2 || i < 0) null else Lib.tr(q[(i + 1) % q.size])?.takeIf { it.id != Player.cur }
    val plain = kind == "plain"
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.ch).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(c.p), contentAlignment = Alignment.Center) { IIc("chat", 21f, Color.White) }
            Column(Modifier.weight(1f)) {
                T(if (plain) "Lirik belum diberi waktu" else "Belum ada lirik", 14f, color = c.tx, weight = 700, lh = 17.5f)
                T(
                    if (plain) "Liriknya sudah ada. Atur timing-nya di app supaya tampil mengikuti lagu." else "Tambahkan lirik lalu atur waktunya baris demi baris di dalam app.",
                    11.5f, Modifier.padding(top = 2.dp), color = c.mut, weight = 500, lh = 15.525f
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().height(36.dp).islTap { ctl.tick(); Island.openLyrics() }
                .drawBehind { cssShadow(c.glow, rrPath(0f, 0f, size.width, size.height, 18f * density), 4f * density, 12f * density) }
                .clip(RoundedCornerShape(18.dp)).background(c.p).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
        ) {
            IIc(if (plain) "clock" else "plus", 13f, Color.White)
            T(if (plain) "Atur timing" else "Tambah lirik", 13f, color = Color.White, weight = 600)
        }
        if (nx != null) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BERIKUTNYA", 10.5f, color = c.pd, weight = 700, ls = .84f)
            Column(Modifier.weight(1f)) {
                T(nx.t, 13f, color = c.tx, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                T(nx.a, 11f, color = c.mut, weight = 500, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            }
        }
    }
}
