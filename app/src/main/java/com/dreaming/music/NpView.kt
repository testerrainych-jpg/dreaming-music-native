package com.dreaming.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.view.WindowManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

// =====================================================================================================
//  Tampilan pemutar: layout (Tegak / Klasik / Kartu Kaca), latar kabut, kata di sampul,
//  foto sendiri + efek kedalaman (orang dipisah dari latar) + Gerak 3D (giroskop).
// =====================================================================================================

/** Foto sendiri untuk latar kartu: berkas per akun, dimuat sekali, plus hasil pemisahan orang. */
object NpPhoto {
    var photo by mutableStateOf<ImageBitmap?>(null)
    var soft by mutableStateOf<ImageBitmap?>(null)
    var fg by mutableStateOf<ImageBitmap?>(null)
    var fill by mutableStateOf<ImageBitmap?>(null)
    /** kotak orang dalam pecahan gambar: x0, y0, x1, y1 */
    var box by mutableStateOf<FloatArray?>(null)
    /** -1 = diam, 0..100 = sedang memisahkan orang */
    var prog by mutableIntStateOf(-1)
    var note by mutableStateOf("")
    private var loadedFor = "\u0000"
    private var job: Job? = null

    fun file(n: String) = File(Dm.userDir(), n)
    val has: Boolean get() = photo != null

    /** Versi sangat kecil (dipakai diperbesar = efek buram/kabut). */
    fun softOf(img: ImageBitmap, side: Int = 40): ImageBitmap {
        var b = img.asAndroidBitmap()
        if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
        var w = b.width; var h = b.height
        var cur = b
        while (maxOf(w, h) > side * 2) {
            w = maxOf(2, w / 2); h = maxOf(2, h / 2)
            cur = Bitmap.createScaledBitmap(cur, w, h, true)
        }
        val k = side.toFloat() / maxOf(cur.width, cur.height)
        val out = if (k < 1f) Bitmap.createScaledBitmap(cur, maxOf(2, (cur.width * k).toInt()), maxOf(2, (cur.height * k).toInt()), true) else cur
        return out.asImageBitmap()
    }

    fun load(force: Boolean = false) {
        val u = Dm.sess
        if (!force && loadedFor == u) return
        loadedFor = u
        val dir = Dm.userDir()
        AppScope.launch(Dispatchers.Default) {
            val ph = Imgs.decodeFile(File(dir, "npphoto.jpg"), 1600)
            val fgI = if (ph != null) Imgs.decodeFile(File(dir, "npfg.png"), 1600) else null
            val fl = if (fgI != null) Imgs.decodeFile(File(dir, "npfill.jpg"), 1600) else null
            val bx = try { File(dir, "npbox.txt").readText().trim().split(" ").map { it.toFloat() }.toFloatArray().takeIf { it.size == 4 } } catch (e: Throwable) { null }
            val sf = ph?.let { softOf(it, 40) }
            withContext(Dispatchers.Main.immediate) {
                if (Dm.sess == u) { photo = ph; soft = sf; fg = if (fl != null) fgI else null; fill = fl; box = if (fl != null) bx else null }
            }
        }
    }

