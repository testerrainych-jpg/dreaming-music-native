package com.dreaming.music

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Satu berkas laporan (crash / bug / galat / info) di riwayat Penjaga. */
class GuardRep(val file: File, val ts: Long, val kind: String, val title: String)

/** Rilis aplikasi yang lebih baru di GitHub Releases. */
class GuardUpd(val code: Int, val tag: String, val name: String, val notes: String, val url: String, val size: Long)

/** Hasil satu pemeriksaan kesehatan. st: 0 baik, 1 perlu dicek, 2 bermasalah. */
class GuardItem(val id: String, val name: String, val st: Int, val detail: String)

/**
 * Penjaga aplikasi.
 *  - merekam crash (Java lewat penangan global, native/ANR lewat ApplicationExitInfo) beserta jejak & log,
 *  - menerima laporan bug dari pengguna,
 *  - memeriksa kesehatan aplikasi (di dalam aplikasi dan berkala di latar belakang, ±6 jam),
 *  - memeriksa/mengunduh/memasang pembaruan dari GitHub Releases (tag `app-<versionCode>`).
 * Penjaga tidak mengubah kode sendiri: perbaikan datang lewat pembaruan.
 */
object Guard {
    const val REPO = "testerrainych-jpg/dreaming-music-native"
    const val JOB_ID = 7311
    const val CH = "dm_guard"
    const val NID = 4410
    const val SIX_H = 6L * 3600_000L

    private var app: Application? = null
    private var inited = false
    private val crumbs = ArrayList<String>()
    private val errSeen = HashMap<String, Long>()
    private var errDay = ""
    private var errCount = 0

    /** build uji (DEBUG_NAV): sheet crash tertunda hanya muncul bila diminta, agar tidak menutupi tangkapan layar. */
    var promptOk = !BuildConfig.DEBUG_NAV
    /** hanya uji: jangan menyentuh jaringan saat memeriksa pembaruan (data pembaruan palsu dipertahankan). */
    var fakeUpd = false

    // ---------- state untuk UI ----------
    var upd by mutableStateOf<GuardUpd?>(null)
    var updState by mutableStateOf("")          // "", cek, ada, siap, terbaru, gagal, unduh
    var updMsg by mutableStateOf("")
    var updProg by mutableFloatStateOf(0f)
    var items by mutableStateOf<List<GuardItem>>(emptyList())
    var hBusy by mutableStateOf(false)
    var hAt by mutableLongStateOf(0L)
    var repVer by mutableIntStateOf(0)
    var draft by mutableStateOf("")
    var withLogs by mutableStateOf(true)
    var bgOn by mutableStateOf(true)
    var autoUpd by mutableStateOf(true)

    private fun sp(): SharedPreferences = app!!.getSharedPreferences("guard", Context.MODE_PRIVATE)
    private fun dir(): File = File(app!!.filesDir, "guard").also { it.mkdirs() }

