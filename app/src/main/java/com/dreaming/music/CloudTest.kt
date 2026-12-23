package com.dreaming.music

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Uji alur akun & cloud — hanya dipakai build uji CI (nav `cloudflow`), berjalan ke emulator Firebase.
 * Hasil ditulis ke logcat: `DMTEST cloudtest: PASS|FAIL <nama>` dan ringkasan `SUMMARY pass=N fail=M`.
 */
object CloudTest {
    private var pass = 0
    private var fail = 0
    private fun log(s: String) { Log.i("DMTEST", "cloudtest: $s") }
    private fun check(name: String, ok: Boolean, info: String = "") {
        if (ok) pass++ else fail++
        log((if (ok) "PASS " else "FAIL ") + name + (if (info.isNotEmpty()) "  [$info]" else ""))
    }
    private fun eq(name: String, got: Any?, want: Any?) = check(name, got == want, "dapat=$got harap=$want")
    private fun anyOf(name: String, got: String?, vararg want: String) = check(name, got in want, "dapat=$got harap=${want.toList()}")

    fun run() {
        AppScope.launch {
            try { body() } catch (e: Throwable) { fail++; log("FAIL EXCEPTION $e ${e.stackTraceToString().take(600)}") }
            log("SUMMARY pass=$pass fail=$fail")
        }
    }

    /** Tunggu sinkron cloud (yang dimulai otomatis setelah masuk) sampai selesai. */
    private suspend fun waitSync(sec: Int = 25): Boolean {
        for (i in 0 until sec * 4) { if (!Cloud.syncing && Cloud.status.startsWith("Tersinkron")) return true; delay(250) }
        return false
    }

    private fun songs3() = Stats.topSongs(3).map { it.t + "/" + it.n }
    private fun arts3() = Stats.topArtists(3).map { it.name + "/" + it.n }

