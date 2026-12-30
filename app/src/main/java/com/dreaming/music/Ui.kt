@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.dreaming.music

import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** Posisi absolut (px desain) seperti left/top di CSS. */
fun Modifier.at(x: Number, y: Number): Modifier = this.offset(x.toFloat().dp, y.toFloat().dp)
fun Modifier.sz(w: Number, h: Number): Modifier = this.size(w.toFloat().dp, h.toFloat().dp)

/** Kurva `ease` bawaan CSS (transition/animation tanpa timing-function). */
val CssEase = CubicBezierEasing(.25f, .1f, .25f, 1f)
val CssEaseInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)

/**
 * Efek tekan tombol: mengecil halus saat disentuh lalu kembali mulus saat dilepas (tanpa memantul melebihi ukuran asli).
 * Kedalaman bawaan 5%; elemen lebar (baris menu, kartu) otomatis lebih tipis supaya tidak "berlebihan".
 * Parameter [scale] eksplisit tetap dihormati, tetapi tidak pernah lebih dalam dari 6%.
 */
fun Modifier.tap(enabled: Boolean = true, scale: Float = .86f, onHold: ((Boolean) -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val pr = remember { Animatable(0f) }   // 0 = lepas, 1 = tertekan penuh
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val dflt = scale == .86f
    val depth = if (dflt) .05f else (1f - scale).coerceIn(0f, .06f)
    this
        .graphicsLayer {
            val wdp = size.width / density
            val att = if (dflt) 1f - .75f * ((wdp - 90f) / 210f).coerceIn(0f, 1f) else 1f
            val s = 1f - pr.value * depth * att
            scaleX = s; scaleY = s
        }
        .pointerInput(enabled, scale) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                onHold?.invoke(true)
                job[0]?.cancel()
                job[0] = scope.launch { pr.animateTo(1f, Motion.pressIn()) }
                waitForUpOrCancellation()
                onHold?.invoke(false)
                job[0]?.cancel()
                job[0] = scope.launch { pr.animateTo(0f, Motion.pressOut()) }
            }
        }
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick)
}

/** Klik tanpa efek apa pun. */
fun Modifier.plainClick(onClick: () -> Unit): Modifier = composed {
    this.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/**
 * Animasi masuk `.pop` (opacity 0 + turun 34px + scale .92 -> normal), delay i*60ms, fill both.
 * Diulang setiap [key] berubah (default: tiap go(page) di web me-restart animasi ini).
 * [dur]/[ease] dipakai untuk varian lain (#lf = .7s ease, lightbox = .4s ease).
 */
/** Penanda animasi masuk per halaman (diisi oleh MainContent); null = ikut Dm.pageKick. */
val LocalPageKick = androidx.compose.runtime.compositionLocalOf<Int?> { null }

@Composable
fun Modifier.pop(i: Int, key: Any = LocalPageKick.current ?: Dm.pageKick, dur: Int = 440, ease: androidx.compose.animation.core.Easing = POP_EASE, step: Int = 34): Modifier {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        a.snapTo(0f)
        delay(minOf(i, 9) * step.toLong())   // jeda berurutan dibatasi agar elemen paling bawah tidak menunggu terlalu lama
        a.animateTo(1f, tween(dur, easing = ease))
    }
    return this.graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        val s = .965f + .035f * v
        scaleX = s
        scaleY = s
        translationY = (1f - v) * 22f * density
    }
}

/** Kurva masuk elemen: melambat halus, tanpa pantulan. */
val POP_EASE = Motion.EmphasizedDecel

/** Seperti [pop] tetapi i < 0 = tanpa animasi. */
@Composable
fun Modifier.popIf(i: Int): Modifier = if (i >= 0) pop(i) else this

/**
 * Bayangan CSS `box-shadow: 0 dy blur color` (tanpa spread) tanpa tembus ke dalam panel.
 * Gaussian sungguhan (sigma = blur/2) dirender sekali ke bitmap topeng (BlurMaskFilter, kanvas perangkat lunak),
 * warna dipakai saat menggambar sehingga animasi warna tidak membangun ulang bitmap.
 */
