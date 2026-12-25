package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Profil publik lokal per akun: nickname, foto, dan apakah status online/lagu dibagikan ke teman.
 * Disimpan di `u/<akun>/prof.json` + `photo.jpg`. [pts] = waktu ubah terakhir (untuk gabung dengan salinan cloud: yang terbaru menang).
 */
object Prof {
    var nick by mutableStateOf("")
    var photo by mutableStateOf<ImageBitmap?>(null)
    var show by mutableStateOf(true)
    var pts = 0L
    /** salinan foto kecil (192 px, base64 JPEG) yang dikirim ke profil publik */
    var small = ""

    private fun f() = File(Dm.userDir(), "prof.json")
    private fun pf() = File(Dm.userDir(), "photo.jpg")

    fun load() {
        nick = ""; photo = null; show = true; pts = 0L; small = ""
        try {
            val f = f()
            if (f.exists()) {
                val o = JSONObject(f.readText())
                nick = o.optString("n"); show = o.optInt("sh", 1) != 0; pts = o.optLong("pts"); small = o.optString("sm")
            }
            photo = Imgs.decodeFile(pf(), 640)
            if (photo == null) small = ""
        } catch (e: Throwable) { }
    }

    private fun save() {
        try { f().writeText(JSONObject().put("n", nick).put("sh", if (show) 1 else 0).put("pts", pts).put("sm", small).toString()) } catch (e: Throwable) { }
    }

