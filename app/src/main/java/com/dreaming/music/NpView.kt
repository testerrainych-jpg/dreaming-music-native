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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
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
import kotlinx.coroutines.delay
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
    var stage by mutableStateOf("Memisahkan orang")
    var note by mutableStateOf("")
    private var loadedFor = "\u0000"
    private var job: Job? = null

    fun file(n: String) = File(Dm.userDir(), n)
    val has: Boolean get() = photo != null

    /** latar di belakang orang: diburamkan halus (seperti Auvalys) supaya karakternya menonjol */
    private fun backOf(img: ImageBitmap): ImageBitmap = blurred(img, 640, 1)

    /**
     * Versi buram halus untuk latar/kaca. Dulu gambar hanya diperkecil (36-84 px) lalu diperbesar memenuhi layar sehingga tampak
     * kotak-kotak/"burik". Sekarang diperkecil ke ukuran sedang lalu diburamkan sungguhan (3x kotak ~ Gauss): saat diperbesar tetap mulus.
     * [side] = banyaknya detail yang tersisa (kecil = makin buram); side >= ukuran kerja = hanya diperkecil (tanpa buram).
     */
    fun softOf(img: ImageBitmap, side: Int = 40): ImageBitmap {
        val a = img.asAndroidBitmap()
        val out = maxOf(side, minOf(256, maxOf(a.width, a.height)))
        return blurred(img, out, if (side >= out) 0 else Math.round(out.toFloat() / side * .55f).coerceAtLeast(1))
    }

    /** Perkecil ke sisi terpanjang [out], lalu 3x buram kotak berjari-jari [r] (r = 0: hanya diperkecil). */
    private fun blurred(img: ImageBitmap, out: Int, r: Int): ImageBitmap {
        var b = img.asAndroidBitmap()
        if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
        var w = b.width; var h = b.height
        var cur = b
        // perkecil bertahap (dua kali lipat) agar tidak bergerigi
        while (maxOf(w, h) > out * 2) {
            w = maxOf(2, w / 2); h = maxOf(2, h / 2)
            cur = Bitmap.createScaledBitmap(cur, w, h, true)
        }
        val k = out.toFloat() / maxOf(cur.width, cur.height)
        val sm = Bitmap.createScaledBitmap(cur, maxOf(2, Math.round(cur.width * k)), maxOf(2, Math.round(cur.height * k)), true)
        if (r == 0) return sm.asImageBitmap()
        val sw = sm.width; val sh = sm.height
        var src = IntArray(sw * sh); sm.getPixels(src, 0, sw, 0, 0, sw, sh)
        var dst = IntArray(sw * sh)
        repeat(3) {
            boxPass(src, dst, sw, sh, r, true); boxPass(dst, src, sw, sh, r, false)
        }
        dst = src
        val res = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        res.setPixels(dst, 0, sw, 0, 0, sw, sh)
        return res.asImageBitmap()
    }

    /** Satu lintasan buram kotak (jendela geser), mendatar atau tegak; tepi dijepit. Warna penuh (buram = sampul/foto tanpa tembus). */
    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val step = if (horizontal) 1 else w
        val n = 2 * r + 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * w else line
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val c = src[base + i.coerceIn(0, len - 1) * step]
                sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (i in 0 until len) {
                dst[base + i * step] = (255 shl 24) or ((sr / n) shl 16) or ((sg / n) shl 8) or (sb / n)
                val add = src[base + minOf(len - 1, i + r + 1) * step]
                val sub = src[base + maxOf(0, i - r) * step]
                sr += ((add shr 16) and 255) - ((sub shr 16) and 255)
                sg += ((add shr 8) and 255) - ((sub shr 8) and 255)
                sb += (add and 255) - (sub and 255)
            }
        }
    }

    fun load(force: Boolean = false) {
        val u = Dm.sess
        if (!force && loadedFor == u) return
        loadedFor = u
        val dir = Dm.userDir()
        AppScope.launch(Dispatchers.Default) {
            val ph = Imgs.decodeFile(File(dir, "npphoto.jpg"), 1600)
            val fgI = if (ph != null) Imgs.decodeFile(File(dir, "npfg.png"), 1600) else null
            val fl = if (fgI != null) Imgs.decodeFile(File(dir, "npfill.jpg"), 1600)?.let { backOf(it) } else null
            val bx = try { File(dir, "npbox.txt").readText().trim().split(" ").map { it.toFloat() }.toFloatArray().takeIf { it.size == 4 } } catch (e: Throwable) { null }
            val sf = ph?.let { softOf(it, 40) }
            withContext(Dispatchers.Main.immediate) {
                if (Dm.sess == u) {
                    photo = ph; soft = sf; fg = if (fl != null) fgI else null; fill = fl; box = if (fl != null) bx else null
                    // foto sudah dipilih tapi karakternya belum terpisah (mis. dulu gagal atau aplikasi tertutup): coba lagi sendiri
                    if (ph != null && fg == null && Dm.npDepth && Dm.npCardBg == 1 && !File(dir, SKIP).exists()) startDepth(auto = true)
                }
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
            for (n in listOf("npfg.png", "npfill.jpg", "npbox.txt", TRY, SKIP)) File(dir, n).delete()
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
        for (n in listOf("npphoto.jpg", "npfg.png", "npfill.jpg", "npbox.txt", TRY, SKIP)) file(n).delete()
        photo = null; soft = null; fg = null; fill = null; box = null
        Dm.npCardBg = 0; Dm.saveSettings()
    }

    private const val TRY = "npseg.try"     // jumlah percobaan yang belum selesai (aplikasi tertutup di tengah jalan)
    private const val SKIP = "npseg.skip"   // pengguna menekan "Lewati"

    /** Pisahkan orang dari latar di perangkat; kemajuan tampil di sheet, bisa dilewati. */
    fun startDepth(auto: Boolean = false) {
        val ph = photo ?: return
        if (prog >= 0) return
        job?.cancel()
        val dir = Dm.userDir(); val user = Dm.sess
        val mark = File(dir, TRY)
        var fails = try { mark.readText().trim().toInt() } catch (e: Throwable) { 0 }
        if (!auto) { File(dir, SKIP).delete(); fails = minOf(fails, 1) }
        if (fails >= 2) { note = "Karakter belum bisa dipisahkan (memori HP tidak cukup). Nyalakan ulang Efek kedalaman untuk mencoba lagi."; return }
        prog = 0; note = ""; stage = "Memisahkan orang"
        job = AppScope.launch(Dispatchers.Default) {
            val self = kotlin.coroutines.coroutineContext[Job]!!
            try {
                if (auto) delay(1500)               // biarkan animasi membuka pemutar selesai dulu
                var src = ph.asAndroidBitmap()
                if (src.config == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false)
                mark.writeText((fails + 1).toString())
                val r = NpDepth.run(src, small = fails >= 1, onStage = { t -> if (self.isActive) stage = t }) { p -> if (self.isActive) prog = p.coerceIn(0, 99) }
                Imgs.savePng(r.fg, File(dir, "npfg.png"))
                Imgs.saveJpeg(r.fill, File(dir, "npfill.jpg"), 93)
                File(dir, "npbox.txt").writeText(r.box.joinToString(" "))
                mark.delete()
                prog = 100
                val back = backOf(r.fill.asImageBitmap())
                withContext(Dispatchers.Main.immediate) {
                    if (Dm.sess == user) { fg = r.fg.asImageBitmap(); fill = back; box = r.box }
                }
            } catch (e: CancellationException) {
                mark.delete()
                throw e
            } catch (e: NpDepth.NeedNet) {
                mark.delete()
                withContext(Dispatchers.Main.immediate) { note = "Belum bisa mengunduh model pemisah (44 MB, cukup sekali). Dicoba lagi otomatis saat aplikasi dibuka dengan internet." }
            } catch (e: Throwable) {
                // mis. memori habis: biarkan penanda agar percobaan berikutnya memakai ukuran lebih kecil
                android.util.Log.e("DEPTH", "gagal memisahkan", e)
                withContext(Dispatchers.Main.immediate) { note = "Gagal memisahkan orang. Foto dipakai utuh sebagai latar." }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) { if (job === self) prog = -1 }
            }
        }
    }

    fun skip() {
        job?.cancel()
        prog = -1
        file(SKIP).writeText("1"); file(TRY).delete()
        note = "Efek kedalaman dilewati. Foto dipakai utuh sebagai latar."
    }

    fun dropDepth() {
        job?.cancel(); prog = -1
        for (n in listOf("npfg.png", "npfill.jpg", "npbox.txt", SKIP)) file(n).delete()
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
        prog = 0; stage = "Memisahkan orang"
        job = AppScope.launch(Dispatchers.Default) {
            try {
                val t0 = System.nanoTime()
                val r = NpDepth.run(comp, onStage = { t -> stage = t }) { p -> prog = p.coerceIn(0, 99) }
                val dt = (System.nanoTime() - t0) / 1e9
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
                val back = backOf(r.fill.asImageBitmap())
                withContext(Dispatchers.Main.immediate) { fg = r.fg.asImageBitmap(); fill = back; box = r.box }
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
        photo = ib; soft = softOf(ib, 40); fg = fgB.asImageBitmap(); fill = backOf(bg.asImageBitmap()); box = floatArrayOf(.34f, .25f, .66f, 1f)
    }
}

/** Gerak 3D: kemiringan HP (giroskop/vektor rotasi) -> tx, ty dalam -1..1, otomatis memusat perlahan. */
object NpTilt {
    var tx by mutableFloatStateOf(0f)
    var ty by mutableFloatStateOf(0f)
    /** hanya uji: nilai tetap (tx, ty) */
    @JvmField var fixed: FloatArray? = null
    /** hanya uji: paksa jalur akselerometer (HP tanpa giroskop) walau emulator punya sensor rotasi */
    @JvmField var forceAccel = false
    private var sm: SensorManager? = null
    private var lis: SensorEventListener? = null
    private var ref: FloatArray? = null
    private var cx = 0f
    private var cy = 0f
    private var rot = 0
    private var rotAt = 0L
    private val r1 = FloatArray(9)
    private val r2 = FloatArray(9)
    /** sudut (radian) untuk gerak penuh; diukur di aplikasi acuan: jenuh di sekitar ±11° */
    private const val MAXA = .19f
    /** konstanta waktu (detik) titik tengah mengikuti posisi pegang -> kembali pelan dalam beberapa detik */
    private const val RECENTER_T = 7f
    /** konstanta waktu saringan gravitasi akselerometer (detik): membuang getaran tangan tanpa terasa tertinggal */
    private const val ACC_T = .08f
    /** kekakuan pegas teredam kritis (rad/dtk): kecepatan ikut mulus, tidak patah-patah saat sensor berubah mendadak */
    private const val OMEGA = 15f
    private var vx = 0f
    private var vy = 0f
    private var lastStamp = 0L
    /** selang antar kejadian sensor (detik) */
    private var evDt = .01f
    /** target dari sensor; tx/ty menyusulnya per frame layar (bukan per kejadian sensor) agar gerak selalu mulus */
    private var tgx = 0f
    private var tgy = 0f
    // jalur akselerometer (HP tanpa giroskop/kompas, mis. itel P55 5G): arah gravitasi disaring lalu diubah ke sudut kemiringan
    private var accMode = false
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var gOk = false
    private var rollRef = 0f
    private var pitchRef = 0f
    private var refOk = false
    private var lastEv = 0L

    val active: Boolean get() = lis != null

    // sebagian HP murah mencantumkan sensor rotasi yang tidak pernah mengirim data; bila terbukti diam, jangan dipakai lagi
    private var rvDead = false
    private var gotEv = false
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val watch = Runnable {
        if (lis != null && !accMode && !gotEv) {
            android.util.Log.i("DMTILT", "sensor rotasi diam -> pindah ke akselerometer")
            rvDead = true
            unregister()
            start()
        }
    }

    /** Sensor rotasi hanya dipercaya bila HP memang punya giroskop; selain itu dipakai akselerometer. */
    private fun rotationSensor(m: SensorManager): Sensor? {
        if (forceAccel || rvDead || m.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null) return null
        return m.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    /** "gyro" | "accel" | "none" : sensor yang akan dipakai di perangkat ini (tanpa memulai apa pun). */
    fun kind(): String {
        val m = Dm.app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return "none"
        if (rotationSensor(m) != null) return "gyro"
        return if (m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) "accel" else "none"
    }

    fun hint(): String = when (kind()) {
        "gyro" -> "Kartu dan foto bergerak mengikuti kemiringan HP (giroskop)."
        "accel" -> "HP ini tidak punya giroskop, jadi memakai akselerometer."
        else -> "HP ini tidak punya sensor gerak, efek 3D tidak tersedia."
    }

    fun start() {
        val now = android.os.SystemClock.uptimeMillis()
        if (lis != null) {
            // sensor yang "diam" lebih dari 2 dtk (mis. didaftarkan ulang sistem) -> daftarkan ulang
            if (now - lastEv < 2000L || now - regAt < 3000L) return
            unregister()
        }
        val m = Dm.app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val rv = rotationSensor(m)
        val s = rv ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        accMode = rv == null
        ref = null; cx = 0f; cy = 0f; gOk = false; refOk = false
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                gotEv = true; lastEv = android.os.SystemClock.uptimeMillis()
                evDt = if (lastStamp == 0L) .01f else ((e.timestamp - lastStamp) / 1e9f).coerceIn(.001f, .1f)
                lastStamp = e.timestamp
                if (accMode) onAcc(e.values) else onRot(e.values)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        lis = l; sm = m; regAt = now; lastEv = now
        android.util.Log.i("DMTILT", "start sensor=${s.name} type=${s.type} accMode=$accMode")
        gotEv = false; lastStamp = 0L
        m.registerListener(l, s, 10_000)            // 100 Hz: lebih rapat daripada layar 90 Hz sehingga tiap bingkai punya data baru
        main.removeCallbacks(watch)
        if (!accMode) main.postDelayed(watch, 1500L)
        startFrames()
    }

    // penggerak per frame lewat Choreographer langsung (tanpa bergantung pada jam frame Compose): tx/ty menyusul target sensor
    private var frames = false
    private var lastFrame = 0L
    private var dbgFr = 0L
    private val frameCb = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!frames) return
            try {
                val dt = if (lastFrame == 0L) 1f / 60f else ((t - lastFrame) / 1e9f).coerceIn(0.001f, .05f)
                lastFrame = t
                // pegas teredam kritis (solusi eksak, stabil di laju bingkai berapa pun): percepatan dan perlambatan sama-sama halus
                val e = kotlin.math.exp(-OMEGA * dt)
                val dx = tx - tgx; val dy = ty - tgy
                val ax = (vx + OMEGA * dx) * dt; val ay = (vy + OMEGA * dy) * dt
                vx = (vx - OMEGA * ax) * e; vy = (vy - OMEGA * ay) * e
                tx = tgx + (dx + ax) * e; ty = tgy + (dy + ay) * e
                if (forceAccel && t - dbgFr > 1_000_000_000L) { dbgFr = t; android.util.Log.i("DMTILT", "frame tg=$tgx,$tgy tx=$tx ty=$ty") }
            } catch (e: Throwable) { Guard.err("NpTilt", e) }
            // sudah menyusul target -> berhenti minta frame sampai sensor menggeser target lagi (hemat baterai)
            if (kotlin.math.abs(tgx - tx) < 3e-4f && kotlin.math.abs(tgy - ty) < 3e-4f && kotlin.math.abs(vx) < 2e-3f && kotlin.math.abs(vy) < 2e-3f) { posted = false; lastFrame = 0L; vx = 0f; vy = 0f }
            else android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private var posted = false
    /** dipanggil dari sensor setiap target berubah */
    private fun kick() {
        if (!frames || posted) return
        posted = true
        android.view.Choreographer.getInstance().postFrameCallback(frameCb)
    }

    private fun startFrames() {
        if (frames) return
        frames = true; lastFrame = 0L; posted = false
        kick()
    }

    private fun stopFrames() {
        frames = false; posted = false
        try { android.view.Choreographer.getInstance().removeFrameCallback(frameCb) } catch (_: Throwable) {}
    }

    private var regAt = 0L

    private fun unregister() {
        main.removeCallbacks(watch)
        lis?.let { sm?.unregisterListener(it) }
        lis = null; sm = null; ref = null; gOk = false; refOk = false
    }

    fun stop() {
        unregister()
        stopFrames()
        tgx = 0f; tgy = 0f
        tx = 0f; ty = 0f
        vx = 0f; vy = 0f
    }

    @Suppress("DEPRECATION")
    private fun refreshRot() {
        val now = System.currentTimeMillis()
        if (now - rotAt > 600) {
            rotAt = now
            val old = rot
            rot = try { (Dm.app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation } catch (e: Throwable) { 0 }
            if (rot != old) { ref = null; refOk = false }
        }
    }

    /** Jalur akselerometer: sudut kemiringan dari arah gravitasi pada sumbu layar. Putaran mendatar murni (yaw) memang tak terlihat akselerometer. */
    private fun onAcc(v: FloatArray) {
        refreshRot()
        if (!gOk) { gx = v[0]; gy = v[1]; gz = v[2]; gOk = true }
        else { val a = 1f - kotlin.math.exp(-evDt / ACC_T); gx += (v[0] - gx) * a; gy += (v[1] - gy) * a; gz += (v[2] - gz) * a }
        // sumbu perangkat -> sumbu layar (X ke kanan layar, Y ke atas layar). ROTATION_90: bagian atas HP ada di kiri.
        val sx: Float; val sy: Float
        when (rot) { 1 -> { sx = -gy; sy = gx }; 2 -> { sx = -gx; sy = -gy }; 3 -> { sx = gy; sy = -gx }; else -> { sx = gx; sy = gy } }
        val sz = gz
        // roll = miring kiri/kanan layar (stabil di sudut pegang berapa pun), pitch = tegak/rebah
        val roll = kotlin.math.atan2(sx, kotlin.math.sqrt(sy * sy + sz * sz))
        val pitch = kotlin.math.atan2(sy, sz)
        if (!refOk) { rollRef = roll; pitchRef = pitch; refOk = true }
        // posisi pegang pelan-pelan menjadi titik tengah baru (seperti jalur giroskop)
        val rc = 1f - kotlin.math.exp(-evDt / RECENTER_T)
        rollRef += angDiff(roll, rollRef) * rc; pitchRef += angDiff(pitch, pitchRef) * rc
        val rx = angDiff(roll, rollRef)
        val ry = angDiff(pitch, pitchRef)
        // arah gerak: benda di layar "meluncur" ke sisi yang lebih rendah (sama dengan aplikasi acuan)
        tgx = (-rx / MAXA).coerceIn(-1f, 1f)
        tgy = (ry / MAXA).coerceIn(-1f, 1f)
        kick()
        if (forceAccel) {
            val t = android.os.SystemClock.uptimeMillis()
            if (t - dbgAt > 400L) { dbgAt = t; android.util.Log.i("DMTILT", "acc v=${v[0]},${v[1]},${v[2]} rot=$rot roll=$roll pitch=$pitch tg=$tgx,$tgy tx=$tx ty=$ty") }
        }
    }
    private var dbgAt = 0L

    private fun angDiff(a: Float, b: Float): Float {
        var d = a - b
        val pi = Math.PI.toFloat()
        while (d > pi) d -= 2f * pi
        while (d < -pi) d += 2f * pi
        return d
    }

    @Suppress("DEPRECATION")
    private fun onRot(v: FloatArray) {
        refreshRot()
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
        val rc = 1f - kotlin.math.exp(-evDt / RECENTER_T)
        cx += (wy - cx) * rc; cy += (wx - cy) * rc
        val nx = ((wy - cx) / MAXA).coerceIn(-1f, 1f)
        val ny = ((wx - cy) / MAXA).coerceIn(-1f, 1f)
        tgx = nx; tgy = ny
        kick()
    }
}

// ---------- gambar berlapis ----------

/** Satu set lapisan latar: foto (atau sampul buram), versi buram untuk kaca, dan (opsional) orang di depan. */
class NpArt(val img: ImageBitmap, val fill: ImageBitmap?, val fg: ImageBitmap?, val soft: ImageBitmap, val cx: Float, val cy: Float)

// Diukur dari video referensi (layar 1612×720, tx/ty = ±1): latar ±11,6 px, orang ±10,6 px, vertikal ±3,5 px, searah dengan kartu.
// Jarak geser penuh per lapisan dalam px pada layar bersisi pendek 720 (diukur dari rekaman Auvalys dengan foto yang sama):
// latar bergeser BERLAWANAN dengan karakter dan jauh lebih jauh -> itulah yang membuat ada kedalaman.
private const val KBX = -32f
private const val KBY = -31f
private const val KFX = 11.6f
private const val KFY = 3.5f

/** layer: 0 = latar, 1 = orang (depan), 2 = latar buram (dasar kaca). Foto memenuhi kanvas dengan zoom; hanya bergeser <= batas aman. */
fun DrawScope.drawNpArt(a: NpArt, zoom: Float, tx: Float, ty: Float, layer: Int, cf: ColorFilter? = null, alpha: Float = 1f, cw: Float = size.width, ch: Float = size.height) {
    val src = when (layer) { 0 -> a.fill ?: a.img; 1 -> a.fg; else -> a.soft } ?: return
    val p = npPlace(a, src, zoom, tx, ty, layer, cw, ch)
    withTransform({ translate(p[0], p[1]); scale(p[2], p[2], pivot = Offset.Zero) }) { drawImage(src, alpha = alpha, filterQuality = FilterQuality.Medium, colorFilter = cf) }
}

/** Posisi gambar di kanvas ukuran w x h: [kiri, atas, skala]. Dipakai menggambar dan menghitung kotak orang. */
internal fun npPlace(a: NpArt, src: ImageBitmap, zoom: Float, tx: Float, ty: Float, layer: Int, w: Float, h: Float): FloatArray {
    val iw = src.width.toFloat(); val ih = src.height.toFloat()
    val s = maxOf(w / iw, h / ih) * zoom
    val k = minOf(w, h) / 720f
    val ox = tx * (if (layer == 1) KFX else KBX) * k
    val oy = ty * (if (layer == 1) KFY else KBY) * k
    // ruang gerak di tiap sisi (tidak boleh melebihi kelebihan gambar; dengan zoom kecil kelebihannya tipis)
    // dikurangi setengah px agar batas bawah tidak pernah melewati batas atas karena pembulatan
    val padX = minOf(.008f * w, maxOf(0f, (iw * s - w) / 2f - .5f)); val padY = minOf(.008f * h, maxOf(0f, (ih * s - h) / 2f - .5f))
    val baseL = (w / 2f - a.cx * iw * s).coerceIn(w - iw * s + padX, maxOf(w - iw * s + padX, -padX))
    val baseT = (h / 2f - a.cy * ih * s).coerceIn(h - ih * s + padY, maxOf(h - ih * s + padY, -padY))
    val l = (baseL + ox).coerceIn(minOf(w - iw * s, 0f), 0f)
    val t = (baseT + oy).coerceIn(minOf(h - ih * s, 0f), 0f)
    return floatArrayOf(l, t, s)
}

/** Warna jenuh untuk dasar kaca dan latar sampul (kaca di video tampak lebih "hidup" daripada latarnya). */
internal val NP_SAT: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.75f) })
internal val NP_SAT_BG: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.3f) })

