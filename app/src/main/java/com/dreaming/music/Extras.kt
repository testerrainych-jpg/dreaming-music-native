package com.dreaming.music

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.runBlocking
import java.io.File

// =====================================================================================================
//  Atur suara (equalizer), Unduh, Buat poster — item menu lagu seperti di video referensi
// =====================================================================================================

// ---------- atur suara ----------
fun eqSheet() {
    KnSh.show("Atur suara", "eq") {
        val pal = LocalPal.current
        Eq.load()
        if (!Eq.supported || Eq.levels.isEmpty()) {
            T("Perangkat ini tidak menyediakan equalizer untuk pemutar. Coba putar lagu dulu, lalu buka menu ini lagi.", 14f, alpha = .75f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp))
        } else {
            KnIt("Aktifkan pemerataan suara", if (Eq.on) "Hidup" else "Mati", icon = "eq", ck = Eq.on) { Eq.on = !Eq.on; Eq.apply(); Eq.save() }
            if (Eq.presets.isNotEmpty()) {
                val fl = Flow()
                KnLabel("Preset", fl.m(10f, 4f))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in Eq.presets.indices) {
                        val sel = Eq.preset == i
                        Box(
                            Modifier.height(34.dp).tap(scale = .95f) { Eq.usePreset(i) }.clip(RoundedCornerShape(17.dp)).background(if (sel) pal.p else pal.ch).padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) { T(Eq.presets[i], 13f, weight = 600, color = if (sel) Color.White else pal.pd, maxLines = 1, softWrap = false) }
                    }
                }
            }
            val f2 = Flow()
            KnLabel("Pita frekuensi", f2.m(12f, 4f))
            for (b in Eq.levels.indices) {
                val hz = Eq.freqs.getOrNull(b) ?: 0
                val lab = if (hz >= 1000) (if (hz % 1000 == 0) "${hz / 1000} kHz" else "${hz / 100 / 10.0} kHz") else "$hz Hz"
                val db = Math.round(Eq.levels[b] / 100f)
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(lab, 12.5f, weight = 600, alpha = .8f, modifier = Modifier.width(64.dp))
                    DmSlider(Eq.levels[b].toFloat(), Eq.minL.toFloat(), Eq.maxL.toFloat(), { Eq.setLevel(b, it.toInt()) }, Modifier.weight(1f).height(18.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), onDone = { Eq.save() })
                    T((if (db > 0) "+" else "") + db + " dB", 12f, weight = 600, alpha = .8f, align = TextAlign.End, modifier = Modifier.width(52.dp))
                }
            }
            val f3 = Flow()
            KnLabel("Penguat bass", f3.m(12f, 4f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                KIc("vol1", 20f, pal.pd)
                DmSlider(Eq.bass.toFloat(), 0f, 1000f, { Eq.bass = it.toInt(); if (Eq.bass > 0) Eq.on = true; Eq.apply() }, Modifier.weight(1f).height(18.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), onDone = { Eq.save() })
                T("${Eq.bass / 10}%", 12f, weight = 600, alpha = .8f, align = TextAlign.End, modifier = Modifier.width(52.dp))
            }
            KnRw { KnBtn("Atur ulang", { Eq.reset() }, Modifier.weight(1f), ghost = true) }
        }
    }
}

// ---------- unduh ----------
object Dl {
    private val busy = HashSet<Long>()

    /** Hanya sumber berlisensi bebas yang boleh diunduh. */
    fun supported(t: Track) = t.on && (t.src == "ia" || t.src == "wc")

    fun sub(t: Track): String = when {
        !t.on -> "Sudah ada di perangkat"
        supported(t) -> "Untuk didengar tanpa internet"
        else -> "Hanya Internet Archive & Wikimedia Commons"
    }