    // ================= inisialisasi =================
    fun init(a: Application) {
        if (inited) return
        inited = true
        app = a
        try {
            bgOn = sp().getBoolean("bg", true)
            autoUpd = sp().getBoolean("autoupd", true)
            hAt = sp().getLong("h_at", 0L)
            loadHealth()
            loadUpd()
        } catch (e: Throwable) { }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { writeCrash(t, e) } catch (x: Throwable) { }
            if (prev != null) prev.uncaughtException(t, e)
            else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10) }
        }
    }

    fun ready(): Boolean = app != null

    // ================= jejak & galat =================
    fun note(s: String) {
        try {
            synchronized(crumbs) {
                crumbs.add(fmtT(System.currentTimeMillis()) + " " + s.take(160))
                if (crumbs.size > 60) crumbs.removeAt(0)
            }
        } catch (e: Throwable) { }
    }

    private fun crumbText(): String = synchronized(crumbs) { if (crumbs.isEmpty()) "(kosong)" else crumbs.joinToString("\n") }

    /** Galat tak fatal yang tertangkap (mis. coroutine gagal): dicatat tanpa menutup aplikasi. */
    fun err(where: String, e: Throwable) {
        try {
            val now = System.currentTimeMillis()
            val key = where + e.javaClass.name + (e.stackTrace.firstOrNull()?.toString() ?: "")
            synchronized(errSeen) {
                val last = errSeen[key]
                if (last != null && now - last < 10 * 60_000L) return
                errSeen[key] = now
                if (errSeen.size > 100) errSeen.clear()
                val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
                if (day != errDay) { errDay = day; errCount = 0 }
                if (++errCount > 25) return
            }
            note("galat $where: ${e.javaClass.simpleName}")
            val sb = StringBuilder()
            sb.append("GALAT TAK FATAL — ").append(fmt(now)).append('\n').append(header())
            sb.append("Lokasi: ").append(where).append("\n\nStacktrace:\n").append(android.util.Log.getStackTraceString(e).take(6000))
            save("err", where + ": " + e.javaClass.simpleName + " " + (e.message ?: "").take(80), redact(sb.toString()), now)
        } catch (x: Throwable) { }
    }

    // ================= laporan =================
    fun fmt(ts: Long): String = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("id", "ID")).format(Date(ts))
    private fun fmtT(ts: Long): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ts))

    fun redact(s: String): String = s
        .replace(Regex("AIza[0-9A-Za-z_\\-]{20,}"), "AIza…")
        .replace(Regex("(?i)(key|token|password|pass|secret|authorization|auth)=([^&\\s\"']{4,})"), "\$1=…")
        .replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]{12,}"), "Bearer …")
        .replace(Regex("eyJ[A-Za-z0-9_\\-]{20,}\\.[A-Za-z0-9_\\-]{10,}\\.[A-Za-z0-9_\\-]{5,}"), "jwt…")

    fun header(): String {
        val a = app
        val sb = StringBuilder()
        sb.append("Dreaming Music ").append(BuildConfig.VERSION_NAME).append(" (build ").append(BuildConfig.VERSION_CODE).append(")\n")
        sb.append("Perangkat: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            .append(", Android ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append("), ")
            .append(Build.SUPPORTED_ABIS.firstOrNull() ?: "?").append('\n')
        try {
            val am = a!!.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            sb.append("RAM: ").append(mi.totalMem shr 20).append(" MB total, ").append(mi.availMem shr 20).append(" MB bebas, kelas aplikasi ")
                .append(am.memoryClass).append(" MB").append(if (mi.lowMemory) ", MEMORI RENDAH" else "").append('\n')
        } catch (e: Throwable) { }
        try { sb.append("Penyimpanan bebas: ").append(StatFs(a!!.filesDir.path).availableBytes shr 20).append(" MB\n") } catch (e: Throwable) { }
        try {
            sb.append("Tampilan: ").append(Dm.rootW.toInt()).append('x').append(Dm.rootH.toInt()).append(" px, ")
                .append(if (Dm.dark) "gelap" else "terang").append(", kaca ").append(if (Dm.glass) "ya" else "tidak")
                .append(", layout pemutar ").append(Dm.npLayout).append(", hero ").append(Dm.heroMode).append(", halaman ").append(Dm.page).append('\n')
        } catch (e: Throwable) { }
        try { sb.append("Akun masuk: ").append(if (Dm.sess.isNotEmpty()) "ya" else "tidak").append('\n') } catch (e: Throwable) { }
        try { sb.append("Pemutar: lagu aktif ").append(if (Player.cur >= 0) "ada" else "tidak ada").append(", ").append(if (Player.playing) "sedang memutar" else "berhenti").append('\n') } catch (e: Throwable) { }
        return sb.toString()
    }

    /** Log aplikasi ini sendiri (Android 7+ membatasi logcat ke proses sendiri); dibatasi waktu agar tak menggantung. */
    fun logcat(n: Int): String {
        var out = ""
        val th = Thread {
            try {
                val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", n.toString(), "-v", "time", "*:I"))
                out = p.inputStream.bufferedReader().use { it.readText() }
                p.destroy()
            } catch (e: Throwable) { }
        }
        th.start()
        try { th.join(1800) } catch (e: Throwable) { }
        return out.take(9000)
    }

    private fun writeCrash(t: Thread, e: Throwable) {
        val ts = System.currentTimeMillis()
        val sb = StringBuilder()
        sb.append("LAPORAN CRASH — ").append(fmt(ts)).append('\n').append(header())
        sb.append("Thread: ").append(t.name).append("\n\nJejak terakhir aplikasi:\n").append(crumbText())
        sb.append("\n\nStacktrace:\n").append(android.util.Log.getStackTraceString(e).take(9000))
        sb.append("\n\nLogcat (akhir):\n").append(logcat(110))
        val title = e.javaClass.simpleName + ": " + (e.message ?: "").take(90)
        save("crash", title, redact(sb.toString()), ts)
        sp().edit().putLong("last_crash", ts).commit()
    }

    private fun save(kind: String, title: String, body: String, ts: Long = System.currentTimeMillis()): File? {
        if (app == null) return null
        val f = File(dir(), "r$ts-$kind.txt")
        f.writeText("#" + kind + "|" + title.replace('\n', ' ') + "\n" + body)
        try {
            val all = dir().listFiles { x -> x.name.startsWith("r") && x.name.endsWith(".txt") }?.sortedByDescending { it.name } ?: emptyList()
            all.drop(40).forEach { it.delete() }
        } catch (e: Throwable) { }
        repVer++
        return f
    }

    fun reports(): List<GuardRep> {
        if (app == null) return emptyList()
        val rx = Regex("^r(\\d+)-(\\w+)\\.txt$")
        return (dir().listFiles() ?: emptyArray()).mapNotNull { f ->
            val m = rx.find(f.name) ?: return@mapNotNull null
            val head = try { f.useLines { it.firstOrNull() ?: "" } } catch (e: Throwable) { "" }
            GuardRep(f, m.groupValues[1].toLongOrNull() ?: 0L, m.groupValues[2], head.substringAfter('|', ""))
        }.sortedByDescending { it.ts }
    }

    fun readReport(r: GuardRep): String = try { r.file.readText().substringAfter('\n') } catch (e: Throwable) { "(tidak bisa dibaca)" }

    fun delete(r: GuardRep) { try { r.file.delete() } catch (e: Throwable) { }; repVer++ }
    fun deleteAll() { reports().forEach { try { it.file.delete() } catch (e: Throwable) { } }; repVer++ }

    fun kindName(k: String) = when (k) {
        "crash" -> "Crash"; "native" -> "Crash native"; "anr" -> "Aplikasi macet (ANR)"; "bug" -> "Laporan bug"
        "err" -> "Galat tak fatal"; "info" -> "Info sistem"; else -> k
    }

    /** Laporan buatan pengguna: deskripsi + info perangkat + (opsional) jejak dan log. Disimpan ke riwayat. */
    suspend fun composeBug(desc: String, logs: Boolean): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val sb = StringBuilder()
        sb.append("LAPORAN BUG — ").append(fmt(now)).append('\n')
        sb.append("Deskripsi dari pengguna:\n").append(desc.trim().ifEmpty { "(tidak diisi)" }).append("\n\n")
        sb.append(header())
        if (items.isNotEmpty()) {
            sb.append("\nPemeriksaan kesehatan terakhir (").append(fmt(hAt)).append("):\n")
            for (i in items) sb.append(if (i.st == 0) " ✓ " else if (i.st == 1) " ! " else " ✗ ").append(i.name).append(": ").append(i.detail).append('\n')
        }
        val u = upd
        if (u != null) sb.append("Pembaruan tersedia: build ").append(u.code).append('\n')
        val rs = reports().filter { it.kind != "bug" }.take(4)
        if (rs.isNotEmpty()) {
            sb.append("\nLaporan terbaru di riwayat:\n")
            for (r in rs) sb.append(" - ").append(fmt(r.ts)).append(" · ").append(kindName(r.kind)).append(": ").append(r.title).append('\n')
        }
        if (logs) {
            sb.append("\nJejak terakhir aplikasi:\n").append(crumbText())
            sb.append("\n\nLogcat (akhir):\n").append(logcat(120))
        }
        val text = redact(sb.toString())
        save("bug", desc.trim().ifEmpty { "Laporan tanpa deskripsi" }.take(90), text, now)
        text
    }

    // ---------- bagikan / salin ----------
    fun copy(text: String) {
        try {
            val a = app ?: return
            (a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Laporan Dreaming Music", text))
            Ov.toast("Laporan disalin ✓ Tempel ke chat pengembang")
        } catch (e: Throwable) { Ov.toast("Tidak bisa menyalin") }
    }

    fun share(text: String) {
        try {
            val a = app ?: return
            val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Laporan Dreaming Music").putExtra(Intent.EXTRA_TEXT, text)
            val c = Intent.createChooser(i, "Bagikan laporan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            (Dm.act ?: a).startActivity(c)
        } catch (e: Throwable) { Ov.toast("Tidak ada aplikasi untuk berbagi") }
    }

    // ================= crash yang tertunda =================
    fun pending(): GuardRep? {
        if (app == null) return null
        val seen = sp().getLong("seen", 0L)
        return reports().firstOrNull { (it.kind == "crash" || it.kind == "native" || it.kind == "anr") && it.ts > seen }
    }

    fun markSeen() { try { sp().edit().putLong("seen", System.currentTimeMillis()).apply() } catch (e: Throwable) { } }

    /** Mencatat proses yang mati karena crash native / ANR / dibunuh saat di depan (Android 11+). */
    fun scanExits() {
        if (Build.VERSION.SDK_INT < 30) return
        val a = app ?: return
        try {
            val am = a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val last = sp().getLong("exit_ts", 0L)
            var maxTs = last
            val list = am.getHistoricalProcessExitReasons(a.packageName, 0, 8)
            for (x in list) {
                if (x.timestamp <= last) continue
                if (x.timestamp > maxTs) maxTs = x.timestamp
                val kind = when (x.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
                    ApplicationExitInfo.REASON_ANR -> "anr"
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "native"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "info"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> if (x.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "info" else ""
                    else -> ""
                }
                if (kind.isEmpty()) continue
                val sb = StringBuilder()
                sb.append(if (kind == "anr") "LAPORAN APLIKASI MACET (ANR) — " else if (kind == "native") "LAPORAN CRASH NATIVE — " else "INFO SISTEM — ").append(fmt(x.timestamp)).append('\n')
                sb.append(header()).append("Sebab (sistem Android): ").append(reasonName(x.reason)).append('\n')
                sb.append("Keterangan: ").append(x.description ?: "-").append("\nPentingnya proses: ").append(x.importance).append('\n')
                if (kind == "anr") {
                    try { x.traceInputStream?.bufferedReader()?.use { sb.append("\nJejak ANR:\n").append(it.readText().take(7000)) } } catch (e: Throwable) { }
                }
                val title = reasonName(x.reason) + (if (!x.description.isNullOrEmpty()) ": " + x.description!!.take(80) else "")
                save(kind, title, redact(sb.toString()), x.timestamp)
            }
            if (maxTs != last) sp().edit().putLong("exit_ts", maxTs).apply()
        } catch (e: Throwable) { }
    }

    private fun reasonName(r: Int): String = if (Build.VERSION.SDK_INT < 30) "?" else when (r) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Crash native"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Gagal inisialisasi"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Pemakaian sumber daya berlebih"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Dimatikan karena memori kurang"
        else -> "Kode $r"
    }

    // ================= pembaruan =================
    private fun loadUpd() {
        try {
            val s = sp().getString("upd_json", "") ?: ""
            if (s.isEmpty()) return
            val o = JSONObject(s)
            val u = GuardUpd(o.optInt("code"), o.optString("tag"), o.optString("name"), o.optString("notes"), o.optString("url"), o.optLong("size"))
            if (u.code > BuildConfig.VERSION_CODE && u.url.isNotEmpty()) { upd = u; updState = if (apkReady(u)) "siap" else "ada" }
            else sp().edit().remove("upd_json").apply()
        } catch (e: Throwable) { }
    }

    private fun apkFile(u: GuardUpd): File = File(app!!.cacheDir, "update/" + u.tag + ".apk")

    private fun apkReady(u: GuardUpd): Boolean = try { val f = apkFile(u); f.exists() && verifyApk(f, u) == null } catch (e: Throwable) { false }

    /** Tanpa [manual], hanya memeriksa bila terakhir lebih dari 6 jam lalu. */
    suspend fun checkUpdate(manual: Boolean = false) {
        if (app == null || fakeUpd || updState == "cek" || updState == "unduh") return
        if (!manual && System.currentTimeMillis() - sp().getLong("upd_at", 0L) < SIX_H) return
        val prev = updState
        updState = "cek"; updMsg = ""
        try {
            val arr = Net.arr("https://api.github.com/repos/$REPO/releases?per_page=20", 12000)
            var best: GuardUpd? = null
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (r.optBoolean("draft")) continue
                val m = Regex("^app-(\\d+)$").find(r.optString("tag_name")) ?: continue
                val code = m.groupValues[1].toIntOrNull() ?: continue
                val assets = r.optJSONArray("assets") ?: continue
                var url = ""; var size = 0L
                for (j in 0 until assets.length()) {
                    val x = assets.optJSONObject(j) ?: continue
                    if (x.optString("name").endsWith(".apk", true)) { url = x.optString("browser_download_url"); size = x.optLong("size"); break }
                }
                if (url.isEmpty()) continue
                val cur = best
                if (cur == null || code > cur.code) best = GuardUpd(code, r.optString("tag_name"), r.optString("name"), r.optString("body"), url, size)
            }
            sp().edit().putLong("upd_at", System.currentTimeMillis()).apply()
            val b = best
            if (b != null && b.code > BuildConfig.VERSION_CODE) {
                upd = b; updState = if (apkReady(b)) "siap" else "ada"
                sp().edit().putString("upd_json", JSONObject().put("code", b.code).put("tag", b.tag).put("name", b.name).put("notes", b.notes).put("url", b.url).put("size", b.size).toString()).apply()
            } else {
                upd = null; updState = "terbaru"
                sp().edit().remove("upd_json").apply()
            }
        } catch (e: CancellationException) { updState = prev; throw e }
        catch (e: Throwable) {
            updState = if (upd != null) prev.ifEmpty { "ada" } else "gagal"
            updMsg = if (e is NetErr && e.status == 403) "Batas pemeriksaan GitHub tercapai, coba lagi nanti" else "Tidak bisa memeriksa (${e.message ?: "jaringan"})"
        }
    }

    /** null = berkas sah; selain itu pesan kesalahannya. */
    private fun verifyApk(f: File, u: GuardUpd): String? {
        val a = app ?: return "Aplikasi belum siap"
        if (!f.exists() || f.length() < 1_000_000L) return "Berkas unduhan tidak lengkap"
        if (u.size > 0 && f.length() != u.size) return "Ukuran berkas tidak cocok"
        val pm = a.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val pi = try { pm.getPackageArchiveInfo(f.path, flags) } catch (e: Throwable) { null } ?: return "Berkas APK tidak bisa dibaca"
        if (pi.packageName != a.packageName) return "Paket APK bukan Dreaming Music"
        if (PackageInfoCompat.getLongVersionCode(pi) != u.code.toLong()) return "Versi di dalam APK tidak sesuai rilis"
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                val mine = pm.getPackageInfo(a.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
                val theirs = pi.signingInfo?.apkContentsSigners
                if (mine != null && theirs != null && mine.isNotEmpty() && theirs.isNotEmpty() &&
                    mine.map { it.toCharsString() }.toSet() != theirs.map { it.toCharsString() }.toSet()
                ) return "Tanda tangan APK berbeda dari aplikasi terpasang, pembaruan dibatalkan"
            } catch (e: Throwable) { }
        }
        return null
    }

    /** Unduh (bila perlu) lalu buka pemasang sistem. Pemasangan tetap perlu dikonfirmasi pengguna (aturan Android). */
    suspend fun downloadAndInstall() {
        val u = upd ?: return
        if (updState == "unduh" || app == null) return
        if (updState != "siap") {
            updState = "unduh"; updProg = 0f; updMsg = ""
            val err = try { withContext(Dispatchers.IO) { download(u) } } catch (e: CancellationException) { updState = "ada"; throw e }
            catch (e: Throwable) { e.message ?: "Unduhan gagal" }
            if (err != null) { updState = "ada"; updMsg = err; Ov.toast(err); return }
            updState = "siap"
        }
        install(u)
    }

    private suspend fun download(u: GuardUpd): String? {
        val f = apkFile(u)
        f.parentFile?.mkdirs()
        if (f.exists() && verifyApk(f, u) == null) return null
        val tmp = File(f.path + ".part")
        try { tmp.delete() } catch (e: Throwable) { }
        val c = URL(u.url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 25000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", Net.APP_UA)
            val code = c.responseCode
            if (code !in 200..299) return "Unduhan ditolak (HTTP $code)"
            val total = if (c.contentLengthLong > 0) c.contentLengthLong else u.size
            var done = 0L
            var lastUi = 0L
            c.inputStream.use { ins ->
                tmp.outputStream().use { outs ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = ins.read(buf)
                        if (n < 0) break
                        outs.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - lastUi > 120) { lastUi = now; updProg = (done.toFloat() / total).coerceIn(0f, 1f) }
                    }
                }
            }
            updProg = 1f
        } catch (e: CancellationException) { try { tmp.delete() } catch (x: Throwable) { }; throw e }
        catch (e: Throwable) { try { tmp.delete() } catch (x: Throwable) { }; return "Unduhan terputus. Periksa internet lalu coba lagi." }
        finally { try { c.disconnect() } catch (e: Throwable) { } }
        if (!tmp.renameTo(f)) return "Tidak bisa menyimpan berkas unduhan"
        val bad = verifyApk(f, u)
        if (bad != null) { try { f.delete() } catch (e: Throwable) { }; return bad }
        return null
    }

    fun install(u: GuardUpd) {
        val a = app ?: return
        try {
            val f = apkFile(u)
            val bad = verifyApk(f, u)
            if (bad != null) { Ov.toast(bad); updState = "ada"; return }
            val ctx: Context = Dm.act ?: a
            if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
                Ov.toast("Izinkan \"Pasang aplikasi tidak dikenal\" untuk Dreaming Music, lalu tekan Pasang lagi")
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            val uri = FileProvider.getUriForFile(a, a.packageName + ".fileprovider", f)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Throwable) {
            err("install", e)
            Ov.toast("Tidak bisa membuka pemasang: " + (e.message ?: "kesalahan"))
        }
    }

    // ================= kesehatan =================
    private fun loadHealth() {
        val f = File(File(app!!.filesDir, "guard"), "health.json")
        if (!f.exists()) return
        val o = JSONObject(f.readText())
        val arr = o.optJSONArray("items") ?: return
        val l = ArrayList<GuardItem>()
        for (i in 0 until arr.length()) {
            val x = arr.optJSONObject(i) ?: continue
            l.add(GuardItem(x.optString("id"), x.optString("name"), x.optInt("st"), x.optString("detail")))
        }
        items = l
        hAt = o.optLong("at", hAt)
    }

    private fun saveHealth(l: List<GuardItem>, at: Long) {
        try {
            val arr = JSONArray()
            for (i in l) arr.put(JSONObject().put("id", i.id).put("name", i.name).put("st", i.st).put("detail", i.detail))
            File(dir(), "health.json").writeText(JSONObject().put("at", at).put("items", arr).toString())
            sp().edit().putLong("h_at", at).apply()
        } catch (e: Throwable) { }
    }

    /** 0 = tidak terjangkau; selain itu kode HTTP (kode 4xx/5xx tetap berarti server terjangkau). */
    private suspend fun reach(url: String, ms: Int = 6000): Int =
        try { Net.text(url, ms); 200 } catch (e: NetErr) { e.status } catch (e: CancellationException) { throw e } catch (e: Throwable) { 0 }

    private fun jsonBad(root: File): List<String> {
        val bad = ArrayList<String>()
        val files = ArrayList<File>()
        try {
            root.listFiles()?.forEach { d ->
                if (d.isDirectory && d.name != "guard" && d.name != "no_backup") d.listFiles()?.forEach { f -> if (f.isFile && f.name.endsWith(".json")) files.add(f) }
                else if (d.isFile && d.name.endsWith(".json")) files.add(d)
            }
        } catch (e: Throwable) { }
        // folder akun: files/u/<akun>/*.json dan files/g/*.json
        try { File(root, "u").listFiles()?.forEach { d -> d.listFiles()?.forEach { f -> if (f.isFile && f.name.endsWith(".json")) files.add(f) } } } catch (e: Throwable) { }
        for (f in files.distinct().take(60)) {
            try {
                if (f.length() > 8_000_000L || f.length() == 0L) continue
                JSONTokener(f.readText()).nextValue()
            } catch (e: Throwable) { bad.add(f.name) }
        }
        return bad
    }

    /** Pemeriksaan penuh. Aman dipanggil dari proses latar (tidak memakai Dm). */
    suspend fun runHealth(withUpdate: Boolean = true): List<GuardItem> {
        val a = app ?: return emptyList()
        hBusy = true
        val out = ArrayList<GuardItem>()
        try {
            // 1) penyimpanan
            try {
                val mb = StatFs(a.filesDir.path).availableBytes shr 20
                out.add(
                    if (mb < 100) GuardItem("disk", "Penyimpanan", 2, "Sisa ruang hanya $mb MB. Kosongkan ruang agar unduhan & cache tidak gagal.")
                    else if (mb < 400) GuardItem("disk", "Penyimpanan", 1, "Sisa ruang $mb MB (mulai sempit).")
                    else GuardItem("disk", "Penyimpanan", 0, "Sisa ruang ${if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "$mb MB"}.")
                )
            } catch (e: Throwable) { }
            // 2) jaringan (paralel)
            val urls = listOf(
                "https://api.github.com/zen", "https://api.deezer.com/search?q=a&limit=1", "https://itunes.apple.com/search?term=a&limit=1",
                "https://firestore.googleapis.com/", "https://generativelanguage.googleapis.com/"
            )
            val rs = coroutineScope { urls.map { u -> async { reach(u) } }.map { it.await() } }
            val gh = rs[0]; val dz = rs[1]; val it2 = rs[2]; val fs = rs[3]; val gm = rs[4]
            val anyNet = rs.any { it > 0 }
            if (!anyNet) {
                out.add(GuardItem("net", "Internet", 2, "Tidak ada koneksi ke layanan mana pun. Cek Wi-Fi/data seluler."))
            } else {
                out.add(GuardItem("net", "Internet", 0, "Tersambung."))
                val dOk = dz in 200..299; val iOk = it2 in 200..299
                out.add(
                    if (dOk && iOk) GuardItem("music", "Sumber musik", 0, "Deezer dan iTunes dapat dijangkau.")
                    else if (dOk || iOk) GuardItem("music", "Sumber musik", 1, (if (dOk) "iTunes" else "Deezer") + " tidak terjangkau (aplikasi memakai sumber lain).")
                    else GuardItem("music", "Sumber musik", 2, "Deezer dan iTunes tidak terjangkau. Pencarian online mungkin gagal.")
                )
                out.add(if (fs > 0) GuardItem("cloud", "Akun & cloud", 0, "Server akun dapat dijangkau.") else GuardItem("cloud", "Akun & cloud", 1, "Server akun tidak terjangkau, sinkron ditunda."))
                out.add(if (gm > 0) GuardItem("gemini", "Chat AI (Gemini)", 0, "Layanan Gemini dapat dijangkau.") else GuardItem("gemini", "Chat AI (Gemini)", 1, "Gemini tidak terjangkau dari jaringan ini."))
                if (gh <= 0) out.add(GuardItem("gh", "Server pembaruan", 1, "GitHub tidak terjangkau, pembaruan tidak bisa diperiksa."))
            }
            // 3) pembaruan
            if (withUpdate && anyNet && gh > 0) {
                try { checkUpdate(true) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
                val u = upd
                out.add(
                    if (u != null) GuardItem("upd", "Pembaruan", 1, "Build ${u.code} tersedia (kamu memakai build ${BuildConfig.VERSION_CODE}).")
                    else if (updState == "terbaru") GuardItem("upd", "Pembaruan", 0, "Kamu memakai versi terbaru (build ${BuildConfig.VERSION_CODE}).")
                    else GuardItem("upd", "Pembaruan", 1, updMsg.ifEmpty { "Belum bisa memeriksa." })
                )
            }
            // 4) data
            try {
                val bad = withContext(Dispatchers.IO) { jsonBad(a.filesDir) }
                out.add(if (bad.isEmpty()) GuardItem("data", "Data aplikasi", 0, "Berkas pengaturan & pustaka terbaca normal.") else GuardItem("data", "Data aplikasi", 2, "Berkas rusak: " + bad.take(4).joinToString(", ") + ". Coba keluar & masuk akun lagi agar dipulihkan dari cloud."))
            } catch (e: Throwable) { }
            // 5) stabilitas 24 jam
            try {
                val since = System.currentTimeMillis() - 24 * 3600_000L
                val rr = withContext(Dispatchers.IO) { reports() }.filter { it.ts > since }
                val hard = rr.count { it.kind == "crash" || it.kind == "native" || it.kind == "anr" }
                val soft = rr.count { it.kind == "err" }
                out.add(
                    if (hard >= 3) GuardItem("stab", "Stabilitas (24 jam)", 2, "$hard kali tertutup mendadak. Bagikan laporannya lewat Riwayat laporan.")
                    else if (hard > 0) GuardItem("stab", "Stabilitas (24 jam)", 1, "$hard kali tertutup mendadak, $soft galat kecil.")
                    else if (soft > 0) GuardItem("stab", "Stabilitas (24 jam)", 1, "Tidak ada crash, $soft galat kecil tercatat.")
                    else GuardItem("stab", "Stabilitas (24 jam)", 0, "Tidak ada crash atau galat tercatat.")
                )
            } catch (e: Throwable) { }
            // 6) izin & perangkat
            try {
                val nm = androidx.core.app.NotificationManagerCompat.from(a)
                out.add(if (nm.areNotificationsEnabled()) GuardItem("notif", "Notifikasi", 0, "Kontrol pemutar di bilah notifikasi aktif.") else GuardItem("notif", "Notifikasi", 1, "Notifikasi dimatikan. Kontrol pemutar & pengingat streak tidak tampil."))
            } catch (e: Throwable) { }
            try {
                val has = a.assets.list("")?.contains("seg.onnx") == true
                out.add(if (has) GuardItem("seg", "Model efek kedalaman", 0, "Model pemisah orang ikut di aplikasi.") else GuardItem("seg", "Model efek kedalaman", 1, "Model pemisah orang tidak ada di APK ini, efek kedalaman memakai cadangan."))
            } catch (e: Throwable) { }
            try {
                val am = a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
                val gb = (mi.totalMem shr 20) / 1024.0
                out.add(
                    if (am.isLowRamDevice || gb < 3.0) GuardItem("ram", "Memori perangkat", 1, "RAM %.1f GB: efek berat (kedalaman, Gerak 3D) bisa terasa lambat.".format(gb))
                    else GuardItem("ram", "Memori perangkat", 0, "RAM %.1f GB.".format(gb))
                )
            } catch (e: Throwable) { }
        } finally {
            val now = System.currentTimeMillis()
            if (out.isNotEmpty()) { items = out; hAt = now; saveHealth(out, now) }
            hBusy = false
        }
        return out
    }

    // ================= latar belakang =================
    fun setBg(on: Boolean) {
        bgOn = on
        try { sp().edit().putBoolean("bg", on).apply() } catch (e: Throwable) { }
        app?.let { schedule(it) }
    }

    fun saveAutoUpd(on: Boolean) {
        autoUpd = on
        try { sp().edit().putBoolean("autoupd", on).apply() } catch (e: Throwable) { }
    }

    /** Pasang pemeriksaan berkala (JobScheduler, ±6 jam, bertahan setelah reboot). Aman dipanggil berulang. */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!bgOn) { js.cancel(JOB_ID); return }
            if (js.allPendingJobs.any { it.id == JOB_ID }) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, GuardJob::class.java))
                .setPeriodic(SIX_H)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            js.schedule(info)
        } catch (e: Throwable) { }
    }

    /** Dipanggil dari JobService (proses bisa saja baru dan Dm belum dimuat). */
    fun background(ctx: Context) {
        val a = ctx.applicationContext as Application
        init(a)
        runBlocking(Dispatchers.IO) {
            scanExits()
            val its = runHealth(true)
            notifyIfNeeded(a, its)
        }
    }

    private fun notifyIfNeeded(ctx: Context, its: List<GuardItem>) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val u = upd
            var title = ""; var text = ""
            if (u != null && sp().getInt("notified_upd", 0) < u.code) {
                title = "Pembaruan Dreaming Music tersedia"
                text = "Build ${u.code} siap dipasang. Ketuk untuk membuka Penjaga."
                sp().edit().putInt("notified_upd", u.code).apply()
            } else {
                val bad = its.filter { it.st == 2 && it.id in setOf("disk", "data", "stab") }
                val sig = bad.joinToString(",") { it.id }
                if (bad.isNotEmpty() && sp().getString("notified_sig", "") != sig) {
                    title = "Penjaga menemukan masalah"
                    text = bad.joinToString("; ") { it.name + ": " + it.detail }.take(180)
                    sp().edit().putString("notified_sig", sig).apply()
                } else if (bad.isEmpty()) sp().edit().putString("notified_sig", "").apply()
            }
            if (title.isEmpty()) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Penjaga aplikasi", NotificationManager.IMPORTANCE_LOW).also { it.description = "Pembaruan dan masalah yang ditemukan Penjaga" })
            val open = PendingIntent.getActivity(
                ctx, 4411, Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).putExtra("guard", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            nm.notify(NID, NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_LOW).build())
        } catch (e: Throwable) { }
    }

    // ================= saat aplikasi dibuka =================
    /** Dipanggil sekali setelah masuk akun: catat kematian proses, tampilkan crash tertunda, cek pembaruan. */
    suspend fun onLaunch() {
        if (app == null) return
        withContext(Dispatchers.IO) { scanExits() }
        if (autoUpd) try { checkUpdate(false) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (promptOk && KnSh.content == null) {
            val p = pending()
            if (p != null) { markSeen(); guardCrashSheet(p) }
        }
    }

    // ================= analisis AI (opsional, memakai kunci Gemini pengguna) =================
    suspend fun askAi(text: String): String {
        if (Dm.sess.isNotEmpty() && Ai.key.isEmpty()) { try { Ai.load() } catch (e: Throwable) { } }
        val key = Ai.key
        if (key.isEmpty()) throw Exception("Isi API key Gemini dulu di chat AI (⚙ Pengaturan AI) agar Penjaga AI bisa menganalisis.")
        val sys = "Kamu adalah Penjaga, asisten teknis aplikasi musik Android \"Dreaming Music\" (Kotlin + Jetpack Compose). " +
            "Kamu menerima laporan crash, laporan bug, atau hasil pemeriksaan kesehatan. Jawab dalam bahasa Indonesia yang sederhana dan ringkas, dengan tiga bagian: " +
            "1) \"Yang tampaknya terjadi\" (1-3 kalimat), 2) \"Yang bisa kamu coba sekarang\" (maksimal 4 langkah singkat untuk pengguna biasa, hanya yang masuk akal untuk gejalanya), " +
            "3) \"Catatan untuk pengembang\" (nama kelas/berkas/baris penting dari stacktrace bila ada). " +
            "Jangan mengarang penyebab: bila data kurang, katakan apa yang kurang. Kamu tidak bisa mengubah kode aplikasi sendiri; perbaikan datang lewat pembaruan."
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", redact(text).take(9000))))))
        return Ai.req(body, key, Ai.model)
    }

    /** Ringkasan untuk analisis AI bila tidak ada laporan khusus: info perangkat + hasil pemeriksaan + laporan terakhir. */
    fun summaryForAi(): String {
        val sb = StringBuilder(header())
        if (items.isNotEmpty()) {
            sb.append("\nHasil pemeriksaan kesehatan:\n")
            for (i in items) sb.append(if (i.st == 0) " baik " else if (i.st == 1) " cek " else " MASALAH ").append(i.name).append(": ").append(i.detail).append('\n')
        }
        val r = reports().firstOrNull { it.kind != "bug" }
        if (r != null) sb.append("\nLaporan terakhir (").append(kindName(r.kind)).append(", ").append(fmt(r.ts)).append("):\n").append(readReport(r).take(5000))
        return sb.toString()
    }

    // ================= uji (hanya build uji) =================
    fun testReport(kind: String, title: String, ts: Long) { save(kind, title, "LAPORAN UJI\n" + header() + "\nStacktrace:\njava.lang.IllegalStateException: uji\n\tat com.dreaming.music.Uji.jalan(Uji.kt:1)", ts) }

    fun testCrash() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ throw IllegalStateException("Uji crash Penjaga (disengaja)") }, 2500)
    }
}

/** Pemeriksaan kesehatan berkala di latar belakang. */
class GuardJob : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean {
        Thread {
            try { Guard.background(applicationContext) } catch (e: Throwable) { }
            try { jobFinished(p, false) } catch (e: Throwable) { }
        }.start()
        return true
    }

    override fun onStopJob(p: JobParameters?): Boolean = false
}
