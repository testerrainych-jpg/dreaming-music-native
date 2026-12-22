package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// =====================================================================================================
//  Poster lagu — model data + mesin gambar (dipakai sama persis oleh pratinjau dan ekspor)
// =====================================================================================================

class PFmt(val ratio: String, val name: String, val w: Int, val h: Int) {
    val label: String get() = "$ratio $name"
}

val PFMTS = listOf(
    PFmt("9:16", "TikTok", 1080, 1920),
    PFmt("4:5", "Instagram", 1080, 1350),
    PFmt("1:1", "Persegi", 1080, 1080),
    PFmt("3:4", "Potret", 1080, 1440),
    PFmt("16:9", "YouTube", 1920, 1080)
)

val GLOW_COLS = intArrayOf(0xFFE9D8BD.toInt(), 0xFFF1B81F.toInt(), 0xFFF28A24.toInt(), 0xFFEF5DA8.toInt(), 0xFFBBCCE8.toInt())
val TXT_COLS = intArrayOf(
    0xFFFFFFFF.toInt(), 0xFFE5392F.toInt(), 0xFF1FA6A0.toInt(), 0xFFE9D8BD.toInt(), 0xFF3CC8F0.toInt(),
    0xFF53C45E.toInt(), 0xFFF5D03B.toInt(), 0xFFF28A24.toInt(), 0xFFEF5DA8.toInt(), 0xFF111111.toInt()
)
val GLASS_NAMES = listOf("Kaca asap", "Kaca bening", "Kaca susu", "Gelap")
val FONT_NAMES = listOf("Bersih", "Tebal", "Serif", "Sorot", "Garis tepi")

/** Semua angka desain (tanpa gambar). Data class → mudah dibandingkan, di-reset, dan diacak. */
data class PDesign(
    val fmt: Int = 0, val seed: Int = 0,
    // foto
    val pq: Int = 0, val pScale: Float = 100f, val pX: Float = 0f, val pY: Float = 0f, val pRot: Int = 0,
    val pFlip: Boolean = false, val pFit: Boolean = false, val pMove: Int = 0, val useCut: Boolean = true,
    // latar bagian foto
    val dim: Float = 17f, val blur: Float = 0f, val glow: Float = 35f, val glowCol: Int = 1,
    // kartu
    val layout: Int = 0, val cardSize: Float = 100f, val tilt: Float = 100f,
    val showTxt: Boolean = true, val showProg: Boolean = true, val showCtl: Boolean = true, val sparkle: Boolean = true,
    // gaya kartu
    val glass: Int = 0, val persp: Float = 50f, val thick: Float = 40f, val frost: Float = 10f, val haze: Float = 82f,
    val corner: Float = 50f, val refl: Float = 50f, val dof: Float = 30f,
    val shStr: Float = 50f, val shDist: Float = 50f, val shDir: Float = 115f, val shCol: Int = 0,
    // gaya latar
    val bg: Int = 0, val vign: Float = 50f, val front: Boolean = true,
    // efek
    val grain: Float = 0f, val bloom: Float = 0f, val filt: Int = 0,
    // ekspor
    val out: Int = 0
) {
    fun resetCards() = copy(
        glass = 0, persp = 50f, thick = 40f, frost = 10f, haze = 82f, corner = 50f, refl = 50f, dof = 30f,
        shStr = 50f, shDist = 50f, shDir = 115f, shCol = 0
    )
}

/** Satu lagu pada poster (cover sudah berupa bitmap software). */
data class PSong(val id: Long, val title: String, val artist: String, val cover: Bitmap?)

/** Bahan pembuat bagian dasar poster (latar + kartu + orang hasil potong). */
data class PSnap(val d: PDesign, val songs: List<PSong>, val photo: Bitmap?, val cut: Bitmap?)

/** Teks / stiker di atas poster (posisi dalam pecahan lebar/tinggi kanvas). */
open class POv(x: Float, y: Float, sc: Float, rt: Float) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var sc by mutableFloatStateOf(sc)
    var rt by mutableFloatStateOf(rt)
}

class PText(text: String, font: Int, color: Int, x: Float, y: Float, sc: Float, rt: Float) : POv(x, y, sc, rt) {
    var text by mutableStateOf(text)
    var font by mutableIntStateOf(font)
    var color by mutableIntStateOf(color)
}

/** kind: 1 burung, 2 kilau, 3 gambar pengguna */
class PSticker(val kind: Int, val bmp: Bitmap?, x: Float, y: Float, sc: Float, rt: Float) : POv(x, y, sc, rt) {
    var flip by mutableStateOf(false)
}

class OvSnap(
    val kind: Int, val text: String, val font: Int, val color: Int, val bmp: Bitmap?, val flip: Boolean,
    val x: Float, val y: Float, val sc: Float, val rt: Float
)

fun POv.snap(): OvSnap = when (this) {
    is PText -> OvSnap(0, text, font, color, null, false, x, y, sc, rt)
    is PSticker -> OvSnap(kind, "", 0, 0, bmp, flip, x, y, sc, rt)
    else -> OvSnap(-1, "", 0, 0, null, false, x, y, sc, rt)
}

/** Status editor poster. */
class PState(songIds: List<Long>) {
    var d by mutableStateOf(PDesign())
    val songs = mutableStateListOf<Long>().also { it.addAll(songIds) }
    val covers = mutableStateMapOf<Long, Bitmap?>()
    var photo by mutableStateOf<Bitmap?>(null)
    var cut by mutableStateOf<Bitmap?>(null)
    /** salinan kecil untuk pratinjau (ekspor memakai [photo]/[cut] penuh) */
    var photoP by mutableStateOf<Bitmap?>(null)
    var cutP by mutableStateOf<Bitmap?>(null)
    var cutting by mutableStateOf(false)
    var cutPct by mutableIntStateOf(0)
    val items = mutableStateListOf<POv>()
    var sel by mutableStateOf<POv?>(null)
    var saving by mutableStateOf(false)
    val userStk = mutableStateListOf<Bitmap>()