fun Modifier.softShadow(radius: Dp, color: Color, blur: Dp, dy: Dp): Modifier = this.drawWithCache {
    val w = size.width.toInt(); val h = size.height.toInt()
    if (color.alpha <= 0.001f || w <= 0 || h <= 0) return@drawWithCache onDrawBehind { }
    val r = radius.toPx()
    val b = blur.toPx()
    val off = dy.toPx()
    val sigma = (b / 2f).coerceAtLeast(.1f)
    val pad = Math.ceil((sigma * 3f + 2f).toDouble()).toInt()
    val fw = w + 2 * pad; val fh = h + 2 * pad
    // bayangan itu sangat halus: cukup dirender pada resolusi lebih kecil lalu direntangkan (hemat memori & waktu 4-16x)
    val sc = if (sigma >= 18f) .25f else if (sigma >= 9f) .5f else 1f
    val bw = Math.max(2, Math.ceil((fw * sc).toDouble()).toInt()); val bh = Math.max(2, Math.ceil((fh * sc).toDouble()).toInt())
    val clipP = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))) }
    if (bw.toLong() * bh > 4_000_000L) return@drawWithCache onDrawBehind { }
    val key = "$w|$h|${r.toInt()}|${(sigma * 10f).toInt()}|$sc"
    val bmp = ShadowCache.get(key) ?: run {
        val nb = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(nb)
        val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.BLACK
            maskFilter = android.graphics.BlurMaskFilter((((sigma * sc) - .5f) / .57735f).coerceAtLeast(.1f), android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val rr = r * sc
        cv.drawRoundRect(android.graphics.RectF(pad * sc, pad * sc, (pad + w) * sc, (pad + h) * sc), rr, rr, pt)
        ShadowCache.put(key, nb)
        nb
    }
    val img = bmp.asImageBitmap()
    val dst = androidx.compose.ui.unit.IntSize(fw, fh)
    onDrawBehind {
        clipPath(clipP, ClipOp.Difference) {
            translate(-pad.toFloat(), off - pad) {
                drawImage(
                    img, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(img.width, img.height),
                    androidx.compose.ui.unit.IntOffset.Zero, dst, 1f, androidx.compose.ui.graphics.drawscope.Fill,
                    androidx.compose.ui.graphics.ColorFilter.tint(color, BlendMode.SrcIn), BlendMode.SrcOver, androidx.compose.ui.graphics.FilterQuality.Medium
                )
            }
        }
    }
}

/** Cache global topeng bayangan (kunci: ukuran, radius, sigma): kunjungan ulang halaman tidak membuat bitmap lagi. */
internal object ShadowCache {
    private val lru = object : android.util.LruCache<String, android.graphics.Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.allocationByteCount
    }
    @Synchronized fun get(k: String): android.graphics.Bitmap? = lru.get(k)
    @Synchronized fun put(k: String, v: android.graphics.Bitmap) { lru.put(k, v) }
}

/** Jalur kontur panel disimpan per ukuran: tidak membuat Path baru (dan Path.combine) di setiap penggambaran ulang. */
class PanelPaths {
    private var ow = -1f; private var oh = -1f; private var orr = -1f
    private val o = Path()
    private var hw = -1f; private var hh = -1f; private var hr = -1f; private var hb = -1f; private var hs = -1f
    private var h = Path()
    fun outline(w: Float, hgt: Float, r: Float): Path {
        if (w != ow || hgt != oh || r != orr) {
            o.rewind(); o.addRoundRect(RoundRect(0f, 0f, w, hgt, CornerRadius(r, r))); ow = w; oh = hgt; orr = r
        }
        return o
    }
    fun highlight(w: Float, hgt: Float, r: Float, bw: Float, dy: Float): Path {
        if (w != hw || hgt != hh || r != hr || bw != hb || dy != hs) {
            val ir = maxOf(0f, r - bw)
            val inner = Path().apply { addRoundRect(RoundRect(bw, bw, w - bw, hgt - bw, CornerRadius(ir, ir))) }
            val shifted = Path().apply { addRoundRect(RoundRect(bw, bw + dy, w - bw, hgt - bw + dy, CornerRadius(ir, ir))) }
            h = Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, inner, shifted)
            hw = w; hh = hgt; hr = r; hb = bw; hs = dy
        }
        return h
    }
}