/** Kuas & jalur kartu kaca: dibuat sekali per ukuran kartu (bukan tiap bingkai) agar gerak 3D tetap ringan. */
class NpGlassGeo(val r: Rect, rad: Float, fade: Float, wash: Float = 0f) {
    val path = Path().apply { addRoundRect(RoundRect(r, CornerRadius(rad, rad))) }
    val hi = Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.Transparent), startY = r.top, endY = r.top + r.height * .5f)
    /** pendar hangat di dasar kartu */
    val glow = Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFFFC46B).copy(alpha = .26f)), startY = r.top + r.height * .55f, endY = r.bottom)
    /** potret: orang tampil tajam di atas kartu lalu memudar ke kaca di antara dua garis ini */
    val fadeStart = r.top + fade * .15f
    val fadeEnd = r.top + fade
    /** tepi pelangi: biru di atas, hijau-kuning di kiri bawah, jingga di dasar, toska di kanan (dari video) */
    val rim: Brush = run {
        fun c(v: Long) = mixC(Color(v), Color.White, wash)
        val e = c(0xFF8FDDF2); val se = c(0xFFF4D77C); val s = c(0xFFF5B567); val sw = c(0xFFC9E27C)
        val w = c(0xFF9EC6F5); val nw = c(0xFFC7B8F6); val n = c(0xFFAAC9F8); val ne = c(0xFFA0DAF5)
        // warna kembar di kedua ujung: tanpa garis sambungan 1 px di arah jam 3
        Brush.sweepGradient(0f to e, .004f to e, .125f to se, .25f to s, .375f to sw, .5f to w, .625f to nw, .75f to n, .875f to ne, .996f to e, 1f to e, center = r.center)
    }
}