    fun clean(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    /** Pesan galat untuk nickname [raw] (null = valid). Kosong dianggap valid (= pakai nama bawaan). */
    fun check(raw: String): String? {
        val n = clean(raw)
        if (n.isEmpty()) return null
        return when {
            n.length < 2 -> "Nickname minimal 2 karakter"
            n.length > 24 -> "Nickname maksimal 24 karakter"
            n.any { it.isISOControl() } -> "Nickname memuat karakter yang tidak valid"
            n.none { it.isLetterOrDigit() } -> "Nickname harus memuat huruf atau angka"
            else -> null
        }
    }

    /** Nama bawaan: username (akun username) atau nama Google. */
    fun defaultNick(): String {
        val id = Dm.sess
        val raw = (if (Acct.isGoogle(id)) Acct.display(id) else id).removePrefix("@").substringBefore('@').trim()
        return clean(raw).take(24).ifBlank { "teman" }
    }

    fun effective(): String = nick.ifBlank { defaultNick() }
    /** handle publik: username akun (kosong untuk akun Google) */
    fun handle(): String = if (Dm.sess.isNotEmpty() && !Acct.isGoogle(Dm.sess)) Dm.sess else ""

    /** Simpan nickname. Kosong = kembali ke nama bawaan. Mengembalikan galat atau null. */
    fun setNick(raw: String): String? {
        check(raw)?.let { return it }
        val n = clean(raw)
        if (n == nick) return null
        nick = n
        touch()
        return null
    }

    fun toggleShow(v: Boolean) { if (show == v) return; show = v; touch() }

    fun setPhoto(b: Bitmap) {
        val big = Imgs.scaleMax(b, 320)
        Imgs.saveJpeg(big, pf(), 90)
        photo = Imgs.decodeFile(pf(), 640)
        small = smallB64(b)
        touch()
    }

    fun clearPhoto() {
        pf().delete(); photo = null; small = ""
        touch()
    }

    private fun touch() {
        pts = System.currentTimeMillis()
        save()
        Friends.profileChanged()
    }

    /** Ambil profil dari cloud (HP baru / perubahan dari perangkat lain). */
    fun adopt(n: String, sm: String, sh: Boolean, ts: Long) {
        nick = if (n.isNotEmpty() && check(n) == null && n != defaultNick()) clean(n) else ""
        show = sh
        val bytes = try { if (sm.isEmpty()) null else Base64.decode(sm, Base64.NO_WRAP) } catch (e: Throwable) { null }
        val bm = bytes?.let { try { BitmapFactory.decodeByteArray(it, 0, it.size) } catch (e: Throwable) { null } }
        if (bm != null) { Imgs.saveJpeg(bm, pf(), 90); photo = Imgs.decodeFile(pf(), 640); small = sm }
        else { pf().delete(); photo = null; small = "" }
        pts = ts
        save()
    }

    /** salinan kecil untuk cloud; dikecilkan bertahap sampai <= 24000 karakter (batas aturan Firestore 30000) */
    private fun smallB64(b: Bitmap): String {
        var out = ""
        for ((dim, q) in listOf(192 to 80, 192 to 62, 160 to 55, 128 to 50, 96 to 45)) {
            out = b64(Imgs.scaleMax(b, dim), q)
            if (out.length <= 24000) break
        }
        return out
    }

    fun b64(b: Bitmap, q: Int): String {
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, q, o)
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    fun decode(b64: String): ImageBitmap? {
        if (b64.isEmpty()) return null
        return try {
            val by = Base64.decode(b64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(by, 0, by.size)?.asImageBitmap()
        } catch (e: Throwable) { null }
    }
}

/** Profil teman / hasil pencarian (hasil bacaan dari cloud). */
class FP(
    val uid: String, val nick: String, val handle: String, val bio: String, val photo: String,
    /** pemilik mengizinkan status dibagikan */
    val show: Boolean,
    val online: Boolean, val playing: Boolean, val title: String, val artist: String,
    /** detik sejak aktivitas terakhir (waktu server), -1 = tidak diketahui */
    val ageSec: Long,
    val exists: Boolean = true
)

/**
 * Teman & profil publik di Firestore (REST):
 *  - `profiles/{uid}`: nick, nickL (huruf kecil, untuk pencarian awalan), h (username), bio, photo (base64 kecil), show, pts, on, seen, np{t,a,pl}
 *  - `users/{uid}/friends/{friendUid}`: daftar teman milik sendiri (privat)
 * Online = penanda `on` + dokumen diperbarui < [onlineSec] detik menurut jam SERVER (selisih updateTime vs readTime), sehingga jam HP tidak berpengaruh.
 */
object Friends {
    const val MAX = 100
    /** batas dianggap online sejak denyut terakhir (denyut tiap 60 dtk) */
    var onlineSec = 150L

    var list by mutableStateOf<List<FP>>(emptyList())
    /** hanya build uji: pakai daftar palsu tanpa cloud */
    var dbgFake by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var err by mutableStateOf("")
    var friendIds by mutableStateOf<Set<String>>(emptySet())
    private var idsLoaded = false

    var results by mutableStateOf<List<FP>>(emptyList())
    var searching by mutableStateOf(false)
    var searchErr by mutableStateOf("")
    var searched by mutableStateOf("")
    private var searchSeq = 0

    /** uji UI: isi awal kolom pencarian */
    var dbgQ = ""
    /** uji: jangan kirim status offline saat keluar akun (supaya teman masih terlihat online) */
    var dbgNoOffline = false

    fun msg(e: Cloud.CloudErr): String = when {
        e.code == "NETWORK" -> "Tidak ada koneksi internet"
        e.code == "DISABLED" -> "Cloud belum aktif di versi ini"
        e.http == 403 -> "Aturan Firestore belum diperbarui. Tempel aturan terbaru (file firebase/firestore.rules) di Firebase Console \u2192 Firestore \u2192 Rules lalu Publish."
        e.http == 401 -> "Sesi cloud kedaluwarsa. Keluar lalu masuk lagi."
        else -> "Gagal (${e.code})"
    }

    // ---------------- util dokumen ----------------
    private fun sv(s: String) = JSONObject().put("stringValue", s)
    private fun bv(b: Boolean) = JSONObject().put("booleanValue", b)
    private fun iv(n: Long) = JSONObject().put("integerValue", n.toString())
    private fun fstr(f: JSONObject?, k: String) = f?.optJSONObject(k)?.optString("stringValue") ?: ""
    private fun fbool(f: JSONObject?, k: String, d: Boolean): Boolean { val v = f?.optJSONObject(k) ?: return d; return if (v.has("booleanValue")) v.optBoolean("booleanValue") else d }
    private fun fint(f: JSONObject?, k: String) = f?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: 0L

    /** "2026-12-23T05:20:11.123456Z" -> epoch ms (0 bila tidak terbaca) */
    fun parseTime(s: String): Long {
        if (s.isEmpty()) return 0L
        return try {
            val base = s.substringBefore('.').removeSuffix("Z")
            val frac = if (s.contains('.')) s.substringAfter('.').removeSuffix("Z").take(3).padEnd(3, '0').toLong() else 0L
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            (sdf.parse(base)?.time ?: return 0L) + frac
        } catch (e: Throwable) { 0L }
    }

    fun toFP(doc: JSONObject, now: Long): FP? {
        val uid = doc.optString("name").substringAfterLast('/')
        val f = doc.optJSONObject("fields") ?: return null
        if (uid.isEmpty()) return null
        val upd = parseTime(doc.optString("updateTime"))
        val age = if (upd > 0 && now > 0) maxOf(0L, (now - upd) / 1000) else -1L
        val show = fbool(f, "show", true)
        val on = show && fbool(f, "on", false) && age in 0..onlineSec
        val np = f.optJSONObject("np")?.optJSONObject("mapValue")?.optJSONObject("fields")
        val title = fstr(np, "t")
        return FP(
            uid, fstr(f, "nick").ifEmpty { "Pengguna" }, fstr(f, "h"), fstr(f, "bio"), fstr(f, "photo"), show,
            on, on && fbool(np, "pl", false) && title.isNotEmpty(), title, fstr(np, "a"), age
        )
    }

    private fun sorted(l: List<FP>): List<FP> = l.sortedWith(
        compareByDescending<FP> { it.playing }.thenByDescending { it.online }
            .thenBy { if (it.ageSec < 0) Long.MAX_VALUE else it.ageSec }.thenBy { it.nick.lowercase(Locale.ROOT) }
    )

    // ---------------- daftar teman ----------------
    private suspend fun loadIds(me: String): Set<String> {
        val out = LinkedHashSet<String>()
        var token = ""
        for (page in 0 until 5) {
            val path = "users/$me/friends?pageSize=300" + (if (token.isNotEmpty()) "&pageToken=" + enc(token) else "")
            val o = Cloud.fs("GET", path) as JSONObject
            val a = o.optJSONArray("documents")
            if (a != null) for (i in 0 until a.length()) out.add(a.getJSONObject(i).optString("name").substringAfterLast('/'))
            token = o.optString("nextPageToken")
            if (token.isEmpty()) break
        }
        return out
    }

    private suspend fun loadProfiles(ids: Collection<String>): List<FP> {
        val res = ArrayList<FP>()
        for (chunk in ids.chunked(60)) {
            val body = JSONObject().put("documents", JSONArray(chunk.map { Cloud.fsName("profiles/$it") }))
            val arr = Cloud.fs("POST", ":batchGet", body) as JSONArray
            var now = 0L
            for (i in 0 until arr.length()) { val t = parseTime(arr.getJSONObject(i).optString("readTime")); if (t > 0) { now = t; break } }
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                val d = e.optJSONObject("found")
                if (d != null) { toFP(d, now)?.let { res.add(it); seen.add(it.uid) } }
            }
            // profil tidak ditemukan (akun lama / belum membuat profil): tetap tampil sebagai teman tanpa status
            for (id in chunk) if (id !in seen) res.add(FP(id, "Pengguna", "", "", "", true, false, false, "", "", -1, exists = false))
        }
        return res
    }

    suspend fun ensureIds() {
        if (idsLoaded) return
        val me = Cloud.uid(); if (me.isEmpty()) return
        val ids = loadIds(me)
        if (Cloud.uid() == me) { friendIds = ids; idsLoaded = true }
    }

    /** Muat ulang daftar teman + status mereka. [silent] = tanpa indikator memuat (penyegaran berkala). */
    suspend fun refresh(silent: Boolean = false) {
        val me = Cloud.uid()
        if (!Cloud.enabled || me.isEmpty()) return
        if (!silent) loading = true
        try {
            val ids = loadIds(me)
            val fps = if (ids.isEmpty()) emptyList() else loadProfiles(ids)
            if (Cloud.uid() != me) return
            friendIds = ids; idsLoaded = true
            list = sorted(fps); err = ""
        } catch (e: Cloud.CloudErr) {
            if (Cloud.uid() == me) err = msg(e)
        } finally { loading = false; loaded = true }
    }

    // ---------------- pencarian ----------------
    private fun ff(field: String, op: String, v: String) =
        JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", field)).put("op", op).put("value", sv(v)))

    /** Cari akun berdasarkan awalan nickname (tidak peka huruf besar/kecil). */
    suspend fun search(q0: String) {
        val q = Prof.clean(q0).lowercase(Locale.ROOT)
        val seq = ++searchSeq
        if (q.isEmpty()) { results = emptyList(); searching = false; searchErr = ""; searched = ""; return }
        val me = Cloud.uid()
        if (!Cloud.enabled || me.isEmpty()) return
        searching = true
        try {
            try { ensureIds() } catch (e: Cloud.CloudErr) { }
            val sq = JSONObject()
                .put("from", JSONArray().put(JSONObject().put("collectionId", "profiles")))
                .put("where", JSONObject().put("compositeFilter", JSONObject().put("op", "AND").put("filters",
                    JSONArray().put(ff("nickL", "GREATER_THAN_OR_EQUAL", q)).put(ff("nickL", "LESS_THAN", q + "\uf8ff")))))
                .put("orderBy", JSONArray().put(JSONObject().put("field", JSONObject().put("fieldPath", "nickL")).put("direction", "ASCENDING")))
                .put("limit", 25)
            val arr = Cloud.fs("POST", ":runQuery", JSONObject().put("structuredQuery", sq)) as JSONArray
            var now = 0L
            for (i in 0 until arr.length()) { val t = parseTime(arr.getJSONObject(i).optString("readTime")); if (t > 0) { now = t; break } }
            val out = ArrayList<FP>()
            for (i in 0 until arr.length()) {
                val d = arr.getJSONObject(i).optJSONObject("document") ?: continue
                val p = toFP(d, now) ?: continue
                if (p.uid != me) out.add(p)
            }
            if (seq == searchSeq && Cloud.uid() == me) { results = out; searchErr = ""; searched = q }
        } catch (e: Cloud.CloudErr) {
            if (seq == searchSeq) { searchErr = msg(e); results = emptyList(); searched = "" }
        } finally { if (seq == searchSeq) searching = false }
    }

    fun clearSearch() { searchSeq++; results = emptyList(); searching = false; searchErr = ""; searched = "" }

    // ---------------- tambah / hapus ----------------
    /** Tambah teman. Mengembalikan galat atau null bila berhasil. */
    suspend fun add(uid: String): String? {
        val me = Cloud.uid()
        if (!Cloud.enabled || me.isEmpty()) return "Belum tersambung ke cloud"
        if (uid.isEmpty() || uid == me) return "Tidak bisa menambahkan diri sendiri"
        return try {
            ensureIds()
            if (uid in friendIds) return null
            if (friendIds.size >= MAX) return "Maksimal $MAX teman"
            val body = JSONObject().put("fields", JSONObject().put("t", iv(System.currentTimeMillis())))
            Cloud.fs("PATCH", "users/$me/friends/$uid?updateMask.fieldPaths=t", body)
            if (Cloud.uid() == me) friendIds = friendIds + uid
            refresh(silent = true)
            null
        } catch (e: Cloud.CloudErr) { msg(e) }
    }

    suspend fun remove(uid: String): String? {
        val me = Cloud.uid()
        if (!Cloud.enabled || me.isEmpty()) return "Belum tersambung ke cloud"
        return try {
            Cloud.fs("DELETE", "users/$me/friends/$uid")
            if (Cloud.uid() == me) { friendIds = friendIds - uid; list = list.filter { it.uid != uid } }
            null
        } catch (e: Cloud.CloudErr) { if (e.http == 404) null else msg(e) }
    }

    // ---------------- profil sendiri ----------------
    private var profJob: Job? = null
    private var profDirty = false

    /** Dipanggil saat nickname/foto/pengaturan status/bio berubah: kirim ke cloud dengan jeda singkat. */
    fun profileChanged() {
        if (!Cloud.enabled || !Cloud.signedIn) return
        profDirty = true
        profJob?.cancel()
        profJob = AppScope.launch {
            delay(1200)
            try { pushProfile(); profDirty = false; Pres.kick() } catch (e: Throwable) { }
        }
    }

    suspend fun pushProfile(s: Cloud.Sess? = null) {
        val me = s?.uid ?: Cloud.uid()
        if (me.isEmpty()) return
        val nick = Prof.effective()
        val f = JSONObject()
            .put("nick", sv(nick)).put("nickL", sv(nick.lowercase(Locale.ROOT))).put("h", sv(Prof.handle()))
            .put("bio", sv(Dm.pfBio.take(140))).put("photo", sv(Prof.small)).put("show", bv(Prof.show)).put("pts", iv(Prof.pts))
        val mask = listOf("nick", "nickL", "h", "bio", "photo", "show", "pts").joinToString("&") { "updateMask.fieldPaths=$it" }
        if (s != null) Cloud.fs("PATCH", "profiles/$me?$mask", JSONObject().put("fields", f), s0 = s)
        else Cloud.fs("PATCH", "profiles/$me?$mask", JSONObject().put("fields", f))
    }

    /** Samakan profil lokal dengan cloud: yang diubah terakhir menang. Dipanggil setelah masuk dan tiap sinkron. */
    suspend fun syncProfile() {
        val me = Cloud.uid()
        if (!Cloud.enabled || me.isEmpty()) return
        val doc: JSONObject? = try { Cloud.fs("GET", "profiles/$me") as JSONObject } catch (e: Cloud.CloudErr) { if (e.http == 404) null else throw e }
        if (Cloud.uid() != me) return
        if (doc == null) { pushProfile(); Pres.kick(); return }
        val f = doc.optJSONObject("fields")
        val rpts = fint(f, "pts")
        if (rpts > Prof.pts) {
            withContext(Dispatchers.Main.immediate) {
                if (Cloud.uid() == me) Prof.adopt(fstr(f, "nick"), fstr(f, "photo"), fbool(f, "show", true), rpts)
            }
        } else if (Prof.pts > rpts || profDirty) {
            pushProfile(); profDirty = false
        }
        Pres.kick()
    }

    /** Tandai offline untuk sesi [s] (saat keluar akun). */
    suspend fun pushOffline(s: Cloud.Sess) {
        if (dbgNoOffline) return
        val f = JSONObject().put("on", bv(false)).put("seen", iv(System.currentTimeMillis()))
        Cloud.fs("PATCH", "profiles/${s.uid}?updateMask.fieldPaths=on&updateMask.fieldPaths=seen&updateMask.fieldPaths=np", JSONObject().put("fields", f), s0 = s)
    }

    /** Bersihkan keadaan saat akun berganti/keluar. */
    fun reset() {
        list = emptyList(); loaded = false; err = ""; friendIds = emptySet(); idsLoaded = false
        clearSearch(); profJob?.cancel(); profDirty = false
        Pres.forget()
    }
}

/**
 * Kehadiran (online + lagu yang sedang diputar) yang dikirim ke profil publik.
 * Aktif = aplikasi terlihat ATAU musik sedang diputar (juga di latar). Denyut tiap 60 detik + saat lagu/putar/jeda berubah.
 */
object Pres {
    var fg by mutableStateOf(false)
    /** uji: paksa lagu yang "sedang diputar" (judul, artis, sedang play) tanpa pemutar sungguhan */
    var dbgNp: Triple<String, String, Boolean>? = null
    private var started = false
    private var written = ""

