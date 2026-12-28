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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import kotlinx.coroutines.launch

/** Hanya uji emulator (nav debug): paksa lensa terangkat tanpa sentuhan. lift < 0 = perilaku normal. */
object LensDbg {
    var lift by mutableFloatStateOf(-1f)
    var at by mutableFloatStateOf(.125f)    // posisi tengah lensa, pecahan lebar area tab
    var vel by mutableFloatStateOf(0f)      // px/dtk, memicu regangan
    // penimpa parameter pembiasan untuk uji visual (negatif = pakai bawaan)
    var pAmp by mutableFloatStateOf(-1f)
    var pBev by mutableFloatStateOf(-1f)
    var pZoom by mutableFloatStateOf(-1f)
    var pRim by mutableFloatStateOf(-1f)
    var pShine by mutableFloatStateOf(-1f)
    var pDisp by mutableFloatStateOf(-1f)
    var pPow by mutableFloatStateOf(-1f)
}

// tepi lensa kaca: kanan (0°) hijau-kebiruan, bawah (90°) jingga, kiri (180°) kuning-hijau, atas (270°) biru
private val LENS_RIM = listOf(
    Color(.20f, .78f, .80f, .70f), Color(1f, .58f, .22f, .92f), Color(.72f, .90f, .30f, .66f), Color(.38f, .52f, 1f, .96f), Color(.20f, .78f, .80f, .70f)
)


/**
 * Pembiasan "kaca cair" sungguhan (AGSL, Android 13+): tepi lensa membiaskan isi di luarnya (pita gelap tebal di atas/bawah,
 * tepi pelangi dari dispersi warna), bagian dalam diperbesar. Dipakai pada layer "adegan" bilah tab.
 */
@androidx.annotation.RequiresApi(33)
class LensGpu {
    private val sh = android.graphics.RuntimeShader(LENS_AGSL)
    fun effect(cx: Float, cy: Float, hw: Float, hh: Float, rad: Float, bev: Float, amp: Float, zoom: Float, disp: Float, shine: Float, rim: Float, pw: Float): androidx.compose.ui.graphics.RenderEffect {
        sh.setFloatUniform("ctr", cx, cy)
        sh.setFloatUniform("hs", hw, hh)
        sh.setFloatUniform("rad", rad)
        sh.setFloatUniform("bev", bev)
        sh.setFloatUniform("amp", amp)
        sh.setFloatUniform("zoom", zoom)
        sh.setFloatUniform("disp", disp)
        sh.setFloatUniform("shine", shine)
        sh.setFloatUniform("rim", rim)
        sh.setFloatUniform("pw", pw)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "img").asComposeRenderEffect()
    }
}

private const val LENS_AGSL = """
uniform shader img;
uniform float2 ctr;
uniform float2 hs;
uniform float rad;
uniform float bev;
uniform float amp;
uniform float zoom;
uniform float disp;
uniform float shine;
uniform float rim;
uniform float pw;

float sdRR(float2 p) {
    float2 q = abs(p) - (hs - float2(rad));
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rad;
}

half4 main(float2 fc) {
    float2 p = fc - ctr;
    float sd = sdRR(p);
    if (sd > 0.75) return half4(0.0);
    float d = max(-sd, 0.0);
    float e = 0.75;
    float2 g = float2(sdRR(p + float2(e, 0.0)) - sdRR(p - float2(e, 0.0)), sdRR(p + float2(0.0, e)) - sdRR(p - float2(0.0, e)));
    float gm = length(g);
    float2 n = gm > 0.0001 ? g / gm : float2(0.0, -1.0);
    float t = clamp(1.0 - d / bev, 0.0, 1.0);
    float f = amp * pow(t, pw);
    float2 base = ctr + p / zoom;
    half4 c1 = img.eval(base + n * f);
    half r = img.eval(base + n * f * (1.0 - disp)).r;
    half b = img.eval(base + n * f * (1.0 + disp)).b;
    half3 col = half3(r, c1.g, b);
    col = mix(col, half3(1.0), half(shine));
    // cincin cahaya tepi (tebal di sisi kiri/kanan, tipis di atas/bawah tempat pita gelap pembiasan)
    float edge = clamp(1.0 - d / (bev * 0.26), 0.0, 1.0);
    float rl = edge * edge * (0.10 + 0.34 * abs(n.x)) * rim;
    col = mix(col, half3(1.0), half(clamp(rl, 0.0, 0.7)));
    float a = clamp(0.75 - sd, 0.0, 1.0);
    return half4(col * half(a), half(a));
}
"""