/** Latar panel: bayangan, kaca blur (opsional), warna, border. Isi tidak terpotong kecuali [clip]. */
@Composable
fun Modifier.panel(
    radius: Float,
    bg: Color,
    borderW: Float = 0f,
    borderColor: Color = Color.Transparent,
    glassable: Boolean = true,
    glassBorder: Boolean = true,
    shadow: Color? = null,
    clip: Boolean = false,
    shBlur: Float? = null,
    shDy: Float? = null,
    noShadow: Boolean = false,
    backdrop: Backdrop? = null
): Modifier {
    val pal = LocalPal.current
    val gl = glassable && Dm.glass
    val shape = RoundedCornerShape(radius.dp)
    val fill = if (gl) pal.glBg(Dm.glassAlphaF()) else bg
    val bdc = if (gl && glassBorder && borderW > 0f) pal.glBd else borderColor
    val sh = if (gl) (if (pal.dk) Color(0f, 0f, 0f, .34f) else Color(36 / 255f, 48 / 255f, 96 / 255f, .16f)) else (shadow ?: pal.shadow)
    var pos by remember { mutableStateOf(Offset.Zero) }
    val ks = LocalCanvasK.current
    val blur = Dm.bgBlur
    val bdl = if (backdrop != null) androidx.compose.ui.graphics.rememberGraphicsLayer() else null
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    val pc = remember { PanelPaths() }
    return this
        .then(if (noShadow) Modifier else Modifier.softShadow(radius.dp, sh, (shBlur ?: if (gl) (if (pal.dk) 34f else 30f) else 28f).dp, (shDy ?: if (gl) (if (pal.dk) 10f else 8f) else 8f).dp))
        .onGloballyPositioned { pos = it.positionInRoot() }
        .drawBehind {
            val r = radius.dp.toPx()
            val path = pc.outline(size.width, size.height, r)
            clipPath(path) {
                if (gl && backdrop != null) {
                    if (bdl != null) drawBackdrop(backdrop, bdl, pos, Dm.glassBlur * dens)
                } else if (gl && blur != null) {
                    val rw = Dm.rootW
                    val rh = Dm.rootH
                    if (rw > 0f && rh > 0f) drawCover(blur, -pos.x / ks, -pos.y / ks, rw / ks, rh / ks)
                }
                drawRect(fill)
            }
            if (borderW > 0f) {
                val bw = borderW.dp.toPx()
                drawRoundRect(
                    bdc, topLeft = Offset(bw / 2, bw / 2), size = Size(size.width - bw, size.height - bw),
                    cornerRadius = CornerRadius(maxOf(0f, r - bw / 2), maxOf(0f, r - bw / 2)), style = androidx.compose.ui.graphics.drawscope.Stroke(bw)
                )
            }
            if (gl && !noShadow) {
                // html.gl .cd,#nv,#bar,.tabv: box-shadow inset 0 1px 0 rgba(255,255,255,.2) (kilau 1 px di dalam tepi atas)
                val bw = borderW.dp.toPx()
                drawPath(pc.highlight(size.width, size.height, r, bw, 1.dp.toPx()), Color(1f, 1f, 1f, .2f))
            }
        }
        .then(if (clip) Modifier.clip(shape) else Modifier)
}

/** Panel posisi tetap (.cd/#nv/#bar): isi diposisikan relatif terhadap sisi dalam border. */
@Composable
fun Pane(
    modifier: Modifier,
    radius: Float,
    bg: Color,
    borderW: Float = 0f,
    borderColor: Color = Color.Transparent,
    glassable: Boolean = true,
    glassBorder: Boolean = true,
    shadow: Color? = null,
    clip: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.panel(radius, bg, borderW, borderColor, glassable, glassBorder, shadow, clip)) {
        Box(Modifier.fillMaxSize().padding(borderW.dp), content = content)
    }
}

