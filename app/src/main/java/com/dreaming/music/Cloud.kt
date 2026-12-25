package com.dreaming.music

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Akun & penyimpanan progres di cloud (Firebase Auth + Firestore lewat REST, tanpa SDK).
 * Aktif hanya bila assets/cloud.json ada: {"apiKey","projectId","webClientId"} (diambil dari google-services.json).
 * Tanpa file itu aplikasi tetap jalan penuh dengan akun lokal.
 */
object Cloud {
    class Cfg(val apiKey: String, val projectId: String, val webClientId: String, val auth: String, val token: String, val fs: String)
    class Sess(var idToken: String, var refresh: String, val uid: String, val email: String, val name: String, var exp: Long)
    class CloudErr(val code: String, msg: String = code, val http: Int = 0) : Exception(msg)

    var cfg: Cfg? = null
    val enabled: Boolean get() = cfg != null
    val googleReady: Boolean get() = (cfg?.webClientId ?: "").isNotEmpty()
    private var sess: Sess? = null
    private var sessVer by mutableIntStateOf(0)
    /** teks status sinkron untuk ditampilkan (Pengaturan/Profil) */
    var status by mutableStateOf("")
    var syncing by mutableStateOf(false)
    val signedIn: Boolean get() { sessVer; return sess != null }

    private lateinit var app: Context
    private var dirty = false
    private var pushJob: Job? = null
    private var lastPush = 0L

    fun init(ctx: Context) {
        app = ctx.applicationContext
        try {
            val txt = app.assets.open("cloud.json").bufferedReader().use { it.readText() }
            val o = JSONObject(txt)
            val key = o.optString("apiKey"); val pid = o.optString("projectId")
            if (key.isEmpty() || pid.isEmpty()) return
            val emu = o.optString("emulator")   // alamat host emulator Firebase (uji CI), mis. 10.0.2.2
            cfg = if (emu.isNotEmpty())
                Cfg(key, pid, o.optString("webClientId"), "http://$emu:9099/identitytoolkit.googleapis.com", "http://$emu:9099/securetoken.googleapis.com", "http://$emu:8080")
            else Cfg(key, pid, o.optString("webClientId"), "https://identitytoolkit.googleapis.com", "https://securetoken.googleapis.com", "https://firestore.googleapis.com")
        } catch (e: Throwable) { cfg = null }
        // sesi cloud tersimpan (refresh token)
        try {
            val s = JSONObject(Dm.str("cloud_sess", "{}"))
            if (s.optString("refresh").isNotEmpty()) sess = Sess(s.optString("id"), s.optString("refresh"), s.optString("uid"), s.optString("email"), s.optString("name"), s.optLong("exp"))
        } catch (e: Throwable) { }
    }

