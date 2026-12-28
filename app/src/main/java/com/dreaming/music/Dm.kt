package com.dreaming.music

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

class Todo(val t: String, val d: Boolean)

/** Keadaan global aplikasi (setara variabel S, PF, TD, sess pada versi web). */
object Dm {
    lateinit var app: Application
    private lateinit var sp: SharedPreferences
    var ready by mutableStateOf(false)

    // ---------- halaman ----------
    private var pageV by mutableStateOf("home")
    /** Naik setiap go(page) dipanggil (juga saat ketuk tab yang sama) -> animasi masuk halaman diulang seperti di web. */
    var pageKick by mutableIntStateOf(0)
    var page: String
        get() = pageV
        set(v) { pageV = v; pageKick++ }
    var splash by mutableStateOf(true)
    var testScroll by mutableIntStateOf(0)
    var cal by mutableStateOf(false)
    var calMode by mutableStateOf(0)
    var testSheetScroll = 0
    var rootW = 0f
    var rootH = 0f

    // ---------- pengaturan (S) ----------
    var name by mutableStateOf("kaoruko waguri")
    var hue by mutableIntStateOf(215)
    var dark by mutableStateOf(true)
    var ttl by mutableStateOf("")
    var charFile by mutableStateOf("")
    var charBmp by mutableStateOf<ImageBitmap?>(null)
    var hasBg by mutableStateOf(false)
    var bgBmp by mutableStateOf<ImageBitmap?>(null)
    var bgBlur by mutableStateOf<ImageBitmap?>(null)
    var bgDim by mutableIntStateOf(15)
    var glass by mutableStateOf(true)
    var glassBlur by mutableIntStateOf(14)
    var glassAlpha by mutableIntStateOf(-1)
    var hideChar by mutableStateOf(false)
    /** panel besar di halaman utama: 0 = galeri gambar, 1 = musik (hits pop Indonesia, statistik, streak) */
    var heroMode by mutableIntStateOf(0)
    /** panel tambahan (streak, teman, beranda musik, statistik) di ruang kosong saat karakter disembunyikan */
    var homePanels by mutableStateOf(true)
    /** Tampilan pemutar: 0 Tegak, 1 Klasik, 2 Kartu Kaca */
    var npLayout by mutableIntStateOf(0)
    /** Latar pemutar: 0 Kabut sampul, 1 Warna polos */
    var npBg by mutableIntStateOf(0)
    /** Kata di sampul: 0 Mati, 1 Baris sekarang, 2 Dengan baris berikut */
    var npLyCover by mutableIntStateOf(0)
    /** Latar kartu (Kartu Kaca): 0 Sampul, 1 Foto sendiri */
    var npCardBg by mutableIntStateOf(0)
    var npDepth by mutableStateOf(true)
    var np3d by mutableStateOf(true)
    var heroText by mutableStateOf("let’s\nbe\nfriends")
    var heroPill by mutableStateOf("onii-chan")
    /** Activity utama (untuk Login Google / Credential Manager) */
    var act: androidx.activity.ComponentActivity? = null
    /** Outline putih teks besar di halaman utama: tampil/sembunyi + tebal (0 tipis, 1 sedang = bawaan web, 2 tebal). */
    var heroOutline by mutableStateOf(true)
    var heroOutW by mutableIntStateOf(1)

    // ---------- profil (PF) ----------
    var pfBd by mutableStateOf("2011-06-29")
    var pfPer by mutableStateOf("Kind, Ambivert, Thinker")
    var pfRole by mutableStateOf("Daydreamer")
    var pfBio by mutableStateOf("just a girl who likes sweet things and cake.")
    var pfAb by mutableStateOf("i daydream a lot and believe in small beautiful moments.")
    var pfHb by mutableStateOf("Anime, Music, Manga, Sweets, Rainy Days, Cats")

    // ---------- to-do ----------
    val todos = mutableStateListOf<Todo>()

    // ---------- akun ----------
    var sess by mutableStateOf("")

