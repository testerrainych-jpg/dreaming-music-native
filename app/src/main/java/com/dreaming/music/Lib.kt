package com.dreaming.music

import androidx.compose.ui.graphics.asAndroidBitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

const val K_BUILTIN = 0
const val K_FILE = 1
const val K_DEV = 2
const val K_ONLINE = 3

/** Satu lagu di pustaka (setara objek track pada versi web). */
class Track(val id: Long) {
    var t by mutableStateOf("")
    var a by mutableStateOf("")
    var al by mutableStateOf("")
    var f by mutableStateOf(false)
    var cv by mutableStateOf("")
    var kind = K_FILE
    var path = ""
    var mid = 0L
    var durS = 0f
    var tn = 0
    var t0 = ""
    var a0 = ""
    var al0 = ""
    /** status art perangkat: -2 belum dicek, -1 dicek, 0 tidak ada, 1 ada */
    var art by mutableIntStateOf(-2)

    // ---- online (dipakai tahap online) ----
    var key = ""
    var src = "yt"
    var vid = ""
    var sp = ""
    var xid = ""
    var pv = ""
    var img = ""
    var sv by mutableStateOf(false)
    var u = ""
    var ut = 0L
    var err by mutableStateOf(false)
    var qi by mutableStateOf("")
    var rs: Res? = null
    var ci = 0
    var fails = 0
    var subs: List<Sub> = emptyList()
    val on: Boolean get() = kind == K_ONLINE
    val dev: Boolean get() = kind == K_DEV
}

class Playlist(val id: Long, name: String, ids: List<Long> = emptyList()) {
    var name by mutableStateOf(name)
    val ids = mutableStateListOf<Long>().also { it.addAll(ids) }
}

class AlbumDef(val id: Long, var name: String)

class AlbumView(val key: String, val name: String, val ids: MutableList<Long>, val ar: LinkedHashSet<String>, var custom: Boolean)

object Synth {
    fun wav(seq: String, bpm: Int, o: Int, out: File) {
        val R = 16000
        val d = 60.0 / bpm
        val q = seq.split(" ")
        val n = Math.floor(q.size * d * R).toInt()
        val a = ShortArray(n)
        for ((i, x) in q.withIndex()) {
            if (x == "-") continue
            val f = 440.0 * Math.pow(2.0, (o + x.toInt() - 69) / 12.0)
            val st = Math.floor(i * d * R).toInt()
            val l = Math.floor(d * R * 1.6).toInt()
            var j = 0
            while (j < l && st + j < n) {
                val t = j.toDouble() / R
                val e = Math.exp(-2.6 * t / d) * Math.min(1.0, j / 90.0)
                val v = (Math.sin(6.283 * f * t) + .3 * Math.sin(12.566 * f * t) + .5 * Math.sin(3.1415 * f * t)) * e * 3300.0
                a[st + j] = (a[st + j] + v.toInt()).toShort()
                j++
            }
        }
        out.parentFile?.mkdirs()
        val bb = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + n * 2); bb.put("WAVEfmt ".toByteArray())
        bb.putInt(16); bb.putShort(1); bb.putShort(1); bb.putInt(R); bb.putInt(R * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(n * 2)
        for (s in a) bb.putShort(s)
        out.writeBytes(bb.array())
    }

    val BUILTIN = listOf(
        Triple("moshi moshi", "sasane", Triple("0 4 7 12 9 7 4 0 2 5 9 12 9 5 2 - 4 7 11 12 11 7 4 2 0 - 4 7 9 7 4 0", 100, 60)),
        Triple("kawaii kaiwai", "piki", Triple("9 12 16 12 9 12 14 11 7 11 14 11 9 12 16 19 16 12 9 12 14 12 9 7 9 - 12 - 9 - - -", 112, 57)),
        Triple("sakura breeze", "waguri", Triple("0 7 12 7 4 7 12 7 -3 4 9 4 0 4 9 4 -5 2 7 2 -1 2 7 2 0 4 7 12 7 4 0 -", 90, 64))
    )
}