    private fun exifRotate(ctx: Context, u: Uri, b: Bitmap): Bitmap {
        val o = try { ctx.contentResolver.openInputStream(u)?.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) } ?: 1 } catch (e: Throwable) { 1 }
        val m = Matrix()
        when (o) {
            3 -> m.postRotate(180f); 6 -> m.postRotate(90f); 8 -> m.postRotate(270f)
            2 -> m.postScale(-1f, 1f); 4 -> m.postScale(1f, -1f)
            5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }; 7 -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return b
        }
        return try { Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true) } catch (e: Throwable) { b }
    }

    fun pick() {
        Pick.image { l ->
            val u = l.firstOrNull() ?: return@image
            setPhoto(u)
        }
    }

    private fun setPhoto(u: Uri) {
        job?.cancel()
        prog = -1; note = ""
        val dir = Dm.userDir(); val user = Dm.sess
        AppScope.launch(Dispatchers.Default) {
            val raw = Imgs.decodeUri(Dm.app, u, 1600)
            if (raw == null) { withContext(Dispatchers.Main.immediate) { Ov.toast("Gagal membuka gambar") }; return@launch }
            val bm = Imgs.scaleMax(exifRotate(Dm.app, u, raw), 1600)
            Imgs.saveJpeg(bm, File(dir, "npphoto.jpg"), 93)
            for (n in listOf("npfg.png", "npfill.jpg", "npbox.txt")) File(dir, n).delete()
            val ib = bm.asImageBitmap()
            val sf = softOf(ib, 40)
            withContext(Dispatchers.Main.immediate) {
                if (Dm.sess != user) return@withContext
                fg = null; fill = null; box = null
                photo = ib; soft = sf
                Dm.npCardBg = 1; Dm.saveSettings()
                if (Dm.npDepth) startDepth()
            }
        }
    }

    fun clear() {
        job?.cancel(); prog = -1; note = ""
        for (n in listOf("npphoto.jpg", "npfg.png", "npfill.jpg", "npbox.txt")) file(n).delete()
        photo = null; soft = null; fg = null; fill = null; box = null
        Dm.npCardBg = 0; Dm.saveSettings()
    }

    /** Pisahkan orang dari latar di perangkat; kemajuan tampil di sheet, bisa dilewati. */
    fun startDepth() {
        val ph = photo ?: return
        if (prog >= 0) return
        job?.cancel()
        prog = 0; note = ""
        val dir = Dm.userDir(); val user = Dm.sess
        job = AppScope.launch(Dispatchers.Default) {
            try {
                var src = ph.asAndroidBitmap()
                if (src.config == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false)
                val self = kotlin.coroutines.coroutineContext[Job]!!
                val r = NpDepth.run(src) { p -> if (self.isActive) prog = p.coerceIn(0, 99) }
                if (r == null) {
                    withContext(Dispatchers.Main.immediate) { note = "Pemisahan orang belum tersedia di perangkat ini. Foto dipakai utuh sebagai latar." }
                } else {
                    Imgs.savePng(r.fg, File(dir, "npfg.png"))
                    Imgs.saveJpeg(r.fill, File(dir, "npfill.jpg"), 93)
                    File(dir, "npbox.txt").writeText(r.box.joinToString(" "))
                    prog = 100
                    withContext(Dispatchers.Main.immediate) {
                        if (Dm.sess == user) { fg = r.fg.asImageBitmap(); fill = r.fill.asImageBitmap(); box = r.box }
                    }
                }
            } catch (e: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) { note = "Efek kedalaman dilewati. Foto dipakai utuh sebagai latar." }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main.immediate) { note = "Gagal memisahkan orang. Foto dipakai utuh sebagai latar." }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) { prog = -1 }
            }
        }
    }

    fun skip() {
        job?.cancel()
        prog = -1
        note = "Efek kedalaman dilewati. Foto dipakai utuh sebagai latar."
    }

    fun dropDepth() {
        job?.cancel(); prog = -1
        for (n in listOf("npfg.png", "npfill.jpg", "npbox.txt")) file(n).delete()
        fg = null; fill = null; box = null; note = ""
    }

    /** Hasil penilaian: [ok] orang dipakai terpisah, [cx]/[cy] pusat jendela foto (pecahan), [msg] catatan untuk sheet. */
    class View(val ok: Boolean, val cx: Float, val cy: Float, val msg: String)

    /** Apakah orang hasil pisah layak dipakai pada layar beraspek [ar] (lebar/tinggi)? */
    fun view(ar: Float): View {
        val p = photo ?: return View(false, .5f, .5f, "")
        val b = box
        if (fg == null || fill == null || b == null) return View(false, .5f, .5f, "")
        val ia = p.width.toFloat() / p.height
        val vw = if (ia > ar) ar / ia else 1f        // pecahan lebar gambar yang tampak (cover)
        val vh = if (ia > ar) 1f else ia / ar        // pecahan tinggi gambar yang tampak
        val bcx = (b[0] + b[2]) / 2f
        val cx = bcx.coerceIn(vw / 2f, 1f - vw / 2f)
        val cy = ((b[1] + minOf(b[3], b[1] + vh)) / 2f).coerceIn(vh / 2f, 1f - vh / 2f)
        val relW = (b[2] - b[0]) / vw
        val inside = b[0] >= cx - vw / 2f - .004f && b[2] <= cx + vw / 2f + .004f
        val off = kotlin.math.abs(bcx - cx) / vw
        return if (relW > .66f || !inside || off > .26f) View(false, .5f, .5f, "Orang di foto terlalu lebar atau terlalu ke pinggir untuk layar ini, foto dipakai utuh sebagai latar.")
        else View(true, cx, cy, "Orang di foto sudah dipisahkan.")
    }

    /** Hanya uji: tempel karakter d0 (alpha = kebenaran dasar) di atas latar d5, jalankan pemisah SUNGGUHAN, catat IoU di logcat. */
    fun dbgDepth() {
        val opt = android.graphics.BitmapFactory.Options().apply { inScaled = false }
        val gt = android.graphics.BitmapFactory.decodeResource(Dm.app.resources, R.drawable.d0, opt)
        val bgR = android.graphics.BitmapFactory.decodeResource(Dm.app.resources, R.drawable.d5, opt)
        val w = gt.width; val h = gt.height
        val comp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(comp)
        val sc = maxOf(w.toFloat() / bgR.width, h.toFloat() / bgR.height)
        c.save(); c.translate((w - bgR.width * sc) / 2f, (h - bgR.height * sc) / 2f); c.scale(sc, sc); c.drawBitmap(bgR, 0f, 0f, null); c.restore()
        c.drawBitmap(gt, 0f, 0f, null)
        loadedFor = Dm.sess
        val ib = comp.asImageBitmap()
        photo = ib; soft = softOf(ib, 40); fg = null; fill = null; box = null
        prog = 0
        job = AppScope.launch(Dispatchers.Default) {
            try {
                val t0 = System.nanoTime()
                val r = NpDepth.run(comp) { p -> prog = p.coerceIn(0, 99) }
                val dt = (System.nanoTime() - t0) / 1e9
                if (r == null) { android.util.Log.i("DEPTHTEST", "model tidak tersedia"); return@launch }
                val a = r.alpha!!
                val gp = IntArray(w * h); gt.getPixels(gp, 0, w, 0, 0, w, h)
                var inter = 0L; var uni = 0L; var mae = 0.0
                for (i in 0 until w * h) {
                    val g = (gp[i] ushr 24) / 255f
                    val gi = g > .5f; val ai = a[i] > .5f
                    if (gi && ai) inter++
                    if (gi || ai) uni++
                    mae += kotlin.math.abs(g - a[i])
                }
                android.util.Log.i("DEPTHTEST", "IoU=${"%.4f".format(inter.toDouble() / uni)} MAE=${"%.4f".format(mae / (w * h))} waktu=${"%.1f".format(dt)}s kotak=${r.box.joinToString(",") { "%.3f".format(it) }} ukuran=${w}x$h")
                withContext(Dispatchers.Main.immediate) { fg = r.fg.asImageBitmap(); fill = r.fill.asImageBitmap(); box = r.box }
            } catch (e: Throwable) {
                android.util.Log.e("DEPTHTEST", "gagal: $e", e)
            } finally { prog = -1 }
        }
    }

    /** Hanya uji: foto sintetis + orang terpisah, tanpa berkas. */
    fun dbgFake() {
        val W = 900; val H = 1200
        fun mk() = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val bg = mk(); val c = android.graphics.Canvas(bg)
        val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        pt.shader = android.graphics.LinearGradient(0f, 0f, 0f, H * .75f, intArrayOf(0xFF1B2A6B.toInt(), 0xFFE0567A.toInt(), 0xFFFFB86B.toInt()), floatArrayOf(0f, .6f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), pt); pt.shader = null
        pt.color = 0xFFFFE9A8.toInt(); c.drawCircle(W * .75f, H * .5f, 110f, pt)
        pt.color = 0xFFFFFFFF.toInt()
        for (i in 0 until 40) c.drawCircle((i * 197 % W).toFloat(), (i * 89 % (H / 3)).toFloat(), 3f, pt)
        pt.color = 0xFF2B1B4A.toInt(); c.drawCircle(W * .1f, H * 1.05f, 520f, pt); c.drawCircle(W * .95f, H * 1.1f, 560f, pt)
        pt.color = 0xFF14102A.toInt()
        for (i in 0 until 9) c.drawRect(60f + i * 95f, H * .86f - (i % 3) * 40f, 100f + i * 95f, H.toFloat(), pt)
        val fgB = mk(); val fc = android.graphics.Canvas(fgB)
        pt.color = 0xFFF4A6C8.toInt(); fc.drawRoundRect(W * .34f, H * .46f, W * .66f, H * 1.05f, 70f, 70f, pt)
        pt.color = 0xFFFFE0CC.toInt(); fc.drawCircle(W * .5f, H * .37f, 92f, pt)
        pt.color = 0xFF3A1F2B.toInt(); fc.drawCircle(W * .5f, H * .335f, 98f, pt); fc.drawRect(W * .5f - 98f, H * .335f, W * .5f + 98f, H * .36f, pt)
        pt.color = 0xFFFFE0CC.toInt(); fc.drawCircle(W * .5f, H * .385f, 78f, pt)
        val ph = bg.copy(Bitmap.Config.ARGB_8888, true); android.graphics.Canvas(ph).drawBitmap(fgB, 0f, 0f, null)
        loadedFor = Dm.sess
        val ib = ph.asImageBitmap()
        photo = ib; soft = softOf(ib, 40); fg = fgB.asImageBitmap(); fill = bg.asImageBitmap(); box = floatArrayOf(.34f, .25f, .66f, 1f)
    }
}

