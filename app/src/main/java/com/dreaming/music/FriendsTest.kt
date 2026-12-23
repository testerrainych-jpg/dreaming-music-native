package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Uji fitur Teman (nav `friendsflow`) dan penyiapan data untuk tangkapan layar (nav `friendsui`).
 * Hanya dipakai build uji CI, berjalan ke emulator Firebase. Hasil: logcat `DMTEST friendstest: PASS|FAIL ...` + `SUMMARY`.
 */
object FriendsTest {
    private var pass = 0
    private var fail = 0
    private fun log(s: String) { Log.i("DMTEST", "friendstest: $s") }
    private fun check(name: String, ok: Boolean, info: String = "") {
        if (ok) pass++ else fail++
        log((if (ok) "PASS " else "FAIL ") + name + (if (info.isNotEmpty()) "  [$info]" else ""))
    }
    private fun eq(name: String, got: Any?, want: Any?) = check(name, got == want, "dapat=$got harap=$want")

    private const val PW = "rahasia123"

    fun run() {
        AppScope.launch {
            try { body() } catch (e: Throwable) { fail++; log("FAIL EXCEPTION $e ${e.stackTraceToString().take(700)}") }
            log("SUMMARY pass=$pass fail=$fail")
        }
    }

    fun setupUi() {
        AppScope.launch {
            try { ui() } catch (e: Throwable) { log("FAIL EXCEPTION ui $e ${e.stackTraceToString().take(700)}") }
            log("UI READY")
        }
    }

    private suspend fun waitSync(sec: Int = 25): Boolean {
        delay(600)
        for (i in 0 until sec * 4) { if (!Cloud.syncing && Cloud.status.startsWith("Tersinkron")) { delay(1500); return true }; delay(250) }
        return false
    }

    private fun photo(c1: Int, c2: Int): Bitmap {
        val b = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        val p = Paint(); p.shader = LinearGradient(0f, 0f, 320f, 320f, c1, c2, Shader.TileMode.CLAMP)
        Canvas(b).drawRect(0f, 0f, 320f, 320f, p)
        return b
    }

    private suspend fun fields(uid: String): JSONObject? = try {
        (Cloud.fs("GET", "profiles/$uid") as JSONObject).optJSONObject("fields")
    } catch (e: Cloud.CloudErr) { null }

    private fun fs(f: JSONObject?, k: String) = f?.optJSONObject(k)?.optString("stringValue") ?: ""
    private fun fb(f: JSONObject?, k: String) = f?.optJSONObject(k)?.optBoolean("booleanValue")
    private fun np(f: JSONObject?, k: String) = f?.optJSONObject("np")?.optJSONObject("mapValue")?.optJSONObject("fields")?.optJSONObject(k)

    private suspend fun fresh(u: String, nick: String? = null, bmp: Bitmap? = null): String {
        if (Dm.sess.isNotEmpty()) { logout(); delay(400) }
        val e = Acct.register(u, PW, PW)
        check("daftar $u", e == null, e ?: "")
        waitSync()
        if (nick != null) Prof.setNick(nick)
        if (bmp != null) Prof.setPhoto(bmp)
        if (nick != null || bmp != null) delay(2800)
        return Cloud.uid()
    }

    private suspend fun login(u: String) {
        if (Dm.sess.isNotEmpty()) { logout(); delay(400) }
        val e = Acct.login(u, PW)
        check("masuk $u", e == null, e ?: "")
        waitSync()
        delay(800)
    }