private val natRe = Regex("(\\d+)")
fun natCmp(a: String, b: String): Int {
    val x = a.lowercase(Locale.ROOT)
    val y = b.lowercase(Locale.ROOT)
    var i = 0
    var j = 0
    while (i < x.length && j < y.length) {
        val cx = x[i]
        val cy = y[j]
        if (cx.isDigit() && cy.isDigit()) {
            var ie = i
            while (ie < x.length && x[ie].isDigit()) ie++
            var je = j
            while (je < y.length && y[je].isDigit()) je++
            val nx = x.substring(i, ie).trimStart('0')
            val ny = y.substring(j, je).trimStart('0')
            if (nx.length != ny.length) return nx.length - ny.length
            val c = nx.compareTo(ny)
            if (c != 0) return c
            i = ie; j = je
        } else {
            if (cx != cy) return cx.compareTo(cy)
            i++; j++
        }
    }
    return (x.length - i) - (y.length - j)
}

object Lib {
    const val DEVB = 10_000_000_000L
    val tracks = mutableStateListOf<Track>()
    val online = LinkedHashMap<Long, Track>()
    var onlineVer by mutableIntStateOf(0)
    val playlists = mutableStateListOf<Playlist>()
    val albumDefs = mutableStateListOf<AlbumDef>()
    val acv = HashMap<String, String>()
    var view by mutableStateOf("all")
    var fq by mutableStateOf("")
    var rl by mutableIntStateOf(150)
    var idSeq = 4L
    var devMin by mutableStateOf(false)
    val devHidden = mutableStateListOf<Long>()
    var devPerm by mutableStateOf(false)
    var devBusy by mutableStateOf(false)
    val devOv = HashMap<Long, JSONObject>()
    var loaded = false
    private val byId = HashMap<Long, Track>()
    private val h = Handler(Looper.getMainLooper())
    private var saveJob: Runnable? = null
    private var lastJ = ""

    fun reindex() {
        byId.clear()
        for (t in tracks) byId[t.id] = t
    }

    fun tr(id: Long): Track? = byId[id] ?: online[id]
    fun all(): List<Long> = tracks.map { it.id }

    // ---------- album ----------
    fun akey(t: Track) = t.al.trim().lowercase(Locale.ROOT)
    fun aname(t: Track) = t.al.trim().ifEmpty { "Tanpa album" }
    val isAlb: Boolean get() = view.startsWith("a:")
    val curPlaylist: Playlist? get() = if (view.startsWith("pl:")) playlists.firstOrNull { "pl:" + it.id == view } else null

    fun albums(): List<AlbumView> {
        val m = LinkedHashMap<String, AlbumView>()
        for (t in tracks) {
            val k = akey(t)
            var a = m[k]
            if (a == null) { a = AlbumView(k, aname(t), mutableListOf(), LinkedHashSet(), false); m[k] = a }
            a.ids.add(t.id)
            if (t.a.isNotEmpty()) a.ar.add(t.a)
        }
        for (x in albumDefs) {
            val k = x.name.trim().lowercase(Locale.ROOT)
            val e = m[k]
            if (e == null) m[k] = AlbumView(k, x.name.trim(), mutableListOf(), LinkedHashSet(), true) else e.custom = true
        }
        return m.values.sortedWith(Comparator { x, y ->
            val c = (if (x.key.isEmpty()) 1 else 0) - (if (y.key.isEmpty()) 1 else 0)
            if (c != 0) c else natCmp(x.name, y.name)
        })
    }

    fun albByKey(k: String) = albums().firstOrNull { it.key == k }
    fun albIds(a: AlbumView): List<Long> =
        a.ids.mapNotNull { tr(it) }.sortedWith(Comparator { x, y ->
            val c = x.tn - y.tn
            if (c != 0) c else natCmp(x.t, y.t)
        }).map { it.id }