/** Kartu mengalir (.cd.fl): border 2 + padding 26, margin bawah 22. */
@Composable
fun FlCard(modifier: Modifier = Modifier, pop: Int = -1, content: @Composable ColumnScope.() -> Unit) {
    val pal = LocalPal.current
    Column(
        modifier.fillMaxWidth().padding(bottom = 22.dp).popIf(pop).panel(32f, pal.cw, 2f, pal.bd).padding(28.dp),   // 2 border + 26 padding (border-box CSS)
        content = content
    )
}

// ---------- teks ----------
/** Font utama web: body{font:500 14px Poppins,...}. Poppins 400/500/600/700 (file resmi Google Fonts). */
val DmFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.poppins_regular, FontWeight.W400),
    androidx.compose.ui.text.font.Font(R.font.poppins_medium, FontWeight.W500),
    androidx.compose.ui.text.font.Font(R.font.poppins_semibold, FontWeight.W600),
    androidx.compose.ui.text.font.Font(R.font.poppins_bold, FontWeight.W700)
)

/** Inter (OFL, assets/licenses/Inter-OFL.txt): huruf pemutar, bentuknya sama dengan video referensi. */
val InterFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.inter_regular, FontWeight.W400),
    androidx.compose.ui.text.font.Font(R.font.inter_medium, FontWeight.W500),
    androidx.compose.ui.text.font.Font(R.font.inter_semibold, FontWeight.W600),
    androidx.compose.ui.text.font.Font(R.font.inter_bold, FontWeight.W700)
)

/** Quicksand dipakai web hanya di layar Chat AI (#ai, .cb ...). */
val QsFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(R.font.quicksand_medium, FontWeight.W500),
    androidx.compose.ui.text.font.Font(R.font.quicksand_semibold, FontWeight.W600),
    androidx.compose.ui.text.font.Font(R.font.quicksand_bold, FontWeight.W700)
)

/** Font + tinggi baris "normal" ala browser (Poppins: ascent 1.05 + descent .35 + lineGap .1 = 1.5em; 0 = bawaan font). */
class Fnt(
    val fam: androidx.compose.ui.text.font.FontFamily, val normalLh: Float,
    /** true = tinggi & posisi baseline dihitung seperti Chrome (ascent/descent dibulatkan per ukuran). Dipakai island (1 dp = 1 px CSS). */
    val exact: Boolean = false, val asc: Float = 1.05f, val desc: Float = .35f, val gap: Float = .1f
)
val PopFnt = Fnt(DmFont, 1.5f)
val IslFnt = Fnt(DmFont, 1.5f, exact = true)
val QsFnt = Fnt(QsFont, 0f)
val InterFnt = Fnt(InterFont, 1.5f)
val LocalFnt = androidx.compose.runtime.staticCompositionLocalOf { PopFnt }
/** Skala kanvas desain 735 px (1 = tanpa skala). */
val LocalCanvasK = androidx.compose.runtime.staticCompositionLocalOf { 1f }

private val LHS = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** Teks tanpa pembulatan lebar huruf per glyph (linear + posisi subpiksel) = lebar teks persis seperti Chrome (tanpa ini tiap huruf dibulatkan ke piksel utuh -> lebar menyimpang hingga 1-2 px). */
fun TextStyle.fine(): TextStyle = this.merge(TextStyle(textMotion = androidx.compose.ui.text.style.TextMotion.Animated))