    fun upd(f: PDesign.() -> PDesign) { d = d.f() }
    val changed: Boolean get() = d != PDesign(fmt = d.fmt) || photo != null || items.isNotEmpty()

    fun putPhoto(b: Bitmap?) {
        photo = b; photoP = if (b == null) null else Imgs.scaleMax(b, 1280)
        cut = null; cutP = null
    }

    fun putCut(b: Bitmap?) {
        cut = b; cutP = if (b == null) null else Imgs.scaleMax(b, 1280)
    }

    fun reset() {
        val f = d.fmt
        d = PDesign(fmt = f); putPhoto(null); items.clear(); sel = null
    }
}

// =====================================================================================================
object PRender {
    private val tfCache = HashMap<Int, Typeface>()
    fun tf(res: Int): Typeface = synchronized(tfCache) {
        tfCache.getOrPut(res) { try { ResourcesCompat.getFont(Dm.app, res) ?: Typeface.DEFAULT } catch (e: Throwable) { Typeface.DEFAULT } }
    }

    fun fmtOf(d: PDesign): PFmt = PFMTS[d.fmt.coerceIn(0, PFMTS.lastIndex)]

    /** Satuan acuan ukuran (lebar kartu, teks, stiker) untuk kanvas W x H. */
    fun ref(W: Int, H: Int): Float = min(W.toFloat(), H * 0.75f)

    private fun paint(flags: Int = Paint.ANTI_ALIAS_FLAG): Paint = Paint(flags or Paint.FILTER_BITMAP_FLAG)

    // ---------------------------------------------------------------- warna
    /** [hue 0..360, sat 0..1, light 0..1] dominan dari sebuah gambar (berbobot kejenuhan). */
    fun dom(bm: Bitmap?): FloatArray {
        if (bm == null) return floatArrayOf(Dm.hue.toFloat(), .5f, .4f)
        try {
            val s = Bitmap.createScaledBitmap(bm, 12, 12, true)
            var sx = 0.0; var sy = 0.0; var ss = 0.0; var sl = 0.0; var sw = 0.0
            val hsl = FloatArray(3)
            for (y in 0 until 12) for (x in 0 until 12) {
                ColorUtils.colorToHSL(s.getPixel(x, y), hsl)
                val w = hsl[1] * (1f - abs(2f * hsl[2] - 1f)) + 0.04
                val a = hsl[0] * PI / 180.0
                sx += cos(a) * w; sy += sin(a) * w; ss += hsl[1] * w; sl += hsl[2] * w; sw += w
            }
            var h = (Math.atan2(sy, sx) * 180.0 / PI).toFloat(); if (h < 0) h += 360f
            return floatArrayOf(h, (ss / sw).toFloat().coerceIn(0f, 1f), (sl / sw).toFloat().coerceIn(0f, 1f))
        } catch (e: Throwable) { return floatArrayOf(Dm.hue.toFloat(), .5f, .4f) }
    }

