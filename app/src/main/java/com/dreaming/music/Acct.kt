package com.dreaming.music

import android.os.SystemClock
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.util.Base64
import kotlinx.coroutines.launch

/**
 * Akun aplikasi. Dua cara masuk: username + kata sandi, atau Google.
 * - Kata sandi disimpan sebagai hash PBKDF2 berbumbu (salt) di HP, tidak pernah polos.
 * - Bila Firebase aktif ([Cloud.enabled]) akun juga dibuat di cloud agar progres tersimpan selamanya & bisa dibuka di HP lain.
 * - Data tiap akun terpisah (folder `u/<id>`): pustaka, statistik, streak.
 * `Dm.sess` = id akun: username huruf kecil, atau `g_<uid>` untuk akun Google.
 */
object Acct {
    private const val ITER = 120_000
    private val rnd = SecureRandom()

    private fun all(): JSONObject = try { JSONObject(Dm.str("acc", "{}")) } catch (e: Throwable) { JSONObject() }
    private fun saveAll(o: JSONObject) = Dm.putStr("acc", o.toString())

    private fun pbkdf(pw: String, salt: ByteArray, iter: Int, alg: String): ByteArray =
        SecretKeyFactory.getInstance(alg).generateSecret(PBEKeySpec(pw.toCharArray(), salt, iter, 256)).encoded