/** Gerak 3D: kemiringan HP (giroskop/vektor rotasi) -> tx, ty dalam -1..1, otomatis memusat perlahan. */
object NpTilt {
    var tx by mutableFloatStateOf(0f)
    var ty by mutableFloatStateOf(0f)
    /** hanya uji: nilai tetap (tx, ty) */
    @JvmField var fixed: FloatArray? = null
    private var sm: SensorManager? = null
    private var lis: SensorEventListener? = null
    private var ref: FloatArray? = null
    private var cx = 0f
    private var cy = 0f
    private var rot = 0
    private var rotAt = 0L
    private val r1 = FloatArray(9)
    private val r2 = FloatArray(9)
    private const val MAXA = .14f

    val active: Boolean get() = lis != null

    fun start() {
        if (lis != null) return
        val m = Dm.app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val s = m.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return
        ref = null; cx = 0f; cy = 0f
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { onRot(e.values) }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        lis = l; sm = m
        m.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        lis?.let { sm?.unregisterListener(it) }
        lis = null; sm = null; ref = null
        tx = 0f; ty = 0f
    }

    @Suppress("DEPRECATION")
    private fun onRot(v: FloatArray) {
        val now = System.currentTimeMillis()
        if (now - rotAt > 600) {
            rotAt = now
            val old = rot
            rot = try { (Dm.app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation } catch (e: Throwable) { 0 }
            if (rot != old) ref = null
        }
        SensorManager.getRotationMatrixFromVector(r1, v)
        when (rot) {
            1 -> SensorManager.remapCoordinateSystem(r1, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, r2)
            2 -> SensorManager.remapCoordinateSystem(r1, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, r2)
            3 -> SensorManager.remapCoordinateSystem(r1, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, r2)
            else -> System.arraycopy(r1, 0, r2, 0, 9)
        }
        val rf = ref ?: r2.copyOf().also { ref = it }
        // M = rf^T * r2 ; sudut kecil: rotasi sekitar sumbu x = M[2][1], sekitar sumbu y = M[0][2]
        var wx = 0f; var wy = 0f
        for (k in 0 until 3) { wx += rf[k * 3 + 2] * r2[k * 3 + 1]; wy += rf[k * 3 + 0] * r2[k * 3 + 2] }
        cx += (wy - cx) * .004f; cy += (wx - cy) * .004f
        val nx = ((wy - cx) / MAXA).coerceIn(-1f, 1f)
        val ny = ((wx - cy) / MAXA).coerceIn(-1f, 1f)
        tx += (nx - tx) * .25f; ty += (ny - ty) * .25f
    }
}

// ---------- gambar berlapis ----------

/** Satu set lapisan latar: foto (atau sampul buram), versi buram untuk kaca, dan (opsional) orang di depan. */
class NpArt(val img: ImageBitmap, val fill: ImageBitmap?, val fg: ImageBitmap?, val soft: ImageBitmap, val cx: Float, val cy: Float)

private const val KBX = .022f
private const val KBY = .022f
private const val KFX = .0075f
private const val KFY = .0045f

/** layer: 0 = latar, 1 = orang (depan), 2 = latar buram (dasar kaca). Foto memenuhi kanvas dengan zoom; hanya bergeser <= batas aman. */
fun DrawScope.drawNpArt(a: NpArt, zoom: Float, tx: Float, ty: Float, layer: Int) {
    val src = when (layer) { 0 -> a.fill ?: a.img; 1 -> a.fg; else -> a.soft } ?: return
    val w = size.width; val h = size.height
    val iw = src.width.toFloat(); val ih = src.height.toFloat()
    val s = maxOf(w / iw, h / ih) * zoom
    val k = if (a.fg == null) .65f else 1f
    val ox: Float; val oy: Float
    if (layer == 1) { ox = tx * KFX * w; oy = ty * KFY * h } else { ox = -tx * KBX * w * k; oy = -ty * KBY * h * k }
    val padX = .025f * w; val padY = .025f * h
    val baseL = (w / 2f - a.cx * iw * s).coerceIn(w - iw * s + padX, -padX)
    val baseT = (h / 2f - a.cy * ih * s).coerceIn(h - ih * s + padY, -padY)
    val l = (baseL + ox).coerceIn(w - iw * s, 0f)
    val t = (baseT + oy).coerceIn(h - ih * s, 0f)
    withTransform({ translate(l, t); scale(s, s, pivot = Offset.Zero) }) { drawImage(src, filterQuality = FilterQuality.Medium) }
}

/** Kuas & jalur kartu kaca: dibuat sekali per ukuran kartu (bukan tiap bingkai) agar gerak 3D tetap ringan. */
class NpGlassGeo(val r: Rect, rad: Float, fade: Float, full: Boolean) {
    val path = Path().apply { addRoundRect(RoundRect(r, CornerRadius(rad, rad))) }
    /** area tempat orang disembunyikan: potret = seluruh lebar di bawah tepi atas kartu; lanskap = hanya kartu */
    val maskPath = if (full) Path().apply { addRect(Rect(-20000f, r.top, 20000f, 40000f)) } else path
    val hi = Brush.verticalGradient(listOf(Color.White.copy(alpha = .20f), Color.Transparent), startY = r.top, endY = r.top + r.height * .55f)
    /** penghapus orang di dalam kartu: orang tampil tajam di atas kartu, memudar ke kaca buram di dalamnya */
    val mask = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = r.top + fade * .15f, endY = r.top + fade)
    val rimB = Brush.linearGradient(listOf(Color.White.copy(alpha = .75f), Color.White.copy(alpha = .10f), Color.White.copy(alpha = .38f)), start = r.topLeft, end = r.bottomRight)
}