/** Kartu kaca: dasar = latar buram sejajar dengan latar (jenuh), + peredam/pengangkat terang + kilau atas + tepi pelangi. */
fun DrawScope.drawNpGlass(a: NpArt, zoom: Float, tx: Float, ty: Float, gg: NpGlassGeo, dark: Float, lift: Float, rim: Float, flat: Color? = null, cw: Float = size.width, ch: Float = size.height, glass: Boolean = false) {
    val r = gg.r
    clipPath(gg.path) {
        if (flat != null) drawRect(flat, r.topLeft, r.size) else drawNpArt(a, zoom, tx, ty, 2, NP_SAT, 1f, cw, ch)
        if (dark > 0f) drawRect(Color.Black.copy(alpha = dark), r.topLeft, r.size)
        drawRect(Color.White.copy(alpha = lift), r.topLeft, r.size)
        drawRect(gg.glow, r.topLeft, r.size)
        drawRect(gg.hi, r.topLeft, r.size)
        if (glass) {
            // tepi kaca seperti di video: pendar putih ke dalam yang memudar + garis terang di tepi
            // (goresan berpusat di tepi dan dipotong jalur kartu, jadi hanya separuh bagian dalam yang tampak)
            drawPath(gg.path, Color.White.copy(alpha = .07f), style = Stroke(rim * 4.8f))
            drawPath(gg.path, Color.White.copy(alpha = .10f), style = Stroke(rim * 2.9f))
            drawPath(gg.path, Color.White.copy(alpha = .14f), style = Stroke(rim * 1.7f))
            drawPath(gg.path, Color.White.copy(alpha = .46f), style = Stroke(rim * 1.45f))
        }
    }
    if (!glass) drawPath(gg.path, gg.rim, style = Stroke(rim))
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
            val pos = Player.pos + Lyr.off(t)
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
    NpSeek(compact, Modifier)
    NpQuality(t, compact, Modifier)
    NpControls(t, compact, compactW, accent, Modifier)
    Row(
        Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 2.dp).graphicsLayer { alpha = .9f },
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        KIc(if (Player.vol <= 0f) "vol0" else "vol1", 20f, Color.White)
        KnSlider(Player.vol, { Player.changeVol(it) }, { Player.saveVol() }, Modifier.weight(1f))
        KIc("vol", 20f, Color.White)
    }
    if (panel) NpPanel(t, compact, compactW, Modifier)
}