    private fun hsl(h: Float, s: Float, l: Float): Int = ColorUtils.HSLToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f)))

    // ---------------------------------------------------------------- blur cepat (piramida turun-naik)
    private fun level(src: Bitmap, n: Int): Bitmap {
        var b = src
        var w = src.width; var h = src.height
        val chain = ArrayList<Bitmap>()
        for (i in 0 until n) {
            if (w <= 2 || h <= 2) break
            w = max(2, w / 2); h = max(2, h / 2)
            b = Bitmap.createScaledBitmap(b, w, h, true); chain.add(b)
        }
        var cw = b.width; var ch = b.height
        while (cw < src.width || ch < src.height) {
            cw = min(src.width, cw * 2); ch = min(src.height, ch * 2)
            b = Bitmap.createScaledBitmap(b, cw, ch, true)
        }
        return if (b === src) src.copy(Bitmap.Config.ARGB_8888, true) else b
    }

    /** Buram halus dengan radius kira-kira [r] piksel. */
    fun blurBy(src: Bitmap, r: Float): Bitmap {
        if (r < 1.2f) return src
        val lv = (ln(r.toDouble()) / ln(2.0)).toFloat().coerceAtLeast(0f)
        val lo = floor(lv).toInt()
        val fr = lv - lo
        val a = level(src, lo + 1)
        if (fr < .04f) return a
        val b = level(src, lo + 2)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = paint(); c.drawBitmap(a, 0f, 0f, p)
        p.alpha = (fr * 255f).toInt().coerceIn(0, 255); c.drawBitmap(b, 0f, 0f, p)
        return out
    }

    /** Potong persegi tengah lalu kecilkan bertahap (anti-aliasing) ke [px]. */
    fun squareScaled(bm: Bitmap, px: Int): Bitmap {
        val sq = min(bm.width, bm.height)
        var b = if (bm.width == bm.height) bm else Bitmap.createBitmap(bm, (bm.width - sq) / 2, (bm.height - sq) / 2, sq, sq)
        var s = b.width
        while (s / 2 >= px) { s /= 2; b = Bitmap.createScaledBitmap(b, s, s, true) }
        if (b.width != px) b = Bitmap.createScaledBitmap(b, px, px, true)
        return b
    }

    // ---------------------------------------------------------------- foto
    private val pcache = HashMap<Int, Pair<Pair<Bitmap, Int>, Bitmap>>()

    /** Foto/hasil potong dengan peningkatan kualitas (0 mati, 1 tajam, 2 HD). [tag] = slot cache (1 foto, 2 hasil potong). */
    fun proc(src: Bitmap?, q: Int, tag: Int): Bitmap? {
        if (src == null || q == 0) return src
        synchronized(this) {
            val e = pcache[tag]
            if (e != null && e.first.first === src && e.first.second == q) return e.second
        }
        var b: Bitmap = src
        if (q == 2 && max(b.width, b.height) < 2600) {
            val f = min(1.6f, 2600f / max(b.width, b.height))
            b = Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
        }
        val r = sharpen(b, if (q == 2) .85f else .55f)
        synchronized(this) { pcache[tag] = Pair(Pair(src, q), r) }
        return r
    }

    private fun sharpen(src: Bitmap, k: Float): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.copyOf()
        for (y in 1 until h - 1) {
            var i = y * w + 1
            for (x in 1 until w - 1) {
                val c = px[i]; val u = px[i - w]; val dn = px[i + w]; val l = px[i - 1]; val rr = px[i + 1]
                val a = c ushr 24
                var o = a shl 24
                var sh = 16
                while (sh >= 0) {
                    val cc = (c shr sh) and 255
                    val nn = (((u shr sh) and 255) + ((dn shr sh) and 255) + ((l shr sh) and 255) + ((rr shr sh) and 255)) / 4
                    var v = (cc + k * (cc - nn)).toInt()
                    if (v < 0) v = 0 else if (v > 255) v = 255
                    o = o or (v shl sh)
                    sh -= 8
                }
                out[i] = o
                i++
            }
        }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        b.setPixels(out, 0, w, 0, 0, w, h)
        return b
    }

    private fun drawPhoto(c: Canvas, bm: Bitmap, d: PDesign, W: Int, H: Int) {
        val rot = ((d.pRot % 4) + 4) % 4
        val bw = if (rot % 2 == 0) bm.width else bm.height
        val bh = if (rot % 2 == 0) bm.height else bm.width
        val sc0 = if (d.pFit) min(W.toFloat() / bw, H.toFloat() / bh) else max(W.toFloat() / bw, H.toFloat() / bh)
        val sc = sc0 * d.pScale / 100f
        val m = Matrix()
        m.postTranslate(-bm.width / 2f, -bm.height / 2f)
        if (d.pFlip) m.postScale(-1f, 1f)
        m.postRotate(rot * 90f)
        m.postScale(sc, sc)
        m.postTranslate(W / 2f + d.pX / 100f * W, H / 2f + d.pY / 100f * H)
        c.drawBitmap(bm, m, paint())
    }

    // ---------------------------------------------------------------- latar
    private fun drawBg(s: PSnap, W: Int, H: Int): Bitmap {
        val d = s.d
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val hs = dom(s.songs.firstOrNull()?.cover)
        val hs2 = dom(s.songs.lastOrNull()?.cover)
        val sat = hs[1].coerceIn(.38f, .78f)
        val diag = sqrt((W * W + H * H).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // dasar bawaan (gelap, dari warna cover pertama)
        fun baseDefault() {
            p.shader = RadialGradient(W / 2f, H * .42f, diag * .62f, intArrayOf(hsl(hs[0], sat, .22f), hsl(hs[0], sat, .15f), hsl(hs[0], sat * .9f, .07f)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p); p.shader = null
        }
        val cutActive = s.cut != null && d.useCut
        // foto asli (lengkap dengan latarnya) jadi latar bila: belum dipotong, atau sudah dipotong dan gaya latar = "Asli"
        val photoBg = s.photo != null && (!cutActive || d.bg == 0)
        when {
            photoBg -> {
                baseDefault()
                val pb = proc(s.photo, d.pq, 1)!!
                drawPhoto(c, pb, d, W, H)
            }
            d.bg == 1 && s.songs.firstOrNull()?.cover != null -> {
                // sampul buram: cover kecil → blur → tutup layar
                val cv = s.songs.first().cover!!
                val small = blurBy(squareScaled(cv, 160), 5f)
                val m2 = Matrix(); val f2 = max(W, H) / 160f
                m2.postTranslate(-80f, -80f); m2.postScale(f2, f2); m2.postTranslate(W / 2f, H / 2f)
                c.drawBitmap(small, m2, paint())
                p.color = 0xFF000000.toInt(); p.alpha = 70; c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p); p.alpha = 255
            }
            d.bg == 2 -> {
                p.shader = LinearGradient(0f, 0f, W * .55f, H.toFloat(), hsl(hs[0], sat, .30f), hsl(hs2[0], hs2[1].coerceIn(.35f, .75f), .12f), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p); p.shader = null
            }
            d.bg == 3 -> { c.drawColor(hsl(hs[0], sat, .27f)) }
            else -> baseDefault()
        }
        var res = out
        if (d.blur > 0f && (photoBg || d.bg == 1)) res = blurBy(out, d.blur / 100f * 0.05f * W)
        if (!res.isMutable) res = res.copy(Bitmap.Config.ARGB_8888, true)
        shade(Canvas(res), d, W, H, false)
        return res
    }

    /** Redup + vinyet. [atop] = true: hanya menggelapkan piksel yang sudah ada (dipakai untuk lapisan orang hasil potong,
     *  supaya gelapnya persis sama dengan latar foto di belakangnya dan tepi potongan tidak terlihat). */
    private fun shade(rc: Canvas, d: PDesign, W: Int, H: Int, atop: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (atop) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        val diag = sqrt((W * W + H * H).toFloat())
        // redup
        if (d.dim > 0f) { p.color = 0xFF000000.toInt(); p.alpha = (d.dim / 100f * 255f).toInt().coerceIn(0, 255); rc.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p); p.alpha = 255 }
        // vinyet
        if (d.vign > 0f) {
            val a = (d.vign / 100f * 0.92f)
            p.shader = RadialGradient(W / 2f, H / 2f, diag * .62f, intArrayOf(0x00000000, 0x00000000, ColorUtils.setAlphaComponent(0xFF000000.toInt(), (a * 255).toInt())), floatArrayOf(0f, .30f, 1f), Shader.TileMode.CLAMP)
            rc.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p); p.shader = null
        }
    }

    // ---------------------------------------------------------------- tata letak kartu
    class Cd(val si: Int, val cx: Float, val cy: Float, val w: Float, val rz: Float, val rx: Float, val ry: Float)

    private fun layout(n: Int, d: PDesign): List<Cd> {
        // (cx, cy, w, rz, rx, ry) dalam pecahan kanvas; urutan = urutan gambar (belakang → depan)
        val a: List<FloatArray> = when (n) {
            1 -> listOf(floatArrayOf(.5f, .46f, .66f, -2f, -4f, -10f))
            2 -> listOf(floatArrayOf(.35f, .27f, .42f, -6f, 6f, -12f), floatArrayOf(.62f, .65f, .52f, 4f, -6f, 12f))
            3 -> listOf(floatArrayOf(.30f, .24f, .38f, -6f, 7f, -12f), floatArrayOf(.70f, .77f, .38f, 5f, -6f, 12f), floatArrayOf(.50f, .50f, .46f, -2f, -4f, -6f))
            4 -> listOf(
                floatArrayOf(.28f, .22f, .34f, -6f, 7f, -14f), floatArrayOf(.72f, .20f, .34f, 5f, 6f, 14f),
                floatArrayOf(.50f, .82f, .34f, -3f, -7f, -8f), floatArrayOf(.50f, .49f, .42f, -1f, -4f, -8f)
            )
            else -> listOf(
                floatArrayOf(.29f, .20f, .30f, -7f, 8f, -14f), floatArrayOf(.71f, .17f, .30f, 6f, 6f, 14f),
                floatArrayOf(.29f, .73f, .30f, 4f, -8f, -12f), floatArrayOf(.72f, .76f, .30f, -4f, -6f, 12f),
                floatArrayOf(.50f, .45f, .35f, -1f, -4f, -8f)
            )
        }
        val out = ArrayList<Cd>()
        val rnd = java.util.Random(d.seed.toLong() * 7919L + 13L)
        // lagu pertama (yang sedang diputar) di kartu terdepan; sisanya mengelilingi
        val order = (0 until n).map { if (it == n - 1) 0 else it + 1 }.toMutableList()
        if (d.seed != 0) order.shuffle(rnd)
        for (i in 0 until n) {
            val r = a[i]
            var cx = r[0]; var cy = r[1]; var w = r[2]; var rz = r[3]; var rx = r[4]; var ry = r[5]
            when (d.layout) {
                1 -> { rz = 0f; rx = 0f; ry = 0f } // rapi
                2 -> { // tumpuk (kipas)
                    val k = i - (n - 1) / 2f
                    cx = .5f + k * .075f; cy = .5f + abs(k) * .018f; w = if (n == 1) .66f else .50f; rz = k * 9f; rx = -2f; ry = k * 3f
                }
            }
            if (d.seed != 0 && d.layout == 0) {
                cx += (rnd.nextFloat() - .5f) * .07f; cy += (rnd.nextFloat() - .5f) * .05f
                rz += (rnd.nextFloat() - .5f) * 8f; w *= 1f + (rnd.nextFloat() - .5f) * .16f
                rx = if (rnd.nextBoolean()) rx else -rx; ry = if (rnd.nextBoolean()) ry else -ry
            }
            out.add(Cd(order[i], cx, cy, w * d.cardSize / 100f, rz * d.tilt / 100f, rx, ry))
        }
        return out
    }

    // ---------------------------------------------------------------- kartu
    private val GLASS_TINT = intArrayOf(0xFF1A1418.toInt(), 0xFFFFFFFF.toInt(), 0xFFF1F1F8.toInt(), 0xFF07070B.toInt())
    private val GLASS_A = floatArrayOf(.50f, .09f, .34f, .80f)

    private fun fmtTime(s: Int): String = (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')

    private fun ctrlPath(kind: Int, cx: Float, cy: Float, r: Float): Path {
        val p = Path()
        when (kind) {
            0 -> { // prev
                p.addRect(cx - r, cy - r * .8f, cx - r * .72f, cy + r * .8f, Path.Direction.CW)
                p.moveTo(cx + r, cy - r * .8f); p.lineTo(cx + r, cy + r * .8f); p.lineTo(cx - r * .55f, cy); p.close()
            }
            1 -> { // pause
                p.addRoundRect(RectF(cx - r * .75f, cy - r * .9f, cx - r * .15f, cy + r * .9f), r * .12f, r * .12f, Path.Direction.CW)
                p.addRoundRect(RectF(cx + r * .15f, cy - r * .9f, cx + r * .75f, cy + r * .9f), r * .12f, r * .12f, Path.Direction.CW)
            }
            else -> { // next
                p.addRect(cx + r * .72f, cy - r * .8f, cx + r, cy + r * .8f, Path.Direction.CW)
                p.moveTo(cx - r, cy - r * .8f); p.lineTo(cx - r, cy + r * .8f); p.lineTo(cx + r * .55f, cy); p.close()
            }
        }
        return p
    }

    /** Gambar datar satu kartu (cw x ch piksel). [backdrop] = potongan latar buram di belakang kartu. */
    private fun cardFlat(d: PDesign, song: PSong, cw: Int, ch: Int, backdrop: Bitmap?, hsDom: FloatArray): Bitmap {
        val bm = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        val w = cw.toFloat(); val h = ch.toFloat()
        val rad = w * (0.03f + d.corner / 100f * 0.11f)
        val body = Path(); body.addRoundRect(RectF(0f, 0f, w, h), rad, rad, Path.Direction.CW)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val gi = d.glass.coerceIn(0, 3)
        c.save(); c.clipPath(body)
        if (backdrop != null) { p.alpha = (255 * (.25f + .75f * d.frost / 100f)).toInt(); c.drawBitmap(backdrop, null, RectF(0f, 0f, w, h), p); p.alpha = 255 }
        // warna badan kaca = campuran warna kaca + warna cover
        val covDark = hsl(hsDom[0], hsDom[1].coerceIn(.3f, .85f), if (gi == 1 || gi == 2) .55f else .26f)
        val tint = ColorUtils.blendARGB(GLASS_TINT[gi], covDark, if (gi == 3) .22f else .42f)
        val aBody = (GLASS_A[gi] * (.35f + .65f * d.haze / 100f)).coerceIn(0f, 1f)
        p.color = ColorUtils.setAlphaComponent(tint, (aBody * 255).toInt()); c.drawRect(0f, 0f, w, h, p)
        // kilap miring
        val rf = d.refl / 100f
        if (rf > 0f) {
            p.shader = LinearGradient(0f, 0f, w, h * .6f, intArrayOf(0x00FFFFFF, ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), (70 * rf).toInt()), 0x00FFFFFF), floatArrayOf(.12f, .30f, .52f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p); p.shader = null
            p.shader = LinearGradient(0f, 0f, 0f, h * .22f, ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), (46 * rf).toInt()), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h * .22f, p); p.shader = null
        }
        c.restore()
        // isi kartu
        val pad = w * .07f
        val art = RectF(pad, pad, w - pad, pad + (w - 2 * pad))
        val artR = rad * .62f
        val cov = song.cover
        c.save(); val ap = Path(); ap.addRoundRect(art, artR, artR, Path.Direction.CW); c.clipPath(ap)
        if (cov != null) c.drawBitmap(squareScaled(cov, art.width().toInt().coerceAtLeast(8)), null, art, paint())
        else { p.shader = LinearGradient(art.left, art.top, art.right, art.bottom, hsl(hsDom[0], .6f, .55f), hsl(hsDom[0] + 40f, .6f, .38f), Shader.TileMode.CLAMP); c.drawRect(art, p); p.shader = null }
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, w * .004f); p.color = 0x26FFFFFF; c.drawRoundRect(art, artR, artR, p); p.style = Paint.Style.FILL
        var y = art.bottom
        val maxW = w - 2 * pad
        if (d.showTxt) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG); tp.typeface = tf(R.font.poppins_semibold); tp.color = Color.WHITE; tp.textSize = w * .078f
            val t1 = TextUtils.ellipsize(song.title, tp, maxW, TextUtils.TruncateAt.END).toString()
            c.drawText(t1, pad, y + w * .115f, tp)
            val ap2 = TextPaint(Paint.ANTI_ALIAS_FLAG); ap2.typeface = tf(R.font.poppins_regular); ap2.color = 0xB3FFFFFF.toInt(); ap2.textSize = w * .058f
            val t2 = TextUtils.ellipsize(song.artist.ifEmpty { "Artis tidak diketahui" }, ap2, maxW, TextUtils.TruncateAt.END).toString()
            c.drawText(t2, pad, y + w * .195f, ap2)
            y += w * .235f
        }
        if (d.showProg) {
            val by = y + w * .045f; val bh = max(2f, w * .014f)
            p.color = 0x47FFFFFF; c.drawRoundRect(RectF(pad, by, w - pad, by + bh), bh, bh, p)
            val fx = pad + maxW * .38f
            p.color = 0xE6FFFFFF.toInt(); c.drawRoundRect(RectF(pad, by, fx, by + bh), bh, bh, p)
            c.drawCircle(fx, by + bh / 2f, bh * 1.35f, p)
            val tt = TextPaint(Paint.ANTI_ALIAS_FLAG); tt.typeface = tf(R.font.poppins_medium); tt.color = 0x99FFFFFF.toInt(); tt.textSize = w * .04f
            val dur = Lib.tr(song.id)?.durS ?: 0f
            val total = if (dur > 0f) dur.toInt() else 200
            c.drawText(fmtTime((total * .38f).toInt()), pad, by + bh + w * .06f, tt)
            tt.textAlign = Paint.Align.RIGHT; c.drawText("-" + fmtTime(total - (total * .38f).toInt()), w - pad, by + bh + w * .06f, tt)
            y = by + bh + w * .09f
        }
        if (d.showCtl) {
            val cy = y + w * .085f; val r = w * .036f
            p.color = 0xFFFFFFFF.toInt()
            c.drawPath(ctrlPath(0, w / 2f - w * .22f, cy, r), p)
            c.drawPath(ctrlPath(1, w / 2f, cy, r * 1.25f), p)
            c.drawPath(ctrlPath(2, w / 2f + w * .22f, cy, r), p)
        }
        // garis tepi kaca
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1.2f, w * .006f)
        p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xB3FFFFFF.toInt(), 0x33FFFFFF, 0x66FFFFFF), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(body, p); p.shader = null; p.style = Paint.Style.FILL
        return bm
    }

    private fun cardHeight(d: PDesign, cw: Int): Int {
        val w = cw.toFloat()
        var h = w * .07f + (w - 2 * w * .07f)
        if (d.showTxt) h += w * .235f
        if (d.showProg) h += w * .045f + w * .014f + w * .09f
        if (d.showCtl) h += w * .17f
        return (h + w * .07f).toInt()
    }

    private fun glint(c: Canvas, x: Float, y: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(x, y, r * 1.6f, intArrayOf(0xB3FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r * 1.6f, p); p.shader = null
        p.color = Color.WHITE
        val s = Path()
        s.moveTo(x, y - r); s.quadTo(x + r * .1f, y - r * .1f, x + r, y); s.quadTo(x + r * .1f, y + r * .1f, x, y + r)
        s.quadTo(x - r * .1f, y + r * .1f, x - r, y); s.quadTo(x - r * .1f, y - r * .1f, x, y - r); s.close()
        c.drawPath(s, p)
    }

    private fun drawCards(c: Canvas, s: PSnap, W: Int, H: Int, bgBlur: Bitmap?) {
        val d = s.d
        if (s.songs.isEmpty()) return
        val ref = ref(W, H)
        val lay = layout(min(5, s.songs.size), d)
        val ss = 1.5f
        // kamera 3D
        val cam = Camera()
        for ((idx, cd) in lay.withIndex()) {
            val song = s.songs[cd.si.coerceIn(0, s.songs.lastIndex)]
            val cwF = cd.w * ref
            val cwPx = (cwF * ss).toInt().coerceAtLeast(40)
            val chPx = cardHeight(d, cwPx)
            val scale = cwF / cwPx
            val hs = dom(song.cover)
            // latar buram di belakang kartu
            var bd: Bitmap? = null
            if (bgBlur != null) {
                val bw = (cwF).toInt().coerceAtLeast(8); val bh = (chPx * scale).toInt().coerceAtLeast(8)
                val l = (cd.cx * W - bw / 2f).toInt().coerceIn(0, max(0, W - bw)); val t = (cd.cy * H - bh / 2f).toInt().coerceIn(0, max(0, H - bh))
                try { bd = Bitmap.createBitmap(bgBlur, l, t, min(bw, W - l), min(bh, H - t)) } catch (e: Throwable) { }
            }
            var flat = cardFlat(d, song, cwPx, chPx, bd, hs)
            // kedalaman fokus: kartu yang bukan paling depan sedikit buram
            if (d.dof > 0f && idx < lay.size - 1 && lay.size > 1) {
                val depth = 1f - idx.toFloat() / (lay.size - 1)
                val rr = d.dof / 100f * 0.012f * cwPx * (0.4f + depth)
                if (rr >= 1.3f) flat = blurBy(flat, rr)
            }
            // matriks 3D
            val pf = d.persp / 50f
            val m = Matrix()
            cam.save()
            cam.setLocation(0f, 0f, -(chPx * 3.2f) / 72f)
            cam.rotateX(cd.rx * pf); cam.rotateY(cd.ry * pf)
            cam.getMatrix(m)
            cam.restore()
            m.preTranslate(-cwPx / 2f, -chPx / 2f)
            m.postScale(scale, scale)
            m.postRotate(cd.rz)
            m.postTranslate(cd.cx * W, cd.cy * H)
            val outline = Path(); outline.addRoundRect(RectF(0f, 0f, cwPx.toFloat(), chPx.toFloat()), cwPx * (0.03f + d.corner / 100f * 0.11f), cwPx * (0.03f + d.corner / 100f * 0.11f), Path.Direction.CW)
            val warped = Path(); outline.transform(m, warped)
            val bounds = RectF(); warped.computeBounds(bounds, true)
            val pad = cwF * 0.35f
            val lb = RectF(bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.bottom + pad)
            // cahaya kartu
            if (d.glow > 0f) {
                val gc = if (d.glowCol in GLOW_COLS.indices) GLOW_COLS[d.glowCol] else hsl(hs[0], max(.55f, hs[1]), .58f)
                val gp = Paint(Paint.ANTI_ALIAS_FLAG)
                val rr = max(bounds.width(), bounds.height()) * .85f
                gp.shader = RadialGradient(bounds.centerX(), bounds.centerY(), rr, intArrayOf(ColorUtils.setAlphaComponent(gc, (d.glow / 100f * 80f).toInt().coerceIn(0, 255)), 0x00000000), floatArrayOf(.2f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(bounds.centerX(), bounds.centerY(), rr, gp)
            }
            // bayangan
            if (d.shStr > 0f) {
                val ang = d.shDir * PI.toFloat() / 180f
                val dist = d.shDist / 100f * cwF * .30f
                val col = when (d.shCol) { 1 -> 0xFF3A1A06.toInt(); 2 -> hsl(hs[0], hs[1].coerceIn(.3f, .8f), .10f); else -> 0xFF000000.toInt() }
                val sp = Paint(Paint.ANTI_ALIAS_FLAG)
                sp.maskFilter = BlurMaskFilter(max(2f, cwF * (.05f + d.shDist / 100f * .06f)), BlurMaskFilter.Blur.NORMAL)
                sp.color = ColorUtils.setAlphaComponent(col, (d.shStr / 100f * 215f).toInt().coerceIn(0, 255))
                val sh = Path(warped); sh.offset(cos(ang) * dist, sin(ang) * dist)
                c.drawPath(sh, sp)
            }
            // ketebalan (tepi 3D)
            val th = d.thick / 100f * cwF * .05f * (.55f + pf * .45f)
            if (th >= 0.8f) {
                val steps = 8
                val ex = .55f; val ey = .83f
                c.saveLayer(lb, null)
                val rp = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in steps downTo 1) {
                    val f = i / steps.toFloat()
                    rp.color = ColorUtils.blendARGB(0xFFB9B9C8.toInt(), 0xFF2C2C36.toInt(), f * .85f)
                    rp.alpha = 235
                    val q = Path(warped); q.offset(ex * th * f, ey * th * f); c.drawPath(q, rp)
                }
                val cut = Paint(Paint.ANTI_ALIAS_FLAG); cut.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                c.drawPath(warped, cut)
                c.restore()
            }
            // kartu
            c.drawBitmap(flat, m, paint())
            // kilau pojok kanan atas
            if (d.sparkle) {
                val pt = floatArrayOf(cwPx * .965f, chPx * .035f)
                m.mapPoints(pt)
                glint(c, pt[0], pt[1], cwF * .085f)
            }
        }
    }

    // ---------------------------------------------------------------- dasar poster
    /** Latar + kartu + orang hasil potong + efek. Mengembalikan null bila [ok] menyatakan dibatalkan. */
    fun base(s: PSnap, W: Int, H: Int, ok: () -> Boolean = { true }): Bitmap? {
        val d = s.d
        var bg = drawBg(s, W, H)
        if (!ok()) return null
        // latar buram untuk kaca (setengah resolusi supaya cepat)
        var bgBlur: Bitmap? = null
        try {
            val small = Bitmap.createScaledBitmap(bg, max(8, W / 2), max(8, H / 2), true)
            val r = (0.012f + d.frost / 100f * 0.035f) * W / 2f
            val b = blurBy(small, r)
            bgBlur = Bitmap.createScaledBitmap(b, W, H, true)
        } catch (e: Throwable) { }
        if (!ok()) return null
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(bg, 0f, 0f, null)
        bg = out
        val cutB = if (s.cut != null && d.useCut) proc(s.cut, d.pq, 2) else null
        // latar = foto asli: orang hasil potong digelapkan sama persis dengan latarnya (Redup + Vinyet) agar menyatu tanpa garis tepi
        val sameShade = cutB != null && s.photo != null && d.bg == 0 && (d.dim > 0f || d.vign > 0f)
        fun drawCut() {
            if (cutB == null) return
            if (sameShade) {
                val layer = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
                val lc = Canvas(layer)
                drawPhoto(lc, cutB, d, W, H)
                shade(lc, d, W, H, true)
                c.drawBitmap(layer, 0f, 0f, null)
                layer.recycle()
            } else drawPhoto(c, cutB, d, W, H)
        }
        if (cutB != null && !d.front) drawCut()
        drawCards(c, s, W, H, bgBlur)
        if (!ok()) return null
        if (cutB != null && d.front) drawCut()
        return effects(out, d, W, H)
    }

    private val noise: Bitmap by lazy {
        val n = 256
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val r = java.util.Random(7)
        val px = IntArray(n * n) { val v = r.nextInt(256); Color.argb(255, v, v, v) }
        b.setPixels(px, 0, n, 0, 0, n, n); b
    }

    private fun effects(src: Bitmap, d: PDesign, W: Int, H: Int): Bitmap {
        var cur = src
        if (d.bloom > 0f) {
            try {
                val small = Bitmap.createScaledBitmap(cur, max(8, W / 3), max(8, H / 3), true)
                val bl = blurBy(small, 0.035f * W / 3f)
                val c = Canvas(cur)
                val p = Paint(Paint.FILTER_BITMAP_FLAG); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN); p.alpha = (d.bloom / 100f * 190f).toInt().coerceIn(0, 255)
                c.drawBitmap(bl, null, RectF(0f, 0f, W.toFloat(), H.toFloat()), p)
            } catch (e: Throwable) { }
        }
        if (d.filt != 0) {
            val cm = ColorMatrix()
            when (d.filt) {
                1 -> cm.set(floatArrayOf(1.08f, 0f, 0f, 0f, 6f, 0f, 1.0f, 0f, 0f, 0f, 0f, 0f, .90f, 0f, -4f, 0f, 0f, 0f, 1f, 0f))
                2 -> cm.set(floatArrayOf(.92f, 0f, 0f, 0f, -2f, 0f, 1.0f, 0f, 0f, 0f, 0f, 0f, 1.10f, 0f, 8f, 0f, 0f, 0f, 1f, 0f))
                else -> { cm.setSaturation(.68f); val l = ColorMatrix(floatArrayOf(.9f, 0f, 0f, 0f, 22f, 0f, .9f, 0f, 0f, 22f, 0f, 0f, .9f, 0f, 22f, 0f, 0f, 0f, 1f, 0f)); cm.postConcat(l) }
            }
            val o = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val p = Paint(Paint.FILTER_BITMAP_FLAG); p.colorFilter = ColorMatrixColorFilter(cm)
            Canvas(o).drawBitmap(cur, 0f, 0f, p)
            cur = o
        }
        if (d.grain > 0f) {
            val c = Canvas(cur)
            val p = Paint(); val sh = BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val m = Matrix(); val k = max(1f, W / 540f); m.setScale(k, k); sh.setLocalMatrix(m)
            p.shader = sh; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY); p.alpha = (d.grain / 100f * 140f).toInt().coerceIn(0, 255)
            c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        }
        return cur
    }

    // ---------------------------------------------------------------- teks & stiker
    private val layCache = object : LinkedHashMap<String, StaticLayout>(48, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, StaticLayout>?) = size > 48
    }

    class TLay(val lay: StaticLayout, val w: Float, val h: Float, val padX: Float, val padY: Float)

    fun fontOf(f: Int): Typeface = when (f) {
        0 -> tf(R.font.poppins_medium)
        1 -> tf(R.font.poppins_bold)
        2 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        3 -> tf(R.font.poppins_semibold)
        else -> tf(R.font.poppins_bold)
    }

    fun textLay(o: OvSnap, W: Int, H: Int): TLay {
        val size = ref(W, H) * .075f * o.sc / 100f
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.typeface = fontOf(o.font); tp.textSize = max(4f, size)
        val txt = o.text.ifEmpty { " " }
        val maxW = (W * .92f).toInt().coerceAtLeast(50)
        val key = o.font.toString() + "|" + size.toInt() + "|" + maxW + "|" + txt
        val lay = synchronized(layCache) {
            layCache.getOrPut(key) {
                val w0 = Layout.getDesiredWidth(txt, tp).toInt() + 2
                StaticLayout.Builder.obtain(txt, 0, txt.length, tp, min(maxW, max(10, w0))).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
            }
        }
        var w = 0f
        for (i in 0 until lay.lineCount) w = max(w, lay.getLineWidth(i))
        val px = if (o.font == 3) size * .28f else size * .08f
        val py = if (o.font == 3) size * .12f else size * .04f
        return TLay(lay, w + 2 * px, lay.height + 2 * py, px, py)
    }

    /** Ukuran (lebar, tinggi) objek dalam piksel kanvas. */
    fun ovSize(o: OvSnap, W: Int, H: Int): FloatArray {
        val r = ref(W, H)
        return when (o.kind) {
            0 -> { val t = textLay(o, W, H); floatArrayOf(t.w, t.h) }
            1 -> { val w = r * .30f * o.sc / 100f; floatArrayOf(w, w * .62f) }
            2 -> { val w = r * .16f * o.sc / 100f; floatArrayOf(w, w) }
            else -> {
                val b = o.bmp
                val w = r * .34f * o.sc / 100f
                val ar = if (b != null && b.width > 0) b.height.toFloat() / b.width else 1f
                floatArrayOf(w, w * ar)
            }
        }
    }

    /** Siluet burung camar terbang (sayap membentang), lebar w x tinggi h. */
    private fun birdPath(w: Float, h: Float): Path {
        val sx = w / 100f
        val sy = h / 62f
        fun X(v: Float): Float = v * sx
        fun Y(v: Float): Float = v * sy
        val p = Path()
        p.moveTo(X(0f), Y(30f))
        p.cubicTo(X(14f), Y(6f), X(34f), Y(2f), X(50f), Y(26f))
        p.cubicTo(X(66f), Y(2f), X(86f), Y(6f), X(100f), Y(30f))
        p.cubicTo(X(86f), Y(20f), X(70f), Y(22f), X(58f), Y(36f))
        p.cubicTo(X(56f), Y(46f), X(54f), Y(54f), X(50f), Y(62f))
        p.cubicTo(X(46f), Y(54f), X(44f), Y(46f), X(42f), Y(36f))
        p.cubicTo(X(30f), Y(22f), X(14f), Y(20f), X(0f), Y(30f))
        p.close()
        return p
    }

    private fun drawSparkle(c: Canvas, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = size / 2f
        p.shader = RadialGradient(0f, 0f, r * 1.25f, intArrayOf(0x99FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, r * 1.25f, p); p.shader = null
        p.color = Color.WHITE
        val s = Path()
        s.moveTo(0f, -r); s.quadTo(r * .08f, -r * .08f, r, 0f); s.quadTo(r * .08f, r * .08f, 0f, r)
        s.quadTo(-r * .08f, r * .08f, -r, 0f); s.quadTo(-r * .08f, -r * .08f, 0f, -r); s.close()
        c.drawPath(s, p)
    }

    fun drawOv(c: Canvas, o: OvSnap, W: Int, H: Int) {
        val sz = ovSize(o, W, H)
        c.save()
        c.translate(o.x * W, o.y * H)
        c.rotate(o.rt)
        when (o.kind) {
            0 -> {
                val t = textLay(o, W, H)
                val tp = t.lay.paint
                c.translate(-t.w / 2f, -t.h / 2f)
                when (o.font) {
                    3 -> {
                        val bg = Paint(Paint.ANTI_ALIAS_FLAG); bg.color = o.color
                        c.drawRoundRect(RectF(0f, 0f, t.w, t.h), t.h * .22f, t.h * .22f, bg)
                        tp.style = Paint.Style.FILL
                        tp.color = if (ColorUtils.calculateLuminance(o.color) > .55) 0xFF111111.toInt() else Color.WHITE
                    }
                    4 -> { tp.style = Paint.Style.STROKE; tp.strokeWidth = max(1.5f, tp.textSize * .06f); tp.strokeJoin = Paint.Join.ROUND; tp.color = o.color }
                    else -> { tp.style = Paint.Style.FILL; tp.color = o.color; tp.setShadowLayer(tp.textSize * .08f, 0f, tp.textSize * .03f, 0x55000000) }
                }
                c.translate(t.padX, t.padY)
                t.lay.draw(c)
                tp.clearShadowLayer(); tp.style = Paint.Style.FILL
            }
            1 -> {
                if (o.flip) c.scale(-1f, 1f)
                c.translate(-sz[0] / 2f, -sz[1] / 2f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = 0xFF0B0B0B.toInt()
                c.drawPath(birdPath(sz[0], sz[1]), p)
            }
            2 -> drawSparkle(c, sz[0])
            else -> {
                val b = o.bmp
                if (b != null) {
                    if (o.flip) c.scale(-1f, 1f)
                    c.drawBitmap(b, null, RectF(-sz[0] / 2f, -sz[1] / 2f, sz[0] / 2f, sz[1] / 2f), paint())
                }
            }
        }
        c.restore()
    }

    fun drawMark(c: Canvas, W: Int, H: Int) {
        val r = ref(W, H)
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG); tp.typeface = tf(R.font.poppins_semibold); tp.textSize = r * .026f; tp.color = 0xE6FFFFFF.toInt()
        val txt = "Dreaming Music"
        val tw = tp.measureText(txt)
        val ic = r * .026f
        val total = ic * 1.4f + r * .012f + tw
        val x0 = W / 2f - total / 2f
        val cy = H - r * .045f
        val p = Paint(Paint.ANTI_ALIAS_FLAG); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, ic * .16f); p.color = 0xE6FFFFFF.toInt()
        c.drawCircle(x0 + ic * .7f, cy, ic * .55f, p)
        p.style = Paint.Style.FILL; c.drawCircle(x0 + ic * .7f, cy, ic * .17f, p)
        c.drawText(txt, x0 + ic * 1.4f + r * .012f, cy + tp.textSize * .35f, tp)
    }

    fun overlay(c: Canvas, items: List<OvSnap>, W: Int, H: Int) {
        for (o in items) drawOv(c, o, W, H)
        drawMark(c, W, H)
    }

    /** Poster utuh siap simpan. */
    fun full(s: PSnap, items: List<OvSnap>): Bitmap? {
        val f = fmtOf(s.d)
        val b = base(s, f.w, f.h) ?: return null
        overlay(Canvas(b), items, f.w, f.h)
        return b
    }
}