/** Kartu kaca: dasar = latar buram sejajar dengan latar, + peredam gelap + kilau atas + garis tepi terang. */
fun DrawScope.drawNpGlass(a: NpArt, zoom: Float, tx: Float, ty: Float, gg: NpGlassGeo, dark: Float, rim: Float, flat: Color? = null) {
    val r = gg.r
    clipPath(gg.path) {
        if (flat != null) drawRect(flat, r.topLeft, r.size) else drawNpArt(a, zoom, tx, ty, 2)
        drawRect(Color.Black.copy(alpha = dark), r.topLeft, r.size)
        drawRect(Color.White.copy(alpha = .09f), r.topLeft, r.size)
        drawRect(gg.hi, r.topLeft, r.size)
    }
    drawPath(gg.path, gg.rimB, style = Stroke(rim))
}

// ---------- kata di sampul ----------
@Composable
internal fun NpCoverLyric(t: Track, mode: Int, modifier: Modifier) {
    if (mode == 0) return
    LaunchedEffect(t.id) { Lyr.track(t) }
    val L = Lyr.get(t)
    val sync = remember(L) { L.filter { it.t >= 0 && it.s.isNotBlank() } }
    if (sync.isEmpty()) return
    val idx by remember(sync) {
        androidx.compose.runtime.derivedStateOf {
            val pos = Player.pos
            var k = -1
            for (i in sync.indices) { if (sync[i].t <= pos + 120) k = i else break }
            k
        }
    }
    val sh = remember { Shadow(Color(0xB0000000), Offset(0f, 2f), 10f) }
    Crossfade(idx, animationSpec = tween(260), modifier = modifier.fillMaxWidth().padding(horizontal = 26.dp), label = "cly") { i ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (i >= 0) {
                T(sync[i].s, 21f, color = Color.White, weight = 700, lh = 26f, align = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, shadow = sh)
                if (mode == 2 && i + 1 < sync.size) T(sync[i + 1].s, 15f, color = Color.White, alpha = .62f, weight = 600, lh = 19f, align = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, shadow = sh)
            }
        }
    }
}

// ---------- kepala pemutar (dipakai semua layout) ----------
@Composable
internal fun NpHeader(modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 8.dp, end = 8.dp, top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        KnIb("down", { closeNowPlaying() }, box = 44f, ic = 14f, sw = 2.4f, tint = Color.White)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            T("Sedang diputar", 12f, color = Color.White, alpha = .75f, align = TextAlign.Center)
            T(Player.from.ifEmpty { "Pustaka" }, 15f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, align = TextAlign.Center)
        }
        KnIb("sliders", { npViewSheet() }, box = 44f, ic = 18f, sw = 2.2f, tint = Color.White)
        KnIb("cast", { outputSheet() }, box = 44f, ic = 18f, sw = 2.2f, tint = Color.White)
    }
}