@Composable
fun T(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = LocalPal.current.tx,
    weight: Int = 500,
    lh: Float? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    align: TextAlign = TextAlign.Start,
    ls: Float? = null,
    alpha: Float = 1f,
    softWrap: Boolean = true,
    deco: TextDecoration? = null,
    shadow: androidx.compose.ui.graphics.Shadow? = null,
    feat: String? = null,
    rich: androidx.compose.ui.text.AnnotatedString? = null,
    onLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null
) {
    val c = if (alpha < 1f) color.copy(alpha = color.alpha * alpha) else color
    val fnt = LocalFnt.current
    // WebView Android memperbesar/memperkecil SEMUA teks (ukuran font + tinggi baris) sebesar skala font sistem; sp di sini ikut skala itu (Density.fontScale)
    val z = androidx.compose.ui.platform.LocalDensity.current.fontScale
    var lineH = lh ?: (if (fnt.normalLh > 0f) size * fnt.normalLh else null)
    var lz = if (lineH != null) lineH * z else 0f   // tinggi baris setelah skala (satuan desain)
    var base = -1f
    if (fnt.exact) {
        // Chrome (DPR >= 2, posisi subpiksel aktif): ascent/descent/lineGap dibulatkan; jika descent terbulat ke bawah,
        // 1 satuan dipinjam dari ascent. Half-leading dilantai.
        val sz = size * z
        fun rd(x: Float) = Math.floor((x + .5f).toDouble()).toFloat()
        var a = rd(fnt.asc * sz)
        var d = rd(fnt.desc * sz)
        if (d < fnt.desc * sz && a >= 1f) { d += 1f; a -= 1f }
        val g = rd(fnt.gap * sz)
        if (lh == null) { lz = a + d + g; lineH = lz / z } else lz = lh * z
        base = a + Math.floor(((lz - a - d) / 2.0)).toFloat()
    }
    // Tinggi kotak = jumlah baris x tinggi baris CSS (Compose menambah tinggi bila lineHeight < tinggi font) + baseline persis Chrome
    val nLines = remember { androidx.compose.runtime.mutableIntStateOf(1) }
    val lh0 = lz
    val shift = if (base < 0f) Modifier else Modifier.layout { m, cons ->
        val pl = m.measure(cons)
        val bl = pl[androidx.compose.ui.layout.FirstBaseline]
        val dy = if (bl == androidx.compose.ui.layout.AlignmentLine.Unspecified) 0 else Math.round(base * density - bl)
        val h = Math.round(nLines.intValue * lh0 * density)
        layout(pl.width, h) { pl.place(0, dy) }
    }
    // Chrome boleh memutus baris setelah tanda hubung di antara huruf ("s-senang"); Minikin tidak → beri titik putus tanpa lebar
    val shown = if (rich == null && softWrap && maxLines != 1 && text.indexOf('-') > 0) text.replace(HY_BREAK, "-\u200B") else text
    BasicText(
        rich ?: androidx.compose.ui.text.AnnotatedString(shown),
        modifier.then(shift),
        style = TextStyle(
            color = c,
            fontFamily = fnt.fam,
            fontSize = size.sp,
            fontWeight = FontWeight(weight),
            lineHeight = if (lineH != null) lineH.sp else TextUnit.Unspecified,
            lineHeightStyle = if (lineH != null) LHS else null,
            letterSpacing = if (ls != null) (ls / z).sp else TextUnit.Unspecified,   // letter-spacing px CSS tidak ikut zoom teks
            fontFeatureSettings = feat,
            textAlign = align,
            textDecoration = deco,
            shadow = shadow,
            textMotion = androidx.compose.ui.text.style.TextMotion.Animated
        ),
        maxLines = maxLines,
        overflow = overflow,
        softWrap = softWrap,
        onTextLayout = if (base < 0f && onLayout == null) null else { r -> if (base >= 0f && nLines.intValue != r.lineCount) nLines.intValue = r.lineCount; onLayout?.invoke(r) }
    )
}

private val HY_BREAK = Regex("(?<=\\p{L})-(?=\\p{L})")

// ---------- tombol ----------
enum class BtnK { Big, Sheet, Login, Dvc, Ah, Sm, Lyp, Lyc }