    fun start(t: Track) {
        if (!t.on) { Ov.toast("Lagu ini sudah ada di perangkat ✓"); return }
        if (!supported(t)) { Ov.toast("Lagu dari sumber ini hanya bisa diputar online (hak cipta). Unduhan tersedia untuk Internet Archive & Wikimedia Commons."); return }
        if (!busy.add(t.id)) { Ov.toast("Sedang mengunduh…"); return }
        Ov.toast("Mengunduh “" + t.t + "”…")
        val title = t.t; val artist = t.a; val album = t.al; val cover = t.img
        Thread {
            var err: String? = null
            try {
                val res = runBlocking { OnlineApi.resolve(t) }
                val c = res.cands.firstOrNull() ?: throw Exception("tidak ada berkas audio")
                val m = c.mime.lowercase()
                val ext = when {
                    m.contains("mpeg") || m.contains("mp3") -> "mp3"
                    m.contains("ogg") || m.contains("opus") -> "ogg"
                    m.contains("flac") -> "flac"
                    m.contains("wav") -> "wav"
                    m.contains("webm") -> "webm"
                    m.contains("mp4") || m.contains("m4a") || m.contains("aac") -> "m4a"
                    else -> c.url.substringBefore('?').substringAfterLast('.', "mp3").lowercase().filter { it.isLetterOrDigit() }.take(4).ifEmpty { "mp3" }
                }
                val dir = File(Dm.userDir(), "files"); dir.mkdirs()
                val f = File(dir, "dl_" + t.id + "_" + System.currentTimeMillis() + "." + ext)
                val u = java.net.URL(c.url)
                val cn = u.openConnection() as java.net.HttpURLConnection
                cn.setRequestProperty("User-Agent", if (u.host.endsWith("wikimedia.org")) Net.APP_UA else Net.UA)
                cn.connectTimeout = 15000; cn.readTimeout = 25000; cn.instanceFollowRedirects = true
                if (cn.responseCode !in 200..299) throw Exception("HTTP " + cn.responseCode)
                if (cn.contentLengthLong > 250L * 1024 * 1024) throw Exception("berkas terlalu besar (>250 MB)")
                cn.inputStream.use { ins -> f.outputStream().use { ins.copyTo(it) } }
                if (f.length() < 2048) { f.delete(); throw Exception("berkas kosong") }
                Lib.addFile(f, title, artist, album, cover)
            } catch (e: Throwable) {
                err = e.message ?: "gagal"
            } finally {
                busy.remove(t.id)
            }
            if (err != null) android.os.Handler(android.os.Looper.getMainLooper()).post { Ov.toast("Gagal mengunduh: $err") }
        }.start()
    }
}

// ---------- poster ----------
private fun posterFont(res: Int): android.graphics.Typeface = try { ResourcesCompat.getFont(Dm.app, res) ?: android.graphics.Typeface.DEFAULT_BOLD } catch (e: Throwable) { android.graphics.Typeface.DEFAULT_BOLD }