// ---------- blok kontrol bawah (seek, kualitas, tombol, volume, panel) ----------
@Composable
internal fun NpCtrlBlock(t: Track, compact: Boolean, compactW: Boolean, accent: Color, gf: () -> Float, panel: Boolean = true) {
    NpSeek(compact, Modifier.stage(gf, .38f, .72f, 18f))
    NpQuality(t, compact, Modifier.stage(gf, .42f, .76f, 18f))
    NpControls(t, compact, compactW, accent, Modifier.stage(gf, .44f, .80f, 22f))
    Row(
        Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 2.dp).stage(gf, .48f, .84f, 22f).graphicsLayer { alpha = .9f },
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        KIc(if (Player.vol <= 0f) "vol0" else "vol1", 20f, Color.White)
        KnSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, Modifier.weight(1f))
        KIc("vol", 20f, Color.White)
    }
    if (panel) NpPanel(t, compact, compactW, Modifier.stage(gf, .52f, .90f, 26f))
}

@Composable
private fun CoverBox(big: ImageBitmap?, modifier: Modifier, radius: Float) {
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Color.White.copy(alpha = .1f))) {
        Canvas(Modifier.fillMaxSize()) { if (big != null) drawCover(big, 0f, 0f, size.width, size.height) else drawDefaultCover() }
    }
}

/**
 * Layout selain Tegak. [kind] 1 = Klasik, 2 = Kartu Kaca. Dipasang di dalam wadah pemutar (menggantikan sampul + kolom Tegak).
 */
@Composable
internal fun NpAlt(t: Track, big: ImageBitmap?, k1: Color, k2: Color, accent: Color, g: () -> Float, kind: Int, wDp: Float, hDp: Float) {
    val pal = LocalPal.current
    val land = wDp > hDp
    val compact = hDp <= 640f
    val compactW = minOf(wDp, 520f) <= 350f
    val colMax = if (land) 2000.dp else 520.dp
    val softCover = remember(big) { (big ?: defaultCoverImage(64)).let { NpPhoto.softOf(it, 36) } }
    LaunchedEffect(Unit) { NpPhoto.load() }
    val photoOn = kind == 2 && Dm.npCardBg == 1 && NpPhoto.photo != null
    val vw = NpPhoto.view(wDp / hDp)
    val art: NpArt = remember(photoOn, NpPhoto.photo, NpPhoto.fg, NpPhoto.fill, NpPhoto.soft, softCover, vw.ok, vw.cx, vw.cy) {
        val p = NpPhoto.photo; val sf = NpPhoto.soft
        if (photoOn && p != null && sf != null) NpArt(p, if (vw.ok) NpPhoto.fill else null, if (vw.ok) NpPhoto.fg else null, sf, if (vw.ok) vw.cx else .5f, if (vw.ok) vw.cy else .5f)
        else NpArt(softCover, null, null, softCover, .5f, .5f)
    }
    val want3d = Dm.np3d && photoOn
    LaunchedEffect(want3d) {
        if (!want3d) { NpTilt.stop(); return@LaunchedEffect }
        try { androidx.compose.runtime.snapshotFlow { Np.liveState.value }.collect { if (it) NpTilt.start() else NpTilt.stop() } }
        finally { NpTilt.stop() }
    }
    val shade = remember { Brush.verticalGradient(0f to Color.Black.copy(alpha = .40f), .28f to Color.Black.copy(alpha = .04f), .55f to Color.Black.copy(alpha = .08f), 1f to Color.Black.copy(alpha = .58f)) }
    val fog = remember(k1, k2) { Brush.verticalGradient(0f to k1.copy(alpha = .30f), 1f to k2.copy(alpha = .78f)) }
    val flat = remember(k1, k2) { mixC(k1, k2, .45f) }
    val sideScrim = remember { Brush.horizontalGradient(0f to Color.Transparent, .5f to Color.Transparent, 1f to Color.Black.copy(alpha = .62f)) }
    val plain = Dm.npBg == 1 && !photoOn
    val cardR = remember { mutableStateOf<Rect?>(null) }
    val rootC = remember { arrayOfNulls<LayoutCoordinates>(2) }
    fun upd() {
        val rc = rootC[0]; val cc = rootC[1]
        if (rc != null && cc != null && rc.isAttached && cc.isAttached) {
            val r = Rect(rc.localPositionOf(cc, Offset.Zero), Size(cc.size.width.toFloat(), cc.size.height.toFloat()))
            if (cardR.value != r) cardR.value = r
        }
    }
    val dn = androidx.compose.ui.platform.LocalDensity.current.density
    val rim = 1.4f * dn
    val zoom = if (photoOn) 1.08f else 1.12f
    val cardMod = Modifier.onGloballyPositioned { rootC[1] = it; upd() }
    val gg = remember(cardR.value, land, dn) { cardR.value?.let { NpGlassGeo(it, (if (land) 34f else 38f) * dn, 30f * dn, !land) } }
    Box(Modifier.fillMaxSize().onGloballyPositioned { rootC[0] = it; upd() }) {
        // lapisan gambar
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = win(g(), 0f, .32f) }) {
            drawRect(pal.bg)
            val tx = NpTilt.fixed?.get(0) ?: NpTilt.tx; val ty = NpTilt.fixed?.get(1) ?: NpTilt.ty
            if (plain) drawRect(flat)
            else {
                drawNpArt(art, zoom, tx, ty, 0)
                drawRect(if (kind == 1) fog else shade)
            }
            if (kind == 2) {
                if (gg != null) drawNpGlass(art, zoom, tx, ty, gg, if (photoOn) .26f else .40f, rim, if (plain) flat else null)
                if (art.fg != null) {
                    drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint())
                    drawNpArt(art, zoom, tx, ty, 1)
                    if (gg != null) drawPath(gg.maskPath, gg.mask, blendMode = BlendMode.DstOut)
                    drawContext.canvas.restore()
                }
                if (land && photoOn) drawRect(sideScrim)
            }
        }
        if (land) {
            // ---------- lanskap ----------
            if (kind == 1) NpClassicL(t, big, compact, compactW, accent, g)
            else NpGlassL(t, big, photoOn, compact, compactW, accent, g, wDp, cardMod)
        } else {
            Box(Modifier.widthIn(max = colMax).fillMaxSize().align(Alignment.TopCenter)) {
                if (kind == 1) NpClassicP(t, big, compact, compactW, accent, g, wDp, hDp)
                else NpGlassP(t, big, photoOn, compact, compactW, accent, g, cardMod)
            }
        }
    }
}