@Composable
fun Btn(
    text: String,
    modifier: Modifier = Modifier,
    ghost: Boolean = false,
    k: BtnK = BtnK.Big,
    icon: String? = null,
    danger: Boolean = false,
    wrap: Boolean = false,
    fw: Int = 600,
    ls: Float? = null,
    onClick: () -> Unit
) {
    val pal = LocalPal.current
    val (h, px, fs, rd) = when (k) {
        BtnK.Big -> listOf(60f, 28f, 21f, 30f)
        BtnK.Sheet -> listOf(44f, 20f, 15f, 22f)
        BtnK.Login -> listOf(48f, 20f, 16f, 24f)
        BtnK.Dvc -> listOf(52f, 20f, 18f, 26f)
        BtnK.Ah -> listOf(52f, 22f, 19f, 26f)
        BtnK.Sm -> listOf(40f, 16f, 14f, 22f)
        BtnK.Lyp -> listOf(40f, 16f, 15f, 22f)
        BtnK.Lyc -> listOf(56f, 12f, 17f, 22f)
    }
    val bg = if (ghost) pal.ch else pal.p
    val fg = if (danger) Color(0xFFDD3333) else if (ghost) pal.pd else Color.White
    Row(
        modifier
            .height(h.dp)
            .tap(onClick = onClick)
            .clip(RoundedCornerShape(rd.dp))
            .background(bg)
            .padding(horizontal = px.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Ic(icon, fs, fg)
        if (text.isNotEmpty()) {
            if (wrap) T(text, fs, color = fg, weight = fw, ls = ls, align = TextAlign.Center)
            else T(text, fs, color = fg, weight = fw, ls = ls, maxLines = 1)
        }
    }
}

/** Tombol bulat/ikon kecil dengan latar (mis. .bt). */
@Composable
fun RoundBtn(modifier: Modifier, icon: String, iconSize: Float, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        modifier.tap(onClick = onClick).clip(RoundedCornerShape(50)).background(bg),
        contentAlignment = Alignment.Center
    ) { Ic(icon, iconSize, fg) }
}

// ---------- input ----------
/** Chrome boleh memutus baris setelah tanda hubung di antara huruf; Minikin tidak → titik putus tanpa lebar (hanya tampilan). */
private val HYPH_VT = Regex("(?<=\\p{L})-(?=\\p{L})")
private object HyphenBreakVT : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val src = text.text
        val pos = HYPH_VT.findAll(src).map { it.range.first + 1 }.toList()
        if (pos.isEmpty()) return androidx.compose.ui.text.input.TransformedText(text, androidx.compose.ui.text.input.OffsetMapping.Identity)
        val sb = StringBuilder()
        var last = 0
        for (p in pos) { sb.append(src, last, p); sb.append('\u200B'); last = p }
        sb.append(src, last, src.length)
        val map = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + pos.count { it <= offset }
            override fun transformedToOriginal(offset: Int): Int {
                var o = offset
                for ((j, p) in pos.withIndex()) { if (offset > p + j) o-- else break }
                return o.coerceIn(0, src.length)
            }
        }
        return androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.AnnotatedString(sb.toString()), map)
    }
}