    // ---------- gambar bawaan & kustom ----------
    lateinit var defChar: ImageBitmap
    lateinit var defMedia: List<ImageBitmap>
    lateinit var defBanners: List<ImageBitmap>
    lateinit var defAvatar: ImageBitmap
    var customBanners by mutableStateOf<List<ImageBitmap>?>(null)
    var customAvatar by mutableStateOf<ImageBitmap?>(null)
    var customMedia by mutableStateOf<List<ImageBitmap?>>(listOf(null, null, null))

    val banners: List<ImageBitmap> get() = customBanners?.takeIf { it.isNotEmpty() } ?: defBanners
    val avatar: ImageBitmap get() = customAvatar ?: defAvatar
    val media: List<ImageBitmap> get() = (0 until 3).map { customMedia.getOrNull(it) ?: defMedia[it] }

    private var inited = false

    fun init(a: Application) {
        if (inited) return
        inited = true
        app = a
        sp = a.getSharedPreferences("dm", Context.MODE_PRIVATE)
        defChar = Imgs.decodeRes(a, R.drawable.d0)
        defMedia = listOf(Imgs.decodeRes(a, R.drawable.d1), Imgs.decodeRes(a, R.drawable.d2), Imgs.decodeRes(a, R.drawable.d3))
        defBanners = listOf(Imgs.decodeRes(a, R.drawable.d4), Imgs.decodeRes(a, R.drawable.d5), Imgs.decodeRes(a, R.drawable.d6))
        defAvatar = Imgs.decodeRes(a, R.drawable.d7)
        loadSettings()
        loadProfile()
        sess = sp.getString("sess", "") ?: ""
        ready = true
        // dekode foto/banner/background kustom (besar) dikerjakan di thread latar: sebelumnya menahan frame pertama beberapa ratus ms.
        // Layar sambutan (splash) menutupi jeda singkat ini; UI memakai gambar bawaan sampai hasilnya siap.
        Thread({
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) } catch (e: Throwable) { }
            try { if (sess.isNotEmpty()) loadUserImgs() } catch (e: Throwable) { Guard.err("loadUserImgs", e) }
            try { loadBg() } catch (e: Throwable) { Guard.err("loadBg", e) }
        }, "dm-img").start()
    }

    // ---------- penyimpanan sederhana ----------
    fun str(k: String, d: String = ""): String = sp.getString(k, d) ?: d
    fun putStr(k: String, v: String) { sp.edit().putString(k, v).apply() }
    fun userDir(): File = File(app.filesDir, "u/" + (if (sess.isEmpty()) "_" else sess)).also { it.mkdirs() }
    val globalDir: File get() = File(app.filesDir, "g").also { it.mkdirs() }

    // ---------- pengaturan ----------
    fun saveSettings() {
        val o = JSONObject()
        o.put("name", name); o.put("h", hue); o.put("dk", if (dark) 1 else 0)
        o.put("ttl", ttl); o.put("img", charFile)
        o.put("bg", if (hasBg) 1 else 0); o.put("bgd", bgDim)
        o.put("gl", if (glass) 1 else 0); o.put("glb", glassBlur)
        if (glassAlpha >= 0) o.put("gla", glassAlpha)
        o.put("hc", if (hideChar) 1 else 0)
        o.put("hm", heroMode); o.put("hpn", if (homePanels) 1 else 0)
        o.put("npl", npLayout); o.put("npb", npBg); o.put("npc", npLyCover); o.put("npcb", npCardBg); o.put("npd", if (npDepth) 1 else 0); o.put("np3", if (np3d) 1 else 0)
        o.put("ht", heroText); o.put("hp", heroPill)
        o.put("ho", if (heroOutline) 1 else 0); o.put("how", heroOutW)
        putStr("set", o.toString())
    }

    private fun loadSettings() {
        try {
            val o = JSONObject(str("set", "{}"))
            name = o.optString("name", name).ifEmpty { "kaoruko waguri" }
            hue = o.optInt("h", 215)
            dark = o.optInt("dk", 1) != 0
            ttl = o.optString("ttl", "")
            charFile = o.optString("img", "")
            bgDim = o.optInt("bgd", 15)
            glass = o.optInt("gl", 1) != 0
            glassBlur = o.optInt("glb", 14)
            glassAlpha = if (o.has("gla")) o.optInt("gla", -1) else -1
            hideChar = o.optInt("hc", 0) != 0
            heroMode = o.optInt("hm", 0).coerceIn(0, 1); homePanels = o.optInt("hpn", 1) != 0
            npLayout = o.optInt("npl", 0).coerceIn(0, 2); npBg = o.optInt("npb", 0).coerceIn(0, 1); npLyCover = o.optInt("npc", 0).coerceIn(0, 2)
            npCardBg = o.optInt("npcb", 0).coerceIn(0, 1); npDepth = o.optInt("npd", 1) != 0; np3d = o.optInt("np3", 1) != 0
            if (o.has("ht")) heroText = o.optString("ht")
            if (o.has("hp")) heroPill = o.optString("hp")
            heroOutline = o.optInt("ho", 1) != 0
            heroOutW = o.optInt("how", 1).coerceIn(0, 2)
            hasBg = o.optInt("bg", 0) != 0
            if (charFile.isNotEmpty()) charBmp = Imgs.decodeFile(File(globalDir, charFile), 1400)
        } catch (e: Throwable) {
        }
    }

    fun saveProfile() {
        val o = JSONObject()
        o.put("bd", pfBd); o.put("per", pfPer); o.put("role", pfRole)
        o.put("bio", pfBio); o.put("ab", pfAb); o.put("hb", pfHb)
        putStr("pf", o.toString())
    }

    private fun loadProfile() {
        try {
            val o = JSONObject(str("pf", "{}"))
            pfBd = o.optString("bd", pfBd)
            pfPer = o.optString("per", pfPer)
            pfRole = o.optString("role", pfRole)
            pfBio = o.optString("bio", pfBio)
            pfAb = o.optString("ab", pfAb)
            pfHb = o.optString("hb", pfHb)
        } catch (e: Throwable) {
        }
        todos.clear()
        try {
            if (sp.contains("td")) {
                val a = JSONArray(str("td", "[]"))
                for (i in 0 until a.length()) {
                    val x = a.getJSONObject(i)
                    todos.add(Todo(x.optString("t"), x.optInt("d", 0) != 0))
                }
            } else todos.add(Todo("Dengarkan playlist baru ♪", false))
        } catch (e: Throwable) {
        }
    }

    fun saveTodos() {
        val a = JSONArray()
        for (t in todos) a.put(JSONObject().put("t", t.t).put("d", if (t.d) 1 else 0))
        putStr("td", a.toString())
    }

    // ---------- akun ----------
    fun users(): JSONObject = try { JSONObject(str("users", "{}")) } catch (e: Throwable) { JSONObject() }

    fun hash(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("kw:$s").toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    fun setSession(u: String) {
        sess = u
        putStr("sess", u)
        loadUserImgs()
    }

    // ---------- gambar kustom per akun ----------
    fun saveUserImgs(csFiles: List<String>?, avFile: String?, mdFiles: List<String?>) {
        val o = JSONObject()
        if (csFiles != null) o.put("cs", JSONArray(csFiles))
        if (avFile != null) o.put("av", avFile)
        o.put("md", JSONArray(mdFiles.map { it ?: "" }))
        File(userDir(), "img.json").writeText(o.toString())
    }

    var csFiles: List<String>? = null
    var avFile: String? = null
    var mdFiles: MutableList<String?> = mutableListOf(null, null, null)

    fun loadUserImgs() {
        csFiles = null; avFile = null; mdFiles = mutableListOf(null, null, null)
        customBanners = null; customAvatar = null; customMedia = listOf(null, null, null)
        try {
            val f = File(userDir(), "img.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                if (o.has("cs")) {
                    val a = o.getJSONArray("cs")
                    csFiles = (0 until a.length()).map { a.getString(it) }
                }
                if (o.has("av")) avFile = o.getString("av")
                val m = o.optJSONArray("md")
                if (m != null) for (i in 0 until minOf(3, m.length())) mdFiles[i] = m.getString(i).ifEmpty { null }
            }
        } catch (e: Throwable) {
        }
        refreshUserImgs()
        Prof.load()
    }

    fun refreshUserImgs() {
        val d = userDir()
        customBanners = csFiles?.mapNotNull { tok -> if (tok.startsWith("@")) defBanners.getOrNull(tok.substring(1).toIntOrNull() ?: 0) else Imgs.decodeFile(File(d, tok), 1600) }
        customAvatar = avFile?.let { Imgs.decodeFile(File(d, it), 800) }
        customMedia = (0 until 3).map { i -> mdFiles[i]?.let { Imgs.decodeFile(File(d, it), 1200) } }
    }

    // ---------- background kustom ----------
    fun loadBg() {
        if (!hasBg) { bgBmp = null; bgBlur = null; return }
        val b = Imgs.decodeFile(File(globalDir, "bg.jpg"), 1600)
        if (b == null) { hasBg = false; bgBmp = null; bgBlur = null; return }
        bgBmp = b
        rebuildBgBlur()
    }

    /** Versi blur background (disimpan kecil) untuk panel kaca. */
    fun rebuildBgBlur() {
        val b = bgBmp ?: run { bgBlur = null; return }
        try {
            val ab = b.asAndroidBitmap()
            val w = 270
            val h = maxOf(1, (ab.height * (w.toFloat() / ab.width)).toInt())
            val small = android.graphics.Bitmap.createScaledBitmap(ab, w, h, true)
            val r = (glassBlur * 0.55f).toInt().coerceIn(1, 30)
            bgBlur = Imgs.blurred(small, r).asImageBitmap()
        } catch (e: Throwable) {
            bgBlur = null
        }
    }

    fun setBgFromUri(u: Uri): Boolean {
        val src = Imgs.decodeUri(app, u, 2400) ?: return false
        val s = Imgs.scaleMax(src, 1600)
        Imgs.saveJpeg(s, File(globalDir, "bg.jpg"), 86)
        hasBg = true
        loadBg()
        saveSettings()
        return true
    }

    fun clearBg() {
        File(globalDir, "bg.jpg").delete()
        hasBg = false; bgBmp = null; bgBlur = null
        saveSettings()
    }

    // ---------- gambar karakter ----------
    fun setCharFromUri(u: Uri): Boolean {
        val src = Imgs.decodeUri(app, u, 2400) ?: return false
        val b = Imgs.scaleMax(src, 1200)
        val nm = if (b.hasAlpha()) "char.png" else "char.jpg"
        File(globalDir, "char.png").delete(); File(globalDir, "char.jpg").delete()
        if (b.hasAlpha()) Imgs.savePng(b, File(globalDir, nm)) else Imgs.saveJpeg(b, File(globalDir, nm), 88)
        charFile = nm
        charBmp = Imgs.decodeFile(File(globalDir, nm), 1400)
        saveSettings()
        return true
    }

    fun resetChar() {
        File(globalDir, "char.png").delete(); File(globalDir, "char.jpg").delete()
        charFile = ""; charBmp = null
        saveSettings()
    }

    val charImage: ImageBitmap get() = charBmp ?: defChar
    val charIsCustom: Boolean get() = charBmp != null

    /** Bagian crop+simpan gambar untuk halaman "Kelola gambar". */
    fun saveCropped(u: Uri, rw: Float, rh: Float, maxW: Int, foc: Float, name: String): String? {
        val src = Imgs.decodeUri(app, u, 2400) ?: return null
        val c = Imgs.crop(src, rw, rh, maxW, foc)
        Imgs.saveJpeg(c, File(userDir(), name), 90)
        return name
    }

    fun glassAlphaF(): Float = (if (glassAlpha >= 0) glassAlpha else if (dark) 42 else 58).coerceIn(5, 92) / 100f
}