@Composable
private fun NpClassicP(t: Track, big: ImageBitmap?, compact: Boolean, compactW: Boolean, accent: Color, g: () -> Float, wDp: Float, hDp: Float) {
    Column(Modifier.fillMaxSize()) {
        NpHeader(Modifier.stage(g, .28f, .60f, -10f))
        Box(Modifier.weight(1f).fillMaxWidth().stage(g, .34f, .68f, 12f), contentAlignment = Alignment.Center) {
            val side = minOf(wDp.coerceAtMost(520f) - 56f, hDp * .46f).coerceAtLeast(120f)
            Box(Modifier.size(side.dp), contentAlignment = Alignment.Center) {
                Crossfade(Np.ly, animationSpec = tween(300), label = "cl") { ly ->
                    if (ly && Np.liveState.value) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).background(Color.Black.copy(alpha = .22f))) { LyricsPane(t) }
                    else Box(Modifier.fillMaxSize().shadow(26.dp, RoundedCornerShape(26.dp), clip = false)) {
                        CoverBox(big, Modifier.fillMaxSize(), 26f)
                        NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp))
                    }
                }
            }
        }
        NpMeta(t, compact, compactW, accent, Modifier.stage(g, .34f, .68f, 16f))
        NpCtrlBlock(t, compact, compactW, accent, g)
    }
}

@Composable
private fun NpClassicL(t: Track, big: ImageBitmap?, compact: Boolean, compactW: Boolean, accent: Color, g: () -> Float) {
    Row(Modifier.fillMaxSize().padding(start = 18.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(.46f).fillMaxHeight().padding(vertical = 18.dp).stage(g, .30f, .66f, 8f), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxHeight(.86f).sq().shadow(24.dp, RoundedCornerShape(24.dp), clip = false)) {
                CoverBox(big, Modifier.fillMaxSize(), 24f)
                NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
            }
        }
        Column(Modifier.weight(.54f).fillMaxHeight().widthIn(max = 520.dp), verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                KnIb("sliders", { npViewSheet() }, box = 40f, ic = 17f, sw = 2.2f, tint = Color.White)
                KnIb("down", { closeNowPlaying() }, box = 40f, ic = 14f, sw = 2.4f, tint = Color.White)
            }
            NpMeta(t, true, compactW, accent, Modifier.stage(g, .34f, .68f, 16f))
            NpCtrlBlock(t, true, compactW, accent, g)
        }
    }
}

private fun Modifier.sq(): Modifier = this.aspectRatio(1f)

@Composable
private fun CardBody(t: Track, big: ImageBitmap?, withCover: Boolean, compact: Boolean, compactW: Boolean, accent: Color, g: () -> Float, modifier: Modifier) {
    Column(modifier.padding(top = 16.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).stage(g, .34f, .68f, 16f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (withCover) CoverBox(big, Modifier.size(56.dp), 14f)
            Column(Modifier.weight(1f)) {
                T(t.t, if (compact || compactW) 17f else 19f, color = Color.White, weight = 700, maxLines = if (withCover) 2 else 1, lh = 21f, overflow = TextOverflow.Ellipsis)
                T(t.a, 14f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            }
            KnIb("heart", { toggleFav(t) }, box = 38f, ic = 14f, tint = if (t.f) accent else Color.White, fill = t.f)
            KnIb("more", { trackMenuSheet(t) }, box = 38f, ic = 14f, sw = 3.4f, tint = Color.White)
        }
        NpCtrlBlock(t, compact, compactW, accent, g, panel = false)
    }
}

@Composable
private fun NpGlassP(t: Track, big: ImageBitmap?, photoOn: Boolean, compact: Boolean, compactW: Boolean, accent: Color, g: () -> Float, cardMod: Modifier) {
    Column(Modifier.fillMaxSize()) {
        NpHeader(Modifier.stage(g, .28f, .60f, -10f))
        Box(Modifier.weight(1f).fillMaxWidth().stage(g, .40f, .75f)) {
            if (Np.ly && Np.liveState.value) LyricsPane(t)
            else if (!photoOn) Box(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxHeight().sq().shadow(26.dp, RoundedCornerShape(28.dp), clip = false)) {
                    CoverBox(big, Modifier.fillMaxSize(), 28f)
                    NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                }
            }
        }
        Box(Modifier.padding(horizontal = 14.dp).then(cardMod)) { CardBody(t, big, photoOn, compact, compactW, accent, g, Modifier) }
        NpPanel(t, compact, compactW, Modifier.stage(g, .52f, .90f, 26f))
    }
}

