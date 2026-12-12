package com.dreaming.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun ifm(ms: Long): String { val s = max(0L, ms / 1000); return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

/** animasi `swap` (opacity 0 + translateY 7px -> normal). key berubah = putar ulang; komposisi pertama tidak memutar. */
@Composable
internal fun rememberSwap(key: Any?, ms: Int): Float {
    var p by remember { mutableFloatStateOf(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        animate(0f, 1f, animationSpec = tween(ms, easing = IE.ease)) { v, _ -> p = v }
    }
    return p
}

/** button:active{scale(.84)} dengan transition .18s kurva spring (island.html). */
@Composable
internal fun Modifier.islTap(onClick: () -> Unit): Modifier {
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (down) .84f else 1f, tween(180, easing = IE.spring), label = "tap")
    val cb by rememberUpdatedState(onClick)
    return this.graphicsLayer { scaleX = s; scaleY = s }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            down = true
            val up = waitForUpOrCancellation()
            down = false
            if (up != null) cb()
        }
    }
}

@Composable
internal fun IslCard(
    c: IslC, ctl: IslCtl, tr: Track?, kind: String, lines: List<LyLine>, timed: List<LyLine>, idx: Int,
    p: Long, dur: Long, inW: Float, chh: Float
) {
    val den = LocalDensity.current.density
    val view = ctl.view
    val midH = if (view == "line") 28f else max(0f, chh - 86f - 98f)
    val sw = rememberSwap(ctl.swapKey, 350)
    Box(Modifier.fillMaxSize()) {
        // ---- judul + artis (.hd) ----
        Box(
            Modifier.offset(86.dp, 18.dp).requiredSize(max(1f, inW - 148f).dp, 54.dp)
                .graphicsLayer { alpha = sw; translationY = (1f - sw) * 7f * density },
            contentAlignment = Alignment.CenterStart
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T(tr?.t?.ifEmpty { "—" } ?: "—", 16f, color = c.tx, weight = 700, lh = 20f, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                T(tr?.let { it.a.ifEmpty { it.al } } ?: "", 12f, color = c.mut, weight = 500, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            }
        }
        // ---- tengah (.mid) ----
        Box(Modifier.offset(16.dp, 86.dp).requiredSize((inW - 32f).dp, midH.dp).clipToBounds()) {
            if (ctl.klO.v > 0.001f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ctl.klO.v }) { KaraokeLine(c, kind, timed, idx, p) }
            if (ctl.lyO.v > 0.001f && kind != "none") Box(Modifier.fillMaxSize().graphicsLayer { alpha = ctl.lyO.v }) { LyricsFull(c, ctl, kind, lines, timed, idx) }
            if (ctl.infoO.v > 0.001f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ctl.infoO.v }) { InfoPanel(c, ctl, kind) }
        }
        // ---- progress (.pr) ----
        Box(Modifier.offset(16.dp, (chh - 62f - 30f).dp).requiredSize((inW - 32f).dp, 30.dp)) { ProgBar(c, ctl, p, dur) }
        // ---- kontrol (.ct) ----
        Box(Modifier.offset(12.dp, (chh - 10f - 50f).dp).requiredSize((inW - 24f).dp, 50.dp)) {
            Box(Modifier.offset(0.dp, 5.dp).size(40.dp).islTap { ctl.tick(); Island.openApp() }.clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { IIc("ext", 20f, c.pd) }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).islTap { ctl.tick(); Player.pv(); ctl.resetIdle() }, contentAlignment = Alignment.Center) { IIc("prev", 22f, c.tx) }
                Box(
                    Modifier.size(50.dp).islTap { ctl.tick(); Player.tg(); ctl.resetIdle() }
                        .drawBehind { cssShadow(c.glow, rrPath(0f, 0f, size.width, size.height, size.width / 2f), 6f * density, 16f * density) }
                        .clip(CircleShape).background(c.p),
                    contentAlignment = Alignment.Center
                ) { IIc(if (Player.playing) "pause" else "play", 22f, Color.White, Modifier.offset(x = if (Player.playing) 0.dp else 1.dp)) }
                Box(Modifier.size(46.dp).islTap { ctl.tick(); Player.nx(); ctl.resetIdle() }, contentAlignment = Alignment.Center) { IIc("next", 22f, c.tx) }
            }
            val on = view != "line"
            val bg by animateColorAsState(if (on) c.p else c.ch, tween(250, easing = CssEase), label = "lyb")
            val fg by animateColorAsState(if (on) Color.White else c.pd, tween(250, easing = CssEase), label = "lyf")
            Box(
                Modifier.align(Alignment.TopEnd).offset(0.dp, 5.dp).size(40.dp).islTap { ctl.toggleLy() }.clip(RoundedCornerShape(14.dp)).background(bg),
                contentAlignment = Alignment.Center
            ) { IIc("chat", 20f, fg) }
        }
    }
}