@Composable
fun Field(
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    h: Float = 46f,
    fs: Float = 16f,
    rd: Float = 16f,
    padX: Float = 14f,
    password: Boolean = false,
    multiline: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 1,
    readOnlyClick: (() -> Unit)? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    fill: Color? = null,
    phColor: Color? = null,
    padY: Float? = null,
    lh: Float? = null,
    fixedH: Boolean = false,
    focusEnd: Boolean = false,
    onFocus: ((Boolean) -> Unit)? = null,
    trailing: (@Composable BoxScope.() -> Unit)? = null
) {
    val pal = LocalPal.current
    val src = remember { MutableInteractionSource() }
    val foc by src.collectIsFocusedAsState()
    if (onFocus != null) LaunchedEffect(foc) { onFocus(foc) }
    val shape = RoundedCornerShape(rd.dp)
    val tstyle = TextStyle(color = pal.tx, fontFamily = LocalFnt.current.fam, fontSize = fs.sp, fontWeight = FontWeight.Medium).fine().let {
        if (lh == null) it else it.copy(lineHeight = lh.sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None))
    }
    val vt = if (password) PasswordVisualTransformation() else if (multiline) HyphenBreakVT else VisualTransformation.None
    val deco: @Composable (@Composable () -> Unit) -> Unit = { inner ->
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (multiline && !fixedH) Modifier.heightIn(min = h.dp) else Modifier.height(h.dp))
                .clip(shape)
                .background(fill ?: pal.inBg)
                .border(BorderStroke(2.dp, if (foc) pal.p else pal.bd), shape)
                .then(if (readOnlyClick != null) Modifier.plainClick(readOnlyClick) else Modifier)
                .padding(horizontal = (padX + 2f).dp, vertical = (padY ?: if (multiline) 10f else 0f).plus(if (multiline) 2f else 0f).dp), // + border 2 (CSS: border 2 + padding)
            contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                T(placeholder, fs, color = phColor ?: pal.tx, alpha = if (phColor != null) 1f else .45f, maxLines = 1)
            }
            inner()
            if (trailing != null) trailing()
        }
    }
    if (focusEnd) {
        // web: textarea mendapat fokus 80 ms setelah sheet terbuka, kursor di akhir teks
        val fr = remember { androidx.compose.ui.focus.FocusRequester() }
        var tfv by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
        if (tfv.text != value) tfv = tfv.copy(text = value, selection = androidx.compose.ui.text.TextRange(value.length))
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); try { fr.requestFocus() } catch (e: Throwable) { } }
        BasicTextField(
            value = tfv,
            onValueChange = { tfv = it; if (it.text != value) onValue(it.text) },
            modifier = modifier.fillMaxWidth().focusRequester(fr),
            textStyle = tstyle,
            cursorBrush = SolidColor(pal.p),
            singleLine = !multiline,
            minLines = if (multiline) minLines else 1,
            maxLines = if (multiline) maxLines else 1,
            interactionSource = src,
            visualTransformation = vt,
            keyboardOptions = keyboard,
            readOnly = readOnlyClick != null,
            decorationBox = deco
        )
    } else {
        BasicTextField(
            value = value,
            onValueChange = onValue,
            modifier = modifier.fillMaxWidth(),
            textStyle = tstyle,
            cursorBrush = SolidColor(pal.p),
            singleLine = !multiline,
            minLines = if (multiline) minLines else 1,
            maxLines = if (multiline) maxLines else 1,
            interactionSource = src,
            visualTransformation = vt,
            keyboardOptions = keyboard,
            readOnly = readOnlyClick != null,
            decorationBox = deco
        )
    }
}


/** background-size:cover dengan fokus (fx,fy) 0..1 (object-position). */
fun DrawScope.drawCover(img: ImageBitmap, ox: Float, oy: Float, dw: Float, dh: Float, fx: Float = .5f, fy: Float = .5f, alpha: Float = 1f) {
    val sw = img.width.toFloat()
    val sh = img.height.toFloat()
    val ra = dw / dh
    val ia = sw / sh
    val cw: Float
    val chh: Float
    if (ia > ra) { chh = sh; cw = sh * ra } else { cw = sw; chh = sw / ra }
    val sx = ((sw - cw) * fx).toInt()
    val sy = ((sh - chh) * fy).toInt()
    drawImage(
        img,
        srcOffset = IntOffset(sx, sy),
        srcSize = IntSize(maxOf(1, cw.toInt()), maxOf(1, chh.toInt())),
        dstOffset = IntOffset(ox.toInt(), oy.toInt()),
        dstSize = IntSize(maxOf(1, dw.toInt()), maxOf(1, dh.toInt())),
        alpha = alpha,
        filterQuality = FilterQuality.Medium
    )
}

/** object-fit:contain dengan posisi (fx,fy). */
fun DrawScope.drawContain(img: ImageBitmap, ox: Float, oy: Float, dw: Float, dh: Float, fx: Float = .5f, fy: Float = .5f) {
    val k = minOf(dw / img.width, dh / img.height)
    val w = img.width * k
    val h = img.height * k
    drawImage(
        img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset((ox + (dw - w) * fx).toInt(), (oy + (dh - h) * fy).toInt()),
        dstSize = IntSize(maxOf(1, w.toInt()), maxOf(1, h.toInt())),
        filterQuality = FilterQuality.Medium
    )
}

