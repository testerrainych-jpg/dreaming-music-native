package com.dreaming.music

import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Cover tersimpan (cover lagu/album buatan pengguna) + pemuat gambar cover. */
object Covers {
    val io = Executors.newFixedThreadPool(3).asCoroutineDispatcher()
    var ver by mutableIntStateOf(0)
    private val keys = HashSet<String>()
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 6).toInt().coerceIn(48 * 1024 * 1024, 160 * 1024 * 1024)) {
        override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4
    }
    private fun dir() = File(Dm.userDir(), "cov")
    private fun safe(k: String) = k.replace(Regex("[^A-Za-z0-9_-]"), "_")

    fun reset() { keys.clear(); cache.evictAll(); ver++ }

    fun scan() {
        keys.clear(); cache.evictAll()
        dir().list()?.forEach { if (it.endsWith(".jpg")) keys.add(it.removeSuffix(".jpg")) }
        ver++
    }

    fun hasUser(k: String) = k.isNotEmpty() && safe(k) in keys
    fun file(k: String) = File(dir(), safe(k) + ".jpg")

    fun set(k: String, b: Bitmap) {
        try { Imgs.saveJpeg(b, file(k), 90); keys.add(safe(k)); dropKey("u:" + k); ver++ }
        catch (e: Throwable) { Ov.toast("Cover belum tersimpan permanen (memori penuh?)") }
    }

    fun delUser(k: String) {
        if (k.isEmpty()) return
        try { file(k).delete() } catch (e: Throwable) { }
        keys.remove(safe(k)); dropKey("u:" + k); ver++
    }

    private fun dropKey(prefix: String) {
        val snap = cache.snapshot().keys.filter { it.startsWith(prefix + "@") }
        for (s in snap) cache.remove(s)
    }

    /** Deskriptor sumber cover sebuah lagu: "u:key" | "d:mid" | "n:url" | "". */
    fun desc(t: Track?): String {
        if (t == null) return ""
        val u = Lib.ucovKey(t)
        if (u.isNotEmpty()) return "u:$u"
        if (t.on) return if (t.img.isNotEmpty()) "n:" + t.img else ""
        if (t.dev && t.art != 0) return "d:" + t.mid
        return ""
    }

    fun albDesc(a: AlbumView): String {
        val k = Lib.acv[a.key]
        if (k != null && hasUser(k)) return "u:$k"
        for (i in a.ids) {
            val t = Lib.tr(i) ?: continue
            if (t.cv.isNotEmpty() && hasUser(t.cv)) return "u:" + t.cv
            if (t.dev && t.art != 0) return "d:" + t.mid
        }
        return ""
    }

    fun peek(d: String, px: Int): ImageBitmap? = cache.get("$d@${bucket(px)}")

    private val BUCKETS = intArrayOf(128, 192, 256, 384, 512, 768, 1024, 1600)
    /** Ukuran decode (piksel nyata) terdekat yang cukup untuk [px]; maksimum 1600. */
    fun bucket(px: Int): Int { for (b in BUCKETS) if (px <= b) return b; return BUCKETS.last() }

    fun load(d: String, px: Int): ImageBitmap? {
        val b = bucket(px)
        val ck = "$d@$b"
        cache.get(ck)?.let { return it }
        val r: ImageBitmap? = try {
            when {
                d.startsWith("u:") -> Imgs.decodeFile(file(d.substring(2)), b)
                d.startsWith("d:") -> devArt(d.substring(2).toLong(), b)
                d.startsWith("n:") -> netImg(d.substring(2), b)
                d.startsWith("f:") -> Imgs.decodeFile(File(d.substring(2)), b)
                else -> null
            }
        } catch (e: Throwable) { null }
        if (r != null) cache.put(ck, r)
        return r
    }

    private fun devArt(mid: Long, size: Int): ImageBitmap? {
        val ctx = Dm.app
        val uri = ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mid)
        // gambar tertanam di berkas = resolusi asli (tajam); thumbnail sistem sering kecil, jadi dipakai sebagai cadangan
        try {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                val p = r.embeddedPicture
                if (p != null) {
                    val o = BitmapFactory.Options(); o.inJustDecodeBounds = true
                    BitmapFactory.decodeByteArray(p, 0, p.size, o)
                    if (o.outWidth > 0) {
                        val o2 = BitmapFactory.Options(); o2.inSampleSize = Imgs.sample(o.outWidth, o.outHeight, size)
                        BitmapFactory.decodeByteArray(p, 0, p.size, o2)?.let { return it.asImageBitmap() }
                    }
                }
            } finally { try { r.release() } catch (e: Throwable) { } }
        } catch (e: Throwable) { }
        if (Build.VERSION.SDK_INT >= 29) {
            try { return ctx.contentResolver.loadThumbnail(uri, Size(size, size), null).asImageBitmap() } catch (e: Throwable) { }
        }
        return null
    }

    // ---------- gambar online: versi resolusi tinggi + cache disk ----------
    private val netDir by lazy { File(Dm.app.cacheDir, "covnet").also { it.mkdirs() } }
    private var netCount = 0

    private fun sha(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Alamat versi beresolusi lebih tinggi dari sebuah gambar sumber musik (terbaik dulu); alamat asli selalu terakhir. */
    fun hdUrls(u: String): List<String> {
        val out = ArrayList<String>()
        fun add(x: String) { if (x.isNotEmpty() && x !in out) out.add(x) }
        try {
            Regex("/vi(?:_webp)?/([\\w-]{11})/").find(u)?.let { m ->
                val id = m.groupValues[1]
                add("https://i.ytimg.com/vi/$id/maxresdefault.jpg")
                add("https://i.ytimg.com/vi/$id/sddefault.jpg")
            }
            if (u.contains("mzstatic.com")) add(Regex("/\\d+x\\d+(bb|cc|sr)?(-\\d+)?\\.(jpg|png|webp)(\\?.*)?$").replace(u, "/1200x1200bb.jpg"))
            if (u.contains("dzcdn.net")) add(Regex("/\\d+x\\d+-(\\d{6})-(\\d+)-0-0\\.jpg").replace(u) { "/1000x1000-" + it.groupValues[1] + "-" + it.groupValues[2] + "-0-0.jpg" })
            if (u.contains("googleusercontent.com") || u.contains("ggpht.com")) {
                add(Regex("=w\\d+-h\\d+").replace(u, "=w1200-h1200").let { x -> Regex("=s\\d+").replace(x, "=s1200") })
            }
            Regex("^(https?://coverartarchive\\.org/release/[^/]+/front)-\\d+$").find(u)?.let { m ->
                add(m.groupValues[1] + "-1200"); add(m.groupValues[1] + "-500")
            }
        } catch (e: Throwable) { }
        add(u)
        return out
    }

    private fun download(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 12000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        try {
            if (c.responseCode !in 200..299) return null
            if (c.contentLengthLong > 16L * 1024 * 1024) return null
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun prune() {
        try {
            val fs = netDir.listFiles() ?: return
            var total = fs.sumOf { it.length() }
            if (total < 220L * 1024 * 1024) return
            for (f in fs.sortedBy { it.lastModified() }) { if (total < 150L * 1024 * 1024) break; total -= f.length(); f.delete() }
        } catch (e: Throwable) { }
    }

    /** Byte gambar terbaik untuk [url] (dari cache disk bila ada; kalau belum, diunduh dari versi terbaik yang tersedia). */
    fun netBytes(url: String): ByteArray? {
        if (!url.startsWith("http")) return null
        val key = File(netDir, sha(url))
        try { if (key.exists() && key.length() > 512) { key.setLastModified(System.currentTimeMillis()); return key.readBytes() } } catch (e: Throwable) { }
        var best: ByteArray? = null
        var small: ByteArray? = null; var smallArea = 0
        for (u in hdUrls(url)) {
            val b = try { download(u) } catch (e: Throwable) { null } ?: continue
            val o = BitmapFactory.Options(); o.inJustDecodeBounds = true
            try { BitmapFactory.decodeByteArray(b, 0, b.size, o) } catch (e: Throwable) { }
            if (o.outWidth < 200 || o.outHeight < 150) {
                // gambar kecil (mis. sampul Internet Archive): simpan sebagai cadangan terbaik, jangan buang
                val ar = o.outWidth * o.outHeight
                if (o.outWidth >= 140 && o.outHeight >= 140 && ar > smallArea) { small = b; smallArea = ar }
                continue
            }
            best = b; break
        }
        if (best == null) best = small
        if (best != null) {
            try { key.writeBytes(best) } catch (e: Throwable) { }
            if (++netCount % 40 == 0) prune()
        }
        return best
    }

    private fun netImg(url: String, size: Int): ImageBitmap? {
        val bytes = netBytes(url) ?: return null
        val o = BitmapFactory.Options(); o.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return null
        val o2 = BitmapFactory.Options(); o2.inSampleSize = Imgs.sample(o.outWidth, o.outHeight, size)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2)?.asImageBitmap()
    }
}

/** Muat bitmap cover secara asinkron. */
@Composable
fun rememberCover(d: String, dpSize: Int, onFail: () -> Unit = {}): ImageBitmap? {
    // ukuran dari pemanggil dalam dp -> piksel layar nyata, supaya cover tajam di layar beresolusi tinggi
    val px = (dpSize * LocalDensity.current.density).toInt().coerceIn(64, 1600)
    val v = Covers.ver
    var bmp by remember(d, px, v) { mutableStateOf(Covers.peek(d, px)) }
    LaunchedEffect(d, px, v) {
        if (bmp == null && d.isNotEmpty()) {
            val r = withContext(Covers.io) { Covers.load(d, px) }
            if (r != null) bmp = r else onFail()
        }
    }
    return bmp
}

/** Cover bawaan (langit + awan, DCV pada web), digambar vektor dan dipotong seperti object-fit: cover. */
fun DrawScope.drawDefaultCover() {
    val s = maxOf(size.width / 400f, size.height / 600f)
    val ox = (size.width - 400f * s) / 2f
    val oy = (size.height - 600f * s) / 2f
    clipRect {
        withTransform({ translate(ox, oy); scale(s, s, Offset.Zero) }) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF4F7CFF), Color(0xFF8FD3FF)), 0f, 600f), Offset.Zero, GSize(400f, 600f))
            fun soft(cx: Float, cy: Float, r: Float, a: Float) {
                val rr = r + 14f
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.White.copy(alpha = a), (r - 4f) / rr to Color.White.copy(alpha = a),
                        1f to Color.White.copy(alpha = 0f), center = Offset(cx, cy), radius = rr
                    ), rr, Offset(cx, cy)
                )
            }
            for ((x, y, r) in listOf(Triple(70f, 440f, 70f), Triple(170f, 410f, 90f), Triple(290f, 450f, 80f), Triple(380f, 500f, 70f), Triple(40f, 540f, 90f), Triple(200f, 560f, 100f), Triple(340f, 585f, 90f)))
                soft(x, y, r, .85f)
            for ((x, y, rx, ry) in listOf(listOf(300f, 150f, 70f, 22f), listOf(110f, 230f, 80f, 24f))) {
                withTransform({ scale(1f, ry / rx, Offset(x, y)) }) { soft(x, y, rx, .55f) }
            }
            for ((x, y, r) in listOf(Triple(60f, 90f, 2.5f), Triple(330f, 60f, 3f), Triple(220f, 120f, 2f), Triple(140f, 40f, 2f)))
                drawCircle(Color.White, r, Offset(x, y))
        }
    }
}