    // ---------------- HTTP ----------------
    private fun callText(url: String, method: String, body: String?, headers: Map<String, String> = emptyMap(), form: Boolean = false): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12000; c.readTimeout = 15000
            c.requestMethod = method
            c.setRequestProperty("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json")
            c.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                // galat Firestore berbentuk objek, galat runQuery/batchGet bisa dibungkus dalam larik
                val er = try { val t = txt.trim(); if (t.startsWith("[")) JSONArray(t).optJSONObject(0)?.optJSONObject("error") else JSONObject(t).optJSONObject("error") } catch (e: Throwable) { null }
                val m = er?.optString("message") ?: ""
                val st = er?.optString("status") ?: ""
                throw CloudErr(m.ifEmpty { st.ifEmpty { "HTTP $code" } }.substringBefore(" :").trim(), "HTTP $code $m", code)
            }
            return txt
        } catch (e: CloudErr) { throw e }
        catch (e: Throwable) { throw CloudErr("NETWORK", "Jaringan gagal") }
        finally { try { c.disconnect() } catch (e: Throwable) { } }
    }

    private fun call(url: String, method: String, body: String?, headers: Map<String, String> = emptyMap(), form: Boolean = false): JSONObject {
        val txt = callText(url, method, body, headers, form)
        return if (txt.isBlank()) JSONObject() else JSONObject(txt)
    }

    private fun authUrl(path: String): String { val c = cfg ?: throw CloudErr("DISABLED"); return "${c.auth}/v1/accounts:$path?key=${enc(c.apiKey)}" }

    private fun toSess(o: JSONObject, fallbackName: String = ""): Sess {
        val exp = System.currentTimeMillis() + (o.optString("expiresIn", "3600").toLongOrNull() ?: 3600L) * 1000L - 60000L
        return Sess(o.optString("idToken"), o.optString("refreshToken"), o.optString("localId"), o.optString("email"), o.optString("displayName").ifEmpty { fallbackName }, exp)
    }

    private fun keep(s: Sess?) {
        sess = s; sessVer++
        Dm.putStr("cloud_sess", if (s == null) "{}" else JSONObject().put("id", s.idToken).put("refresh", s.refresh).put("uid", s.uid).put("email", s.email).put("name", s.name).put("exp", s.exp).toString())
    }

    // ---------------- akun ----------------
    fun emailOf(username: String) = "$username@users.dreamingmusic.app"

    suspend fun signUp(username: String, pw: String): Sess = withContext(Dispatchers.IO) {
        val o = call(authUrl("signUp"), "POST", JSONObject().put("email", emailOf(username)).put("password", pw).put("returnSecureToken", true).toString())
        toSess(o, username).also { keep(it) }
    }

    suspend fun signIn(username: String, pw: String): Sess = withContext(Dispatchers.IO) {
        val o = call(authUrl("signInWithPassword"), "POST", JSONObject().put("email", emailOf(username)).put("password", pw).put("returnSecureToken", true).toString())
        toSess(o, username).also { keep(it) }
    }

    suspend fun signInGoogle(idToken: String): Sess = withContext(Dispatchers.IO) {
        val body = JSONObject().put("postBody", "id_token=" + enc(idToken) + "&providerId=google.com").put("requestUri", "http://localhost")
            .put("returnSecureToken", true).put("returnIdpCredential", true)
        val o = call(authUrl("signInWithIdp"), "POST", body.toString())
        toSess(o, o.optString("fullName")).also { keep(it) }
    }

    suspend fun changePassword(newPw: String) = withContext(Dispatchers.IO) {
        val s = fresh(sess)
        val o = call(authUrl("update"), "POST", JSONObject().put("idToken", s.idToken).put("password", newPw).put("returnSecureToken", true).toString())
        val n = toSess(o, s.name); keep(n)
    }

    /** Token segar untuk sesi [s0] (disegarkan lewat refresh token bila kedaluwarsa). Hanya disimpan bila sesi itu masih yang aktif. */
    private suspend fun fresh(s0: Sess?): Sess = withContext(Dispatchers.IO) {
        val s = s0 ?: throw CloudErr("NOSESS")
        if (System.currentTimeMillis() < s.exp && s.idToken.isNotEmpty()) return@withContext s
        val c = cfg ?: throw CloudErr("DISABLED")
        val o = call("${c.token}/v1/token?key=${enc(c.apiKey)}", "POST", "grant_type=refresh_token&refresh_token=" + enc(s.refresh), form = true)
        val n = Sess(o.optString("id_token"), o.optString("refresh_token").ifEmpty { s.refresh }, s.uid, s.email, s.name,
            System.currentTimeMillis() + (o.optString("expires_in", "3600").toLongOrNull() ?: 3600L) * 1000L - 60000L)
        if (sess?.uid == s.uid) keep(n)
        n
    }

    fun signOut() { pushJob?.cancel(); keep(null); dirty = false; status = "" }

    /** Data yang belum terkirim saat keluar akun (ditangkap sebelum sesi dihapus & data lokal dikosongkan). */
    class Pending(val s: Sess, val data: JSONObject?)

    /** Panggil di utas utama SAAT keluar akun, sebelum Stats dikosongkan: tangkap data, lalu hapus sesi cloud. */
    fun detachForLogout(): Pending? {
        val s = sess ?: return null
        val data = if (enabled && dirty) { Stats.flushNow(); Stats.export() } else null
        signOut()
        return Pending(s, data)
    }

    suspend fun pushPending(p: Pending) {
        val d = p.data
        if (d != null) { try { push(d, p.s) } catch (e: Throwable) { } }
        try { Friends.pushOffline(p.s) } catch (e: Throwable) { }
    }

    /** sesi cloud aktif (untuk modul sinkron lain, mis. AiSync) */
    fun session(): Sess? = sess
    /** uid cloud akun yang sedang masuk (atau "") */
    fun uid(): String = sess?.uid ?: ""
    fun googleName(): String = sess?.name ?: ""
    fun googleEmail(): String = sess?.email ?: ""

    // ---------------- Google (Credential Manager) ----------------
    suspend fun googleIdToken(act: Activity): String {
        val c = cfg ?: throw CloudErr("DISABLED")
        if (c.webClientId.isEmpty()) throw CloudErr("NOGOOGLE")
        try {
            val cm = androidx.credentials.CredentialManager.create(act)
            val opt = com.google.android.libraries.identity.googleid.GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false).setServerClientId(c.webClientId).setAutoSelectEnabled(false).build()
            val req = androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(opt).build()
            val res = cm.getCredential(act, req)
            val cred = res.credential
            if (cred is androidx.credentials.CustomCredential && cred.type == com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                return com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(cred.data).idToken
            throw CloudErr("BADCRED")
        } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) { throw CloudErr("CANCEL")
        } catch (e: androidx.credentials.exceptions.NoCredentialException) { throw CloudErr("NOACCOUNT")
        } catch (e: androidx.credentials.exceptions.GetCredentialException) { throw CloudErr("GOOGLEFAIL", e.message ?: "")
        } catch (e: CloudErr) { throw e
        } catch (e: Throwable) { throw CloudErr("GOOGLEFAIL", e.message ?: "") }
    }

    // ---------------- dokumen progres ----------------
    private fun docUrl(uid: String, mask: Boolean): String {
        val c = cfg ?: throw CloudErr("DISABLED")
        val base = "${c.fs}/v1/projects/${enc(c.projectId)}/databases/(default)/documents/users/${enc(uid)}"
        return if (mask) "$base?updateMask.fieldPaths=data&updateMask.fieldPaths=upd" else base
    }

    /** Ambil data progres dari cloud (null bila belum ada). */
    suspend fun pull(s0: Sess? = sess): JSONObject? = withContext(Dispatchers.IO) {
        val s = fresh(s0)
        try {
            val o = call(docUrl(s.uid, false), "GET", null, mapOf("Authorization" to "Bearer " + s.idToken))
            val txt = o.optJSONObject("fields")?.optJSONObject("data")?.optString("stringValue") ?: return@withContext null
            JSONObject(txt)
        } catch (e: CloudErr) { if (e.code == "NOT_FOUND" || e.message?.startsWith("HTTP 404") == true) null else throw e }
    }

    suspend fun push(data: JSONObject, s0: Sess? = sess) = withContext(Dispatchers.IO) {
        val s = fresh(s0)
        val body = JSONObject().put("fields", JSONObject()
            .put("data", JSONObject().put("stringValue", data.toString()))
            .put("upd", JSONObject().put("integerValue", System.currentTimeMillis().toString())))
        call(docUrl(s.uid, true), "PATCH", body.toString(), mapOf("Authorization" to "Bearer " + s.idToken))
    }

    // ---------------- Firestore umum (profil publik, teman) ----------------
    private fun fsBase(): String {
        val c = cfg ?: throw CloudErr("DISABLED")
        return "${c.fs}/v1/projects/${enc(c.projectId)}/databases/(default)/documents"
    }
    fun fsName(path: String): String { val c = cfg ?: throw CloudErr("DISABLED"); return "projects/${c.projectId}/databases/(default)/documents/$path" }

    /** Panggil Firestore REST dengan token pengguna. Hasil: JSONObject atau JSONArray (runQuery/batchGet). */
    suspend fun fs(method: String, path: String, body: JSONObject? = null, s0: Sess? = sess): Any = withContext(Dispatchers.IO) {
        val s = fresh(s0)
        val url = if (path.startsWith(":")) fsBase() + path else "${fsBase()}/$path"
        val txt = callText(url, method, body?.toString(), mapOf("Authorization" to "Bearer " + s.idToken))
        val t = txt.trim()
        if (t.isEmpty()) JSONObject() else if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
    }

    private fun stamp(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    /** Tarik, gabungkan dengan data lokal, lalu kirim hasil gabungan. Dipanggil setelah masuk dan saat aplikasi dibuka. */
    suspend fun syncNow(): Boolean {
        val s = sess
        if (!enabled || s == null || syncing) return false
        val localUser = Dm.sess
        syncing = true; status = "Menyinkronkan\u2026"
        return try {
            val remote = pull(s)
            // akun bisa saja berganti / keluar selama menunggu jaringan: jangan campur data antar akun
            val same = withContext(Dispatchers.Main.immediate) {
                if (sess?.uid != s.uid || Dm.sess != localUser) false
                else { if (remote != null) Stats.mergeFrom(remote); Stats.flushNow(); true }
            }
            if (!same) { status = ""; return false }
            val data = withContext(Dispatchers.Main.immediate) { Stats.export() }
            push(data, s)
            dirty = false; lastPush = System.currentTimeMillis(); lastSync = lastPush
            status = "Tersinkron ${stamp()}"
            if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "cloud sync ok remote=${remote != null}")
            // profil publik (nickname, foto, status teman): kegagalan di sini tidak boleh menggagalkan sinkron progres
            try { Friends.syncProfile() } catch (e: Throwable) { if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "profil sync gagal ${e.message}") }
            try { AiSync.sync() } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
            true
        } catch (e: CloudErr) {
            status = if (e.code == "NETWORK") "Offline \u00b7 akan disinkronkan nanti" else "Gagal sinkron (${e.code})"
            if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "cloud sync gagal ${e.code} ${e.message}")
            false
        } catch (e: Throwable) { status = "Gagal sinkron"; false }
        finally { syncing = false }
    }

    private var lastSync = 0L
    /** Dipanggil saat aplikasi dibuka kembali: sinkron bila sudah > 5 menit sejak sinkron terakhir. */
    fun syncIfStale() {
        if (!enabled || sess == null || syncing) return
        if (System.currentTimeMillis() - lastSync < 5 * 60 * 1000L) return
        AppScope.launch { syncNow() }
    }

    /** Dipanggil Stats tiap kali data disimpan: kirim ke cloud dengan jeda (maks. sekali per 60 detik). */
    fun markDirty() {
        if (!enabled || sess == null) return
        dirty = true
        if (pushJob?.isActive == true) return
        val wait = maxOf(3000L, 60000L - (System.currentTimeMillis() - lastPush))
        pushJob = AppScope.launch { delay(wait); pushNow() }
    }

    suspend fun pushNow() {
        if (!enabled || sess == null || !dirty) return
        val s = sess ?: return
        try {
            val data = withContext(Dispatchers.Main.immediate) { Stats.flushNow(); Stats.export() }
            push(data, s); dirty = false; lastPush = System.currentTimeMillis(); status = "Tersinkron ${stamp()}"
        } catch (e: CloudErr) { status = if (e.code == "NETWORK") "Offline · akan disinkronkan nanti" else "Gagal sinkron (${e.code})" } catch (e: Throwable) { }
    }

    fun pushSoon() { if (enabled && sess != null && dirty) AppScope.launch { pushNow() } }
}