    private suspend fun body() {
        check("cloud aktif (emulator)", Cloud.enabled)
        Pres.fg = true
        if (Dm.sess.isNotEmpty()) { logout(); delay(400) }

        // ---------- validasi nickname ----------
        eq("nick kosong = valid (pakai bawaan)", Prof.check(""), null)
        eq("nick 1 huruf ditolak", Prof.check("a"), "Nickname minimal 2 karakter")
        eq("nick 25 huruf ditolak", Prof.check("a".repeat(25)), "Nickname maksimal 24 karakter")
        eq("nick 24 huruf diterima", Prof.check("a".repeat(24)), null)
        eq("nick karakter kontrol ditolak", Prof.check("ab\u0007c"), "Nickname memuat karakter yang tidak valid")
        eq("nick tanpa huruf/angka ditolak", Prof.check("!!!"), "Nickname harus memuat huruf atau angka")
        eq("nick spasi diratakan", Prof.clean("  Alfa    Satu  "), "Alfa Satu")
        eq("nick emoji + huruf diterima", Prof.check("Rina \uD83C\uDFB5"), null)

        // ---------- A: profil ----------
        val ua = fresh("uji.alfa")
        check("A: uid cloud ada", ua.isNotEmpty())
        eq("A: nick bawaan = username", Prof.effective(), "uji.alfa")
        var f = fields(ua)
        eq("A: profil dibuat otomatis (nick bawaan)", fs(f, "nick"), "uji.alfa")
        eq("A: nickL huruf kecil", fs(f, "nickL"), "uji.alfa")
        eq("A: handle = username", fs(f, "h"), "uji.alfa")
        eq("A: otomatis tercatat online (aplikasi terlihat)", fb(f, "on"), true)
        eq("A: show=true", fb(f, "show"), true)
        check("A: setNick(tidak valid) ditolak", Prof.setNick("a") != null)
        eq("A: setNick valid", Prof.setNick("  Alfa   Satu "), null)
        eq("A: nick rapi", Prof.nick, "Alfa Satu")
        Prof.setPhoto(photo(0xFFFF6FA5.toInt(), 0xFF4C6FFF.toInt()))
        check("A: foto tersimpan lokal", Prof.photo != null)
        check("A: salinan kecil <= 24000", Prof.small.isNotEmpty() && Prof.small.length <= 24000, "len=${Prof.small.length}")
        delay(3000)
        f = fields(ua)
        eq("A: nick di cloud", fs(f, "nick"), "Alfa Satu")
        eq("A: nickL di cloud", fs(f, "nickL"), "alfa satu")
        eq("A: foto di cloud", fs(f, "photo"), Prof.small)
        Pres.fg = true; Pres.dbgNp = Triple("Lagu Uji", "Artis Uji", true)
        Pres.beat()
        f = fields(ua)
        eq("A: on=true", fb(f, "on"), true)
        eq("A: np judul", np(f, "t")?.optString("stringValue"), "Lagu Uji")
        eq("A: np artis", np(f, "a")?.optString("stringValue"), "Artis Uji")
        eq("A: np play", np(f, "pl")?.optBoolean("booleanValue"), true)
        Pres.dbgNp = Triple("Lagu Uji", "Artis Uji", false); Pres.beat()
        eq("A: np jeda", np(fields(ua), "pl")?.optBoolean("booleanValue"), false)
        Pres.dbgNp = Triple("Lagu Uji", "Artis Uji", true); Pres.beat()
        Friends.dbgNoOffline = true
        logout(); delay(3000)
        Friends.dbgNoOffline = false
        Pres.dbgNp = null

        // ---------- C: akun biasa yang offline ----------
        val uc = fresh("uji.gama", "Gama")
        logout(); delay(1500)   // keluar normal -> on=false
        // ---------- D: status disembunyikan ----------
        val ud = fresh("uji.delta", "Delta")
        Prof.toggleShow(false); delay(3200)
        logout(); delay(1200)

        // ---------- B: pencari ----------
        val ub = fresh("uji.beta", "Beta")
        Friends.onlineSec = 600
        Friends.clearSearch()
        Friends.search("alfa")
        eq("B cari 'alfa': 1 hasil", Friends.results.size, 1)
        var a = Friends.results.firstOrNull()
        eq("hasil: uid A", a?.uid, ua)
        eq("hasil: nick", a?.nick, "Alfa Satu")
        eq("hasil: handle", a?.handle, "uji.alfa")
        check("hasil: foto ada", (a?.photo ?: "").isNotEmpty())
        eq("hasil: online", a?.online, true)
        eq("hasil: sedang mendengarkan", a?.playing, true)
        eq("hasil: judul", a?.title, "Lagu Uji")
        eq("hasil: artis", a?.artist, "Artis Uji")
        Friends.search("ALF")
        eq("cari 'ALF' (tidak peka huruf)", Friends.results.map { it.uid }, listOf(ua))
        Friends.search("  alfa s  ")
        eq("cari 'alfa s' (spasi & awalan)", Friends.results.map { it.uid }, listOf(ua))
        Friends.search("zzzz")
        eq("cari 'zzzz': kosong", Friends.results.size, 0)
        eq("cari 'zzzz': tercatat", Friends.searched, "zzzz")
        Friends.search("beta")
        eq("cari nick sendiri: tidak muncul", Friends.results.size, 0)
        Friends.search("ga")
        eq("cari 'ga': Gama", Friends.results.map { it.nick }, listOf("Gama"))
        eq("Gama offline", Friends.results.firstOrNull()?.online, false)
        Friends.search("")
        eq("cari kosong: kosong", Friends.results.size, 0)
        Friends.search("a\"b'\\c%")
        eq("cari karakter aneh: tanpa galat", Friends.searchErr, "")

        // ---------- tambah / daftar ----------
        Friends.refresh()
        eq("awal: 0 teman", Friends.list.size, 0)
        eq("tambah A", Friends.add(ua), null)
        eq("tambah A lagi (idempoten)", Friends.add(ua), null)
        eq("tambah diri sendiri ditolak", Friends.add(ub), "Tidak bisa menambahkan diri sendiri")
        eq("tambah C", Friends.add(uc), null)
        eq("tambah D", Friends.add(ud), null)
        Friends.refresh()
        eq("3 teman", Friends.list.size, 3)
        eq("urutan: A (mendengarkan) paling atas", Friends.list.firstOrNull()?.uid, ua)
        check("A online & mendengarkan", Friends.list.first { it.uid == ua }.let { it.online && it.playing && it.title == "Lagu Uji" })
        check("C offline", Friends.list.first { it.uid == uc }.let { !it.online && !it.playing && it.ageSec >= 0 }, "age=${Friends.list.first { it.uid == uc }.ageSec}")
        check("D disembunyikan", Friends.list.first { it.uid == ud }.let { !it.show && !it.online && !it.playing && it.title.isEmpty() })
        check("friendIds berisi 3", Friends.friendIds.containsAll(listOf(ua, uc, ud)) && Friends.friendIds.size == 3)
        // deteksi offline lewat jam server: A tidak berdenyut lagi
        Friends.onlineSec = 6
        delay(8000)
        Friends.refresh()
        check("A jadi offline setelah > batas (jam server)", Friends.list.first { it.uid == ua }.let { !it.online && !it.playing && it.ageSec >= 6 }, "age=${Friends.list.first { it.uid == ua }.ageSec}")
        Friends.onlineSec = 600
        Friends.refresh()
        check("A online lagi dengan batas longgar", Friends.list.first { it.uid == ua }.online)
        Friends.onlineSec = 150
        // hapus
        eq("hapus C", Friends.remove(uc), null)
        eq("hapus C lagi (idempoten)", Friends.remove(uc), null)
        Friends.refresh()
        eq("2 teman setelah hapus", Friends.list.map { it.uid }.toSet(), setOf(ua, ud))
        // batas jumlah teman
        for (i in 0 until 98) {
            val body = JSONObject().put("fields", JSONObject().put("t", JSONObject().put("integerValue", "1")))
            Cloud.fs("PATCH", "users/$ub/friends/palsu%03d?updateMask.fieldPaths=t".format(i), body)
        }
        Friends.refresh()
        eq("100 teman (98 profil palsu + 2)", Friends.friendIds.size, 100)
        eq("100 entri di daftar (termasuk profil tak tersedia)", Friends.list.size, 100)
        check("profil palsu ditandai tidak tersedia", Friends.list.count { !it.exists } == 98)
        eq("tambah teman ke-101 ditolak", Friends.add(uc), "Maksimal 100 teman")
        eq("hapus satu palsu", Friends.remove("palsu000"), null)
        eq("setelah ada ruang: tambah C berhasil", Friends.add(uc), null)
        for (i in 1 until 98) Friends.remove("palsu%03d".format(i))
        Friends.refresh()
        eq("kembali 3 teman", Friends.list.map { it.uid }.toSet(), setOf(ua, ud, uc))

        // ---------- pemisahan data antar akun ----------
        eq("B: nick sendiri", Prof.effective(), "Beta")
        check("B: tanpa foto", Prof.photo == null)
        logout(); delay(1500)
        eq("setelah keluar: daftar teman dikosongkan", Friends.list.size, 0)
        login("uji.alfa")
        eq("A: nick pulih", Prof.effective(), "Alfa Satu")
        check("A: foto pulih", Prof.photo != null)
        Friends.refresh()
        eq("A: belum punya teman", Friends.list.size, 0)
        // nickname sama dengan orang lain: keduanya muncul, dibedakan handle
        Friends.search("beta")
        eq("A cari 'beta': Beta", Friends.results.map { it.handle }, listOf("uji.beta"))
        check("B (keluar normal) offline di mata A", !Friends.results.first().online)
        // A pindah HP: lupakan akun lalu masuk lagi -> profil diambil dari cloud
        Prof.setNick("Alfa Dua"); delay(2800)
        logout(); delay(1200)
        Acct.dbgForget("uji.alfa")
        login("uji.alfa")
        eq("HP baru: nick dari cloud", Prof.nick, "Alfa Dua")
        check("HP baru: foto dari cloud", Prof.photo != null && Prof.small.isNotEmpty())
        // pengaturan privasi ikut tersimpan
        Prof.toggleShow(false); delay(3200)
        eq("privasi: show=false di cloud", fb(fields(ua), "show"), false)
        eq("privasi: on=false di cloud", fb(fields(ua), "on"), false)
        check("privasi: np dihapus", np(fields(ua), "t") == null)
        Prof.toggleShow(true); Pres.fg = true; Pres.dbgNp = Triple("Lagu Dua", "Artis Dua", true); delay(3600)
        eq("privasi: show=true lagi", fb(fields(ua), "show"), true)
        eq("privasi: on=true lagi", fb(fields(ua), "on"), true)
        eq("privasi: np kembali", np(fields(ua), "t")?.optString("stringValue"), "Lagu Dua")
        Pres.dbgNp = null
        logout(); delay(1200)
        // keluar normal: A harus tampil offline (pushOffline)
        login("uji.beta")
        Friends.refresh()
        val af = Friends.list.firstOrNull { it.uid == ua }
        check("B melihat A: nick baru", af?.nick == "Alfa Dua", "nick=${af?.nick}")
        check("B melihat A: offline setelah keluar normal", af != null && !af.online && !af.playing, "online=${af?.online}")
        check("B: teman D tetap disembunyikan", Friends.list.first { it.uid == ud }.show.not())
        logout()
    }