/** Gambar cover untuk sebuah lagu (kotak persegi). [fallbackDefault] true → cover bawaan jika tidak ada. */
@Composable
fun TrackCover(t: Track?, px: Int, modifier: Modifier = Modifier, fallbackDefault: Boolean = false) {
    val d = Covers.desc(t)
    val bmp = rememberCover(d, px) { if (t != null && t.dev && !d.startsWith("u:")) t.art = 0 }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            if (bmp != null) drawCover(bmp, 0f, 0f, size.width, size.height)
            else if (fallbackDefault) drawDefaultCover()
        }
    }
}

@Composable
fun AlbumCover(a: AlbumView?, px: Int, modifier: Modifier = Modifier) {
    val d = if (a == null) "" else Covers.albDesc(a)
    val bmp = rememberCover(d, px)
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) { if (bmp != null) drawCover(bmp, 0f, 0f, size.width, size.height) }
    }
}

private var defImg: ImageBitmap? = null

/** Cover bawaan sebagai bitmap (untuk notifikasi dan perhitungan warna). */
fun defaultCoverImage(px: Int = 512): ImageBitmap {
    defImg?.let { if (it.width == px) return it }
    val ib = ImageBitmap(px, px)
    val cd = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
    cd.draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(ib), GSize(px.toFloat(), px.toFloat())) { drawDefaultCover() }
    if (px == 512) defImg = ib
    return ib
}