    private suspend fun body() {
        val U = "uji.satu"; val P = "rahasia123"; val P2 = "baru456789"
        log("mulai cloud=${Cloud.enabled} google=${Cloud.googleReady} sess='${Dm.sess}'")
        check("cloud aktif (emulator)", Cloud.enabled)
        if (Dm.sess.isNotEmpty()) logout()
        eq("awal: belum ada sesi", Dm.sess, "")

        // ---------- 1. validasi ----------
        eq("daftar: nama terlalu pendek", Acct.register("ab", P, P), "Username minimal 3 karakter")
        eq("daftar: nama terlalu panjang", Acct.register("a".repeat(21), P, P), "Username maksimal 20 karakter")
        eq("daftar: spasi", Acct.register("uji satu", P, P), "Username hanya boleh huruf, angka, titik, garis bawah, atau strip")
        eq("daftar: diawali titik", Acct.register(".abc", P, P), "Username tidak boleh diawali titik atau strip")
        eq("daftar: diawali g_", Acct.register("g_abc", P, P), "Username tidak boleh diawali g_")
        eq("daftar: diakhiri titik", Acct.register("abc.", P, P), "Username tidak boleh diakhiri titik/strip atau memuat dua titik berurutan")
        eq("daftar: dua titik", Acct.register("a..bc", P, P), "Username tidak boleh diakhiri titik/strip atau memuat dua titik berurutan")
        eq("daftar: password pendek", Acct.register(U, "123", "123"), "Password minimal 6 karakter")
        eq("daftar: konfirmasi beda", Acct.register(U, P, "beda1234"), "Konfirmasi password tidak sama")
        eq("login: nama pendek", Acct.login("ab", P), "Username minimal 3 karakter")
        eq("login: password kosong", Acct.login(U, ""), "Isi password")
        eq("login: akun tidak ada", Acct.login("tidak.ada", P), "Username atau password salah")
        eq("semua validasi: tetap belum masuk", Dm.sess, "")

        // ---------- 2. daftar sungguhan (huruf besar diubah ke kecil) ----------
        eq("daftar berhasil", Acct.register("Uji.Satu", P, P), null)
        eq("sesi = username kecil", Dm.sess, U)
        check("tersambung cloud setelah daftar", Cloud.signedIn && Cloud.uid().isNotEmpty())
        check("akun tercatat lokal", Acct.localExists(U))
        eq("nama tampilan", Acct.display(), "@$U")
        check("statistik dimuat", Stats.loaded)
        check("sesi tersimpan di prefs", Dm.str("sess") == U && Dm.str("cloud_sess").contains("refresh"))
        val uid1 = Cloud.uid()
        check("sinkron awal selesai", waitSync())

        // ---------- 3. data progres -> cloud ----------
        Stats.dbgFixture("s7", null, true)
        Stats.setReminder(true, 8, 30)
        eq("fixture: streak 7", Stats.info().streak, 7)
        val tot1 = Stats.totalSec; val songs1 = songs3(); val arts1 = arts3()
        check("fixture: ada top lagu & artis", songs1.size == 3 && arts1.isNotEmpty() && tot1 > 0, "lagu=$songs1 artis=$arts1 total=$tot1")
        while (Cloud.syncing) delay(200)
        check("syncNow berhasil", Cloud.syncNow())
        val remote = Cloud.pull()
        check("dokumen ada di cloud", remote != null)
        eq("cloud: 7 hari", remote?.optJSONObject("days")?.length(), 7)
        eq("cloud: total detik", remote?.optLong("total"), tot1)
        eq("cloud: jam pengingat", remote?.optJSONObject("rem")?.optInt("h"), 8)

        // ---------- 4. keluar, duplikat, percobaan salah, kunci ----------
        logout()
        eq("keluar: sesi kosong", Dm.sess, "")
        check("keluar: cloud terputus", !Cloud.signedIn)
        check("keluar: statistik dibongkar", !Stats.loaded)
        eq("keluar: daftar duplikat (lokal)", Acct.register(U, P, P), "Username sudah dipakai")
        for (i in 1..5) eq("password salah ke-$i", Acct.login(U, "salah$i"), "Password salah")
        val lk = Acct.login(U, "salah6")
        check("percobaan ke-6 terkunci", lk?.startsWith("Terlalu banyak percobaan. Coba lagi dalam") == true, "dapat=$lk")
        val lk2 = Acct.login(U, P)
        check("password benar tetap ditolak saat terkunci", lk2?.startsWith("Terlalu banyak percobaan") == true && Dm.sess.isEmpty(), "dapat=$lk2")
        log("menunggu kunci 30 detik habis...")
        delay(31_500)
        eq("setelah kunci habis, login benar", Acct.login(U, P), null)
        eq("login: sesi = username", Dm.sess, U)
        eq("login (data lokal masih ada): streak 7", Stats.info().streak, 7)
        check("login: sinkron selesai", waitSync())

        // ---------- 5. HP baru: akun lokal dihapus -> login memulihkan dari cloud ----------
        logout()
        Acct.dbgForget(U)
        check("HP baru: akun lokal hilang", !Acct.localExists(U))
        eq("HP baru: daftar nama sama ditolak cloud", Acct.register(U, P, P), "Username sudah dipakai")
        anyOf("HP baru: password salah", Acct.login(U, "salah-banget"), "Username atau password salah", "Password salah")
        Acct.dbgClearFails()
        eq("HP baru: login benar", Acct.login(U, P), null)
        check("HP baru: sinkron selesai", waitSync())
        eq("HP baru: streak 7 kembali dari cloud", Stats.info().streak, 7)
        eq("HP baru: total detik kembali", Stats.totalSec, tot1)
        eq("HP baru: top lagu sama", songs3(), songs1)
        eq("HP baru: top artis sama", arts3(), arts1)
        eq("HP baru: jam pengingat dari cloud", Stats.remH, 8)
        eq("HP baru: uid cloud sama", Cloud.uid(), uid1)

        // ---------- 6. data yang belum terkirim saat keluar tetap terkirim ----------
        Stats.dbgFixture("s9", null, true)
        eq("fixture s9", Stats.info().streak, 9)
        logout()           // keluar segera: data dikirim lewat jalur 'pending'
        delay(4000)
        Acct.dbgForget(U)
        eq("pending: login lagi", Acct.login(U, P), null)
        check("pending: sinkron selesai", waitSync())
        eq("pending: streak 9 sampai di cloud", Stats.info().streak, 9)

        // ---------- 7. ganti password ----------
        eq("ganti pw: lama salah", Acct.changePassword("salah", P2, P2), "Password lama salah")
        eq("ganti pw: baru pendek", Acct.changePassword(P, "123", "123"), "Password minimal 6 karakter")
        eq("ganti pw: konfirmasi beda", Acct.changePassword(P, P2, "x"), "Konfirmasi password tidak sama")
        eq("ganti pw: berhasil", Acct.changePassword(P, P2, P2), null)
        logout()
        eq("pw lama ditolak", Acct.login(U, P), "Password salah")
        eq("pw baru diterima", Acct.login(U, P2), null)
        check("setelah ganti pw: sinkron selesai", waitSync())
        eq("setelah ganti pw: streak 9", Stats.info().streak, 9)
        // password lama di 'HP baru' juga ditolak, baru diterima
        logout(); Acct.dbgForget(U); Acct.dbgClearFails()
        anyOf("HP baru: pw lama ditolak", Acct.login(U, P), "Username atau password salah", "Password salah")
        Acct.dbgClearFails()
        eq("HP baru: pw baru diterima", Acct.login(U, P2), null)
        check("HP baru setelah ganti pw: sinkron selesai", waitSync())
        eq("HP baru setelah ganti pw: streak 9", Stats.info().streak, 9)

        // ---------- 8. akun kedua terpisah (tidak ada kebocoran data) ----------
        logout()
        eq("akun 2: daftar", Acct.register("uji.dua", "dua-dua-22", "dua-dua-22"), null)
        check("akun 2: sinkron selesai", waitSync())
        eq("akun 2: streak 0 (tidak bocor dari akun 1)", Stats.info().streak, 0)
        eq("akun 2: total 0", Stats.totalSec, 0L)
        check("akun 2: uid beda", Cloud.uid() != uid1)
        Stats.dbgFixture("s2", null, false)
        while (Cloud.syncing) delay(200)
        check("akun 2: sync", Cloud.syncNow())
        logout()
        eq("akun 1 lagi: login", Acct.login(U, P2), null)
        check("akun 1 lagi: sinkron selesai", waitSync())
        eq("akun 1 lagi: streak tetap 9 (bukan 2)", Stats.info().streak, 9)
        logout()

        // ---------- 9. Google (token ID palsu khusus emulator) ----------
        fun idt(sub: String, email: String, name: String) = JSONObject().put("sub", sub).put("email", email).put("email_verified", true).put("name", name).toString()
        val g1 = idt("goog-111", "tester1@gmail.com", "Uji Google")
        eq("google: masuk pertama", Acct.googleToken(g1), null)
        check("google: id akun g_", Dm.sess.startsWith("g_"), Dm.sess)
        check("google: ditandai akun Google", Acct.isGoogle())
        check("google: nama tampilan terisi", Acct.display().isNotEmpty() && !Acct.display().startsWith("@"), Acct.display())
        val gid = Dm.sess
        check("google: sinkron selesai", waitSync())
        Stats.dbgFixture("s3", null, true)
        val gTot = Stats.totalSec
        while (Cloud.syncing) delay(200)
        check("google: sync", Cloud.syncNow())
        eq("google: ganti password ditolak", Acct.changePassword("a", "bbbbbb", "bbbbbb"), "Akun Google tidak memakai password.")
        logout(); Acct.dbgForget(gid)
        eq("google: HP baru, token sama", Acct.googleToken(g1), null)
        eq("google: id akun sama", Dm.sess, gid)
        check("google: sinkron selesai (HP baru)", waitSync())
        eq("google: streak 3 kembali", Stats.info().streak, 3)
        eq("google: total kembali", Stats.totalSec, gTot)
        logout()
        eq("google: akun kedua", Acct.googleToken(idt("goog-222", "tester2@gmail.com", "Orang Lain")), null)
        check("google 2: id beda", Dm.sess != gid && Dm.sess.startsWith("g_"), Dm.sess)
        check("google 2: sinkron selesai", waitSync())
        eq("google 2: streak 0 (terpisah)", Stats.info().streak, 0)
        logout()
        val bad = Acct.googleToken("bukan-token")
        check("google: token rusak ditolak", bad != null && bad.startsWith("Login Google gagal"), "dapat=$bad")
        eq("google: token rusak -> tidak masuk", Dm.sess, "")

        // ---------- 10. dokumen terakhir ----------
        eq("akhir: akun 1 masuk lagi", Acct.login(U, P2), null)
        check("akhir: sinkron selesai", waitSync())
        eq("akhir: streak 9", Stats.info().streak, 9)
        log("selesai; sesi=${Dm.sess} status=${Cloud.status}")
    }
}