    private fun alg(): String = if (android.os.Build.VERSION.SDK_INT >= 26) "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun record(pw: String): JSONObject {
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val a = alg()
        return JSONObject().put("p", "pw").put("s", b64(salt)).put("h", b64(pbkdf(pw, salt, ITER, a))).put("i", ITER).put("a", a)
    }

    private fun same(x: ByteArray, y: ByteArray): Boolean { var r = x.size xor y.size; for (i in 0 until minOf(x.size, y.size)) r = r or (x[i].toInt() xor y[i].toInt()); return r == 0 }

    private fun verifyLocal(u: String, pw: String): Boolean {
        val r = all().optJSONObject(u)
        if (r != null && r.optString("p") == "pw") {
            return try { same(unb64(r.optString("h")), pbkdf(pw, unb64(r.optString("s")), r.optInt("i", ITER), r.optString("a", "PBKDF2WithHmacSHA256"))) } catch (e: Throwable) { false }
        }
        // akun lama (SHA-256 polos versi awal): tetap bisa masuk, lalu dinaikkan ke PBKDF2
        val old = Dm.users()
        if (old.has(u) && old.optString(u) == Dm.hash(pw)) return true
        return false
    }

    fun localExists(u: String): Boolean = all().has(u) || Dm.users().has(u)

    private fun upgrade(u: String, pw: String) {
        val a = all(); a.put(u, record(pw)); saveAll(a)
        val old = Dm.users(); if (old.has(u)) { old.remove(u); Dm.putStr("users", old.toString()) }
    }

    // ---------------- pembatasan percobaan ----------------
    private val fails = HashMap<String, Pair<Int, Long>>()
    fun lockLeftSec(u: String): Int {
        val f = fails[u] ?: return 0
        val left = f.second - SystemClock.elapsedRealtime()
        return if (f.first >= 5 && left > 0) ((left + 999) / 1000).toInt() else 0
    }
    private fun failed(u: String) { val f = fails[u]; fails[u] = Pair((f?.first ?: 0) + 1, SystemClock.elapsedRealtime() + 30_000L) }
    private fun okLogin(u: String) { fails.remove(u) }

    // ---------------- validasi ----------------
    fun checkName(u: String): String? = when {
        u.length < 3 -> "Username minimal 3 karakter"
        u.length > 20 -> "Username maksimal 20 karakter"
        !Regex("[a-z0-9._-]+").matches(u) -> "Username hanya boleh huruf, angka, titik, garis bawah, atau strip"
        u.startsWith(".") || u.startsWith("-") -> "Username tidak boleh diawali titik atau strip"
        u.startsWith("g_") -> "Username tidak boleh diawali g_"
        u.endsWith(".") || u.endsWith("-") || u.contains("..") -> "Username tidak boleh diakhiri titik/strip atau memuat dua titik berurutan"
        else -> null
    }

    fun checkPw(p: String): String? = if (p.length < 6) "Password minimal 6 karakter" else null

    // ---------------- daftar / masuk ----------------
    /** Mengembalikan pesan galat, atau null bila berhasil (sesi sudah dimulai). */
    suspend fun register(u0: String, pw: String, confirm: String): String? {
        val u = u0.trim().lowercase()
        checkName(u)?.let { return it }
        checkPw(pw)?.let { return it }
        if (pw != confirm) return "Konfirmasi password tidak sama"
        if (localExists(u)) return "Username sudah dipakai"
        if (Cloud.enabled) {
            try { Cloud.signUp(u, pw) }
            catch (e: Cloud.CloudErr) {
                return when (e.code) {
                    "EMAIL_EXISTS" -> "Username sudah dipakai"
                    "NETWORK" -> "Butuh internet untuk mendaftar. Periksa koneksi lalu coba lagi"
                    "WEAK_PASSWORD" -> "Password terlalu lemah (minimal 6 karakter)"
                    "OPERATION_NOT_ALLOWED" -> "Pendaftaran username belum diaktifkan di Firebase (aktifkan Email/Password)"
                    else -> "Pendaftaran gagal (${e.code})"
                }
            }
        }
        val a = all(); a.put(u, record(pw)); saveAll(a)
        start(u)
        return null
    }

    suspend fun login(u0: String, pw: String): String? {
        val u = u0.trim().lowercase()
        if (u.length < 3) return "Username minimal 3 karakter"
        if (pw.isEmpty()) return "Isi password"
        val lk = lockLeftSec(u)
        if (lk > 0) return "Terlalu banyak percobaan. Coba lagi dalam $lk detik"
        if (Cloud.enabled) {
            try {
                Cloud.signIn(u, pw)
                // cloud memastikan kebenaran; simpan hash lokal agar bisa masuk saat offline
                val a = all(); a.put(u, record(pw)); saveAll(a)
                val old = Dm.users(); if (old.has(u)) { old.remove(u); Dm.putStr("users", old.toString()) }
                okLogin(u); start(u); return null
            } catch (e: Cloud.CloudErr) {
                when (e.code) {
                    "INVALID_PASSWORD" -> { failed(u); return "Password salah" }
                    "EMAIL_NOT_FOUND", "INVALID_LOGIN_CREDENTIALS" -> {
                        // belum ada di cloud: mungkin akun lokal lama -> naikkan ke cloud bila sandi lokal cocok
                        if (localExists(u) && verifyLocal(u, pw)) {
                            try { Cloud.signUp(u, pw); upgrade(u, pw); okLogin(u); start(u); return null }
                            catch (e2: Cloud.CloudErr) { if (e2.code == "EMAIL_EXISTS") { failed(u); return "Password salah" }; if (e2.code != "NETWORK") return "Gagal menyambungkan akun ke cloud (${e2.code})" }
                        } else { failed(u); return if (localExists(u)) "Password salah" else "Username atau password salah" }
                    }
                    "USER_DISABLED" -> return "Akun ini dinonaktifkan"
                    "TOO_MANY_ATTEMPTS_TRY_LATER" -> return "Terlalu banyak percobaan. Coba lagi nanti"
                    "NETWORK" -> { /* offline: lanjut ke pemeriksaan lokal */ }
                    else -> return "Gagal masuk (${e.code})"
                }
            }
        }
        if (!localExists(u)) return if (Cloud.enabled) "Tidak ada koneksi, dan akun ini belum pernah masuk di HP ini" else "Akun tidak ditemukan, silakan daftar"
        if (!verifyLocal(u, pw)) { failed(u); return "Password salah" }
        upgrade(u, pw)
        okLogin(u); start(u)
        return null
    }

    /** Masuk dengan Google (butuh Firebase + Client ID web). */
    suspend fun google(act: android.app.Activity): String? {
        if (!Cloud.enabled || !Cloud.googleReady) return "Login Google belum diaktifkan di versi ini."
        val tok = try { Cloud.googleIdToken(act) } catch (e: Cloud.CloudErr) {
            return when (e.code) {
                "CANCEL" -> ""   // dibatalkan pengguna: tanpa pesan galat
                "NOACCOUNT" -> "Tidak ada akun Google di HP ini. Tambahkan akun Google di Pengaturan HP lalu coba lagi."
                "NETWORK" -> "Tidak ada koneksi internet."
                else -> "Login Google gagal. ${e.message ?: e.code}"
            }
        }
        return googleToken(tok)
    }

    /** Lanjutan login Google setelah mendapat token ID (dipisah supaya bisa diuji tanpa akun Google sungguhan). */
    suspend fun googleToken(tok: String): String? {
        val s = try { Cloud.signInGoogle(tok) } catch (e: Cloud.CloudErr) {
            return if (e.code == "NETWORK") "Tidak ada koneksi internet." else "Login Google gagal (${e.code})"
        }
        val id = "g_" + s.uid.filter { it.isLetterOrDigit() }.take(40)
        val a = all()
        a.put(id, JSONObject().put("p", "g").put("uid", s.uid).put("em", s.email).put("dn", s.name.ifEmpty { s.email.substringBefore('@') }))
        saveAll(a)
        start(id)
        return null
    }

    fun dbgClearFails() { fails.clear() }

    /** Hanya uji: lupakan akun di HP ini (seolah HP baru) dan buang percobaan gagal. */
    fun dbgForget(u: String) {
        val a = all(); a.remove(u); saveAll(a)
        java.io.File(Dm.app.filesDir, "u/$u").deleteRecursively()
        fails.clear()
    }

    /** Mulai sesi untuk akun [id]: muat data akun lalu sinkron cloud di latar. */
    private fun start(id: String) {
        Friends.reset()
        Dm.setSession(id)
        onSessionStart()
        Dm.page = "home"
        Ov.toast("Selamat datang, " + display(id) + " ♡")
        if (Cloud.enabled && Cloud.signedIn) AppScope.launch { Cloud.syncNow() }
    }

    /** Hubungkan akun username yang masih lokal ke cloud (butuh password). Mengembalikan galat atau null. */
    suspend fun connect(pw: String): String? {
        val u = Dm.sess
        if (!Cloud.enabled) return "Cloud belum aktif di versi ini."
        if (isGoogle(u)) return "Akun Google sudah tersambung."
        if (!verifyLocal(u, pw)) return "Password salah"
        try { Cloud.signIn(u, pw) }
        catch (e: Cloud.CloudErr) {
            when (e.code) {
                "EMAIL_NOT_FOUND", "INVALID_LOGIN_CREDENTIALS" -> try { Cloud.signUp(u, pw) } catch (e2: Cloud.CloudErr) {
                    return if (e2.code == "EMAIL_EXISTS") "Username ini sudah dipakai orang lain di cloud" else if (e2.code == "NETWORK") "Tidak ada koneksi internet" else "Gagal menyambungkan (${e2.code})"
                }
                "NETWORK" -> return "Tidak ada koneksi internet"
                "INVALID_PASSWORD" -> return "Password akun cloud berbeda dengan password di HP ini"
                else -> return "Gagal menyambungkan (${e.code})"
            }
        }
        AppScope.launch { Cloud.syncNow() }
        return null
    }

    // ---------------- info akun ----------------
    fun isGoogle(id: String = Dm.sess): Boolean = all().optJSONObject(id)?.optString("p") == "g"
    fun display(id: String = Dm.sess): String {
        val r = all().optJSONObject(id)
        return if (r != null && r.optString("p") == "g") r.optString("dn").ifEmpty { r.optString("em") } else "@$id"
    }
    fun email(id: String = Dm.sess): String = all().optJSONObject(id)?.optString("em") ?: ""

    /** Ganti password (akun username). Mengembalikan galat atau null. */
    suspend fun changePassword(old: String, new: String, confirm: String): String? {
        val u = Dm.sess
        if (isGoogle(u)) return "Akun Google tidak memakai password."
        if (!verifyLocal(u, old)) return "Password lama salah"
        checkPw(new)?.let { return it }
        if (new != confirm) return "Konfirmasi password tidak sama"
        if (Cloud.enabled && Cloud.signedIn) {
            try { Cloud.changePassword(new) } catch (e: Cloud.CloudErr) { return if (e.code == "NETWORK") "Butuh internet untuk mengganti password" else "Gagal mengganti password (${e.code})" }
        }
        upgrade(u, new)
        return null
    }
}