// ---------- sampel warna untuk memilih tinta kartu (gelap di atas kaca terang, putih di atas kaca gelap) ----------
private class SoftPx(val w: Int, val h: Int, val px: IntArray)

private fun softPx(b: ImageBitmap): SoftPx {
    var ab = b.asAndroidBitmap()
    if (ab.config == Bitmap.Config.HARDWARE) ab = ab.copy(Bitmap.Config.ARGB_8888, false)
    val px = IntArray(ab.width * ab.height)
    ab.getPixels(px, 0, ab.width, 0, 0, ab.width, ab.height)
    return SoftPx(ab.width, ab.height, px)
}

private fun lumOfInt(c: Int): Float {
    val r = ((c shr 16) and 255) / 255f; val g = ((c shr 8) and 255) / 255f; val b = (c and 255) / 255f
    return .2126f * r + .7152f * g + .0722f * b
}

/** Kecerahan rata-rata gambar latar tepat di bawah kotak [r] (koordinat kanvas), memakai pemetaan yang sama dengan [drawNpArt]. */
private fun npLumUnder(sp: SoftPx, a: NpArt, zoom: Float, w: Float, h: Float, r: Rect): Float {
    if (w <= 1f || h <= 1f) return .4f
    val iw = a.soft.width.toFloat(); val ih = a.soft.height.toFloat()
    // satu perhitungan posisi dengan yang menggambar (batas gesernya aman untuk zoom sekecil apa pun)
    val (l, t, s) = npPlace(a, a.soft, zoom, 0f, 0f, 2, w, h).let { Triple(it[0], it[1], it[2]) }
    var sum = 0f; var n = 0
    for (j in 0 until 6) for (i in 0 until 6) {
        val x = r.left + r.width * (i + .5f) / 6f; val y = r.top + r.height * (j + .5f) / 6f
        val ix = (((x - l) / s) / iw * sp.w).toInt().coerceIn(0, sp.w - 1)
        val iy = (((y - t) / s) / ih * sp.h).toInt().coerceIn(0, sp.h - 1)
        sum += lumOfInt(sp.px[iy * sp.w + ix]); n++
    }
    return if (n > 0) sum / n else .4f
}

/** Warna rata-rata gambar latar di bawah kotak [r] (koordinat kanvas), memakai pemetaan yang sama dengan [drawNpArt]. */
private fun npColorUnder(sp: SoftPx, a: NpArt, zoom: Float, w: Float, h: Float, r: Rect): Color {
    if (w <= 1f || h <= 1f) return Color.Black
    val iw = a.soft.width.toFloat(); val ih = a.soft.height.toFloat()
    // satu perhitungan posisi dengan yang menggambar (batas gesernya aman untuk zoom sekecil apa pun)
    val (l, t, s) = npPlace(a, a.soft, zoom, 0f, 0f, 2, w, h).let { Triple(it[0], it[1], it[2]) }
    var sr = 0f; var sg = 0f; var sb = 0f; var n = 0
    for (j in 0 until 3) for (i in 0 until 12) {
        val x = r.left + r.width * (i + .5f) / 12f; val y = r.top + r.height * (j + .5f) / 3f
        val ix = (((x - l) / s) / iw * sp.w).toInt().coerceIn(0, sp.w - 1)
        val iy = (((y - t) / s) / ih * sp.h).toInt().coerceIn(0, sp.h - 1)
        val c = sp.px[iy * sp.w + ix]
        sr += ((c shr 16) and 255) / 255f; sg += ((c shr 8) and 255) / 255f; sb += (c and 255) / 255f; n++
    }
    return if (n > 0) Color(sr / n, sg / n, sb / n) else Color.Black
}

/*
 * Gerak 3D lanskap — diukur per bingkai dari video referensi (layar 1612×720; tx/ty = -1..1):
 * jarak kamera 1200 px; kartu: rotationY = 8,2° - 5°·tx, rotationX = 5°·ty (berputar di tempat, tidak bergeser);
 * panel kanan: rotationY = -9° - 5°·tx, rotationX = 5°·ty, porosnya sejajar tengah kartu.
 * Sampul di dalam kartu foto melayang ±12 px, sampul tengah (mode Sampul) ±16 px.
 * Kemiringan diam (tx=0) tetap ada walau Gerak 3D mati.
 */
private const val NP_CAM = 1200f
private const val NP_TILT = 5f
private const val NP_CARD_RY = 8.2f
private const val NP_PANEL_RY = -9f
private fun npTx(on: Boolean): Float = if (on) (NpTilt.fixed?.get(0) ?: NpTilt.tx) else 0f
private fun npTy(on: Boolean): Float = if (on) (NpTilt.fixed?.get(1) ?: NpTilt.ty) else 0f

