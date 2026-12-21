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