    fun albIn(): String {
        if (!isAlb) return ""
        val a = albByKey(view.substring(2))
        return if (a != null && a.key.isNotEmpty()) a.name else ""
    }

    /** daftar id sesuai tampilan aktif (vl()). */
    fun viewList(): List<Long> {
        val v = view
        return when {
            v == "all" || v == "alb" -> all()
            v == "onl" -> online.values.filter { it.sv }.map { it.id }
            v == "fav" -> tracks.filter { it.f }.map { it.id } + online.values.filter { it.f && it.sv }.map { it.id }
            v.startsWith("a:") -> albByKey(v.substring(2))?.let { albIds(it) } ?: emptyList()
            else -> curPlaylist?.ids?.filter { tr(it) != null } ?: emptyList()
        }
    }

    // ---------- init / muat ----------
    fun builtinFile(i: Int): File = File(Dm.app.cacheDir, "synth$i.wav")

    private fun newBuiltin(i: Int): Track {
        val (t, a, _) = Synth.BUILTIN[i]
        val tr = Track((i + 1).toLong())
        tr.kind = K_BUILTIN; tr.t = t; tr.a = a; tr.al = "Dreaming Music"
        tr.path = builtinFile(i).path
        return tr
    }

    fun ensureBuiltinFiles() {
        for ((i, b) in Synth.BUILTIN.withIndex()) {
            val f = builtinFile(i)
            if (!f.exists() || f.length() < 100) {
                val (s, bpm, o) = b.third
                Synth.wav(s, bpm, o, f)
            }
        }
    }

    fun resetState() {
        tracks.clear(); online.clear(); Online.reset(); playlists.clear(); albumDefs.clear(); acv.clear()
        devHidden.clear(); devOv.clear(); devMin = false
        view = "all"; fq = ""; rl = 150; idSeq = 4L
        reindex()
        Covers.reset()
    }

    fun load(user: String) {
        resetState()
        loaded = false
        for (i in 0 until 3) tracks.add(newBuiltin(i))
        val f = File(Dm.userDir(), "lib.json")
        if (user.isNotEmpty() && f.exists()) {
            try {
                val m = JSONObject(f.readText())
                idSeq = maxOf(idSeq, m.optLong("n", 0))
                val pl = m.optJSONArray("PL")
                if (pl != null) for (i in 0 until pl.length()) {
                    val p = pl.getJSONObject(i)
                    val ids = p.optJSONArray("ids")
                    playlists.add(Playlist(p.getLong("id"), p.optString("name"), (0 until (ids?.length() ?: 0)).map { ids!!.getLong(it) }))
                }
                val dv = m.optJSONObject("dv")
                if (dv != null) for (k in dv.keys()) devOv[k.toLong()] = dv.getJSONObject(k)
                val hid = m.optJSONArray("hid")
                if (hid != null) for (i in 0 until hid.length()) devHidden.add(hid.getLong(i))
                val al = m.optJSONArray("al")
                if (al != null) for (i in 0 until al.length()) { val x = al.getJSONObject(i); albumDefs.add(AlbumDef(x.optLong("id"), x.optString("name"))) }
                val ac = m.optJSONObject("acv")
                if (ac != null) for (k in ac.keys()) acv[k] = ac.getString(k)
                devMin = m.optInt("min", 0) != 0
                val tr = m.optJSONArray("tr")
                if (tr != null) {
                    tracks.clear()
                    for (i in 0 until tr.length()) {
                        val x = tr.getJSONObject(i)
                        val id = x.getLong("id")
                        val t: Track
                        if (x.optInt("b", 0) != 0 && id in 1..3) {
                            t = newBuiltin((id - 1).toInt())
                        } else {
                            val p = x.optString("p")
                            if (p.isEmpty() || !File(p).exists()) continue
                            t = Track(id); t.kind = K_FILE; t.path = p
                        }
                        t.t = x.optString("t"); t.a = x.optString("a"); t.f = x.optInt("f", 0) != 0
                        t.al = x.optString("al"); t.cv = x.optString("cv")
                        tracks.add(t)
                    }
                }
                val ol = m.optJSONArray("ol")
                if (ol != null) Online.loadSaved(ol)
            } catch (e: Throwable) {
            }
        }
        reindex()
        loaded = true
        lastJ = snap()
    }

