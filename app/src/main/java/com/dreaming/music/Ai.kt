package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale

class AiMsg(var r: String, var t: String = "") {
    var g = false
    var im = ""
    var iw = 0
    var ih = 0
    var ed = false
    var vs: MutableList<String>? = null
    var vi = -1

    fun json(): JSONObject {
        val o = JSONObject().put("r", r).put("t", t)
        if (g) o.put("g", 1)
        if (im.isNotEmpty()) o.put("im", im).put("iw", iw).put("ih", ih)
        if (ed) o.put("ed", 1)
        val v = vs
        if (v != null) { o.put("vs", JSONArray(v)); o.put("vi", vi) }
        return o
    }

    companion object {
        fun of(o: JSONObject): AiMsg {
            val m = AiMsg(o.optString("r", "m"), o.optString("t", ""))
            m.g = o.optInt("g", 0) == 1
            m.im = o.optString("im", ""); m.iw = o.optInt("iw", 0); m.ih = o.optInt("ih", 0)
            m.ed = o.optInt("ed", 0) == 1
            val a = o.optJSONArray("vs")
            if (a != null) { m.vs = (0 until a.length()).map { a.optString(it) }.toMutableList(); m.vi = o.optInt("vi", -1) }
            return m
        }
        fun list(a: JSONArray?): MutableList<AiMsg> {
            val l = ArrayList<AiMsg>()
            if (a != null) for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; l.add(of(o)) }
            return l
        }
        fun arr(l: List<AiMsg>): JSONArray { val a = JSONArray(); for (m in l) a.put(m.json()); return a }
    }
}

class AiArch(val t: Long, val n: String, val msgs: MutableList<AiMsg>)

class AiChar(
    val id: String, val name: String, val persona: String, val g: String, val av: String, val adult: Boolean,
    val arch: MutableList<AiArch>, val msgs: MutableList<AiMsg>
)

class AiPend(val id: String, val w: Int, val h: Int)

/** Chat AI (Gemini): satu karakter aktif di Ai.*, karakter lain di Ai.chars. */
object Ai {
    var open by mutableStateOf(false)
    var tab by mutableStateOf("msg")
    var q by mutableStateOf("")
    var ver by mutableIntStateOf(0)
    var scroll by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var rg by mutableStateOf(false)
    var err by mutableStateOf("")
    var pend by mutableStateOf<AiPend?>(null)

    var key by mutableStateOf("")
    var model by mutableStateOf("gemini-3.6-flash")
    var name by mutableStateOf("Mochi")
    var user by mutableStateOf("")
    var persona = AIP[0].p
    var g = AIP[0].g
    var av by mutableStateOf("")
    var adult by mutableStateOf(false)
    var arch = ArrayList<AiArch>()
    var msgs = ArrayList<AiMsg>()
    var chars = ArrayList<AiChar>()
    var cid = ""
    private var loadedFor = ""
    /** waktu ubah terakhir data chat (ms); dipakai sinkron cloud: yang lebih baru menang */
    var ts = 0L

    fun newId(): String = System.currentTimeMillis().toString(36) + Integer.toString((Math.random() * 1679616).toInt(), 36).padStart(4, '0')
    fun bump() { ver++ }
    fun toBottom() { scroll++ }