@Composable
private fun NpGlassL(t: Track, big: ImageBitmap?, photoOn: Boolean, compact: Boolean, compactW: Boolean, accent: Color, g: () -> Float, wDp: Float, cardMod: Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    val cardW = (wDp * .36f).coerceIn(270f, 360f)
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.width((cardW + 28f).dp).fillMaxHeight().padding(start = 22.dp, end = 6.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().then(cardMod)) { CardBody(t, big, photoOn, true, compactW, accent, g, Modifier) }
            KnIb("down", { closeNowPlaying() }, box = 40f, ic = 14f, sw = 2.4f, tint = Color.White, modifier = Modifier.align(Alignment.TopStart).offset(x = (-12).dp, y = 6.dp))
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
            if (!photoOn) {
                Box(Modifier.fillMaxHeight(.72f).sq().stage(g, .30f, .66f, 8f).shadow(26.dp, RoundedCornerShape(28.dp), clip = false)) {
                    CoverBox(big, Modifier.fillMaxSize(), 28f)
                    NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                }
            }
        }
        Column(Modifier.width((wDp * .35f).dp).fillMaxHeight().padding(top = 12.dp, bottom = 10.dp, end = 10.dp).stage(g, .40f, .75f)) {
            Row(Modifier.fillMaxWidth().padding(end = 28.dp), horizontalArrangement = Arrangement.Center) {
                Row(Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = .28f)).padding(3.dp)) {
                    for ((i, lab) in listOf("Lirik", "Berikutnya").withIndex()) {
                        Box(Modifier.height(26.dp).clip(RoundedCornerShape(13.dp)).background(if (tab == i) Color.White else Color.Transparent).tap { tab = i }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            T(lab, 12.5f, color = if (tab == i) Color(0xFF111111) else Color.White, weight = 700, maxLines = 1)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) { if (Np.liveState.value) LyricsPane(t) } else NpNextList(t)
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                KnIb("moon", { sleepSheet() }, box = 40f, ic = 18f, sw = 2.2f, tint = Color.White)
                KnIb("cast", { outputSheet() }, box = 40f, ic = 18f, sw = 2.2f, tint = Color.White)
                KnIb("share", { shareSheet(t) }, box = 40f, ic = 18f, sw = 2.2f, tint = Color.White)
                KnIb("queue", { queueSheet() }, box = 40f, ic = 18f, sw = 2.2f, tint = Color.White)
                KnIb("sliders", { npViewSheet() }, box = 40f, ic = 18f, sw = 2.2f, tint = Color.White)
            }
        }
    }
}