    private fun devSync() {
        for (t in tracks) {
            if (!t.dev) continue
            val o = JSONObject()
            if (t.t != t.t0) o.put("t", t.t)
            if (t.a != t.a0) o.put("a", t.a)
            if (t.al != t.al0) o.put("al", t.al)
            if (t.cv.isNotEmpty()) o.put("cv", t.cv)
            if (t.f) o.put("f", 1)
            if (o.length() > 0) devOv[t.id] = o else devOv.remove(t.id)
        }
    }

    fun snap(): String {
        devSync()
        val o = JSONObject()
        o.put("n", idSeq)
        val pl = JSONArray()
        for (p in playlists) pl.put(JSONObject().put("id", p.id).put("name", p.name).put("ids", JSONArray(p.ids.toList())))
        o.put("PL", pl)
        val tr = JSONArray()
        for (t in tracks) {
            if (t.dev) continue
            val x = JSONObject().put("id", t.id).put("t", t.t).put("a", t.a).put("f", if (t.f) 1 else 0)
                .put("b", if (t.kind == K_BUILTIN) 1 else 0).put("al", t.al).put("cv", t.cv)
            if (t.kind == K_FILE) x.put("p", t.path)
            tr.put(x)
        }
        o.put("tr", tr)
        val dv = JSONObject()
        for ((k, v) in devOv) dv.put(k.toString(), v)
        o.put("dv", dv)
        o.put("hid", JSONArray(devHidden.toList()))
        val al = JSONArray()
        for (x in albumDefs) al.put(JSONObject().put("id", x.id).put("name", x.name))
        o.put("al", al)
        val ac = JSONObject()
        for ((k, v) in acv) ac.put(k, v)
        o.put("acv", ac)
        o.put("min", if (devMin) 1 else 0)
        o.put("ol", Online.snapshot())
        return o.toString()
    }

    /** Simpan (ditunda sebentar) ke penyimpanan. */
    fun save() {
        if (!loaded || Dm.sess.isEmpty()) return
        saveJob?.let { h.removeCallbacks(it) }
        val r = Runnable {
            val j = snap()
            if (j != lastJ) {
                lastJ = j
                val f = File(Dm.userDir(), "lib.json")
                Thread { try { f.writeText(j) } catch (e: Throwable) { } }.start()
            }
        }
        saveJob = r
        h.postDelayed(r, 500)
    }

    // ---------- cover ----------
    fun ucovKey(t: Track): String {
        if (t.cv.isNotEmpty() && Covers.hasUser(t.cv)) return t.cv
        val ak = acv[akey(t)]
        if (ak != null && Covers.hasUser(ak)) return ak
        return ""
    }