    fun imgDir(): File = File(Dm.userDir(), "aim").also { it.mkdirs() }
    fun imgFile(id: String): File = File(imgDir(), id.filter { it.isLetterOrDigit() || it == '_' } + ".jpg")
    fun imgPath(id: String): String = if (id.isEmpty()) "" else "f:" + imgFile(id).absolutePath
    fun delImgs(ids: List<String>) { for (i in ids) if (i.isNotEmpty()) try { imgFile(i).delete() } catch (e: Throwable) { } }
    fun saveImg(id: String, b: Bitmap) { Imgs.saveJpeg(b, imgFile(id), 82) }
    fun imgB64(id: String): String? = try { val f = imgFile(id); if (f.exists()) Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) else null } catch (e: Throwable) { null }

    fun gr(): String = gr(g, name, user)
    private fun gr(gg: String, n: String, u: String): String = (gg.ifEmpty { "Halo! Aku {n}." }).replace("{n}", n).replace("{u}", u.ifEmpty { Dm.sess.ifEmpty { "kamu" } })

    fun idsOf(msgs: List<AiMsg>, arch: List<AiArch>): List<String> = (msgs + arch.flatMap { it.msgs }).filter { it.im.isNotEmpty() }.map { it.im }

    fun reset() { loadedFor = ""; open = false; pend = null; busy = false; ts = 0L; AiSync.stop() }

    fun load() {
        val k = Dm.sess
        if (loadedFor == k && k.isNotEmpty()) return
        loadedFor = k
        busy = false; rg = false; err = ""; pend = null
        var o = JSONObject()
        var lm = 0L
        try { val f = File(Dm.userDir(), "ai.json"); if (f.exists()) { o = JSONObject(f.readText()); lm = f.lastModified() } } catch (e: Throwable) { }
        ts = o.optLong("ts", 0L)
        // data lama (sebelum ada penanda waktu) yang sudah berisi percakapan/kunci: pakai waktu berkas agar ikut tersinkron
        if (ts == 0L && lm > 0L && (o.optString("key").isNotEmpty() || (o.optJSONArray("msgs")?.length() ?: 0) > 1 || (o.optJSONArray("chars")?.length() ?: 0) > 0)) ts = lm
        applyJson(o)
    }

    /** Pasang data chat dari JSON (berkas lokal atau hasil unduhan cloud). */
    private fun applyJson(o: JSONObject) {
        key = o.optString("key", ""); model = o.optString("model", "gemini-3.6-flash").ifEmpty { "gemini-3.6-flash" }
        name = o.optString("name", "Mochi").ifEmpty { "Mochi" }; user = o.optString("user", "")
        persona = o.optString("persona", AIP[0].p); g = o.optString("g", AIP[0].g)
        av = o.optString("av", ""); adult = o.optBoolean("adult", false)
        arch = ArrayList(archOf(o.optJSONArray("arch")))
        msgs = ArrayList(AiMsg.list(o.optJSONArray("msgs")))
        chars = ArrayList()
        val ca = o.optJSONArray("chars")
        if (ca != null) for (i in 0 until ca.length()) {
            val c = ca.optJSONObject(i) ?: continue
            chars.add(AiChar(c.optString("id", newId()), c.optString("name", "Mochi"), c.optString("persona", ""), c.optString("g", ""), c.optString("av", ""), c.optBoolean("adult", false), ArrayList(archOf(c.optJSONArray("arch"))), ArrayList(AiMsg.list(c.optJSONArray("msgs")))))
        }
        cid = o.optString("cid", "").ifEmpty { newId() }
        if (msgs.isEmpty()) msgs.add(AiMsg("m", gr()).also { it.g = true })
        bump()
    }

    /** Pasang data dari cloud (perangkat lain lebih baru): simpan ke berkas lokal tanpa mengubah penanda waktu. */
    fun adopt(o: JSONObject) {
        if (loadedFor.isEmpty()) return
        ts = o.optLong("ts", 0L)
        applyJson(o)
        save(touch = false)
    }

    /** Seluruh data chat sebagai JSON (dipakai berkas lokal dan sinkron cloud). */
    fun snapshot(): JSONObject {
        val o = JSONObject().put("key", key).put("model", model).put("name", name).put("user", user).put("persona", persona).put("g", g)
            .put("av", av).put("adult", adult).put("arch", archJ(arch)).put("msgs", AiMsg.arr(msgs)).put("cid", cid).put("ts", ts)
        val ca = JSONArray()
        for (c in chars) ca.put(JSONObject().put("id", c.id).put("name", c.name).put("persona", c.persona).put("g", c.g).put("av", c.av).put("adult", c.adult).put("arch", archJ(c.arch)).put("msgs", AiMsg.arr(c.msgs)))
        o.put("chars", ca)
        return o
    }

    private fun archOf(a: JSONArray?): List<AiArch> {
        val l = ArrayList<AiArch>()
        if (a != null) for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; l.add(AiArch(o.optLong("t"), o.optString("n"), AiMsg.list(o.optJSONArray("msgs")).toMutableList())) }
        return l
    }
    private fun archJ(l: List<AiArch>): JSONArray { val a = JSONArray(); for (x in l) a.put(JSONObject().put("t", x.t).put("n", x.n).put("msgs", AiMsg.arr(x.msgs))); return a }

    fun save(touch: Boolean = true) {
        if (loadedFor.isEmpty()) return
        if (msgs.size > 300) msgs = ArrayList(msgs.takeLast(300))
        if (touch) ts = System.currentTimeMillis()
        try {
            val o = snapshot()
            val f = File(Dm.userDir(), "ai.json"); val tmp = File(Dm.userDir(), "ai.json.tmp")
            tmp.writeText(o.toString()); if (!tmp.renameTo(f)) { f.writeText(o.toString()); tmp.delete() }
        } catch (e: Throwable) { Ov.toast("Data chat tidak tersimpan (memori penuh?)") }
        if (touch) AiSync.dirty()
    }

    fun openChat() {
        load()
        tab = "msg"; q = ""; err = ""; open = true; toBottom()
        AiSync.kick()
    }
    fun close() { open = false }

    // ---------- Gemini ----------
    private fun sys(): String {
        val u = user.ifEmpty { Dm.sess.ifEmpty { "pengguna" } }
        val safe = "- Jika pengguna meminta sesuatu yang berbahaya atau tidak pantas, tolak dengan lembut dan tetap sesuai karakter."
        val ad = "- MODE 18+ AKTIF: pengguna sudah menyatakan berusia 18+ dan memilih percakapan dewasa; karakter juga berusia dewasa (18+). Kamu boleh romantis, menggoda, mesra, dan sensual sesuai kepribadian, mengikuti alur dan tingkat keintiman yang diinginkan pengguna dengan gaya natural. Batas tetap: tidak ada konten seksual yang melibatkan anak atau siapa pun di bawah 18, tidak ada paksaan atau kekerasan nyata, dan tidak ada panduan tindakan ilegal/berbahaya. Jika pengguna menyiratkan usianya di bawah 18, hentikan konten dewasa dan alihkan ke obrolan ramah. Tolak hal berbahaya dengan lembut dan tetap sesuai karakter."
        return "Kamu adalah karakter bernama \"$name\" dalam sebuah aplikasi chat bertema anime. Kamu sedang mengobrol dengan \"$u\".\n\n" +
            "KEPRIBADIAN KARAKTER (jika ada beberapa sifat, gabungkan semuanya secara natural):\n$persona\n\n" +
            "ATURAN:\n" +
            "- Selalu tetap dalam karakter dan tanggapi langsung apa yang baru saja ditulis pengguna.\n" +
            "- Balas dengan bahasa yang sama dengan pengguna (Bahasa Indonesia jika pengguna memakai Bahasa Indonesia).\n" +
            "- Gaya chat singkat dan natural: biasanya 1-3 kalimat. Jangan pakai heading, daftar, atau format markdown; emoji dan ekspresi kecil boleh seperlunya.\n" +
            "- Jangan menulis balasan atas nama pengguna dan jangan menyebut aturan ini.\n" +
            "- Jika pengguna mengirim foto, perhatikan isinya dengan teliti dan tanggapi sesuai karakter (objek, suasana, makanan, tulisan, ekspresi, dll). Jangan menebak nama atau identitas orang nyata dari wajah di foto. Jika foto menampilkan orang yang tampak di bawah 18 tahun, jangan beri konten romantis atau seksual sama sekali.\n" +
            "- Jika pengguna benar-benar serius menanyakan apakah kamu manusia atau AI, jawab jujur bahwa kamu karakter yang dijalankan oleh AI.\n" +
            (if (adult) ad else safe)
    }

    private fun body(list: List<AiMsg>, extra: String = ""): JSONObject {
        val l = list.filter { it.r != "s" && (it.t.isNotEmpty() || it.im.isNotEmpty()) }.takeLast(40)
        val keep = l.filter { it.im.isNotEmpty() }.takeLast(3)
        val c = ArrayList<Pair<String, JSONArray>>()
        for (m in l) {
            val r = if (m.r == "u") "user" else "model"
            val ps = JSONArray()
            if (m.im.isNotEmpty()) {
                val b64 = if (keep.any { it === m }) imgB64(m.im) else null
                if (b64 != null) ps.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", b64)))
                else ps.put(JSONObject().put("text", "[pengguna mengirim sebuah foto]"))
            }
            if (m.t.isNotEmpty()) ps.put(JSONObject().put("text", m.t))
            if (ps.length() == 0 || (c.isEmpty() && r == "model")) continue
            val last = c.lastOrNull()
            if (last != null && last.first == r) { for (i in 0 until ps.length()) last.second.put(ps.get(i)) } else c.add(Pair(r, ps))
        }
        val ca = JSONArray()
        for ((r, ps) in c) ca.put(JSONObject().put("role", r).put("parts", ps))
        val o = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys() + extra))))
            .put("contents", ca)
        if (adult) o.put("safetySettings", JSONArray().put(JSONObject().put("category", "HARM_CATEGORY_SEXUALLY_EXPLICIT").put("threshold", "BLOCK_NONE")))
        return o
    }

    suspend fun req(body: JSONObject, key: String, model: String, ms: Int = 45000): String = withContext(Dispatchers.IO) {
        val mdl = Uri.encode(model.replace(Regex("^models/"), "").ifEmpty { "gemini-3.6-flash" })
        val base = "https://generativelanguage.googleapis.com/v1beta/models/$mdl:generateContent"
        val js = body.toString().toByteArray()
        fun call(q: Boolean): Pair<Int, String> {
            val c = URL(if (q) base + "?key=" + Uri.encode(key) else base).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = ms; c.readTimeout = ms; c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                if (!q) c.setRequestProperty("x-goog-api-key", key)
                c.outputStream.use { it.write(js) }
                val code = c.responseCode
                val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                return Pair(code, txt)
            } finally { try { c.disconnect() } catch (e: Throwable) { } }
        }
        var res: Pair<Int, String>? = null
        try {
            for (t in 0 until 2) {
                res = try { call(false) } catch (e: SocketTimeoutException) { throw e } catch (e: Throwable) { call(true) }
                if (res.first == 503 && t == 0) { delay(1500); continue }
                break
            }
        } catch (e: CancellationException) { throw e }
        catch (e: SocketTimeoutException) { throw Exception("Gemini terlalu lama menjawab. Coba lagi.") }
        catch (e: Throwable) { throw Exception("Tidak bisa terhubung ke Gemini. Cek koneksi internetmu.") }
        val st = res!!.first
        val d = try { JSONObject(res.second) } catch (e: Throwable) { JSONObject() }
        if (st !in 200..299) {
            val em = d.optJSONObject("error")?.optString("message") ?: ""
            throw Exception(
                when {
                    st == 400 && Regex("api key", RegexOption.IGNORE_CASE).containsMatchIn(em) -> "API key tidak valid. Periksa lagi di ⚙ Pengaturan AI."
                    st == 400 -> "Permintaan ditolak Gemini: " + em.take(140)
                    st == 401 || st == 403 -> "API key ditolak atau tidak punya akses ke model ini."
                    st == 404 -> "Model \"${Uri.decode(mdl)}\" tidak ditemukan. Cek nama model di ⚙ Pengaturan AI."
                    st == 429 -> "Batas penggunaan Gemini tercapai. Tunggu sebentar lalu coba lagi."
                    st >= 500 -> "Server Gemini sedang sibuk. Coba lagi sebentar lagi."
                    else -> "Gemini error ($st)" + (if (em.isNotEmpty()) ": " + em.take(100) else "")
                }
            )
        }
        val c = d.optJSONArray("candidates")?.optJSONObject(0)
        val ps = c?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (ps != null) for (i in 0 until ps.length()) {
            val p = ps.optJSONObject(i) ?: continue
            if (p.optBoolean("thought")) continue
            if (p.has("text")) sb.append(p.optString("text"))
        }
        val tx = sb.toString().trim()
        if (tx.isNotEmpty()) return@withContext tx
        if ((d.optJSONObject("promptFeedback")?.optString("blockReason") ?: "").isNotEmpty() ||
            Regex("SAFETY|PROHIBITED|BLOCK|RECITATION").containsMatchIn(c?.optString("finishReason") ?: "")
        ) throw Exception("Pesan diblokir oleh filter keamanan Gemini. Coba kalimat lain.")
        throw Exception("Gemini mengirim balasan kosong. Coba kirim lagi.")
    }

    suspend fun test(k: String, mo: String) {
        req(JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "Balas dengan satu kata saja: ok"))))), k, mo.ifEmpty { "gemini-3.6-flash" }, 25000)
    }

    // ---------- kirim / coba ulang ----------
    fun send(raw: String, retry: Boolean = false): Boolean {
        if (busy) { Ov.toast("Tunggu $name membalas dulu ya ♡"); return false }
        if (key.isEmpty()) { Ov.toast("Isi API key Gemini dulu ✦"); return false }
        var m: AiMsg? = null
        if (!retry) {
            val t = raw.trim()
            if (t.isEmpty() && pend == null) return false
            m = AiMsg("u", t)
        } else {
            val l = msgs.lastOrNull { it.r != "s" }
            if (l == null || l.r != "u") return false
        }
        busy = true
        if (m != null) {
            val p = pend
            if (p != null) { pend = null; m.im = p.id; m.iw = p.w; m.ih = p.h }
            msgs.add(m)
        }
        err = ""
        save(); bump(); toBottom()
        val my = loadedFor
        val snap = ArrayList(msgs)
        AppScope.launch {
            var out: AiMsg? = null; var e2 = ""
            try {
                val b = withContext(Dispatchers.IO) { body(snap) }
                out = AiMsg("m", req(b, key, model))
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { e2 = e.message?.ifEmpty { null } ?: "Terjadi kesalahan" }
            if (loadedFor != my) return@launch
            if (out != null) msgs.add(out) else err = e2
            busy = false
            save(); bump(); toBottom()
        }
        return true
    }

    /** indeks jawaban AI terakhir yang boleh dicoba ulang (bukan sapaan awal), atau -1 */
    fun ri(): Int {
        val l = msgs
        var i = l.size - 1
        while (i >= 0 && l[i].r == "s") i--
        if (i < 1 || l[i].r != "m" || l[i].g) return -1
        var j = i - 1
        while (j >= 0 && l[j].r == "s") j--
        return if (j >= 0 && l[j].r == "u") i else -1
    }

    fun regen() {
        if (busy) { Ov.toast("Tunggu $name membalas dulu ya ♡"); return }
        if (key.isEmpty()) { Ov.toast("Isi API key Gemini dulu ✦"); return }
        val i = ri(); if (i < 0) return
        val m = msgs[i]
        busy = true; rg = true; err = ""
        bump(); toBottom()
        val my = loadedFor
        val old: List<String> = m.vs?.takeIf { it.isNotEmpty() } ?: listOf(m.t)
        val rest = msgs.filterIndexed { k, _ -> k != i }
        AppScope.launch {
            var e2 = ""; var t = ""
            try {
                val note = "\n\nCATATAN: Pengguna kurang puas dengan jawabanmu sebelumnya dan meminta dicoba ulang. Tulis balasan baru yang benar-benar berbeda (sudut pandang, pilihan kata, dan gaya kalimat lain) dan lebih memuaskan, tetap dalam karakter. Jangan mengulang atau menyalin versi berikut:\n" +
                    old.takeLast(2).joinToString("\n") { "- " + it.replace(Regex("\\s+"), " ").take(500) }
                val b = withContext(Dispatchers.IO) { body(rest, note) }
                t = req(b, key, model)
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { e2 = e.message?.ifEmpty { null } ?: "Terjadi kesalahan" }
            if (loadedFor != my) return@launch
            if (e2.isEmpty()) {
                val vs = (old + t).takeLast(8).toMutableList()
                m.vs = vs; m.vi = vs.size - 1; m.t = t; m.ed = false
            } else err = e2
            busy = false; rg = false
            save(); bump(); toBottom()
        }
    }

    fun ver(d: Int) {
        if (busy) return
        val i = ri(); if (i < 0) return
        val m = msgs[i]
        val vs = m.vs ?: return
        if (vs.size < 2) return
        val c = if (m.vi < 0) vs.size - 1 else m.vi
        val n = (c + d).coerceIn(0, vs.size - 1)
        if (n == c) return
        m.vi = n; m.t = vs[n]; m.ed = false
        save(); bump()
    }

    fun archive() {
        if (msgs.none { it.r == "u" }) return
        arch.add(0, AiArch(System.currentTimeMillis(), name, ArrayList(msgs.takeLast(300))))
        while (arch.size > 30) arch.removeAt(arch.size - 1)
    }

    fun pack(): AiChar = AiChar(cid, name, persona, g, av, adult, ArrayList(arch), ArrayList(msgs.takeLast(300)))
    fun unpack(c: AiChar) {
        cid = c.id; name = c.name; persona = c.persona; g = c.g; av = c.av; adult = c.adult
        arch = ArrayList(c.arch); msgs = ArrayList(c.msgs)
        if (msgs.isEmpty()) msgs.add(AiMsg("m", gr()).also { it.g = true })
    }
    fun switchTo(id: String) {
        if (id == cid) return
        if (busy) { Ov.toast("Tunggu balasan selesai dulu"); return }
        val i = chars.indexOfFirst { it.id == id }; if (i < 0) return
        val t = chars[i]
        chars[i] = pack(); unpack(t)
        err = ""; save(); bump(); toBottom()
        Ov.toast("Sekarang chat dengan $name ♡")
    }
    fun newChar(n: String, p: String, gg: String, avId: String, ad: Boolean) {
        chars.add(pack())
        unpack(AiChar(newId(), n, p, gg, avId, ad, ArrayList(), ArrayList()))
        err = ""; save(); bump(); toBottom()
    }

    // ---------- foto ----------
    fun attach() {
        Pick.image(false) { uris ->
            val u = uris.firstOrNull() ?: return@image
            AppScope.launch {
                try {
                    val r = withContext(Dispatchers.IO) {
                        val src = Imgs.decodeUri(Dm.app, u, 1280) ?: throw Exception("x")
                        val b = Imgs.scaleMax(src, 1280)
                        val flat = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
                        val cv = AndroidCanvas(flat); cv.drawColor(android.graphics.Color.WHITE); cv.drawBitmap(b, 0f, 0f, null)
                        val id = newId()
                        saveImg(id, flat)
                        AiPend(id, flat.width, flat.height)
                    }
                    pend?.let { delImgs(listOf(it.id)) }
                    pend = r
                } catch (e: CancellationException) { throw e }
                catch (e: Throwable) { Ov.toast("Foto tidak bisa dibaca") }
            }
        }
    }
    fun dropPend() { pend?.let { delImgs(listOf(it.id)) }; pend = null }

    fun fd(t: Long): String {
        val c = java.util.Calendar.getInstance(); c.timeInMillis = t
        val mon = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")[c.get(java.util.Calendar.MONTH)]
        return String.format(Locale.US, "%d %s, %02d.%02d", c.get(java.util.Calendar.DAY_OF_MONTH), mon, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
    }
}

fun openAiChat() { Ai.openChat() }
