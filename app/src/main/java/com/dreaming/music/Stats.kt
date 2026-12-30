package com.dreaming.music

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.Executors

/** Statistik satu lagu yang pernah diputar (disimpan per akun). */
class SongStat(val key: String) {
    var t = ""; var a = ""; var al = ""; var cv = ""; var img = ""
    var n = 0            // jumlah putar yang dihitung (>= 30 detik)
    var s = 0            // total detik didengar
    var last = 0L        // terakhir diputar (ms)
    var on = false; var lid = 0L
    var src = ""; var vid = ""; var sp = ""; var xid = ""; var pv = ""; var dur = 0

    fun toJson(): JSONObject = JSONObject().put("t", t).put("a", a).put("al", al).put("cv", cv).put("img", img)
        .put("n", n).put("s", s).put("l", last).put("on", if (on) 1 else 0).put("lid", lid)
        .put("src", src).put("vid", vid).put("sp", sp).put("xid", xid).put("pv", pv).put("dur", dur)

    companion object {
        fun from(key: String, o: JSONObject): SongStat = SongStat(key).also {
            it.t = o.optString("t"); it.a = o.optString("a"); it.al = o.optString("al"); it.cv = o.optString("cv"); it.img = o.optString("img")
            it.n = o.optInt("n"); it.s = o.optInt("s"); it.last = o.optLong("l"); it.on = o.optInt("on") != 0; it.lid = o.optLong("lid")
            it.src = o.optString("src"); it.vid = o.optString("vid"); it.sp = o.optString("sp"); it.xid = o.optString("xid"); it.pv = o.optString("pv"); it.dur = o.optInt("dur")
        }
    }
}

class ArtStat(val name: String) { var n = 0; var s = 0 }

/**
 * Pelacak waktu dengar & streak per akun. Dihitung dari pemutar (Player.tick) walau aplikasi di latar.
 * Disimpan di `u/<akun>/stats.json`; [export]/[mergeFrom] dipakai sinkron cloud.
 */
object Stats {
    var ver by mutableIntStateOf(0)
    /** naik tiap menit / saat tanggal berganti, supaya tampilan streak ikut berubah tanpa interaksi */
    var dayTick by mutableIntStateOf(0)
    /** naik tiap detik mendengarkan (hanya dibaca tampilan yang butuh hitungan langsung, mis. bilah "hari ini") */
    var live by mutableIntStateOf(0)

    private var user = ""
    val loaded: Boolean get() = user.isNotEmpty()
    var sinceMs = 0L
    var totalSec = 0L
    var updated = 0L
    private val days = HashMap<String, Int>()
    private val rec = HashSet<String>()
    val songs = HashMap<String, SongStat>()
    val artists = HashMap<String, ArtStat>()
    val recent = ArrayList<String>()
    val celeb = HashSet<String>()
    var remOn = true
    var remH = 19
    var remM = 0

    /** hanya untuk pengujian (nav debug): tanggal "hari ini" buatan */
    var testToday: LocalDate? = null
    fun today(): LocalDate = testToday ?: LocalDate.now()
    fun todayStr(): String = today().toString()

    private var dirty = false
    private val io = Executors.newSingleThreadExecutor()
    private var markedCache: Set<Long>? = null
    private var listenedCache: Set<Long>? = null

    // ---------------- muat / simpan ----------------
    private fun file(u: String): File = File(File(Dm.app.filesDir, "u/$u").also { it.mkdirs() }, "stats.json")