/** [k] = tinggi layar / 720; [ry]/[rx] = sudut dalam derajat. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.npPersp(k: Float, ry: Float, rx: Float) {
    cameraDistance = NP_CAM * k / 72f
    rotationY = ry
    rotationX = rx
}

/**
 * Layout selain Tegak. [kind] 1 = Klasik, 2 = Kartu Kaca. Dipasang di dalam wadah pemutar (menggantikan sampul + kolom Tegak).
 * Ukuran mengikuti video referensi (direkam 720 px): 1u = 1dp pada layar setinggi (lanskap) / selebar (potret) 360dp.
 */
@Composable
internal fun NpAlt(t: Track, big: ImageBitmap?, k1: Color, k2: Color, accent: Color, g: () -> Float, kind: Int, wDp: Float, hDp: Float) {
    // video referensi memakai huruf Inter di pemutar Klasik / Kartu Kaca
    androidx.compose.runtime.CompositionLocalProvider(LocalFnt provides InterFnt) { NpAltBody(t, big, k1, k2, accent, g, kind, wDp, hDp) }
}

@Composable
private fun NpAltBody(t: Track, big: ImageBitmap?, k1: Color, k2: Color, accent: Color, g: () -> Float, kind: Int, wDp: Float, hDp: Float) {
    val pal = LocalPal.current
    val land = wDp > hDp
    val u = ((if (land) hDp else minOf(wDp, 520f)) / 360f).coerceIn(.8f, 1.7f)
    val src = remember(big) { big ?: defaultCoverImage(64) }
    val softCover = remember(src) { NpPhoto.softOf(src, 36) }
    val midCover = remember(src) { NpPhoto.softOf(src, 84) }
    LaunchedEffect(Unit) { NpPhoto.load() }
    val photoOn = kind == 2 && Dm.npCardBg == 1 && NpPhoto.photo != null
    val vw = NpPhoto.view(wDp / hDp)
    val art: NpArt = remember(photoOn, land, NpPhoto.photo, NpPhoto.fg, NpPhoto.fill, NpPhoto.soft, softCover, midCover, vw.ok, vw.cx, vw.cy) {
        val p = NpPhoto.photo; val sf = NpPhoto.soft
        if (photoOn && p != null && sf != null) NpArt(p, if (vw.ok) NpPhoto.fill else null, if (vw.ok) NpPhoto.fg else null, sf, if (vw.ok && !land) vw.cx else .5f, if (vw.ok && !land) vw.cy else .5f)
        else NpArt(midCover, null, null, softCover, .5f, .5f)
    }
    // latar agak buram (untuk sisi kanan layar lanskap) = foto tanpa orang diperkecil
    val mid by produceState<ImageBitmap?>(null, NpPhoto.fill, NpPhoto.photo, photoOn) {
        value = if (!photoOn) null else withContext(Dispatchers.Default) { (NpPhoto.fill ?: NpPhoto.photo)?.let { NpPhoto.softOf(it, 420) } }
    }
    val midArt = remember(art, mid) { mid?.let { NpArt(it, null, art.fg, art.soft, art.cx, art.cy) } }
    val want3d = Dm.np3d && kind == 2 && (land || photoOn)
    LaunchedEffect(want3d) {
        if (!want3d) { NpTilt.stop(); return@LaunchedEffect }
        try { androidx.compose.runtime.snapshotFlow { Np.liveState.value }.collect { if (it) NpTilt.start() else NpTilt.stop() } }
        finally { NpTilt.stop() }
    }
    val shade = remember { Brush.verticalGradient(0f to Color.Black.copy(alpha = .34f), .28f to Color.Black.copy(alpha = .03f), .55f to Color.Black.copy(alpha = .06f), 1f to Color.Black.copy(alpha = .5f)) }
    val fog = remember(k1, k2) { Brush.verticalGradient(0f to k1.copy(alpha = .30f), 1f to k2.copy(alpha = .78f)) }
    val flat = remember(k1, k2) { mixC(k1, k2, .45f) }
    val sideScrim = remember { Brush.horizontalGradient(0f to Color.Transparent, .44f to Color.Transparent, .68f to Color.Black.copy(alpha = .30f), 1f to Color.Black.copy(alpha = .46f)) }
    val blurMask = remember { Brush.horizontalGradient(0f to Color.Transparent, .40f to Color.Transparent, .66f to Color.Black, 1f to Color.Black) }
    val plain = Dm.npBg == 1 && !photoOn
    val spx0 = remember(art.soft) { softPx(art.soft) }
    // foto sendiri di lanskap: sisi kanan diberi lapisan gelap bernada foto (terukur: alpha 0 → .5 → .62 mulai 52% lebar)
    val tint = remember(spx0) {
        var r = 0f; var gr = 0f; var b = 0f
        for (c in spx0.px) { r += ((c shr 16) and 255); gr += ((c shr 8) and 255); b += (c and 255) }
        val n = maxOf(1, spx0.px.size) * 255f
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(Color(r / n, gr / n, b / n).toArgb(), hsv)
        hsl(hsv[0], if (hsv[1] < .08f) 0f else .45f, .11f)
    }
    val photoShade = remember { Brush.verticalGradient(0f to Color.Black.copy(alpha = .06f), .12f to Color.Transparent, .68f to Color.Transparent, 1f to Color.Black.copy(alpha = .12f)) }
    val vignette = remember { Brush.radialGradient(0f to Color.Transparent, .42f to Color.Transparent, .71f to Color.Black.copy(alpha = .07f), 1f to Color.Black.copy(alpha = .17f), center = Offset.Zero, radius = 1.414f) }
    val cardR = remember { mutableStateOf<Rect?>(null) }
    val rootSz = remember { mutableStateOf(Size.Zero) }
    val rootC = remember { arrayOfNulls<LayoutCoordinates>(2) }
    fun upd() {
        val rc = rootC[0]; val cc = rootC[1]
        if (rc != null && cc != null && rc.isAttached && cc.isAttached) {
            val r = Rect(rc.localPositionOf(cc, Offset.Zero), Size(cc.size.width.toFloat(), cc.size.height.toFloat()))
            val o = cardR.value
            if (o == null || kotlin.math.abs(o.left - r.left) > .75f || kotlin.math.abs(o.top - r.top) > .75f || kotlin.math.abs(o.width - r.width) > .75f || kotlin.math.abs(o.height - r.height) > .75f) cardR.value = r
            val sz = Size(rc.size.width.toFloat(), rc.size.height.toFloat())
            if (rootSz.value != sz) rootSz.value = sz
        }
    }
    val dn = androidx.compose.ui.platform.LocalDensity.current.density
    val rim = 2.1f * u * dn
    val zoom = if (photoOn) { if (land) 1.04f else 1.08f } else 1.12f
    val gg = remember(cardR.value, land, dn, u, photoOn) { cardR.value?.let { NpGlassGeo(it, (if (land) 21f else 22f) * u * dn, 30f * dn, if (photoOn) 0f else .42f) } }
    // tinta: gelap bila kaca di bawah kartu terang
    val spx = remember(art.soft) { softPx(art.soft) }
    val inkDark = if (kind != 2) false else {
        val r = cardR.value; val sz = rootSz.value
        val lum = if (plain) lumOfInt(flat.toArgb()) else if (r != null && sz.width > 1f) npLumUnder(spx, art, zoom, sz.width, sz.height, r) else .3f
        lum > .44f
    }
    val ink = if (inkDark) Color(0xFF111A24) else Color.White
    // warna bilah sistem (pita di sekitar lubang kamera) = warna latar yang benar-benar tergambar di tepi atas, bukan nada rata-rata sampul
    DisposableEffect(Unit) { onDispose { Np.edgeTone = null } }
    LaunchedEffect(art, rootSz.value, kind, plain, photoOn, k1, zoom) {
        val sz = rootSz.value
        if (sz.width <= 1f || sz.height <= 1f) return@LaunchedEffect
        val c = if (plain) flat else {
            val raw = npColorUnder(spx, art, zoom, sz.width, sz.height, Rect(0f, 0f, sz.width, sz.height * .05f))
            val lum = .2126f * raw.red + .7152f * raw.green + .0722f * raw.blue
            val sat = if (photoOn) raw else Color((lum + 1.3f * (raw.red - lum)).coerceIn(0f, 1f), (lum + 1.3f * (raw.green - lum)).coerceIn(0f, 1f), (lum + 1.3f * (raw.blue - lum)).coerceIn(0f, 1f))
            if (kind == 1) k1.copy(alpha = .30f).compositeOver(sat) else Color.Black.copy(alpha = .32f).compositeOver(sat)
        }
        Np.edgeTone = c
    }
    // Lanskap: kaca + isi kartu satu lapisan yang ikut miring 3D (perspektif) mengikuti giroskop; potret tetap seperti semula.
    val cardMod = Modifier.onGloballyPositioned { rootC[1] = it; upd() }.then(
        if (!land) Modifier else Modifier
            .graphicsLayer {
                if (kind == 2) npPersp(hDp * density / 720f, NP_CARD_RY - NP_TILT * npTx(want3d), NP_TILT * npTy(want3d))
            }
            .then(if (kind == 2) Modifier.softShadow((20 * u).dp, Color.Black.copy(alpha = .22f), (10 * u).dp, (3 * u).dp) else Modifier)
            .drawBehind {
                val g = gg; val sz = rootSz.value
                if (g != null && sz.width > 1f) {
                    val tx = NpTilt.fixed?.get(0) ?: NpTilt.tx; val ty = NpTilt.fixed?.get(1) ?: NpTilt.ty
                    translate(-g.r.left, -g.r.top) {
                        drawNpGlass(art, zoom, tx, ty, g, if (inkDark) 0f else .10f, if (inkDark) .24f else .13f, rim, if (plain) flat else null, sz.width, sz.height, glass = kind == 2)
                    }
                }
            }
    )
    Box(Modifier.fillMaxSize()) {
        // lapisan gambar
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = win(g(), 0f, .1f) }) {
            drawRect(pal.bg)
            val tx = NpTilt.fixed?.get(0) ?: NpTilt.tx; val ty = NpTilt.fixed?.get(1) ?: NpTilt.ty
            if (plain) drawRect(flat)
            else {
                drawNpArt(art, zoom, tx, ty, 0, NP_SAT_BG)
                if (photoOn) {
                    // gelap halus melingkar (tepi & sudut) + bagian bawah, hanya pada latar (karakter tetap terang)
                    withTransform({ translate(size.width / 2f, size.height / 2f); scale(size.width / 2f, size.height / 2f, pivot = Offset.Zero) }) {
                        drawRect(vignette, topLeft = Offset(-1f, -1f), size = Size(2f, 2f))
                    }
                    drawRect(photoShade)
                } else drawRect(if (kind == 1) fog else shade)
            }
            if (kind == 2) {
                if (land) {
                    // batas lapisan ikut bergeser sedikit saat HP dimiringkan (seperti di video)
                    val e0 = size.width * (.525f - .018f * tx)
                    if (photoOn && midArt != null) {
                        // latar buram memudar ke kanan: potongan tipis beralpha naik (tanpa lapisan luar-layar penuh yang berat di HP menengah)
                        val x0 = e0; val x1 = e0 + size.width * .095f
                        val n = 20
                        for (i in 0 until n) {
                            val l = Math.round(x0 + (x1 - x0) * i / n).toFloat()
                            val r = Math.round(x0 + (x1 - x0) * (i + 1) / n).toFloat()
                            if (r <= l) continue
                            clipRect(l, 0f, r, size.height) { drawNpArt(midArt, zoom, tx, ty, 0, NP_SAT_BG, (i + .5f) / n) }
                        }
                        clipRect(Math.round(x1).toFloat(), 0f, size.width, size.height) { drawNpArt(midArt, zoom, tx, ty, 0, NP_SAT_BG) }
                    }
                    if (photoOn) {
                        val w = size.width
                        drawRect(Brush.horizontalGradient(
                            0f to Color.Transparent, .34f to tint.copy(alpha = .50f), .62f to tint.copy(alpha = .52f), 1f to tint.copy(alpha = .62f),
                            startX = e0, endX = e0 + w * .25f
                        ), topLeft = Offset(e0, 0f), size = Size(w - e0, size.height))
                    } else drawRect(sideScrim)
                }
                val slide = if (land) 0f else npSlideY(size.width, size.height, density)
                if (!land && gg != null) translate(0f, slide) { drawNpGlass(art, zoom, tx, ty, gg, if (inkDark) 0f else .10f, if (inkDark) .24f else .13f, rim, if (plain) flat else null) }
                if (art.fg != null) {
                    // lanskap: kartu digambar di atas lapisan ini, jadi orang cukup digambar langsung.
                    // potret: orang tampil utuh di atas kartu lalu memudar ke dalamnya (potongan beralpha, tanpa lapisan luar-layar)
                    val gm = gg
                    if (!land && gm != null) {
                        clipRect(0f, 0f, size.width, gm.fadeStart + slide) { drawNpArt(art, zoom, tx, ty, 1) }
                        val n = 24
                        for (i in 0 until n) {
                            val y0 = Math.round(slide + gm.fadeStart + (gm.fadeEnd - gm.fadeStart) * i / n).toFloat()
                            val y1 = Math.round(slide + gm.fadeStart + (gm.fadeEnd - gm.fadeStart) * (i + 1) / n).toFloat()
                            if (y1 > y0) clipRect(0f, y0, size.width, y1) { drawNpArt(art, zoom, tx, ty, 1, null, 1f - (i + .5f) / n) }
                        }
                    } else drawNpArt(art, zoom, tx, ty, 1)
                }
            }
        }
        // isi meluncur bersama wadah; koordinat kartu diukur DI DALAM lapisan geser sehingga tidak ikut bergeser
        Box(Modifier.fillMaxSize().npSlide().onGloballyPositioned { rootC[0] = it; upd() }) {
            if (land) {
                if (kind == 1) NpClassicL(t, big, accent, g, wDp, u)
                else NpGlassL(t, big, photoOn, accent, g, wDp, hDp, u, ink, cardMod, want3d)
            } else {
                Box(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)) {
                    if (kind == 1) NpClassicP(t, big, accent, g, u)
                    else NpGlassP(t, big, photoOn, accent, g, u, ink, cardMod)
                }
            }
        }
    }
}