@Composable
private fun Tn(text: String, color: Color) {
    BasicText(text, style = TextStyle(color = color, fontFamily = DmFont, fontSize = 10.5.sp, fontWeight = FontWeight(600), lineHeight = 15.75.sp, fontFeatureSettings = "tnum"))
}

@Composable
private fun ProgBar(c: IslC, ctl: IslCtl, p: Long, dur: Long) {
    var drag by remember { mutableStateOf(false) }
    var dr by remember { mutableFloatStateOf(0f) }
    val durU by rememberUpdatedState(dur)
    val frac = if (drag) dr else if (dur > 0) (p.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val ms = if (drag) (dr * dur).toLong() else p
    val dA by animateFloatAsState(if (drag) 1f else 0f, tween(200, easing = CssEase), label = "pbd")
    val kA by animateFloatAsState(if (drag) 1f else 0f, tween(250, easing = IE.spring), label = "knd")
    val kO by animateFloatAsState(if (drag) 1f else 0f, tween(200, easing = CssEase), label = "kno")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.offset(0.dp, 5.dp).fillMaxWidth().height(20.dp).pointerInput(Unit) {
                awaitEachGesture {
                    val d0 = awaitFirstDown(requireUnconsumed = false)
                    if (durU <= 0L) return@awaitEachGesture
                    drag = true; dr = (d0.position.x / size.width).coerceIn(0f, 1f); ctl.resetIdle()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == d0.id } ?: run { drag = false; return@awaitEachGesture }
                        ch.consume()
                        dr = (ch.position.x / size.width).coerceIn(0f, 1f)
                        if (!ch.pressed) { Player.seekMs((dr * durU).roundToInt().toLong()); drag = false; ctl.resetIdle(); return@awaitEachGesture }
                    }
                }
            }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val d = density
                val th = (5f + 4f * dA) * d
                val top = (7f - 2f * dA) * d
                val w = size.width
                val trk = rrPath(0f, top, w, top + th, 3f * d)
                clipPath(trk) {
                    drawRect(c.ch, Offset(0f, top), androidx.compose.ui.geometry.Size(w, th))
                    if (frac > 0f) drawRoundRect(c.p, Offset(0f, top), androidx.compose.ui.geometry.Size(w * frac, th), CornerRadius(3f * d * frac, 3f * d))
                }
                if (kO > 0f) {
                    val s = .4f + .6f * kA
                    val cx = w * frac; val cy = size.height / 2f
                    drawCircle(c.p.copy(alpha = c.p.alpha * kO), 6.5f * d * s, Offset(cx, cy))
                    drawCircle(Color.White.copy(alpha = kO), 3.5f * d * s, Offset(cx, cy))
                }
            }
        }
        Row(Modifier.offset(0.dp, 16.25.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Tn(ifm(ms), c.mut)
            Tn(if (dur > 0) "-" + ifm(max(0L, dur - ms)) else "-:--", c.mut)
        }
    }
}