/** Slider seperti input[type=range] pada web: trek 10 tinggi, thumb bulat 30 dengan border. */
@Composable
fun DmSlider(
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    thumb: Float = 30f,
    onDone: (() -> Unit)? = null
) {
    val pal = LocalPal.current
    var wPx by remember { mutableStateOf(1f) }
    val tp = androidx.compose.ui.platform.LocalDensity.current.run { thumb.dp.toPx() }
    fun setFrom(x: Float) {
        val f = ((x - tp / 2f) / (wPx - tp).coerceAtLeast(1f)).coerceIn(0f, 1f)
        onChange(min + (max - min) * f)
    }
    val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(thumb.dp)
            .androidx_onSize { wPx = it.width.toFloat() }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { setFrom(it.x); onDone?.invoke() })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { setFrom(it.x) },
                    onDragEnd = { onDone?.invoke() },
                    onHorizontalDrag = { ch, _ -> ch.consume(); setFrom(ch.position.x) }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(pal.ch)) {
            if (fill) Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(pal.p))
        }
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(((wPx - tp) * frac).toInt(), 0) }
                .size(thumb.dp).clip(CircleShape).background(pal.p)
                .border(4.dp, pal.wh, CircleShape)
        )
    }
}

fun Modifier.androidx_onSize(f: (androidx.compose.ui.unit.IntSize) -> Unit): Modifier = this.onSizeChanged(f)

/** Kotak centang rupa kontrol form Chrome (mode gelap/terang), ukuran [sz] dp. */
@Composable
fun ChromeCheck(checked: Boolean, sz: Float) {
    val pal = LocalPal.current
    val fillOff = if (pal.dk) Color(0xFF3B3B3B) else Color.White
    val bdOff = if (pal.dk) Color(0xFF858585) else Color(0xFF767676)
    val tick = if (pal.dk) Color(0xFF303030) else Color.White
    Canvas(Modifier.size(sz.dp)) {
        val u = size.width / 20f            // koordinat tanda centang digambar dalam kotak 20
        val one = 1.dp.toPx()
        val rd = (if (sz >= 18f) 3f else 2f).dp.toPx()
        if (checked) {
            drawRoundRect(pal.p, cornerRadius = androidx.compose.ui.geometry.CornerRadius(rd))
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(3.8f * u, 10.8f * u); lineTo(8.0f * u, 15.1f * u); lineTo(16.0f * u, 4.4f * u)
            }
            drawPath(path, tick, style = Stroke(2.3f * u))
        } else {
            drawRoundRect(fillOff, cornerRadius = androidx.compose.ui.geometry.CornerRadius(rd))
            drawRoundRect(bdOff, topLeft = Offset(.5f * one, .5f * one), size = androidx.compose.ui.geometry.Size(size.width - one, size.height - one),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(rd - .5f * one), style = Stroke(one))
        }
    }
}

/** label.ck: kotak centang 20x20 (rupa kontrol form Chrome) + teks 13px/1.4, jarak 10. Margin default 12 0 4. */
@Composable
fun CheckRow(checked: Boolean, label: String, modifier: Modifier = Modifier.padding(top = 12.dp, bottom = 4.dp), onToggle: () -> Unit) {
    val pal = LocalPal.current
    Row(
        modifier.fillMaxWidth().plainClick(onToggle),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        ChromeCheck(checked, 20f)
        T(label, 13f, lh = 18.2f, modifier = Modifier.weight(1f))
    }
}

/** Tombol dua+ pilihan (.lt): padding 4, tombol h x flex 1, aktif = latar --wh + bayangan 0 2px 8px #0001. */
@Composable
fun Segmented(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier.padding(bottom = 16.dp), h: Float = 38f, fs: Float = 14f, padX: Float = 0f,
    content: (@Composable (Int, Color) -> Unit)? = null
) {
    val pal = LocalPal.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(pal.ch).padding(4.dp)) {
        for ((i, lab) in labels.withIndex()) {
            val on = i == selected
            Box(
                Modifier.weight(1f).height(h.dp)
                    .tap { onSelect(i) }
                    .then(if (on) Modifier.softShadow(16.dp, Color(0x11000000), 8.dp, 2.dp) else Modifier)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) pal.wh else Color.Transparent)
                    .padding(horizontal = padX.dp),
                contentAlignment = Alignment.Center
            ) {
                if (content != null) Box(Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)) { content(i, pal.pd) }
                else T(lab, fs, color = pal.pd, maxLines = 1)
            }
        }
    }
}