    fun start() {
        if (started) return
        started = true
        AppScope.launch { snapshotFlow { sig() }.collectLatest { delay(1500); beat() } }
        AppScope.launch { while (true) { delay(60_000); beat() } }
    }

    private fun sig(): String {
        val t = Lib.tr(Player.cur)
        return "${Dm.sess}|$fg|${Player.playing}|${Player.cur}|${t?.t}|${t?.a}|${Prof.show}"
    }

    fun forget() { written = "" }
    fun kick() { AppScope.launch { beat() } }

    private fun bv(b: Boolean) = JSONObject().put("booleanValue", b)
    private fun sv(s: String) = JSONObject().put("stringValue", s)

    suspend fun beat() {
        if (!Cloud.enabled || !Cloud.signedIn) return
        val me = Cloud.uid()
        val dn = dbgNp
        val active = fg || Player.playing
        val show = Prof.show
        val t = if (Player.cur >= 0) Lib.tr(Player.cur) else null
        val npT = dn?.first ?: t?.t ?: ""
        val npA = dn?.second ?: t?.a ?: ""
        val npPl = dn?.third ?: Player.playing
        val f = JSONObject()
        val mask = StringBuilder("updateMask.fieldPaths=on&updateMask.fieldPaths=seen&updateMask.fieldPaths=np")
        val key: String
        if (!show || !active) {
            key = "$me|off"
            if (written == key) return
            f.put("on", bv(false))
        } else {
            key = "$me|on"
            f.put("on", bv(true))
            if (npT.isNotEmpty()) {
                f.put("np", JSONObject().put("mapValue", JSONObject().put("fields", JSONObject()
                    .put("t", sv(npT.take(80))).put("a", sv(npA.take(80))).put("pl", bv(npPl)))))
            }
        }
        f.put("seen", JSONObject().put("integerValue", System.currentTimeMillis().toString()))
        try {
            Cloud.fs("PATCH", "profiles/$me?$mask", JSONObject().put("fields", f))
            written = key
        } catch (e: Cloud.CloudErr) {
            written = ""
            // profil belum ada (404/403 pada dokumen yang belum dibuat): buat dulu lalu ulangi sekali
            if (e.http == 403 || e.http == 404) { try { Friends.pushProfile(); Cloud.fs("PATCH", "profiles/$me?$mask", JSONObject().put("fields", f)); written = key } catch (e2: Throwable) { } }
        } catch (e: Throwable) { written = "" }
    }
}
