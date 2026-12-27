package com.dreaming.music

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Hanya uji emulator (nav debug): paksa lensa terangkat tanpa sentuhan. lift < 0 = perilaku normal. */
object LensDbg {
    var lift by mutableFloatStateOf(-1f)
    var at by mutableFloatStateOf(.125f)    // posisi tengah lensa, pecahan lebar area tab
    var vel by mutableFloatStateOf(0f)      // px/dtk, memicu regangan
}

// tepi lensa kaca: kanan (0°) hijau-kebiruan, bawah (90°) jingga, kiri (180°) kuning-hijau, atas (270°) biru
private val LENS_RIM = listOf(
    Color(.20f, .78f, .80f, .70f), Color(1f, .58f, .22f, .92f), Color(.72f, .90f, .30f, .66f), Color(.38f, .52f, 1f, .96f), Color(.20f, .78f, .80f, .70f)
)

/**
 * Navigasi bawah overlay (`.kn-nav`) dengan lensa kaca ala iOS 26: pil tab terpilih bergeser dengan pegas,
 * saat disentuh terangkat jadi gelembung kaca (isi diperbesar + tepi pelangi), bisa diseret melewati tab
 * (meregang mengikuti kecepatan), lalu mengendap di tab tujuan.
 */
@Composable
fun KnNav(modifier: Modifier, searchOn: Boolean, lbOn: Boolean, homeOn: Boolean = false, backdrop: Backdrop? = null, onPick: (String) -> Unit) {
    val pal = LocalPal.current
    val gl = Dm.glass
    val bw = if (gl) 1 else 0
    val tabs = remember { listOf(Triple("home", "home", "Beranda"), Triple("search", "search", "Cari"), Triple("lib", "music", "Pustaka"), Triple("lb", "trophy", "Leaderboard")) }
    val selIdx = if (lbOn) 3 else if (searchOn) 1 else if (homeOn) 0 else -1
    val selNow by rememberUpdatedState(selIdx)
    val pickNow by rememberUpdatedState(onPick)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var shown by remember { mutableIntStateOf(if (selIdx >= 0) selIdx else 1) }
    LaunchedEffect(selIdx) { if (selIdx >= 0) shown = selIdx }
    val cx = remember { Animatable(-1f) }
    var areaW by remember { mutableFloatStateOf(0f) }
    var areaPos by remember { mutableStateOf(Offset.Zero) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var vel by remember { mutableFloatStateOf(0f) }
    val liftA by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = .56f, stiffness = 380f), label = "lensLift")
    val lensL = if (backdrop != null) rememberGraphicsLayer() else null
    val rim = remember { Brush.sweepGradient(LENS_RIM, Offset.Zero) }
    val lensPath = remember { Path() }
    val tintPaint = remember { Paint() }

    // lensa mengendap di tab "shown" (pegas); selama diseret ia mengikuti jari
    LaunchedEffect(shown, areaW, dragging) {
        if (areaW <= 0f || dragging) return@LaunchedEffect
        val target = areaW / 4f * (shown + .5f)
        if (cx.value < 0f) cx.snapTo(target) else cx.animateTo(target, spring(dampingRatio = .74f, stiffness = 360f))
    }
    // kecepatan lensa (px/dtk) untuk regangan; hanya dihitung saat bergerak
    val moving = pressed || cx.isRunning
    LaunchedEffect(moving) {
        if (!moving) { vel = 0f; return@LaunchedEffect }
        var px = cx.value
        var pt = 0L
        while (true) {
            withFrameNanos { t ->
                val x = cx.value
                if (pt != 0L) { val dt = (t - pt) / 1e9f; if (dt > 0f) vel += ((x - px) / dt - vel) * .35f }
                px = x; pt = t
            }
        }
    }

    Box(
        modifier.fillMaxWidth().height(64.dp)
            .panel(32f, pal.nb, borderW = bw.toFloat(), borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, backdrop = backdrop)
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = (8 + bw).dp, vertical = bw.dp)
                .onSizeChanged { areaW = it.width.toFloat() }
                .onGloballyPositioned { areaPos = it.positionInRoot() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat()
                        val tw = w / 4f
                        val slop = viewConfiguration.touchSlop
                        val i0 = (down.position.x / tw).toInt().coerceIn(0, 3)
                        pressed = true
                        scope.launch { cx.animateTo(tw * (i0 + .5f), spring(dampingRatio = .72f, stiffness = 520f)) }
                        var moved = false
                        var lastIdx = i0
                        var x = down.position.x
                        val done = drag(down.id) { ch ->
                            x = ch.position.x
                            if (!moved && kotlin.math.abs(x - down.position.x) > slop) { moved = true; dragging = true }
                            if (moved) {
                                val c = x.coerceIn(tw * .5f, w - tw * .5f)
                                scope.launch { cx.animateTo(c, spring(dampingRatio = 1f, stiffness = 1800f)) }
                                val idx = (c / tw).toInt().coerceIn(0, 3)
                                if (idx != lastIdx) { lastIdx = idx; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                ch.consume()
                            }
                        }
                        pressed = false
                        if (done || moved) {
                            val target = if (moved) (x / tw).toInt().coerceIn(0, 3) else i0
                            shown = target
                            dragging = false
                            pickNow(tabs[target].first)
                            // "Pustaka" membuka halaman lain: bila overlay tetap ada, lensa kembali ke tab yang terpilih
                            if (tabs[target].first == "lib") scope.launch { kotlinx.coroutines.delay(700); if (selNow >= 0) shown = selNow }
                        } else dragging = false
                    }
                }
                .drawWithContent {
                    val w = size.width
                    val h = size.height
                    val tw = w / 4f
                    val dbg = LensDbg.lift >= 0f
                    val c = if (dbg) w * LensDbg.at else cx.value
                    if (c < 0f) { drawContent(); return@drawWithContent }
                    val lf = if (dbg) LensDbg.lift else liftA
                    val a = lf.coerceIn(0f, 1f)
                    val vv = if (dbg) LensDbg.vel else vel
                    val stretch = (kotlin.math.abs(vv) / (tw * 9f)).coerceIn(0f, .5f)
                    val lw = tw * (1f + .20f * lf) * (1f + stretch)
                    val lh = 52.dp.toPx() * (1f + .24f * lf) * (1f - .10f * stretch)
                    val cy = h / 2f
                    val rad = lh / 2f
                    val left = c - lw / 2f
                    val top = cy - lh / 2f
                    // 1) bayangan jatuh lembut + badan pil datar (di bawah ikon)
                    if (a > .02f) {
                        for (k in 1..4) {
                            val g = k * 2.dp.toPx()
                            drawRoundRect(Color.Black.copy(alpha = .045f * a), Offset(left - g, top - g * .7f + 5.dp.toPx()), Size(lw + 2 * g, lh + 1.4f * g), CornerRadius(rad + g))
                        }
                    }
                    if (selNow >= 0 || a > .02f) drawRoundRect(pal.ch, Offset(left, top), Size(lw, lh), CornerRadius(rad), alpha = 1f - .85f * a)
                    lensPath.rewind()
                    lensPath.addRoundRect(RoundRect(left, top, left + lw, top + lh, CornerRadius(rad)))
                    // ikon asli di bawah lensa disembunyikan: yang tampak hanya salinan diperbesar di dalam lensa
                    if (a > .02f) clipPath(lensPath, ClipOp.Difference) { this@drawWithContent.drawContent() } else drawContent()
                    if (a <= .02f) return@drawWithContent
                    // 2) isi lensa: latar diperbesar + isi nav diperbesar berwarna aksen
                    val z = 1f + .13f * lf.coerceAtMost(1.15f)
                    clipPath(lensPath) {
                        val b = backdrop
                        if (gl && b != null && lensL != null && Build.VERSION.SDK_INT >= 31) {
                            b.tick
                            val ox = areaPos.x - b.origin.x
                            val oy = areaPos.y - b.origin.y
                            lensL.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.55f) })
                            lensL.record { translate(-ox, -oy) { scale(z, z, pivot = Offset(ox + c, oy + cy)) { drawLayer(b.layer) } } }
                            drawLayer(lensL)
                            drawRect(Color.White.copy(alpha = if (pal.dk) .08f else .18f))
                        } else {
                            drawRect(pal.nb)
                            drawRect(Color.White.copy(alpha = if (pal.dk) .07f else .20f))
                        }
                        tintPaint.colorFilter = ColorFilter.tint(pal.pd, BlendMode.SrcIn)
                        drawIntoCanvas { cv -> cv.saveLayer(Rect(left - 8f, top - 8f, left + lw + 8f, top + lh + 8f), tintPaint) }
                        withTransform({ scale(z, z, pivot = Offset(c, cy)) }) { this@drawWithContent.drawContent() }
                        drawIntoCanvas { cv -> cv.restore() }
                    }
                    // 3) tepi pelangi + kilau
                    withTransform({ translate(c, cy) }) {
                        val tl = Offset(-lw / 2f, -lh / 2f)
                        val sz = Size(lw, lh)
                        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f * a), Color.Transparent), startY = tl.y, endY = tl.y + lh * .55f), tl, sz, CornerRadius(rad))
                        drawRoundRect(rim, tl, sz, CornerRadius(rad), alpha = a, style = Stroke(2.2.dp.toPx()))
                        val ins = 2.6.dp.toPx()
                        drawRoundRect(Color.White.copy(alpha = .20f * a), Offset(tl.x + ins, tl.y + ins), Size(lw - 2 * ins, lh - 2 * ins), CornerRadius((rad - ins).coerceAtLeast(0f)), style = Stroke(1.dp.toPx()))
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            for ((i, t3) in tabs.withIndex()) {
                val (id, ic, lab) = t3
                val lbl = id == "lb"
                val col by animateColorAsState(if (i == shown && !pressed) pal.pd else pal.tx.copy(alpha = .75f), spring(stiffness = 500f), label = "navc")
                Column(
                    Modifier.weight(1f).height(52.dp)
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = i == selIdx; onClick(label = lab) { pickNow(id); true } },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    KIc(ic, 22f, col)
                    T(lab, if (lbl) 10f else 11f, color = col, weight = 600, ls = if (lbl) -.1f else null, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}