@Composable
private fun NpNextList(cur: Track) {
    val ver = Player.qver
    val q = Player.q
    val ci = q.indexOf(Player.cur)
    val next = remember(ver, ci, Player.cur) { q.drop(ci + 1).mapNotNull { Lib.tr(it) }.take(10) }
    Column(Modifier.fillMaxSize().padding(top = 8.dp).verticalScroll(rememberScrollState())) {
        if (next.isEmpty()) T("Tidak ada lagu berikutnya.", 13f, color = Color.White, alpha = .7f, modifier = Modifier.padding(16.dp))
        for (n in next) {
            Row(Modifier.fillMaxWidth().tap { Player.play(n.id) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = .12f))) { TrackCover(n, 96, Modifier.fillMaxSize()) }
                Column(Modifier.weight(1f)) {
                    T(n.t, 13.5f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(n.a, 11.5f, color = Color.White, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// =====================================================================================================
//  Sheet "Tampilan pemutar"
// =====================================================================================================

private fun DrawScope.drawNpThumb(i: Int, on: Boolean, ink: Color, acc: Color) {
    val w = size.width; val h = size.height
    val r = 11.dp.toPx()
    drawRoundRect(ink.copy(alpha = .10f), cornerRadius = CornerRadius(r, r))
    drawRoundRect(if (on) ink else ink.copy(alpha = .30f), cornerRadius = CornerRadius(r, r), style = Stroke(if (on) 2.6.dp.toPx() else 1.2.dp.toPx()))
    val p = 7.dp.toPx()
    when (i) {
        0 -> {
            drawRoundRect(acc.copy(alpha = .55f), Offset(p, p), Size(w - 2 * p, w - 2 * p), CornerRadius(5.dp.toPx()))
            drawRoundRect(ink.copy(alpha = .75f), Offset(p, w + 1.dp.toPx()), Size((w - 2 * p) * .7f, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawRoundRect(ink.copy(alpha = .35f), Offset(p, h - 18.dp.toPx()), Size(w - 2 * p, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
            for (k in 0 until 3) drawCircle(ink.copy(alpha = if (k == 1) .9f else .45f), 2.2.dp.toPx(), Offset(w / 2 + (k - 1) * 9.dp.toPx(), h - 9.dp.toPx()))
        }
        1 -> {
            val s = h - 2 * p
            drawRoundRect(acc.copy(alpha = .55f), Offset(p, p), Size(s, s), CornerRadius(5.dp.toPx()))
            for (k in 0 until 3) drawRoundRect(ink.copy(alpha = if (k == 1) .85f else .4f), Offset(p + s + 8.dp.toPx(), p + 8.dp.toPx() + k * 9.dp.toPx()), Size((w - s - 2 * p - 8.dp.toPx()) * (if (k == 1) .9f else .65f), 3.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        else -> {
            val cw = w * .30f
            drawRoundRect(Color.White.copy(alpha = .55f), Offset(p, p), Size(cw, h - 2 * p), CornerRadius(6.dp.toPx()))
            drawRoundRect(acc.copy(alpha = .6f), Offset(p + 3.dp.toPx(), p + 3.dp.toPx()), Size(cw - 6.dp.toPx(), cw - 6.dp.toPx()), CornerRadius(3.dp.toPx()))
            for (k in 0 until 3) drawRoundRect(ink.copy(alpha = if (k == 1) .85f else .4f), Offset(p + cw + 10.dp.toPx(), p + 10.dp.toPx() + k * 9.dp.toPx()), Size((w - cw - 2 * p - 10.dp.toPx()) * (if (k == 1) .9f else .65f), 3.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
    }
}

@Composable
private fun NpLayoutOpt(i: Int, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val pal = LocalPal.current
    Column(modifier.tap(scale = .96f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.height(98.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(if (i == 0) 58.dp else 104.dp, if (i == 0) 96.dp else 62.dp)) { drawNpThumb(i, on, pal.tx, pal.p) }
        }
        T(label, 14f, weight = 600)
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (on) pal.tx else Color.Transparent).border(1.5.dp, pal.tx.copy(alpha = .45f), CircleShape), contentAlignment = Alignment.Center) {
            if (on) KIc("check", 14f, pal.wh, sw = 3.2f)
        }
    }
}

@Composable
private fun NpSwitchRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            T(title, 15f, weight = 600)
            T(sub, 12f, alpha = .65f, modifier = Modifier.padding(top = 1.dp))
        }
        MhSwitch(on, onChange)
    }
}

fun npViewSheet() {
    NpPhoto.load()
    KnSh.show("Tampilan pemutar", "npview") {
        val pal = LocalPal.current
        var open by remember { mutableStateOf(false) }
        fun save() { Dm.saveSettings() }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            for ((i, lab) in listOf("Tegak", "Klasik", "Kartu Kaca").withIndex())
                NpLayoutOpt(i, lab, Dm.npLayout == i, Modifier.weight(1f)) { Dm.npLayout = i; save() }
        }
        T(
            when (Dm.npLayout) { 0 -> "Sampul besar di atas, kontrol di bawah."; 1 -> "Sampul di tengah dengan latar kabut warna sampul."; else -> "Kartu kaca di atas latar sampul atau fotomu." },
            12f, alpha = .65f, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp)
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(pal.tx.copy(alpha = .12f)))
        KnLabel("Latar pemutar", Modifier.padding(top = 6.dp, bottom = 6.dp))
        Segmented(listOf("Kabut sampul", "Warna polos"), Dm.npBg, { Dm.npBg = it; save() }, modifier = Modifier.padding(horizontal = 4.dp))
        T(if (Dm.npBg == 0) "Warna sampul yang diburamkan." else "Satu warna nada sampul, tanpa gambar.", 12f, alpha = .65f, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp))
        // Kata di sampul
        Column(Modifier.fillMaxWidth().animateContentSize(tween(220))) {
            Row(
                Modifier.fillMaxWidth().tap { open = !open }.padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pal.tx.copy(alpha = .12f)), contentAlignment = Alignment.Center) { KIc("lyr", 20f, pal.tx.copy(alpha = .85f)) }
                Column(Modifier.weight(1f)) {
                    T("Kata di sampul", 15f, weight = 600)
                    T("Lirik tampil di bawah sampul.", 12f, alpha = .65f, modifier = Modifier.padding(top = 1.dp))
                }
                T(listOf("Mati", "Baris sekarang", "Dengan baris berikut")[Dm.npLyCover], 13f, alpha = .7f, maxLines = 1)
                KIc("chev", 15f, pal.tx.copy(alpha = .5f), sw = 2.6f, modifier = Modifier.graphicsLayer { rotationZ = if (open) 90f else 0f })
            }
            if (open) {
                val opts = listOf("Mati" to "Sampul tanpa kata.", "Baris sekarang" to "Baris yang sedang dinyanyikan.", "Dengan baris berikut" to "Baris sekarang dan baris sesudahnya.")
                for ((i, o) in opts.withIndex()) KnItemCk(o.first, o.second, Dm.npLyCover == i) { Dm.npLyCover = i; save(); open = false }
            }
        }
        if (Dm.npLayout == 2) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(pal.tx.copy(alpha = .12f)))
            KnLabel("Latar kartu", Modifier.padding(top = 6.dp, bottom = 6.dp))
            Segmented(listOf("Sampul", "Foto sendiri"), Dm.npCardBg, { v ->
                if (v == 1 && !NpPhoto.has) NpPhoto.pick() else { Dm.npCardBg = v; save() }
            }, modifier = Modifier.padding(horizontal = 4.dp))
            if (Dm.npCardBg == 1 && NpPhoto.has) {
                KnRw {
                    KnBtn("Ganti foto", { NpPhoto.pick() }, Modifier.weight(1f), ghost = true, icon = "image")
                    KnBtn("Hapus foto", { NpPhoto.clear() }, Modifier.weight(1f), ghost = true, icon = "rash")
                }
                NpSwitchRow("Efek kedalaman", "Orang di foto tampil di depan latar (dipisahkan otomatis di perangkat).", Dm.npDepth) { v ->
                    Dm.npDepth = v; save()
                    if (v) { if (NpPhoto.fg == null) NpPhoto.startDepth() } else NpPhoto.dropDepth()
                }
                val pr = NpPhoto.prog
                if (pr >= 0) {
                    Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("Memisahkan orang… $pr%", 12.5f, alpha = .8f, modifier = Modifier.weight(1f))
                            T("Lewati", 13f, color = pal.p, weight = 700, modifier = Modifier.tap { NpPhoto.skip() }.padding(8.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(pal.tx.copy(alpha = .15f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(pr / 100f).clip(CircleShape).background(pal.p))
                        }
                    }
                } else if (Dm.npDepth) {
                    val v = NpPhoto.view(androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp.toFloat() / it.screenHeightDp })
                    val msg = NpPhoto.note.ifEmpty { v.msg }
                    if (msg.isNotEmpty()) T(msg, 12f, alpha = .65f, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp))
                }
                NpSwitchRow("Gerak 3D", "Foto bergeser mengikuti kemiringan HP (giroskop).", Dm.np3d) { Dm.np3d = it; save() }
            }
        }
    }
}