    // ---------------- data untuk tangkapan layar ----------------
    private suspend fun ui() {
        Pres.fg = true
        if (Dm.sess.isNotEmpty()) { logout(); delay(400) }
        val ua = fresh("uji.alfa", "Alfa Satu", photo(0xFFFF8FB1.toInt(), 0xFF6C63FF.toInt()))
        Pres.dbgNp = Triple("Pretender", "Official HIGE DANdism", true); Pres.beat()
        Friends.dbgNoOffline = true
        logout(); delay(3000); Friends.dbgNoOffline = false; Pres.dbgNp = null
        val ue = fresh("uji.echo", "Echo", photo(0xFF42E695.toInt(), 0xFF3BB2B8.toInt()))
        Pres.dbgNp = null; Pres.beat()
        Friends.dbgNoOffline = true
        logout(); delay(3000); Friends.dbgNoOffline = false
        val uc = fresh("uji.gama", "Gama Kirana")
        logout(); delay(1500)
        val ud = fresh("uji.delta", "Delta")
        Prof.toggleShow(false); delay(3200)
        logout(); delay(1200)
        fresh("uji.eka", "Eka Putri", photo(0xFF56CCF2.toInt(), 0xFF2F80ED.toInt()))
        logout(); delay(1500)
        fresh("uji.beta", "Beta", photo(0xFFFFB75E.toInt(), 0xFFED8F03.toInt()))
        Friends.add(ua); Friends.add(ue); Friends.add(uc); Friends.add(ud)
        Friends.refresh()
        Friends.dbgQ = "e"
        Dm.page = "friends"
    }
}