    fun load(u: String) {
        flushNow()
        reset()
        user = u
        if (u.isEmpty()) return
        try {
            val f = file(u)
            if (f.exists()) apply(JSONObject(f.readText()))
        } catch (e: Throwable) { }
        if (sinceMs == 0L) { sinceMs = System.currentTimeMillis(); dirty = true }
        invalidate(); ver++
        if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "stats dimuat u=$u total=${totalSec}s hari=${days.size} lagu=${songs.size}")
    }

    fun unload() { flushNow(); reset(); user = ""; ver++ }

    private fun reset() {
        days.clear(); rec.clear(); songs.clear(); artists.clear(); recent.clear(); celeb.clear()
        totalSec = 0; sinceMs = 0; updated = 0; remOn = true; remH = 19; remM = 0
        carryMs = 0; sessKey = ""; sessSec = 0; sessCounted = false; lastPlay = false; dirty = false
        invalidate()
    }

    private fun invalidate() { markedCache = null; listenedCache = null }

    private fun apply(o: JSONObject) {
        sinceMs = o.optLong("since"); totalSec = o.optLong("total"); updated = o.optLong("upd")
        o.optJSONObject("days")?.let { d -> for (k in d.keys()) days[k] = d.optInt(k) }
        o.optJSONArray("rec")?.let { a -> for (i in 0 until a.length()) rec.add(a.optString(i)) }
        o.optJSONObject("songs")?.let { d -> for (k in d.keys()) songs[k] = SongStat.from(k, d.optJSONObject(k) ?: continue) }
        o.optJSONObject("arts")?.let { d -> for (k in d.keys()) { val x = d.optJSONObject(k) ?: continue; artists[k] = ArtStat(k).also { it.n = x.optInt("n"); it.s = x.optInt("s") } } }
        o.optJSONArray("recent")?.let { a -> for (i in 0 until a.length()) recent.add(a.optString(i)) }
        o.optJSONArray("celeb")?.let { a -> for (i in 0 until a.length()) celeb.add(a.optString(i)) }
        o.optJSONObject("rem")?.let { remOn = it.optInt("on", 1) != 0; remH = it.optInt("h", 19).coerceIn(0, 23); remM = it.optInt("m", 0).coerceIn(0, 59) }
    }

    /** Seluruh data sebagai JSON (file lokal & dokumen cloud). Lagu dibatasi 300 teratas agar dokumen kecil. */
    fun export(): JSONObject {
        val o = JSONObject()
        o.put("v", 1).put("since", sinceMs).put("total", totalSec).put("upd", updated)
        val d = JSONObject(); for ((k, v) in days) d.put(k, v); o.put("days", d)
        o.put("rec", JSONArray(rec.toList()))
        val keep = songs.values.sortedWith(compareByDescending<SongStat> { it.n }.thenByDescending { it.s }.thenByDescending { it.last }).take(300).map { it.key }.toSet()
        val sj = JSONObject(); for ((k, v) in songs) if (k in keep || k in recent) sj.put(k, v.toJson()); o.put("songs", sj)
        val aj = JSONObject(); for ((k, v) in artists) aj.put(k, JSONObject().put("n", v.n).put("s", v.s)); o.put("arts", aj)
        o.put("recent", JSONArray(recent)); o.put("celeb", JSONArray(celeb.toList()))
        o.put("rem", JSONObject().put("on", if (remOn) 1 else 0).put("h", remH).put("m", remM))
        return o
    }

    /** Gabungkan data cloud ke data lokal tanpa kehilangan apa pun (maksimum per entri, gabungan himpunan). */
    fun mergeFrom(o: JSONObject) {
        val inc = Stats2()
        inc.parse(o)
        for ((k, v) in inc.days) { val c = days[k] ?: 0; if (v > c) days[k] = v }
        rec.addAll(inc.rec)
        for ((k, v) in inc.songs) {
            val c = songs[k]
            if (c == null) songs[k] = v else {
                if (v.n > c.n) c.n = v.n; if (v.s > c.s) c.s = v.s
                if (v.last > c.last) { c.last = v.last; c.t = v.t.ifEmpty { c.t }; c.a = v.a.ifEmpty { c.a }; c.cv = v.cv; c.img = v.img.ifEmpty { c.img } }
                if (!c.on && v.on) { c.on = true; c.src = v.src; c.vid = v.vid; c.sp = v.sp; c.xid = v.xid; c.pv = v.pv; c.dur = v.dur }
            }
        }
        for ((k, v) in inc.arts) { val c = artists.getOrPut(k) { ArtStat(k) }; if (v.n > c.n) c.n = v.n; if (v.s > c.s) c.s = v.s }
        // waktu total: lebih besar dari jumlah semua hari? pakai yang terbesar antara total tersimpan dan jumlah harian
        totalSec = maxOf(totalSec, inc.total, days.values.sumOf { it.toLong() })
        if (inc.since in 1 until (if (sinceMs == 0L) Long.MAX_VALUE else sinceMs)) sinceMs = inc.since
        celeb.addAll(inc.celeb)
        val merged = (recent + inc.recent).distinct().sortedByDescending { songs[it]?.last ?: 0L }.take(30)
        recent.clear(); recent.addAll(merged)
        if (inc.upd > updated) { remOn = inc.remOn; remH = inc.remH; remM = inc.remM; updated = inc.upd }
        invalidate(); dirty = true; ver++
    }

    private class Stats2 {
        val days = HashMap<String, Int>(); val rec = HashSet<String>(); val songs = HashMap<String, SongStat>(); val arts = HashMap<String, ArtStat>()
        val recent = ArrayList<String>(); val celeb = HashSet<String>()
        var since = 0L; var total = 0L; var upd = 0L; var remOn = true; var remH = 19; var remM = 0
        fun parse(o: JSONObject) {
            since = o.optLong("since"); total = o.optLong("total"); upd = o.optLong("upd")
            o.optJSONObject("days")?.let { d -> for (k in d.keys()) days[k] = d.optInt(k) }
            o.optJSONArray("rec")?.let { a -> for (i in 0 until a.length()) rec.add(a.optString(i)) }
            o.optJSONObject("songs")?.let { d -> for (k in d.keys()) songs[k] = SongStat.from(k, d.optJSONObject(k) ?: continue) }
            o.optJSONObject("arts")?.let { d -> for (k in d.keys()) { val x = d.optJSONObject(k) ?: continue; arts[k] = ArtStat(k).also { it.n = x.optInt("n"); it.s = x.optInt("s") } } }
            o.optJSONArray("recent")?.let { a -> for (i in 0 until a.length()) recent.add(a.optString(i)) }
            o.optJSONArray("celeb")?.let { a -> for (i in 0 until a.length()) celeb.add(a.optString(i)) }
            o.optJSONObject("rem")?.let { remOn = it.optInt("on", 1) != 0; remH = it.optInt("h", 19).coerceIn(0, 23); remM = it.optInt("m", 0).coerceIn(0, 59) }
        }
    }

    fun saveAsync() {
        if (user.isEmpty()) return
        val u = user
        // JSON disusun di sini (salinan lepas dari data), diubah ke teks di utas IO agar tidak menahan layar
        val o = try { export() } catch (e: Throwable) { return }
        dirty = false
        io.execute { try { val txt = o.toString(); val f = file(u); val tmp = File(f.parentFile, "stats.json.tmp"); tmp.writeText(txt); tmp.renameTo(f) } catch (e: Throwable) { } }
        Cloud.markDirty()
    }

    fun flushNow() {
        if (user.isEmpty() || !dirty) return
        val u = user
        val txt = try { export().toString() } catch (e: Throwable) { return }
        dirty = false
        try { val f = file(u); val tmp = File(f.parentFile, "stats.json.tmp"); tmp.writeText(txt); tmp.renameTo(f) } catch (e: Throwable) { }
        Cloud.markDirty()
    }

    // ---------------- pencatatan dari pemutar ----------------
    private var lastT = 0L
    private var lastPlay = false
    private var carryMs = 0L
    private var sessKey = ""
    private var sessSec = 0
    private var sessCounted = false
    private var lastSave = 0L

    private fun keyOf(t: Track): String = if (t.on) "o:" + t.key else "l:" + t.t.trim().lowercase() + "|" + t.a.trim().lowercase()

    /** Dipanggil dari Player.tick() (~4x per detik saat memutar, juga saat berhenti/jeda). */
    fun tick(t: Track?, playing: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (user.isEmpty()) { lastT = now; lastPlay = false; return }
        if (lastPlay && lastT > 0 && t != null) {
            val dt = (now - lastT).coerceIn(0L, 5000L)
            if (dt > 0) add(t, dt)
        }
        val wasPlaying = lastPlay
        lastT = now; lastPlay = playing && t != null
        if (wasPlaying && !lastPlay && dirty) saveAsync()
    }

    /** Lagu selesai / diulang: putar berikutnya dihitung sebagai putaran baru. */
    fun trackEnded() { sessKey = ""; sessSec = 0; sessCounted = false }

    private fun add(t: Track, dtMs: Long) {
        carryMs += dtMs
        if (carryMs < 1000) return
        val sec = (carryMs / 1000).toInt()
        carryMs %= 1000
        val key = keyOf(t)
        if (key != sessKey) { sessKey = key; sessSec = 0; sessCounted = false; touchRecent(t, key) }
        val day = todayStr()
        val before = days[day] ?: 0
        days[day] = before + sec
        totalSec += sec
        live++
        val ss = songs[key] ?: return
        ss.s += sec
        val art = t.a.trim()
        if (art.isNotEmpty()) artists.getOrPut(art) { ArtStat(art) }.s += sec
        sessSec += sec
        val need = if (t.durS in 1f..50f) (t.durS * .6f).toInt().coerceAtLeast(5) else 30
        var bump = false
        if (!sessCounted && sessSec >= need) {
            sessCounted = true; ss.n++; if (art.isNotEmpty()) artists[art]?.let { it.n++ }; bump = true
        }
        if (before < StreakCore.QUALIFY_SEC && before + sec >= StreakCore.QUALIFY_SEC) { invalidate(); bump = true }
        dirty = true; updated = System.currentTimeMillis()
        val nowMs = SystemClock.elapsedRealtime()
        if (bump || nowMs - lastSave > 15000) { lastSave = nowMs; ver++; saveAsync() }
    }

    private fun touchRecent(t: Track, key: String) {
        val s = songs.getOrPut(key) { SongStat(key) }
        s.t = t.t; s.a = t.a; s.al = t.al; s.last = System.currentTimeMillis(); s.on = t.on; s.lid = if (t.on) 0L else t.id
        s.cv = Covers.desc(t); s.img = t.img
        if (t.on) { s.src = t.src; s.vid = t.vid; s.sp = t.sp; s.xid = t.xid; s.pv = t.pv; s.dur = t.durS.toInt() }
        recent.remove(key); recent.add(0, key)
        while (recent.size > 30) recent.removeAt(recent.size - 1)
        ver++
    }

    // ---------------- kueri ----------------
    private fun epoch(s: String): Long? = try { LocalDate.parse(s).toEpochDay() } catch (e: Throwable) { null }

    fun listenedSet(): Set<Long> = listenedCache ?: days.filter { it.value >= StreakCore.QUALIFY_SEC }.keys.mapNotNull { epoch(it) }.toSet().also { listenedCache = it }
    fun recoveredSet(): Set<Long> = rec.mapNotNull { epoch(it) }.toSet()
    fun markedSet(): Set<Long> = markedCache ?: (listenedSet() + recoveredSet()).also { markedCache = it }

    /** Membaca [ver] & [dayTick] supaya Compose berlangganan perubahan statistik. */
    fun info(): StreakCore.Info {
        val sub = ver + dayTick
        return StreakCore.info(markedSet(), today().toEpochDay() + (sub * 0))
    }
    fun week(): List<Int> {
        @Suppress("UNUSED_VARIABLE") val sub = ver + dayTick   // berlangganan perubahan supaya Compose menyegarkan
        val t = today()
        val off = (t.dayOfWeek.value - DayOfWeek.MONDAY.value)
        val w = StreakCore.week(listenedSet(), recoveredSet(), t.toEpochDay(), off)
        // hari sebelum akun mulai memakai fitur ini bukan "terlewat"
        val first = minOf(markedSet().minOrNull() ?: Long.MAX_VALUE, if (sinceMs > 0) java.time.Instant.ofEpochMilli(sinceMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay() else Long.MAX_VALUE)
        val monday = t.toEpochDay() - off
        return w.mapIndexed { i, st -> if (st == 2 && monday + i < first) 4 else st }
    }
    fun todaySec(): Int { val l = live; return if (l >= 0) (days[todayStr()] ?: 0) else 0 }
    fun daysListened(): Int { @Suppress("UNUSED_VARIABLE") val sub = ver; return listenedSet().size }
    fun recoveredCount(): Int = rec.size

    /** Pulihkan hari kemarin yang bolong. Mengembalikan streak baru, atau -1 bila tidak bisa dipulihkan. */
    fun recover(): Int {
        val i = info()
        if (!i.recoverable) return -1
        rec.add(today().minusDays(1).toString())
        updated = System.currentTimeMillis()
        invalidate(); dirty = true; ver++; saveAsync()
        return info().streak
    }

    fun topSongs(n: Int = 3): List<SongStat> =
        songs.values.filter { it.n > 0 }.sortedWith(compareByDescending<SongStat> { it.n }.thenByDescending { it.s }.thenByDescending { it.last }).take(n)

    fun topArtists(n: Int = 3): List<ArtStat> =
        artists.values.filter { it.n > 0 }.sortedWith(compareByDescending<ArtStat> { it.n }.thenByDescending { it.s }.thenBy { it.name }).take(n)

    fun recentSongs(n: Int = 12): List<SongStat> = recent.mapNotNull { songs[it] }.take(n)

    fun setReminder(on: Boolean, h: Int, m: Int) {
        remOn = on; remH = h.coerceIn(0, 23); remM = m.coerceIn(0, 59)
        updated = System.currentTimeMillis(); dirty = true; ver++; saveAsync()
        Reminder.scheduleAt(Dm.app, remOn, remH, remM)
    }

    fun markCelebrated(year: Int) { celeb.add(year.toString()); dirty = true; ver++; saveAsync() }
    fun celebrated(year: Int) = celeb.contains(year.toString())

    /** Bulan Desember: kenang-kenangan tersedia. */
    fun isDecember(): Boolean { val d = dayTick; return d >= 0 && today().monthValue == 12 }

    /** "12j 30m" / "45m" / "20d". */
    fun fmtDurShort(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60
        return when { h > 0 -> "${h}j ${m}m"; m > 0 -> "${m}m"; else -> "${sec}d" }
    }

    /** Jam dengar total dalam format "12 jam 30 menit". */
    fun fmtDur(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60
        return when {
            h > 0 && m > 0 -> "$h jam $m menit"
            h > 0 -> "$h jam"
            m > 0 -> "$m menit"
            else -> "${sec} detik"
        }
    }

    // ---------------- hanya untuk uji (nav debug) ----------------
    /**
     * Isi data uji: [fix] = pola hari ("none", "s1", "s5", "s30"..., "risk", "gap1", "gap2"), [today] = tanggal "hari ini" buatan,
     * [data] = lagu/artis contoh dari pustaka. Hanya bekerja di build uji (DEBUG_NAV).
     */
    fun dbgFixture(fix: String, todayStr: String?, data: Boolean, markCeleb: Boolean = true) {
        if (!BuildConfig.DEBUG_NAV || user.isEmpty()) return
        if (!todayStr.isNullOrEmpty()) testToday = LocalDate.parse(todayStr)
        if (fix == "keep") { invalidate(); ver++; dayTick++; Log.i("DMTEST", "fixture keep today=${today()} -> streak=${info().streak} rec=${info().recoverable}"); return }
        val u = user
        reset(); user = u
        val t = today()
        fun mark(off: Int) { days[t.minusDays(off.toLong()).toString()] = 240 }
        when {
            fix == "risk" -> for (i in 1..7) mark(i)
            fix == "gap1" -> for (i in 2..8) mark(i)
            fix == "gap2" -> for (i in 3..10) mark(i)
            fix.length > 1 && fix[0] == 's' && fix.drop(1).all { it.isDigit() } -> for (i in 0 until fix.drop(1).toInt()) mark(i)
        }
        sinceMs = System.currentTimeMillis() - 40L * 86400000L
        totalSec = days.values.sumOf { it.toLong() }
        if (data) {
            val ids = Lib.all().take(5)
            val ns = listOf(40, 33, 21, 9, 4)
            for ((i, id) in ids.withIndex()) {
                val tr = Lib.tr(id) ?: continue
                val key = "l:" + tr.t.trim().lowercase() + "|" + tr.a.trim().lowercase()
                val ss = SongStat(key); ss.t = tr.t; ss.a = tr.a; ss.al = tr.al; ss.n = ns[i]; ss.s = ns[i] * 180; ss.last = System.currentTimeMillis() - i * 3600000L; ss.lid = id
                songs[key] = ss; recent.add(key)
                val an = tr.a.trim()
                if (an.isNotEmpty()) { val a = artists.getOrPut(an) { ArtStat(an) }; a.n += ns[i]; a.s += ns[i] * 180 }
            }
            if (songs.isEmpty()) {
                // pustaka kosong (mis. akun baru di emulator): buat lagu contoh supaya top 3 lagu/artis bisa diuji
                for (i in 0 until 5) {
                    val tt = "Lagu Uji ${i + 1}"; val aa = "Artis ${"ABC"[i % 3]}"
                    val key = "l:" + tt.lowercase() + "|" + aa.lowercase()
                    val ss = SongStat(key); ss.t = tt; ss.a = aa; ss.n = ns[i]; ss.s = ns[i] * 180; ss.last = System.currentTimeMillis() - i * 3600000L
                    songs[key] = ss; recent.add(key)
                    val a = artists.getOrPut(aa) { ArtStat(aa) }; a.n += ns[i]; a.s += ns[i] * 180
                }
            }
            totalSec += songs.values.sumOf { it.s.toLong() } * 3
        }
        if (markCeleb) celeb.add(today().year.toString())
        invalidate(); dirty = true; ver++; dayTick++
        flushNow()
        Log.i("DMTEST", "fixture $fix today=${today()} data=$data -> streak=${info().streak} rec=${info().recoverable} risk=${info().atRisk} lost=${info().lostStreak} best=${info().best}")
    }

    // ---------------- baca tanpa memuat aplikasi (receiver pengingat) ----------------
    class Peek(val user: String, val todaySec: Int, val streak: Int, val remOn: Boolean, val remH: Int, val remM: Int, val recoverable: Boolean)

    fun peek(ctx: Context): Peek? {
        try {
            val u = ctx.getSharedPreferences("dm", Context.MODE_PRIVATE).getString("sess", "") ?: ""
            if (u.isEmpty()) return null
            val f = File(File(ctx.filesDir, "u/$u"), "stats.json")
            if (!f.exists()) return Peek(u, 0, 0, true, 19, 0, false)
            val o = JSONObject(f.readText())
            val days = o.optJSONObject("days")
            val marked = HashSet<Long>()
            if (days != null) for (k in days.keys()) if (days.optInt(k) >= StreakCore.QUALIFY_SEC) epoch(k)?.let { marked.add(it) }
            o.optJSONArray("rec")?.let { a -> for (i in 0 until a.length()) epoch(a.optString(i))?.let { marked.add(it) } }
            val today = (testToday ?: LocalDate.now())
            val td = days?.optInt(today.toString(), 0) ?: 0
            val inf = StreakCore.info(marked, today.toEpochDay())
            val rem = o.optJSONObject("rem")
            return Peek(u, td, inf.streak, (rem?.optInt("on", 1) ?: 1) != 0, rem?.optInt("h", 19) ?: 19, rem?.optInt("m", 0) ?: 0, inf.recoverable)
        } catch (e: Throwable) { return null }
    }
}
