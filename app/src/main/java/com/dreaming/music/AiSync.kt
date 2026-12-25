package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Sinkron chat AI per akun (riwayat, karakter, pengaturan AI) lewat Firestore, supaya pindah perangkat tetap terbawa.
 *  - `users/{uid}`: bidang `ai` (JSON dikompres gzip + base64, berisi seluruh data chat + foto karakter kecil) dan `aits` (waktu ubah, ms).
 *  - `users/{uid}/aiimg/{id}`: foto yang dikirim di chat (diperkecil), sebagai usaha terbaik.
 * Aturan: data dengan waktu ubah lebih baru menang. Bila aturan Firestore belum diperbarui, bagian foto dilewati tanpa mengganggu teks.
 */
object AiSync {
    /** status singkat terakhir (untuk Pengaturan chat) */
    var status by mutableStateOf("")
    private var job: Job? = null
    private val lock = Mutex()
    private var lastKick = 0L
    private const val CAP = 430_000        // batas panjang string `ai` (Firestore: 1 MiB per dokumen, sisanya untuk progres)
    private const val MAX_IMGS = 24

    private fun log(s: String) { if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "aisync: $s") }

    fun stop() { job?.cancel(); job = null }

    /** Dipanggil tiap data chat berubah: kirim ke cloud setelah jeda (digabung). */
    fun dirty() {
        if (!Cloud.enabled || !Cloud.signedIn) return
        job?.cancel()
        job = AppScope.launch { delay(12_000); sync() }
    }

    /** Dipanggil saat chat dibuka: periksa perubahan dari perangkat lain (maks. tiap 45 detik). */
    fun kick() {
        if (!Cloud.enabled || !Cloud.signedIn) return
        val now = System.currentTimeMillis()
        if (now - lastKick < 45_000) return
        lastKick = now
        AppScope.launch { sync() }
    }

    internal fun gz(txt: String): String {
        val bo = ByteArrayOutputStream()
        GZIPOutputStream(bo).use { it.write(txt.toByteArray(Charsets.UTF_8)) }
        return Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP)
    }

    internal fun ungz(b64: String): String = GZIPInputStream(Base64.decode(b64, Base64.NO_WRAP).inputStream()).use { String(it.readBytes(), Charsets.UTF_8) }

    /** Perkecil gambar lokal menjadi base64 JPEG. */
    private fun reenc(f: File, maxDim: Int, q: Int): String? = try {
        if (!f.exists()) null else {
            val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bo)
            var ss = 1
            while (bo.outWidth / ss > maxDim * 2 || bo.outHeight / ss > maxDim * 2) ss *= 2
            val bm = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = ss }) ?: return null
            val k = maxDim.toFloat() / maxOf(bm.width, bm.height)
            val sc = if (k < 1f) Bitmap.createScaledBitmap(bm, (bm.width * k).toInt().coerceAtLeast(1), (bm.height * k).toInt().coerceAtLeast(1), true) else bm
            val out = ByteArrayOutputStream(); sc.compress(Bitmap.CompressFormat.JPEG, q, out)
            if (sc !== bm) sc.recycle(); bm.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    } catch (e: Throwable) { null }

    private fun avatarIds(o: JSONObject): List<String> {
        val l = ArrayList<String>()
        o.optString("av").takeIf { it.isNotEmpty() }?.let { l.add(it) }
        val ca = o.optJSONArray("chars")
        if (ca != null) for (i in 0 until ca.length()) ca.optJSONObject(i)?.optString("av")?.takeIf { it.isNotEmpty() }?.let { l.add(it) }
        return l.distinct()
    }

    private fun chatImgIds(): List<String> = (Ai.idsOf(Ai.msgs, Ai.arch) + Ai.chars.flatMap { Ai.idsOf(it.msgs, it.arch) }).distinct().takeLast(MAX_IMGS)

    /** Potong salinan JSON (bukan data lokal) sampai muat: buang arsip tertua, lalu pesan tertua. */
    private fun fit(o: JSONObject): String {
        var s = gz(o.toString())
        var rounds = 0
        while (s.length > CAP && rounds < 60) {
            rounds++
            val targets = ArrayList<JSONObject>(); targets.add(o)
            o.optJSONArray("chars")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { targets.add(it) } }
            var cut = false
            for (t in targets) { val a = t.optJSONArray("arch"); if (a != null && a.length() > 0) { a.remove(0); cut = true } }
            if (!cut) for (t in targets) { val m = t.optJSONArray("msgs"); if (m != null && m.length() > 40) { repeat(20) { m.remove(0) }; cut = true } }
            if (!cut) break
            s = gz(o.toString())
        }
        return s
    }

    private suspend fun put(@Suppress("UNUSED_PARAMETER") uid: String, path: String, fields: JSONObject, mask: String, s: Cloud.Sess) {
        Cloud.fs("PATCH", "$path?$mask", JSONObject().put("fields", fields), s)
    }

    private fun sv(v: String) = JSONObject().put("stringValue", v)

    private val baseFile: File get() = File(Dm.userDir(), "aibase.txt")
    private fun readBase(): Long = try { baseFile.readText().trim().toLong() } catch (e: Throwable) { 0L }
    private fun writeBase(v: Long) { try { baseFile.writeText(v.toString()) } catch (e: Throwable) { } }

    private fun hasChat(a: JSONArray?): Boolean = a != null && a.length() > 1

    /** Gabungkan dua versi yang sama-sama berubah: isi [win] dipertahankan, percakapan [lose] disimpan sebagai arsip agar tidak ada yang hilang. */
    internal fun mergeLoser(win: JSONObject, lose: JSONObject, now: Long) {
        fun arch(o: JSONObject): JSONArray = o.optJSONArray("arch") ?: JSONArray().also { o.put("arch", it) }
        fun keys(a: JSONArray) = (0 until a.length()).map { a.optJSONObject(it)?.let { x -> x.optLong("t").toString() + "|" + x.optString("n") } ?: "" }.toHashSet()
        fun fold(w: JSONObject, l: JSONObject, label: String) {
            val wa = arch(w); val ks = keys(wa)
            val la = l.optJSONArray("arch")
            if (la != null) for (i in 0 until la.length()) { val x = la.optJSONObject(i) ?: continue; if ((x.optLong("t").toString() + "|" + x.optString("n")) !in ks) wa.put(x) }
            val lm = l.optJSONArray("msgs")
            if (hasChat(lm) && lm.toString() != (w.optJSONArray("msgs") ?: JSONArray()).toString())
                wa.put(JSONObject().put("t", now).put("n", label).put("msgs", lm))
        }
        fold(win, lose, "Cadangan sinkron")
        val wc = win.optJSONArray("chars") ?: JSONArray().also { win.put("chars", it) }
        val lc = lose.optJSONArray("chars")
        if (lc != null) for (i in 0 until lc.length()) {
            val c = lc.optJSONObject(i) ?: continue
            var found: JSONObject? = null
            for (j in 0 until wc.length()) { val x = wc.optJSONObject(j); if (x != null && x.optString("id") == c.optString("id")) { found = x; break } }
            if (found == null) wc.put(c) else fold(found, c, "Cadangan sinkron")
        }
    }

    suspend fun sync() { lock.withLock { syncLocked() } }

    private suspend fun syncLocked() {
        val s = Cloud.session() ?: return
        if (!Cloud.enabled) return
        val user = Dm.sess
        try {
            withContext(Dispatchers.Main.immediate) { Ai.load() }
            val uid = s.uid
            val doc: JSONObject? = try { Cloud.fs("GET", "users/$uid", null, s) as JSONObject } catch (e: Cloud.CloudErr) { if (e.http == 404) null else throw e }
            val f = doc?.optJSONObject("fields")
            val rb = f?.optJSONObject("ai")?.optString("stringValue") ?: ""
            val rts = f?.optJSONObject("aits")?.optString("integerValue")?.toLongOrNull() ?: 0L
            val lts = withContext(Dispatchers.Main.immediate) { Ai.ts }
            val base = readBase()
            log("lokal=$lts jauh=$rts dasar=$base jauhAda=${rb.isNotEmpty()}")
            val remoteNew = rb.isNotEmpty() && rts > base
            val localNew = lts > base
            if (remoteNew) {
                val o = JSONObject(ungz(rb))
                val avs = o.optJSONObject("avs")
                o.remove("avs")
                // gambar dulu (berkas), baru data (agar UI langsung menemukan gambarnya)
                if (avs != null) for (id in avatarIds(o)) {
                    val b = avs.optString(id)
                    if (b.isNotEmpty()) try { val fl = Ai.imgFile(id); if (!fl.exists()) fl.writeBytes(Base64.decode(b, Base64.NO_WRAP)) } catch (e: Throwable) { }
                }
                var newTs = rts
                var toPush: JSONObject? = null
                val ok = withContext(Dispatchers.Main.immediate) {
                    if (Dm.sess != user || Cloud.uid() != uid || Ai.busy || Ai.ts != lts) false
                    else {
                        if (localNew) {
                            // kedua sisi berubah sejak sinkron terakhir: pakai yang terbaru, simpan percakapan lain sebagai arsip
                            val loc = Ai.snapshot()
                            val localWins = lts > rts
                            val win = if (localWins) loc else o
                            val lose = if (localWins) o else loc
                            mergeLoser(win, lose, System.currentTimeMillis())
                            newTs = maxOf(System.currentTimeMillis(), rts + 1, lts + 1)
                            win.put("ts", newTs)
                            Ai.adopt(win); toPush = win
                        } else Ai.adopt(o)
                        true
                    }
                }
                log("terapkan dari cloud ok=$ok bentrok=$localNew")
                if (ok) {
                    writeBase(newTs)
                    pullImgs(uid, s)
                    if (toPush != null) pushSnapshot(uid, s, newTs)
                    status = "Chat AI tersinkron"
                }
            } else if (localNew) {
                if (!pushSnapshot(uid, s, lts)) return
                writeBase(lts)
                status = "Chat AI tersinkron"
            } else if (rb.isNotEmpty()) {
                pullImgs(uid, s)   // waktu sama: pastikan foto chat ada di perangkat ini
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Cloud.CloudErr) { status = if (e.code == "NETWORK") "Offline" else "Gagal sinkron chat AI (${e.code})"; log("galat ${e.code} ${e.message}") }
        catch (e: Throwable) { status = "Gagal sinkron chat AI"; log("galat $e") }
    }

    /** Kirim data chat lokal (saat ini) ke cloud. true bila berhasil. */
    private suspend fun pushSnapshot(uid: String, s: Cloud.Sess, ts: Long): Boolean {
        val user = Dm.sess
        val pair = withContext(Dispatchers.Main.immediate) {
            if (Dm.sess != user || Cloud.uid() != uid) null else Pair(Ai.snapshot().put("ts", ts), chatImgIds())
        } ?: return false
        val o = pair.first
        val avs = JSONObject()
        for (id in avatarIds(o)) reenc(Ai.imgFile(id), 256, 72)?.let { avs.put(id, it) }
        o.put("avs", avs)
        val blob = withContext(Dispatchers.Default) { fit(o) }
        put(uid, "users/$uid", JSONObject().put("ai", sv(blob)).put("aits", JSONObject().put("integerValue", ts.toString())), "updateMask.fieldPaths=ai&updateMask.fieldPaths=aits", s)
        log("kirim ke cloud ${blob.length} karakter ts=$ts")
        pushImgs(uid, pair.second, s)
        return true
    }

    private val syncedFile: File get() = File(Dm.userDir(), "aiimg_synced.txt")
    private fun syncedIds(): MutableSet<String> = try { syncedFile.readLines().toMutableSet() } catch (e: Throwable) { mutableSetOf() }

    private suspend fun pushImgs(uid: String, ids: List<String>, s: Cloud.Sess) {
        val done = syncedIds()
        var changed = false
        for (id in ids) {
            if (id in done) continue
            val b = reenc(Ai.imgFile(id), 720, 68) ?: continue
            if (b.length > 700_000) continue
            try {
                put(uid, "users/$uid/aiimg/$id", JSONObject().put("d", sv(b)), "updateMask.fieldPaths=d", s)
                done.add(id); changed = true
            } catch (e: Cloud.CloudErr) { log("foto $id gagal ${e.code}"); break }   // aturan belum diperbarui / offline: lewati
        }
        if (changed) try { syncedFile.writeText(done.joinToString("\n")) } catch (e: Throwable) { }
    }

    private suspend fun pullImgs(uid: String, s: Cloud.Sess) {
        val ids = withContext(Dispatchers.Main.immediate) { chatImgIds() }
        var got = 0
        for (id in ids) {
            val fl = Ai.imgFile(id)
            if (fl.exists()) continue
            try {
                val d = Cloud.fs("GET", "users/$uid/aiimg/$id", null, s) as JSONObject
                val b = d.optJSONObject("fields")?.optJSONObject("d")?.optString("stringValue") ?: continue
                fl.writeBytes(Base64.decode(b, Base64.NO_WRAP)); got++
            } catch (e: Cloud.CloudErr) { if (e.http != 404) { log("unduh foto $id gagal ${e.code}"); break } }
        }
        if (got > 0) withContext(Dispatchers.Main.immediate) { Ai.bump() }
    }
}