/** Poster 1080x1920: gradien dari warna cover, cover bersudut membulat, judul + artis. */
fun makePoster(t: Track, cover: Bitmap?): Bitmap {
    val W = 1080; val H = 1920
    val bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    val c = Canvas(bm)
    var hue = Dm.hue.toFloat(); var sat = .5f
    if (cover != null) {
        try {
            val s = Bitmap.createScaledBitmap(cover, 8, 8, true)
            var r = 0f; var g = 0f; var b = 0f
            for (y in 0 until 8) for (x in 0 until 8) { val p = s.getPixel(x, y); r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255 }
            val hs = FloatArray(3)
            ColorUtils.RGBToHSL((r / 64f).toInt(), (g / 64f).toInt(), (b / 64f).toInt(), hs)
            hue = hs[0]; sat = hs[1]
        } catch (e: Throwable) { }
    }
    val sa = sat.coerceIn(.35f, .7f)
    val top = ColorUtils.HSLToColor(floatArrayOf(hue, sa, .36f))
    val bot = ColorUtils.HSLToColor(floatArrayOf((hue + 26f) % 360f, sa, .15f))
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    p.shader = LinearGradient(0f, 0f, W * .45f, H.toFloat(), top, bot, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
    p.shader = null
    // cover
    val cs = 840f; val cx = (W - cs) / 2f; val cy = 270f
    val rr = RectF(cx, cy, cx + cs, cy + cs)
    p.color = 0xFF000000.toInt(); p.setShadowLayer(70f, 0f, 30f, 0x70000000); c.drawRoundRect(rr, 70f, 70f, p); p.clearShadowLayer()
    c.save()
    val clip = Path(); clip.addRoundRect(rr, 70f, 70f, Path.Direction.CW); c.clipPath(clip)
    if (cover != null) {
        val sw = cover.width; val sh = cover.height; val sq = minOf(sw, sh)
        c.drawBitmap(cover, Rect((sw - sq) / 2, (sh - sq) / 2, (sw + sq) / 2, (sh + sq) / 2), rr, p)
    } else {
        p.shader = LinearGradient(cx, cy, cx + cs, cy + cs, ColorUtils.HSLToColor(floatArrayOf(hue, .6f, .62f)), ColorUtils.HSLToColor(floatArrayOf((hue + 40f) % 360f, .6f, .45f)), Shader.TileMode.CLAMP)
        c.drawRect(rr, p); p.shader = null
    }
    c.restore()
    // teks
    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    tp.typeface = posterFont(R.font.poppins_bold); tp.textSize = 72f; tp.color = 0xFFFFFFFF.toInt()
    val tl = StaticLayout.Builder.obtain(t.t, 0, t.t.length, tp, 880).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
    var y = cy + cs + 90f
    c.save(); c.translate((W - 880) / 2f, y); tl.draw(c); c.restore()
    y += tl.height + 20f
    val ap = TextPaint(Paint.ANTI_ALIAS_FLAG)
    ap.typeface = posterFont(R.font.poppins_semibold); ap.textSize = 48f; ap.color = 0xFFFFFFFF.toInt(); ap.alpha = 205
    val artist = t.a.ifEmpty { "Artis tidak diketahui" }
    val al = StaticLayout.Builder.obtain(artist, 0, artist.length, ap, 880).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).build()
    c.save(); c.translate((W - 880) / 2f, y); al.draw(c); c.restore()
    val fp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    fp.typeface = posterFont(R.font.poppins_medium); fp.textSize = 36f; fp.color = 0xFFFFFFFF.toInt(); fp.alpha = 140; fp.textAlign = Paint.Align.CENTER
    c.drawText("Dreaming Music", W / 2f, H - 110f, fp)
    return bm
}

private fun posterFile(bm: Bitmap, t: Track): File {
    val dir = File(Dm.app.cacheDir, "posters"); dir.mkdirs()
    val f = File(dir, "poster_" + t.id + ".png")
    f.outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return f
}

private fun sharePoster(bm: Bitmap, t: Track) {
    try {
        val f = posterFile(bm, t)
        val uri = FileProvider.getUriForFile(Dm.app, Dm.app.packageName + ".fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Dm.app.startActivity(Intent.createChooser(i, "Bagikan poster").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Throwable) { Ov.toast("Tidak bisa membagikan poster") }
}

private fun savePoster(bm: Bitmap, t: Track) {
    try {
        if (Build.VERSION.SDK_INT < 29) { sharePoster(bm, t); return }
        val cv = ContentValues()
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "Poster " + t.t.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "lagu" } + " " + System.currentTimeMillis() + ".png")
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dreaming Music")
        val u = Dm.app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: throw Exception("gagal")
        Dm.app.contentResolver.openOutputStream(u)?.use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Ov.toast("Poster disimpan di Galeri ✓")
    } catch (e: Throwable) { Ov.toast("Gagal menyimpan poster") }
}

fun posterSheet(t: Track) {
    KnSh.show("Buat poster", "poster") {
        val cv = rememberCover(Covers.desc(t), 640)
        val bm = remember(t.id, cv) {
            try {
                var b = cv?.asAndroidBitmap()
                if (b != null && b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
                makePoster(t, b)
            } catch (e: Throwable) { null }
        }
        if (bm == null) {
            T("Gagal membuat poster.", 14f, alpha = .75f, modifier = Modifier.padding(10.dp))
        } else {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                Image(bm.asImageBitmap(), null, Modifier.height(340.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit)
            }
            KnRw {
                KnBtn("Bagikan", { sharePoster(bm, t) }, Modifier.weight(1f))
                if (Build.VERSION.SDK_INT >= 29) KnBtn("Simpan ke Galeri", { savePoster(bm, t) }, Modifier.weight(1f), ghost = true)
            }
        }
    }
}