    // ---------- tambah / hapus ----------
    fun addAudio(uris: List<Uri>) {
        val ctx = Dm.app
        val ids = ArrayList<Long>()
        val album = albIn()
        val pl = curPlaylist
        Thread {
            var n = 0
            var fail = 0
            val added = ArrayList<Track>()
            for (u in uris) {
                try {
                    var name = "audio"
                    var okType = false
                    ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = c.getString(i) ?: name }
                    }
                    val mime = ctx.contentResolver.getType(u) ?: ""
                    okType = mime.startsWith("audio/") || Regex(".*\\.(mp3|m4a|wav|ogg|flac|aac|opus|weba|mp4|3gp|webm|amr)$", RegexOption.IGNORE_CASE).matches(name)
                    if (!okType) continue
                    val id = synchronized(this) { idSeq++ }
                    val dir = File(Dm.userDir(), "files"); dir.mkdirs()
                    val dst = File(dir, id.toString() + "_" + name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                    ctx.contentResolver.openInputStream(u)?.use { ins -> dst.outputStream().use { ins.copyTo(it) } }
                    val t = Track(id); t.kind = K_FILE; t.path = dst.path
                    t.t = name.replace(Regex("\\.[^.]+$"), ""); t.a = "Musikku"; t.al = album
                    added.add(t); n++
                } catch (e: Throwable) { fail++ }
            }
            h.post {
                for (t in added) { tracks.add(t); ids.add(t.id); pl?.ids?.add(t.id) }
                if (added.isNotEmpty()) { reindex(); fq = ""; if (view == "fav") view = "all"; save() }
                if (n > 0 && fail == 0) Ov.toast("$n lagu tersimpan permanen ✓")
                else if (n > 0) Ov.toast("Sebagian lagu gagal disimpan")
                else Ov.toast("Pilih file audio (mp3, m4a, wav, ogg)")
            }
        }.start()
    }

    /** Tambahkan berkas audio yang sudah ada di penyimpanan aplikasi (mis. hasil unduhan) sebagai lagu perangkat. */
    fun addFile(f: File, title: String, artist: String, album: String, coverUrl: String = "") {
        val id = synchronized(this) { idSeq++ }
        val t = Track(id); t.kind = K_FILE; t.path = f.path
        t.t = title.ifEmpty { "Lagu unduhan" }; t.a = artist.ifEmpty { "Musikku" }; t.al = album.ifEmpty { albIn() }
        var cov: android.graphics.Bitmap? = null
        if (coverUrl.startsWith("http")) {
            try { cov = Covers.load("n:$coverUrl", 1600)?.asAndroidBitmap() } catch (e: Throwable) { }
        }
        h.post {
            if (cov != null) { val k = "dl$id"; Covers.set(k, cov); t.cv = k }
            tracks.add(t); reindex(); save()
            Ov.toast("“" + t.t + "” tersimpan di perangkat ✓")
        }
    }

    fun delete(id: Long) {
        val t = tr(id) ?: return
        if (t.on) { Online.delete(t); return }
        if (t.cv.isNotEmpty()) Covers.delUser(t.cv)
        if (t.dev) { if (id !in devHidden) devHidden.add(id) }
        else if (t.kind == K_FILE) { try { File(t.path).delete() } catch (e: Throwable) { } }
        tracks.remove(t)
        for (p in playlists) p.ids.remove(id)
        Player.onTrackRemoved(id)
        reindex()
        save()
    }

    // ---------- perangkat ----------
    fun mergeDev(list: List<DevAudio>) {
        val keep = tracks.filter { it.dev }.associateBy { it.id }
        val hid = devHidden.toSet()
        tracks.removeAll { it.dev }
        val sorted = list.sortedWith(Comparator { x, y -> natCmp(x.title.ifEmpty { x.name }, y.title.ifEmpty { y.name }) })
        for (r in sorted) {
            val id = DEVB + r.id
            if (id in hid) continue
            val o = devOv[id] ?: JSONObject()
            val t = Track(id)
            t.kind = K_DEV; t.mid = r.id; t.durS = r.durMs / 1000f; t.tn = r.track
            t.path = r.uri
            t.t0 = r.title.ifEmpty { r.name.ifEmpty { "Tanpa judul" } }
            t.a0 = r.artist.ifEmpty { "Unknown" }
            t.al0 = r.album
            t.t = if (o.has("t")) o.optString("t") else t.t0
            t.a = if (o.has("a")) o.optString("a") else t.a0
            t.al = if (o.has("al")) o.optString("al") else t.al0
            t.f = o.optInt("f", 0) != 0
            t.cv = o.optString("cv")
            val p = keep[id]
            if (p != null) t.art = p.art
            tracks.add(t)
        }
        reindex()
    }
}