/**
 * Navigasi bawah overlay (`.kn-nav`) dengan lensa kaca cair ala iOS 26: pil tab terpilih bergeser dengan pegas,
 * saat disentuh terangkat jadi lensa kaca (tepi membiaskan isi di belakangnya, isi diperbesar), bisa diseret melewati tab,
 * lalu mengendap di tab tujuan sementara pil lama menyusul. Android 13+ memakai shader pembiasan sungguhan ([LensGpu]);
 * di bawahnya dipakai gelembung kaca sederhana.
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
    val pillX = remember { Animatable(-1f) }
    var areaW by remember { mutableFloatStateOf(0f) }
    var areaPos by remember { mutableStateOf(Offset.Zero) }
    var boxPos by remember { mutableStateOf(Offset.Zero) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var vel by remember { mutableFloatStateOf(0f) }
    val liftA by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = .56f, stiffness = 380f), label = "lensLift")
    val lensL = if (backdrop != null) rememberGraphicsLayer() else null
    val sceneL = rememberGraphicsLayer()
    val gpu = remember { if (Build.VERSION.SDK_INT >= 33) { try { LensGpu() } catch (e: Throwable) { Guard.err("lensgpu", e); null } } else null }
    val rf = gpu != null && backdrop != null
    val rim = remember { Brush.sweepGradient(LENS_RIM, Offset.Zero) }
    val lensPath = remember { Path() }
    val tintPaint = remember { Paint() }
    // tab yang sedang berada di bawah lensa (untuk warna aksen & ikon terisi)
    val hov by remember { derivedStateOf { if (areaW <= 0f || cx.value < 0f) -1 else (cx.value / (areaW / 4f)).toInt().coerceIn(0, 3) } }

    // lensa mengendap di tab "shown" (pegas); selama diseret ia mengikuti jari
    LaunchedEffect(shown, areaW, dragging) {
        if (areaW <= 0f || dragging) return@LaunchedEffect
        val target = areaW / 4f * (shown + .5f)
        if (cx.value < 0f) cx.snapTo(target) else cx.animateTo(target, spring(dampingRatio = .74f, stiffness = 360f))
    }
    // pil datar menyusul lebih lambat dari lensa: tertinggal di tab lama selama lensa diseret
    LaunchedEffect(shown, areaW) {
        if (areaW <= 0f) return@LaunchedEffect
        val target = areaW / 4f * (shown + .5f)
        if (pillX.value < 0f) pillX.snapTo(target) else pillX.animateTo(target, spring(dampingRatio = .82f, stiffness = 260f))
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

    // lensa pembiasan (Android 13+): adegan (latar halaman + bilah + isinya) direkam ke satu layer, lalu digambar ulang lewat shader
    val fxMod = if (rf) Modifier
        .onGloballyPositioned { boxPos = it.positionInRoot() }
        .drawWithContent {
            val dbg = LensDbg.lift >= 0f
            val w = areaW
            val lf = if (dbg) LensDbg.lift else liftA
            val a = lf.coerceIn(0f, 1f)
            val c0 = if (dbg) w * LensDbg.at else cx.value
            drawContent()
            val b = backdrop
            if (b == null || gpu == null || w <= 0f || c0 < 0f || a <= .02f) return@drawWithContent
            val padX = (8 + bw).dp.toPx()
            val tw = w / 4f
            val vv = if (dbg) LensDbg.vel else vel
            val stretch = (kotlin.math.abs(vv) / (tw * 9f)).coerceIn(0f, .3f)
            val lw = tw * (1f + .32f * lf) * (1f + stretch)
            val lh = (52f + 19f * lf).dp.toPx() * (1f - .08f * stretch)
            val cxB = c0 + padX
            val cyB = size.height / 2f
            val rad = lh * .46f
            val l0 = cxB - lw / 2f
            val t0 = cyB - lh / 2f
            // bayangan jatuh lembut di bawah lensa
            for (k in 1..4) {
                val g = k * 2.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = .05f * a), Offset(l0 - g, t0 - g * .7f + 5.dp.toPx()), Size(lw + 2 * g, lh + 1.4f * g), CornerRadius(rad + g))
            }
            val m = 44.dp.toPx()
            val sw = (size.width + 2f * m).toInt()
            val sh = (size.height + 2f * m).toInt()
            b.tick
            sceneL.record(IntSize(sw, sh)) {
                translate(m, m) {
                    translate(-(boxPos.x - b.origin.x), -(boxPos.y - b.origin.y)) { drawLayer(b.layer) }
                    this@drawWithContent.drawContent()
                }
            }
            val hh = lh / 2f
            val kAmp = if (dbg && LensDbg.pAmp >= 0f) LensDbg.pAmp else (if (pal.dk) 1.1f else .78f)
            val kBev = if (dbg && LensDbg.pBev >= 0f) LensDbg.pBev else .70f
            val kZoom = if (dbg && LensDbg.pZoom >= 0f) LensDbg.pZoom else .20f
            val kRim = if (dbg && LensDbg.pRim >= 0f) LensDbg.pRim else .5f
            val kShine = if (dbg && LensDbg.pShine >= 0f) LensDbg.pShine else (if (pal.dk) .10f else .12f)
            val kDisp = if (dbg && LensDbg.pDisp >= 0f) LensDbg.pDisp else (if (pal.dk) .45f else .30f)
            val kPow = if (dbg && LensDbg.pPow >= 0f) LensDbg.pPow else (if (pal.dk) 1.8f else 2.1f)
            sceneL.renderEffect = gpu.effect(cxB + m, cyB + m, lw / 2f, hh, rad, hh * kBev, hh * kAmp * a, 1f + kZoom * a, kDisp, kShine * a, kRim * a, kPow)
            translate(-m, -m) { drawLayer(sceneL) }
            // kilau tepi tipis: terang di kiri-atas & kanan-bawah
            drawRoundRect(
                Brush.linearGradient(listOf(Color.White.copy(alpha = .85f * a), Color.White.copy(alpha = .16f * a), Color.White.copy(alpha = .6f * a)), Offset(l0, t0), Offset(l0 + lw, t0 + lh)),
                Offset(l0 + .6.dp.toPx(), t0 + .6.dp.toPx()), Size(lw - 1.2.dp.toPx(), lh - 1.2.dp.toPx()), CornerRadius(rad), style = Stroke(1.3.dp.toPx())
            )
        } else Modifier

    Box(
        modifier.fillMaxWidth().height(64.dp)
            .then(fxMod)
            .panel(32f, if (gl && pal.dk) Color.White.copy(alpha = .09f).compositeOver(pal.nb) else pal.nb, borderW = bw.toFloat(), borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, backdrop = backdrop)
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
                    if (rf) {
                        // jalur pembiasan: di sini hanya pil datar (di posisi pil, bukan lensa) + isi tab; lensa digambar di Box luar
                        val pc = if (dbg) c else (if (pillX.value < 0f) c else pillX.value)
                        if (selNow >= 0 || a > .02f || kotlin.math.abs(pc - c) > 1f) {
                            val ph = 52.dp.toPx()
                            val tl = Offset(pc - tw / 2f, h / 2f - ph / 2f)
                            // pil melebur saat lensa berada tepat di atasnya (yang tampak hanya lensa)
                            val over = (1.25f - kotlin.math.abs(pc - c) / tw).coerceIn(0f, 1f)
                            val pa = 1f - a * over
                            drawRoundRect(pal.ch, tl, Size(tw, ph), CornerRadius(ph / 2f), alpha = pa)
                            drawRoundRect(Color.White.copy(alpha = (if (pal.dk) .13f else .35f) * pa), tl.plus(Offset(.5.dp.toPx(), .5.dp.toPx())), Size(tw - 1.dp.toPx(), ph - 1.dp.toPx()), CornerRadius(ph / 2f), style = Stroke(1.dp.toPx()))
                        }
                        drawContent()
                        return@drawWithContent
                    }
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
                // saat lensa di tab ini (disentuh/diseret) ikonnya menyala aksen; saat diam, tab terpilih
                val act = if (pressed && rf && hov >= 0) i == hov else i == shown && !pressed
                val col by animateColorAsState(if (act) (if (rf) pal.tx else pal.pd) else pal.tx.copy(alpha = if (rf) .86f else .75f), spring(stiffness = 500f), label = "navc")
                Column(
                    Modifier.weight(1f).height(52.dp)
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = i == selIdx; onClick(label = lab) { pickNow(id); true } },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    KIc(ic, 22f, col, sw = if (act && rf) 2.5f else 2f, fill = act && id == "home")
                    T(lab, if (lbl) 10f else 11f, color = col, weight = 600, ls = if (lbl) -.1f else null, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}