@Composable
private fun CoverBox(big: ImageBitmap?, modifier: Modifier, radius: Float) {
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Color.White.copy(alpha = .1f))) {
        Canvas(Modifier.fillMaxSize()) { if (big != null) drawCover(big, 0f, 0f, size.width, size.height) else drawDefaultCover() }
    }
}

/** Kepala potret: "Lagu sekarang" + sumber di kiri, kapsul (keluaran, bagikan, lainnya) di kanan. */
@Composable
private fun AvHeader(t: Track, u: Float, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = (24 * u).dp, end = (14 * u).dp, top = (26 * u).dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T("Lagu sekarang", 10.5f * u, color = Color.White, alpha = .7f, maxLines = 1)
            T(Player.from.ifEmpty { "Pustaka" }, 15f * u, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AvPill(t, u, Color.White, Color.White.copy(alpha = .12f), h = 40f, w = 128f, ic = 18f)
    }
}

// ---------- Klasik ----------
@Composable
private fun NpClassicP(t: Track, big: ImageBitmap?, accent: Color, g: () -> Float, u: Float) {
    val w = Color.White
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AvHeader(t, u, Modifier)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth - (48 * u).dp, maxHeight - (12 * u).dp).coerceAtLeast(100.dp)
                Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                    Crossfade(Np.ly, animationSpec = tween(300), label = "cl") { ly ->
                        if (ly && Np.liveState.value) Box(Modifier.fillMaxSize().clip(RoundedCornerShape((24 * u).dp)).background(Color.Black.copy(alpha = .22f))) { LyricsPane(t) }
                        else Box(Modifier.fillMaxSize().shadow((26 * u).dp, RoundedCornerShape((24 * u).dp), clip = false)) {
                            CoverBox(big, Modifier.fillMaxSize(), 24f * u)
                            NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = (24 * u).dp, end = (24 * u).dp, top = (6 * u).dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(t.t, 20f * u, color = w, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(t.a, 16f * u, color = w, alpha = .55f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width((10 * u).dp))
                AvHeart(t, u, w, accent, w.copy(alpha = .11f), d = 46f, ic = 20f)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = (24 * u).dp)) {
                Spacer(Modifier.height((8 * u).dp))
                AvSeekBlock(t, u, w, Modifier, fs = 10.5f, chip = true, touch = 16f, timeH = 14f)
                Spacer(Modifier.height((6 * u).dp))
                AvTransport(t, u, w, accent, full = true, modifier = Modifier, play = 40f, skip = 38f, side = 23f, box = 48f)
                Spacer(Modifier.height((6 * u).dp))
                AvVolume(u, w, Modifier.padding(horizontal = (4 * u).dp), ic = 13f)
            }
            AvNextBar(u, accent, Modifier.padding(start = (16 * u).dp, end = (16 * u).dp, top = (14 * u).dp, bottom = (14 * u).dp))
        }
        AvHandle(u, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun NpClassicL(t: Track, big: ImageBitmap?, accent: Color, g: () -> Float, wDp: Float, u: Float) {
    val w = Color.White
    // video: strip x .02W..,928W; digeser agar simetris karena bilah navigasi sistem tersembunyi
    val dx = wDp * .026f
    Box(Modifier.fillMaxSize()) {
        AvHandle(u, Modifier.align(Alignment.TopCenter))
        Box(Modifier.offset(x = (wDp * .128f + dx).dp, y = (29 * u).dp).size((231 * u).dp).shadow((24 * u).dp, RoundedCornerShape((24 * u).dp), clip = false)) {
            CoverBox(big, Modifier.fillMaxSize(), 24f * u)
            NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
        }
        Column(Modifier.offset(x = (wDp * .521f + dx).dp, y = (28 * u).dp).width((wDp * .407f).dp)) {
            Row(Modifier.fillMaxWidth().height((46 * u).dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    T(t.t, 15f * u, color = w, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(t.a, 13f * u, color = w, alpha = .55f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width((8 * u).dp))
                AvHeart(t, u, w, accent, w.copy(alpha = .11f))
                Spacer(Modifier.width((7 * u).dp))
                AvPill(t, u, w, w.copy(alpha = .11f))
            }
            Spacer(Modifier.height((27 * u).dp))
            AvSeekBlock(t, u, w, Modifier, fs = 10f, chip = true, touch = 16f, timeH = 12f, gap = 17f)
            Spacer(Modifier.height((25 * u).dp))
            AvTransport(t, u, w, accent, full = true, modifier = Modifier.padding(horizontal = (3 * u).dp), play = 36f, skip = 36f, side = 22f, box = 46f)
            Spacer(Modifier.height((31 * u).dp))
            AvVolume(u, w, Modifier.padding(horizontal = (6 * u).dp), ic = 12f, gap = 9f)
        }
        AvNextBar(u, accent, Modifier.align(Alignment.BottomStart).padding(start = (wDp * .046f).dp, end = (wDp * .046f).dp, bottom = (9 * u).dp))
    }
}

private fun Modifier.sq(): Modifier = this.aspectRatio(1f)

// ---------- Kartu Kaca ----------

/** Isi kartu: judul + ikon, seek, waktu, tombol, volume. [bigCover] = sampul besar di atas (lanskap, foto sendiri); [mini] = sampul kecil di samping judul. */
@Composable
private fun AvCardContent(t: Track, big: ImageBitmap?, u: Float, ink: Color, accent: Color, g: () -> Float, bigCover: Boolean, mini: Boolean, modifier: Modifier = Modifier, land: Boolean = false, coverMod: Modifier = Modifier) {
    // ukuran lanskap diukur dari video pada kartu yang diluruskan (mode foto & sampul); potret tetap seperti semula
    fun m(l: Float, p: Float) = if (land) l else p
    val photo = land && bigCover
    val box = if (photo) 30f else m(28f, 27f)
    Column(modifier.fillMaxWidth()) {
        if (bigCover) {
            Spacer(Modifier.height((m(10.8f, 8.5f) * u).dp))
            Box(Modifier.padding(horizontal = (m(10.35f, 10f) * u).dp).fillMaxWidth().aspectRatio(1f).then(coverMod).clip(RoundedCornerShape((12 * u).dp))) {
                CoverBox(big, Modifier.fillMaxSize(), 0f)
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = (m(7.6f, 9f) * u).dp, end = (m(7.1f, 9f) * u).dp).size((m(23.5f, 22f) * u).dp).clip(CircleShape).background(Color.Black.copy(alpha = .42f))
                        .then(if (land) Modifier.border((1.15f * u).dp, Color.White.copy(alpha = .45f), CircleShape) else Modifier).tap(scale = .9f) { trackMenuSheet(t) },
                    contentAlignment = Alignment.Center
                ) { AvIc("more3", (m(18.2f, 14f) * u).dp, Color.White, sw = if (land) 4.5f else 3.4f) }
            }
            Spacer(Modifier.height((m(9.25f, 7f) * u).dp))
        } else Spacer(Modifier.height((m(18.25f, 10.5f) * u).dp))
        Row(Modifier.fillMaxWidth().height((m(if (bigCover) 33.4f else 34f, 34f) * u).dp).padding(start = (m(14f, 16f) * u).dp, end = (m(11f, 10f) * u).dp), verticalAlignment = Alignment.CenterVertically) {
            if (mini) {
                CoverBox(big, Modifier.size((28 * u).dp), 7f * u)
                Spacer(Modifier.width((9 * u).dp))
            }
            Column(Modifier.weight(1f).offset(y = (m(if (photo) -.75f else .5f, 0f) * u).dp), verticalArrangement = Arrangement.Center) {
                T(t.t, m(11f, 11.5f) * u, color = ink, weight = 700, lh = if (land) 14.5f * u else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(t.a, 11f * u, color = ink, alpha = .62f, lh = if (land) 14.5f * u else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(((if (photo) 33f else box) * u).dp, (box * u).dp).tap(scale = .9f) { eqSheet() }, contentAlignment = Alignment.Center) { AvIc("wave", (m(18.75f, 15f) * u).dp, ink, sw = m(2.1f, 2.3f)) }
            Box(Modifier.size((box * u).dp).offset(y = ((if (photo) -1f else 0f) * u).dp).tap(scale = .9f) { toggleFav(t) }, contentAlignment = Alignment.Center) { KIc("heart", 16f * u, if (t.f) accent else ink, sw = m(2.5f, 2.1f), fill = t.f) }
            if (!bigCover) Box(Modifier.size((box * u).dp).tap(scale = .9f) { trackMenuSheet(t) }, contentAlignment = Alignment.Center) { AvIc("morec", (m(18f, 15f) * u).dp, ink, sw = m(2.4f, 2f)) }
        }
        Spacer(Modifier.height((m(1.1f, if (bigCover) 5f else 7.9f) * u).dp))
        AvSeekBlock(t, u, ink, Modifier.padding(horizontal = (m(if (bigCover) 7.5f else 8.5f, 9f) * u).dp), fs = m(8.9f, 9.5f), touch = m(12f, 16f), timeH = 11f, gap = m(.5f, if (bigCover) 3f else 0f),
            thick = m(5.35f, 5f), inStart = m(if (bigCover) 2.5f else 2.8f, 0f), inEnd = m(if (bigCover) 4f else 2.8f, 0f), showMarks = land)
        Spacer(Modifier.height((m(.1f, if (bigCover) .5f else 2f) * u).dp))
        AvTransport(t, u, ink, accent, full = false, modifier = Modifier.padding(start = (m(if (bigCover) 11.5f else 21.5f, 14f) * u).dp, end = (m(if (bigCover) 11.25f else 22.5f, 14f) * u).dp),
            play = m(27.5f, 26f), skip = m(23.5f, 25f), box = m(35f, 38f), spread = photo, playDx = m(-1f, 0f))
        Spacer(Modifier.height((m(1.45f, if (bigCover) 3f else 2.6f) * u).dp))
        AvVolume(u, ink, Modifier.padding(start = (m(if (bigCover) 8.3f else 8.8f, 12f) * u).dp, end = (m(if (bigCover) 10f else 11f, 12f) * u).dp),
            ic = m(13f, 11f), gap = m(if (bigCover) 6.7f else 7f, 8f), gapEnd = m(if (bigCover) 5f else 5.5f, 8f), thick = m(5.35f, 5f), touch = 20f, solid = land)
        Spacer(Modifier.height((m(if (bigCover) 12.7f else 12f, if (bigCover) 14f else 13f) * u).dp))
    }
}

@Composable
private fun NpGlassP(t: Track, big: ImageBitmap?, photoOn: Boolean, accent: Color, g: () -> Float, u: Float, ink: Color, cardMod: Modifier) {
    val cu = u * 1.28f
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AvHeader(t, u, Modifier)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (Np.ly && Np.liveState.value) LyricsPane(t)
                else if (!photoOn) Box(Modifier.fillMaxSize().padding(horizontal = (40 * u).dp, vertical = (8 * u).dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxHeight().sq().shadow((26 * u).dp, RoundedCornerShape((28 * u).dp), clip = false)) {
                        CoverBox(big, Modifier.fillMaxSize(), 28f * u)
                        NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                    }
                }
            }
            Box(Modifier.padding(horizontal = (14 * u).dp).then(cardMod)) { AvCardContent(t, big, cu, ink, accent, g, bigCover = false, mini = photoOn) }
            AvIconRow(t, u, Modifier.padding(horizontal = (22 * u).dp, vertical = (8 * u).dp), ic = 20f, box = 42f, lyric = true, accent = accent)
            Spacer(Modifier.height((8 * u).dp))
        }
        AvHandle(u, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun NpGlassL(t: Track, big: ImageBitmap?, photoOn: Boolean, accent: Color, g: () -> Float, wDp: Float, hDp: Float, u: Float, ink: Color, cardMod: Modifier, want3d: Boolean) {
    var tab by remember { mutableIntStateOf(0) }
    // posisi diukur dari video (lebar 806u, tinggi 360u, sebelum perspektif); kiri/kanan sebagai pecahan lebar agar cocok di rasio layar lain
    val cardW = if (photoOn) 161f else 206.8f
    val cardH = if (photoOn) 295.6f else 154.7f
    val cardTop = if (photoOn) 26f else 96.5f
    val cardX = wDp * (if (photoOn) .0687f else .0696f)
    val rx = wDp * .6357f
    val rw = wDp * .2785f
    Box(Modifier.fillMaxSize()) {
        AvHandle(u, Modifier.align(Alignment.TopCenter))
        // kartu
        Box(Modifier.offset(x = cardX.dp, y = (cardTop * u).dp).width((cardW * u).dp).height((cardH * u).dp).then(cardMod)) {
            AvCardContent(t, big, u, ink, accent, g, bigCover = photoOn, mini = false, land = true,
                coverMod = Modifier.graphicsLayer { val k = hDp * density / 720f; translationX = 12.3f * npTx(want3d) * k; translationY = 12.5f * npTy(want3d) * k })
        }
        // sampul tengah (mode sampul)
        if (!photoOn) {
            val s = 215f * u
            Box(Modifier.offset(x = (wDp * .3488f).dp, y = ((hDp - s) / 2f - 6f * u).dp).size(s.dp)
                .graphicsLayer { val k = hDp * density / 720f; translationX = 14f * npTx(want3d) * k; translationY = 14f * npTy(want3d) * k }
                .shadow((26 * u).dp, RoundedCornerShape((22 * u).dp), clip = false)) {
                CoverBox(big, Modifier.fillMaxSize(), 22f * u)
                NpCoverLyric(t, Dm.npLyCover, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
            }
        }
        // kolom kanan
        // panel kanan ikut miring (perspektif), sisi kanannya mendekat
        Column(Modifier.offset(x = rx.dp).width(rw.dp).fillMaxHeight().graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, (175f * u / hDp).coerceIn(0f, 1f))
            npPersp(hDp * density / 720f, NP_PANEL_RY - NP_TILT * npTx(want3d), NP_TILT * npTy(want3d))
        }) {
            Spacer(Modifier.height((29.75f * u).dp))
            Row(Modifier.fillMaxWidth().padding(start = (2 * u).dp), verticalAlignment = Alignment.CenterVertically) {
                AvTabs(u, tab, { tab = it }, w = 147f, h = 28f, fs = 10f)
                Spacer(Modifier.weight(1f))
                AvAA(u, Modifier.offset(x = (-3f * u).dp, y = (-4.75f * u).dp))
            }
            Spacer(Modifier.height((10.5f * u).dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) {
                    if (Np.liveState.value) {
                        AvLyrics(t, u, Modifier.fillMaxSize())
                        val srcName = Lyr.src(t)
                        if (srcName.isNotEmpty()) Row(Modifier.padding(top = (35.5f * u).dp).tap(scale = .97f) { lyricsSourceSheet() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((5.5f * u).dp)) {
                            AvIc("bars", (6.5f * u).dp, Color.White.copy(alpha = .5f), sw = .6f)
                            T("Lirik dari $srcName", 5.35f * u, color = Color.White, alpha = .5f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else AvNextList(u)
            }
            AvIconRow(t, u, Modifier.padding(start = (2 * u).dp, bottom = (38.25f * u).dp), ic = 17f, box = 37f, accent = accent)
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
            if (sub.isNotEmpty()) T(sub, 12f, alpha = .65f, modifier = Modifier.padding(top = 1.dp))
        }
        MhSwitch(on, Color(0xFF2FD057), onChange)
    }
}

fun npViewSheet() {
    NpPhoto.load()
    KnSh.show("Tampilan pemutar", "npview") {
        val cfg = androidx.compose.ui.platform.LocalConfiguration.current
        if (cfg.screenWidthDp > cfg.screenHeightDp) { NpViewWide(); return@show }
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
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    T("Ganti foto", 15f, weight = 700, modifier = Modifier.tap(scale = .95f) { NpPhoto.pick() }.padding(vertical = 12.dp))
                    T("Hapus foto", 15f, weight = 700, modifier = Modifier.tap(scale = .95f) { NpPhoto.clear() }.padding(vertical = 12.dp))
                }
            }
            // seperti video: dua sakelar ini tampil di mode Sampul maupun Foto sendiri
            if (NpPhoto.has) {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(pal.tx.copy(alpha = .12f)))
                val pr = NpPhoto.prog
                val msg = if (pr < 0 && Dm.npDepth) {
                    val v = NpPhoto.view(androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp.toFloat() / it.screenHeightDp })
                    NpPhoto.note.ifEmpty { v.msg }
                } else ""
                NpSwitchRow("Efek kedalaman", if (msg.isEmpty() && pr < 0) "Orang di foto tampil di depan latar (dipisahkan otomatis di perangkat)." else "", Dm.npDepth) { v ->
                    Dm.npDepth = v; save()
                    if (v) { if (NpPhoto.fg == null) NpPhoto.startDepth() } else NpPhoto.dropDepth()
                }
                if (pr >= 0) {
                    Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("${NpPhoto.stage}… $pr%", 12.5f, alpha = .8f, modifier = Modifier.weight(1f))
                            T("Lewati", 13f, weight = 700, modifier = Modifier.tap { NpPhoto.skip() }.padding(8.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(pal.tx.copy(alpha = .15f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(pr / 100f).clip(CircleShape).background(pal.tx))
                        }
                    }
                } else if (msg.isNotEmpty()) T(msg, 12f, alpha = .65f, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp))
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(pal.tx.copy(alpha = .12f)))
            // keterangan hanya bila ada yang perlu diberitahukan (HP tanpa giroskop / tanpa sensor)
            NpSwitchRow("Gerak 3D", if (NpTilt.kind() == "gyro") "" else NpTilt.hint(), Dm.np3d) { Dm.np3d = it; save() }
        }
    }
}
