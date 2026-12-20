package com.dreaming.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** Satu hasil pencarian: lagu / album / artis. */
class OItem(
    val k: String,
    var key: String = "", var src: String = "yt", var vid: String = "", var sp: String = "", var xid: String = "", var pv: String = "",
    var t: String = "", var a: String = "", var al: String = "", var dur: Int = 0, var img: String = "",
    var id: String = "", var name: String = "", var artist: String = "", var n: Int = 0, var year: String = "", var sub: Long = 0
)

class Next(val src: String, val qs: String, val kind: String, val b: String = "", val tok: String = "", val idx: Int = 0)
class SearchRes(val items: List<OItem>, val next: Next?, val via: String)
class Detail(val name: String, val artist: String, val img: String, val items: List<OItem>, val note: String = "")
class Cand(val url: String, val mime: String, val codec: String, val kbps: Int)
class Sub(val url: String, val name: String, val code: String, val auto: Boolean, val mime: String)
class Res(val inst: String, val via: String, val cands: List<Cand>, val subs: List<Sub>, val rel: List<OItem>, val title: String, val artist: String, val dur: Int)

val KN_SRC = listOf(
    Triple("auto", "Otomatis", "YouTube; bila tidak bisa dihubungi, otomatis Deezer / Apple Music"),
    Triple("yt", "YT Music", "Server Piped / Invidious, stream penuh"),
    Triple("it", "Apple Music", "Katalog Apple Music (iTunes Search). Diputar penuh dari YouTube"),
    Triple("dz", "Deezer", "Katalog besar. Diputar penuh dari YouTube"),
    Triple("au", "Audius", "Musik independen, stream penuh"),
    Triple("sp", "Spotify", "Perlu Client ID & Secret. Diputar dari YouTube"),
    Triple("mb", "MusicBrainz", "Basis data musik terbuka (jutaan rekaman). Diputar penuh dari YouTube"),
    Triple("ia", "Internet Archive", "Arsip audio publik (konser, rekaman langka), stream penuh"),
    Triple("wc", "Wikimedia Commons", "Rekaman audio berlisensi terbuka (klasik, tradisional, dll), stream penuh"),
    Triple("all", "Semua digabung", "YouTube + Apple Music + Deezer + Audius + MusicBrainz + Internet Archive + Wikimedia Commons + Spotify")
)
val KN_SN = mapOf("yt" to "YouTube", "sp" to "Spotify", "dz" to "Deezer", "it" to "Apple Music", "au" to "Audius", "mb" to "MusicBrainz", "ia" to "Internet Archive", "wc" to "Wikimedia Commons")
val KN_LAB = mapOf("yt" to "YT", "sp" to "SP", "dz" to "DZ", "it" to "AM", "au" to "AU", "mb" to "MB", "ia" to "IA", "wc" to "WC")

/** Pengaturan online (KNS pada web). */
object OnSet {
    var src by mutableStateOf("auto")
    var pip = ""
    var inv = ""
    var sid = ""
    var ssec = ""
    var aukey = ""
    var radio = true
    var lyAuto = true
    var spTok = ""
    var spExp = 0L
    var spKey = ""

    fun load() {
        try {
            val j = JSONObject(Dm.str("kn_set", "{}"))
            src = j.optString("src", "auto").let { if (it == "both") "all" else it }
            if (KN_SRC.none { it.first == src }) src = "auto"
            pip = j.optString("pip"); inv = j.optString("inv"); sid = j.optString("sid"); ssec = j.optString("ssec"); aukey = j.optString("aukey")
            radio = j.optInt("radio", 1) != 0; lyAuto = j.optInt("lyAuto", 1) != 0
        } catch (e: Throwable) { }
    }

    fun save() {
        Dm.putStr("kn_set", JSONObject().put("src", src).put("pip", pip).put("inv", inv).put("sid", sid).put("ssec", ssec).put("aukey", aukey)
            .put("radio", if (radio) 1 else 0).put("lyAuto", if (lyAuto) 1 else 0).toString())
    }

    fun spOk() = sid.isNotBlank() && ssec.isNotBlank()
}

// ---------------- util ----------------
fun knNorm(s: String?): String = (s ?: "").lowercase().replace(Regex("[\\(\\[][^\\)\\]]*[\\)\\]]"), " ").replace(Regex("[^a-z0-9À-￿]+"), " ").trim()
fun knFirstArtist(s: String?): String = (s ?: "").split(Regex("\\s*[,&;]\\s*"))[0].trim()
fun knNameEq(a: String?, b: String?): Boolean {
    val x = knNorm(a); val y = knNorm(b)
    return x.isNotEmpty() && y.isNotEmpty() && (x == y || (minOf(x.length, y.length) >= 3 && (x.contains(y) || y.contains(x))))
}
fun knAlbumClean(s: String?): String { val x = (s ?: "").trim(); return x.replace(Regex("^\\s*(album|single|ep)\\s*[-–—:]\\s*", RegexOption.IGNORE_CASE), "").trim().ifEmpty { x } }
fun knArtist(s: String?): String = (s ?: "").replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "").replace(Regex("VEVO$", RegexOption.IGNORE_CASE), "").trim().ifEmpty { "Unknown" }
fun knDur(d: Double): Int = if (d > 0 && !d.isInfinite() && !d.isNaN()) Math.round(d).toInt() else 0
fun knImg(v: String) = if (v.isNotEmpty()) "https://i.ytimg.com/vi/$v/hqdefault.jpg" else ""
fun knVid(u: String?): String = Regex("[?&]v=([\\w-]{11})").find(u ?: "")?.groupValues?.get(1) ?: ""
fun knNum(n: Long): String = when {
    n >= 1_000_000 -> String.format("%.1f", n / 1e6).replace(Regex("\\.0$"), "").replace('.', ',') + " jt"
    n >= 1000 -> String.format("%.1f", n / 1e3).replace(Regex("\\.0$"), "").replace('.', ',') + " rb"
    else -> n.toString()
}
fun knAbs(u: String, b: String): String = when { u.startsWith("//") -> "https:$u"; u.startsWith("/") -> b + u; else -> u }

private fun JSONObject.str2(vararg ks: String): String { for (k in ks) { val v = s(k); if (v.isNotEmpty()) return v }; return "" }

// ---------------- instance Piped / Invidious ----------------
object Inst {
    val PIP = listOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee", "https://pipedapi.leptons.xyz", "https://pipedapi.reallyaweso.me", "https://piped-api.garudalinux.org")
    val INV = listOf("https://inv.nadeko.net", "https://yewtu.be", "https://invidious.nerdvpn.de", "https://invidious.privacyredirect.com")
    private var discTs = 0L
    private var discPip: List<String> = emptyList()
    private var discInv: List<String> = emptyList()
    private val health = HashMap<String, Long>()
    private var loaded = false

    private fun ensure() {
        if (loaded) return
        loaded = true
        try {
            val j = JSONObject(Dm.str("kn_disc", "{}"))
            discTs = j.optLong("ts", 0)
            discPip = j.optJSONArray("pip")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
            discInv = j.optJSONArray("inv")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        } catch (e: Throwable) { }
    }

    fun urls(s: String): List<String> = s.split(Regex("[\\s,;]+")).map { it.trim().trimEnd('/') }.filter { Regex("^https?://[^\\s/]+", RegexOption.IGNORE_CASE).containsMatchIn(it) }

    fun bases(kind: String, ex: String? = null): List<String> {
        ensure()
        val my = urls(if (kind == "pip") OnSet.pip else OnSet.inv)
        val def = if (kind == "pip") PIP else INV
        val d = (if (kind == "pip") discPip else discInv).take(8)
        val now = System.currentTimeMillis()
        val all = LinkedHashSet<String>().apply { addAll(my); addAll(d); addAll(def) }.filter { it != ex }
        fun bad(b: String) = health[b]?.let { now - it < 180000 } == true
        return all.filter { !bad(it) && it in my } + all.filter { !bad(it) && it !in my } + all.filter { bad(it) }
    }

    fun clear() { health.clear() }
    fun alive(): Boolean {
        val now = System.currentTimeMillis()
        return (bases("pip") + bases("inv")).any { health[it] == null || now - health[it]!! >= 25000 }
    }

    private var discJob: kotlinx.coroutines.Job? = null
    /** Mulai penemuan instance di latar (sekali per proses / bila sudah basi). */
    fun kick() {
        if (discJob?.isActive == true) return
        discJob = AppScope.launch { try { discover() } catch (e: CancellationException) { throw e } catch (e: Throwable) { } }
    }
    /** Tunggu penemuan instance sebentar (hanya lambat saat pertama kali per hari). */
    suspend fun ready(ms: Long = 3000) {
        kick()
        try { withTimeout(ms) { discJob?.join() } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
    }

    suspend fun discover() {
        ensure()
        if (System.currentTimeMillis() - discTs < 86_400_000) return
        var pip = emptyList<String>(); var inv = emptyList<String>()
        try {
            val j = Net.json("https://piped-instances.kavin.rocks/", 6000)
            if (j is JSONArray) pip = j.mapObj { x -> val u = x.s("api_url"); if (u.startsWith("https:")) u.trimEnd('/') else null }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        try {
            val j = Net.json("https://api.invidious.io/instances.json?sort_type=health", 6000)
            if (j is JSONArray) {
                val l = ArrayList<String>()
                for (i in 0 until j.length()) {
                    val r = j.optJSONArray(i) ?: continue
                    val o = r.optJSONObject(1) ?: continue
                    if (o.optBoolean("api") && o.optBoolean("cors") && o.optString("type") == "https" && o.optString("uri").isNotEmpty()) l.add(o.optString("uri").trimEnd('/'))
                }
                inv = l
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (pip.isNotEmpty() || inv.isNotEmpty()) {
            discTs = System.currentTimeMillis()
            if (pip.isNotEmpty()) discPip = pip
            if (inv.isNotEmpty()) discInv = inv
            Dm.putStr("kn_disc", JSONObject().put("ts", discTs).put("pip", JSONArray(discPip)).put("inv", JSONArray(discInv)).toString())
        } else discTs = System.currentTimeMillis() - 86_400_000 + 600_000
    }

    /** Coba beberapa instance sekaligus (per tahap); pemenang pertama dipakai. */
    suspend fun <T> race(kind: String, ex: String? = null, per: Int = 3, dl: Long = 0, fn: suspend (String) -> T): Pair<String, T> {
        val bs = bases(kind, ex)
        var err: Throwable? = null
        for (st in bs.chunked(per)) {
            if (dl > 0 && err != null && System.currentTimeMillis() > dl) break
            try {
                return Net.any(st.map { b ->
                    suspend {
                        try { val r = fn(b); health.remove(b); Pair(b, r) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Throwable) { health[b] = System.currentTimeMillis(); throw e }
                    }
                })
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { err = e }
        }
        throw err ?: NetErr("Tidak ada instance yang tersedia")
    }
}

// ---------------- YouTube (Piped / Invidious) ----------------
object Yt {
    val FIL = mapOf("song" to "music_songs", "video" to "music_videos", "album" to "music_albums", "artist" to "music_artists")

    fun pipItems(a: JSONArray?, kind: String, loose: Boolean = false): List<OItem> {
        val out = ArrayList<OItem>()
        if (a == null) return out
        a.each { x ->
            if (kind == "song" || kind == "video") {
                val ty = x.s("type")
                if (ty.isNotEmpty() && ty != "stream") return@each
                val v = knVid(x.s("url"))
                if (v.isEmpty() || (!loose && x.n("duration") < 0) || (loose && x.optBoolean("isShort"))) return@each
                out.add(OItem("song", key = "yt:$v", src = "yt", vid = v, t = x.s("title").trim().ifEmpty { "Tanpa judul" }, a = knArtist(x.s("uploaderName")), dur = knDur(x.n("duration")), img = x.s("thumbnail").ifEmpty { knImg(v) }))
            } else if (kind == "album") {
                val m = Regex("[?&]list=([\\w-]+)").find(x.s("url")) ?: return@each
                out.add(OItem("album", src = "yt", id = m.groupValues[1], name = knAlbumClean(x.s("name").ifEmpty { x.s("title").ifEmpty { "Album" } }), artist = knArtist(x.s("uploaderName")), img = x.s("thumbnail"), n = if (x.n("videos") > 0) x.n("videos").toInt() else 0))
            } else if (kind == "artist") {
                val m = Regex("/channel/([\\w-]+)").find(x.s("url")) ?: return@each
                out.add(OItem("artist", src = "yt", id = m.groupValues[1], name = x.s("name").ifEmpty { x.s("title").ifEmpty { "Artis" } }, img = x.s("thumbnail"), sub = if (x.n("subscribers") > 0) x.n("subscribers").toLong() else 0))
            }
        }
        return out
    }

    fun invSong(x: JSONObject): OItem = OItem("song", key = "yt:" + x.s("videoId"), src = "yt", vid = x.s("videoId"), t = x.s("title").trim().ifEmpty { "Tanpa judul" }, a = knArtist(x.s("author")), dur = knDur(x.n("lengthSeconds")), img = knImg(x.s("videoId")))

    fun why(e: Throwable?): String {
        val m = e?.message ?: ""
        return if (Regex("HTTP 4|HTTP 5|Waktu|Jaringan|JSON|Format").containsMatchIn(m)) "Semua server pencarian (Piped/Invidious) sedang tidak bisa dihubungi. Periksa internet, coba lagi, atau isi instance sendiri di Pengaturan online."
        else m.ifEmpty { "Pencarian gagal" }
    }

    suspend fun search(qs: String, kind: String): SearchRes = supervisorScope {
        Inst.ready()
        val dl = System.currentTimeMillis() + 12000
        suspend fun piped(): SearchRes {
            val x = Inst.race("pip", null, 3, dl) { b ->
                val j = Net.obj("$b/search?q=${enc(qs)}&filter=${FIL[kind]}", 7000)
                if (j.a("items") == null) throw NetErr("Format tidak dikenal")
                j
            }
            val nx = x.second.s("nextpage")
            return SearchRes(pipItems(x.second.a("items"), kind), if (nx.isNotEmpty() && nx != "null") Next("yt", qs, kind, b = x.first, tok = nx) else null, "Piped")
        }
        suspend fun invid(): SearchRes {
            val ty = if (kind == "album") "playlist" else if (kind == "artist") "channel" else "video"
            val x = Inst.race("inv", null, 3, dl) { b ->
                val j = Net.json("$b/api/v1/search?q=${enc(qs)}&type=$ty", 7000)
                j as? JSONArray ?: throw NetErr("Format tidak dikenal")
            }
            val items = ArrayList<OItem>()
            x.second.each { y ->
                when {
                    kind == "album" -> if (y.s("type") == "playlist" && y.s("playlistId").isNotEmpty())
                        items.add(OItem("album", src = "yt", id = y.s("playlistId"), name = knAlbumClean(y.s("title").ifEmpty { "Playlist" }), artist = knArtist(y.s("author")), img = y.s("playlistThumbnail"), n = y.n("videoCount").toInt()))
                    kind == "artist" -> if (y.s("type") == "channel" && y.s("authorId").isNotEmpty()) {
                        val th = y.a("authorThumbnails")?.let { a -> if (a.length() > 0) a.optJSONObject(a.length() - 1)?.s("url") ?: "" else "" } ?: ""
                        items.add(OItem("artist", src = "yt", id = y.s("authorId"), name = y.s("author").ifEmpty { "Artis" }, img = if (th.startsWith("//")) "https:$th" else th, sub = y.n("subCount").toLong()))
                    }
                    else -> if (y.s("type") == "video" && y.s("videoId").isNotEmpty() && !y.optBoolean("liveNow") && y.n("lengthSeconds") > 0) items.add(invSong(y))
                }
            }
            return SearchRes(items, null, "Invidious")
        }
        var ppOk = false
        val pp = async { piped().also { ppOk = true } }
        try {
            Net.any(listOf<suspend () -> SearchRes>(
                { pp.await() },
                {
                    try { withTimeout(2500) { pp.join() } } catch (e: TimeoutCancellationException) { }
                    if (ppOk) throw NetErr("ok")
                    invid()
                }))
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { throw NetErr(why(e)) }
        finally { pp.cancel() }
    }

    suspend fun more(nx: Next): SearchRes {
        val j = Net.obj("${nx.b}/nextpage/search?nextpage=${enc(nx.tok)}&q=${enc(nx.qs)}&filter=${FIL[nx.kind]}", 8000)
        val t = j.s("nextpage")
        return SearchRes(pipItems(j.a("items"), nx.kind), if (t.isNotEmpty() && t != "null") Next("yt", nx.qs, nx.kind, b = nx.b, tok = t) else null, "Piped")
    }

    suspend fun suggest(qs: String): List<String> {
        if (!Inst.alive()) return emptyList()
        try {
            val x = Inst.race("pip", null, 3) { b -> Net.json("$b/suggestions?query=${enc(qs)}", 4500) as? JSONArray ?: throw NetErr("x") }
            return (0 until minOf(8, x.second.length())).map { x.second.optString(it) }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            try {
                val x = Inst.race("inv", null, 3) { b -> Net.obj("$b/api/v1/search/suggestions?q=${enc(qs)}", 4500).a("suggestions") ?: throw NetErr("x") }
                return (0 until minOf(8, x.second.length())).map { x.second.optString(it) }
            } catch (e2: CancellationException) { throw e2 } catch (e2: Throwable) { return emptyList() }
        }
    }

    suspend fun album(it: OItem): Detail {
        val dl = System.currentTimeMillis() + 14000
        var x: Pair<String, Pair<JSONObject, List<OItem>>>
        try {
            x = Inst.race("pip", null, 3, dl) { b ->
                val j = Net.obj("$b/playlists/${enc(it.id)}", 9000)
                val rs = j.a("relatedStreams") ?: throw NetErr("Format tidak dikenal")
                val items = pipItems(rs, "song", true)
                if (items.isEmpty()) throw NetErr("Daftar kosong")
                Pair(j, items)
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            x = Inst.race("inv", null, 3, dl) { b ->
                val j = Net.obj("$b/api/v1/playlists/${enc(it.id)}", 9000)
                val vs = j.a("videos") ?: throw NetErr("Format tidak dikenal")
                val items = ArrayList<OItem>()
                vs.each { v -> if (v.s("videoId").isNotEmpty() && !v.optBoolean("liveNow") && !v.optBoolean("isUpcoming")) items.add(invSong(v)) }
                if (items.isEmpty()) throw NetErr("Daftar kosong")
                Pair(j, items)
            }
        }
        val j = x.second.first
        val nm = knAlbumClean(j.str2("name", "title").ifEmpty { it.name })
        val img = it.img.ifEmpty { j.s("thumbnailUrl") }
        return Detail(nm, knArtist(j.str2("uploader", "author").ifEmpty { it.artist }), img, x.second.second.map { s -> s.al = nm; s.img = img.ifEmpty { s.img }; s })
    }

    suspend fun artist(it: OItem): Detail {
        val dl = System.currentTimeMillis() + 14000
        var x: Pair<String, Pair<JSONObject, List<OItem>>>
        try {
            x = Inst.race("pip", null, 3, dl) { b ->
                val j = Net.obj("$b/channel/${enc(it.id)}", 9000)
                val rs = j.a("relatedStreams") ?: throw NetErr("Format tidak dikenal")
                val items = pipItems(rs, "song", true)
                if (items.isEmpty()) throw NetErr("Daftar kosong")
                Pair(j, items)
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            x = Inst.race("inv", null, 3, dl) { b ->
                val j = Net.json("$b/api/v1/channels/${enc(it.id)}/videos?sort_by=popular", 9000)
                val a = (j as? JSONArray) ?: (j as? JSONObject)?.a("videos") ?: throw NetErr("Format tidak dikenal")
                val items = ArrayList<OItem>()
                a.each { v -> if (v.s("videoId").isNotEmpty() && !v.optBoolean("liveNow") && !v.optBoolean("isUpcoming")) items.add(invSong(v)) }
                if (items.isEmpty()) throw NetErr("Daftar kosong")
                Pair(JSONObject(), items)
            }
        }
        return Detail(x.second.first.s("name").ifEmpty { it.name }, "", it.img.ifEmpty { x.second.first.s("avatarUrl") }, x.second.second)
    }
}

// ---------------- Spotify ----------------
object Sp {
    suspend fun token(): String {
        val id = OnSet.sid.trim(); val sec = OnSet.ssec.trim()
        if (id.isEmpty() || sec.isEmpty()) throw NetErr("Isi Client ID & Client Secret Spotify di Pengaturan online")
        if (OnSet.spTok.isNotEmpty() && System.currentTimeMillis() < OnSet.spExp && OnSet.spKey == id + sec) return OnSet.spTok
        val j = try {
            Net.obj("https://accounts.spotify.com/api/token", 9000, "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded"), "grant_type=client_credentials&client_id=${enc(id)}&client_secret=${enc(sec)}")
        } catch (e: NetErr) { throw NetErr(if (e.status == 400 || e.status == 401) "Client ID / Client Secret Spotify tidak valid" else "Tidak bisa terhubung ke Spotify (${e.message})") }
        val tk = j.s("access_token")
        if (tk.isEmpty()) throw NetErr("Spotify tidak mengembalikan token")
        OnSet.spTok = tk; OnSet.spExp = System.currentTimeMillis() + maxOf(60.0, (if (j.has("expires_in")) j.n("expires_in") else 3600.0) - 60) .toLong() * 1000; OnSet.spKey = id + sec
        return tk
    }

    suspend fun get(path: String, retry: Boolean = false): JSONObject {
        val tk = token()
        try {
            return Net.obj("https://api.spotify.com/v1$path", 9000, headers = mapOf("Authorization" to "Bearer $tk"))
        } catch (e: NetErr) {
            if (e.status == 401 && !retry) { OnSet.spTok = ""; return get(path, true) }
            if (e.status == 429) throw NetErr("Spotify membatasi permintaan (429). Coba lagi sebentar lagi")
            if (e.status == 403) throw NetErr("Spotify menolak akses (403). Akun developer Spotify mungkin perlu Premium / aplikasi belum aktif")
            throw NetErr("Spotify gagal (${e.message})")
        }
    }

    private fun img(a: JSONArray?): String = a?.let { (it.optJSONObject(0) ?: it.optJSONObject(1))?.s("url") } ?: "" // urutan pertama = terbesar (640 px)
    private fun names(a: JSONArray?): String = a?.mapObj { it.s("name") }?.joinToString(", ") ?: ""

    fun tracks(j: JSONObject?): List<OItem> = j?.o("tracks")?.a("items")?.mapObj { x ->
        if (x.s("id").isEmpty()) null else OItem("song", key = "sp:" + x.s("id"), src = "sp", sp = x.s("id"), pv = x.s("preview_url"), t = x.s("name"), a = names(x.a("artists")).ifEmpty { "Unknown" }, al = x.o("album")?.s("name") ?: "", dur = knDur(x.n("duration_ms") / 1000), img = img(x.o("album")?.a("images")))
    } ?: emptyList()

    suspend fun search(qs: String, kind: String): SearchRes {
        val ty = if (kind == "album") "album" else if (kind == "artist") "artist" else "track"
        val j = get("/search?q=${enc(qs)}&type=$ty&limit=10")
        if (ty == "track") return SearchRes(tracks(j), null, "Spotify")
        if (ty == "album") return SearchRes(j.o("albums")?.a("items")?.mapObj { x ->
            if (x.s("id").isEmpty()) null else OItem("album", src = "sp", id = x.s("id"), name = x.s("name"), artist = names(x.a("artists")), img = img(x.a("images")), n = x.n("total_tracks").toInt(), year = x.s("release_date").take(4))
        } ?: emptyList(), null, "Spotify")
        return SearchRes(j.o("artists")?.a("items")?.mapObj { x ->
            if (x.s("id").isEmpty()) null else OItem("artist", src = "sp", id = x.s("id"), name = x.s("name"), img = img(x.a("images")), sub = x.o("followers")?.n("total")?.toLong() ?: 0)
        } ?: emptyList(), null, "Spotify")
    }

    suspend fun album(it: OItem): Detail {
        val j = get("/albums/${enc(it.id)}")
        val im = img(j.a("images")).ifEmpty { it.img }
        val nm = j.s("name").ifEmpty { it.name }
        return Detail(nm, names(j.a("artists")), im, j.o("tracks")?.a("items")?.mapObj { x ->
            if (x.s("id").isEmpty()) null else OItem("song", key = "sp:" + x.s("id"), src = "sp", sp = x.s("id"), pv = x.s("preview_url"), t = x.s("name"), a = names(x.a("artists")), al = nm, dur = knDur(x.n("duration_ms") / 1000), img = im)
        } ?: emptyList())
    }

    suspend fun artist(it: OItem): Detail {
        val j = get("/search?q=${enc("artist:\"" + it.name + "\"")}&type=track&limit=10")
        return Detail(it.name, "", it.img, tracks(j))
    }
}

// ---------------- Deezer ----------------
object Dz {
    suspend fun get(p: String, ms: Int = 8000): JSONObject {
        val j = try { Net.obj("https://api.deezer.com$p", ms) } catch (e: NetErr) { throw NetErr("Deezer tidak bisa dihubungi (${e.message})") }
        val er = j.o("error")
        if (er != null) throw NetErr(if (Regex("quota", RegexOption.IGNORE_CASE).containsMatchIn(er.s("message")) || er.n("code") == 4.0) "Deezer membatasi permintaan, coba lagi sebentar lagi" else "Deezer: " + er.s("message").ifEmpty { "galat" })
        return j
    }
    private fun img(x: JSONObject?): String = x?.let { it.str2("cover_xl", "cover_big", "cover_medium", "cover", "picture_xl", "picture_big", "picture_medium", "picture") } ?: ""
    fun song(x: JSONObject): OItem = OItem("song", key = "dz:" + x.s("id"), src = "dz", xid = x.s("id"), pv = x.s("preview"), t = x.s("title").trim().ifEmpty { "Tanpa judul" }, a = x.o("artist")?.s("name")?.ifEmpty { "Unknown" } ?: "Unknown", al = x.o("album")?.s("title") ?: "", dur = knDur(x.n("duration")), img = img(x.o("album")))
    fun ok(x: JSONObject) = x.s("id").isNotEmpty() && x.opt("readable") != false

    suspend fun search(qs: String, kind: String, idx: Int = 0): SearchRes {
        if (kind == "video") return SearchRes(emptyList(), null, "Deezer")
        val ep = if (kind == "album") "/search/album" else if (kind == "artist") "/search/artist" else "/search"
        val lim = if (kind == "song") 25 else 12
        val j = get("$ep?q=${enc(qs)}&limit=$lim&index=$idx")
        val d = j.a("data") ?: JSONArray()
        val items = when (kind) {
            "album" -> d.mapObj { x -> if (x.s("id").isEmpty()) null else OItem("album", src = "dz", id = x.s("id"), name = x.s("title").ifEmpty { "Album" }, artist = x.o("artist")?.s("name") ?: "", img = img(x), n = x.n("nb_tracks").toInt()) }
            "artist" -> d.mapObj { x -> if (x.s("id").isEmpty()) null else OItem("artist", src = "dz", id = x.s("id"), name = x.s("name").ifEmpty { "Artis" }, img = img(x), sub = x.n("nb_fan").toLong()) }
            else -> d.mapObj { x -> if (ok(x)) song(x) else null }
        }
        return SearchRes(items, if (kind == "song" && d.length() >= lim && j.n("total") > idx + lim) Next("dz", qs, kind, idx = idx + lim) else null, "Deezer")
    }
    suspend fun more(nx: Next): SearchRes = search(nx.qs, nx.kind, nx.idx)

    suspend fun album(it: OItem): Detail {
        val j = get("/album/${enc(it.id)}")
        val im = img(j).ifEmpty { it.img }; val nm = j.s("title").ifEmpty { it.name }
        return Detail(nm, j.o("artist")?.s("name") ?: it.artist, im, j.o("tracks")?.a("data")?.mapObj { x -> if (ok(x)) song(x).also { s -> s.al = nm; s.img = im } else null } ?: emptyList())
    }
    suspend fun artist(it: OItem): Detail {
        val j = get("/artist/${enc(it.id)}/top?limit=30")
        return Detail(it.name, "", it.img, j.a("data")?.mapObj { x -> if (ok(x)) song(x) else null } ?: emptyList())
    }
}

// ---------------- iTunes ----------------
object It {
    private fun img(u: String?): String = (u ?: "").replace(Regex("/\\d+x\\d+(bb)?\\."), "/1000x1000bb.")
    private suspend fun get(p: String): List<JSONObject> {
        val j = try { Net.obj("https://itunes.apple.com$p${if (p.contains("?")) "&" else "?"}country=ID", 8000) } catch (e: NetErr) { throw NetErr("iTunes tidak bisa dihubungi (${e.message})") }
        val a = j.a("results") ?: throw NetErr("iTunes: respons tidak dikenal")
        return a.mapObj { it }
    }
    private fun isSong(x: JSONObject) = x.s("trackId").isNotEmpty() && x.s("wrapperType") == "track" && (x.s("kind").isEmpty() || x.s("kind") == "song")
    fun song(x: JSONObject): OItem = OItem("song", key = "it:" + x.s("trackId"), src = "it", xid = x.s("trackId"), pv = x.s("previewUrl"), t = x.s("trackName").trim().ifEmpty { "Tanpa judul" }, a = x.s("artistName").ifEmpty { "Unknown" }, al = x.s("collectionName"), dur = knDur(x.n("trackTimeMillis") / 1000), img = img(x.s("artworkUrl100").ifEmpty { x.s("artworkUrl60") }))

    suspend fun search(qs: String, kind: String): SearchRes {
        if (kind == "video") return SearchRes(emptyList(), null, "iTunes")
        val en = if (kind == "album") "album" else if (kind == "artist") "musicArtist" else "song"
        val lim = if (kind == "song") 25 else 12
        val r = get("/search?term=${enc(qs)}&media=music&entity=$en&limit=$lim")
        val items = when (kind) {
            "album" -> r.filter { it.s("collectionId").isNotEmpty() && it.s("wrapperType") == "collection" }.map { x -> OItem("album", src = "it", id = x.s("collectionId"), name = x.s("collectionName").ifEmpty { "Album" }, artist = x.s("artistName"), img = img(x.s("artworkUrl100")), n = x.n("trackCount").toInt(), year = x.s("releaseDate").take(4)) }
            "artist" -> r.filter { it.s("artistId").isNotEmpty() && it.s("wrapperType") == "artist" }.map { x -> OItem("artist", src = "it", id = x.s("artistId"), name = x.s("artistName").ifEmpty { "Artis" }) }
            else -> r.filter { isSong(it) }.map { song(it) }
        }
        return SearchRes(items, null, "iTunes")
    }
    suspend fun album(it: OItem): Detail {
        val r = get("/lookup?id=${enc(it.id)}&entity=song")
        val c = r.firstOrNull { x -> x.s("wrapperType") == "collection" } ?: JSONObject()
        val im = img(c.s("artworkUrl100")).ifEmpty { it.img }; val nm = c.s("collectionName").ifEmpty { it.name }
        return Detail(nm, c.s("artistName").ifEmpty { it.artist }, im, r.filter { isSong(it) }.map { x -> song(x).also { s -> s.al = nm; s.img = im.ifEmpty { img(x.s("artworkUrl100")) } } })
    }
    suspend fun artist(it: OItem): Detail {
        val r = get("/lookup?id=${enc(it.id)}&entity=song&limit=30")
        return Detail(it.name, "", it.img, r.filter { isSong(it) }.map { song(it) })
    }
}

// ---------------- Audius ----------------
object Au {
    private const val BASE = "https://api.audius.co/v1"
    fun q(): String = "app_name=DreamingMusic" + (if (OnSet.aukey.isNotEmpty()) "&api_key=" + enc(OnSet.aukey) else "")
    private suspend fun get(p: String): JSONObject = try { Net.obj(BASE + p + (if (p.contains("?")) "&" else "?") + q(), 9000) }
    catch (e: NetErr) { throw NetErr(if (e.status == 401 || e.status == 403) "Audius butuh API key (isi di Pengaturan online)" else if (e.status == 429) "Audius membatasi permintaan, coba lagi sebentar lagi" else "Audius tidak bisa dihubungi (${e.message})") }
    private fun art(o: JSONObject?): String = o?.str2("1000x1000", "480x480", "150x150") ?: ""
    private fun song(x: JSONObject) = OItem("song", key = "au:" + x.s("id"), src = "au", xid = x.s("id"), t = x.s("title").trim().ifEmpty { "Tanpa judul" }, a = x.o("user")?.s("name")?.ifEmpty { "Unknown" } ?: "Unknown", dur = knDur(x.n("duration")), img = art(x.o("artwork")))
    private fun ok(x: JSONObject) = x.s("id").isNotEmpty() && x.opt("is_streamable") != false && x.o("access")?.opt("stream") != false

    suspend fun search(qs: String, kind: String): SearchRes {
        if (kind == "song") { val j = get("/tracks/search?query=${enc(qs)}&limit=25"); return SearchRes(j.a("data")?.mapObj { x -> if (ok(x)) song(x) else null } ?: emptyList(), null, "Audius") }
        if (kind == "artist") { val j = get("/users/search?query=${enc(qs)}&limit=12"); return SearchRes(j.a("data")?.mapObj { x -> if (x.s("id").isEmpty()) null else OItem("artist", src = "au", id = x.s("id"), name = x.s("name").ifEmpty { x.s("handle").ifEmpty { "Artis" } }, img = art(x.o("profile_picture")), sub = x.n("follower_count").toLong()) } ?: emptyList(), null, "Audius") }
        return SearchRes(emptyList(), null, "Audius")
    }
    suspend fun artist(it: OItem): Detail { val j = get("/users/${enc(it.id)}/tracks?limit=30"); return Detail(it.name, "", it.img, j.a("data")?.mapObj { x -> if (ok(x)) song(x) else null } ?: emptyList()) }
    fun res(t: Track) = Res("", "Audius", listOf(Cand("$BASE/tracks/${enc(t.xid)}/stream?${q()}", "audio/mpeg", "MP3", 0)), emptyList(), emptyList(), t.t, t.a, t.durS.toInt())
}

// ---------------- MusicBrainz ----------------
object Mb {
    private const val UA = "DreamingMusic/1.0 (https://github.com/testerrainych-jpg/dreaming-music-native)"
    private val gate = Mutex()
    private var lastReq = 0L
    /** MusicBrainz hanya mengizinkan ~1 permintaan per detik: antrekan semua permintaan. */
    private suspend fun get(p: String): JSONObject = gate.withLock {
        var err: NetErr? = null
        for (i in 0..2) {
            val w = lastReq + 1100 - System.currentTimeMillis()
            if (w > 0) delay(w)
            try {
                val r = Net.obj("https://musicbrainz.org/ws/2$p${if (p.contains("?")) "&" else "?"}fmt=json", 9000, headers = mapOf("User-Agent" to UA, "Accept" to "application/json"))
                lastReq = System.currentTimeMillis()
                return@withLock r
            } catch (e: NetErr) {
                err = e
                val busy = e.status == 503 || e.status == 429
                lastReq = System.currentTimeMillis() + (if (busy) 1500 else 0)   // dibatasi: tunggu lebih lama, lalu coba lagi
                if (!busy) break
            }
        }
        throw NetErr(if (err?.status == 503 || err?.status == 429) "MusicBrainz membatasi permintaan, coba lagi sebentar lagi" else "MusicBrainz tidak bisa dihubungi (${err?.message})")
    }
    private fun name(a: JSONArray?): String = a?.mapObj { x -> (x.s("name").ifEmpty { x.o("artist")?.s("name") ?: "" }).ifEmpty { null } }?.joinToString(", ") ?: ""
    private fun cover(rid: String) = if (rid.isEmpty()) "" else "https://coverartarchive.org/release/$rid/front-1200"
    private fun toks(qs: String): List<String> = qs.replace(Regex("[+\\-&|!(){}\\[\\]^\"~*?:\\\\/]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(6)

    private fun song(x: JSONObject): OItem? {
        val id = x.s("id"); if (id.isEmpty()) return null
        val rel = x.a("releases")?.optJSONObject(0)
        return OItem("song", key = "mb:$id", src = "mb", xid = id, t = x.s("title").trim().ifEmpty { "Tanpa judul" }, a = name(x.a("artist-credit")).ifEmpty { "Unknown" }, al = rel?.s("title") ?: "", dur = knDur(x.n("length") / 1000), img = cover(rel?.s("id") ?: ""))
    }

    suspend fun search(qs: String, kind: String): SearchRes {
        val tk = toks(qs)
        if (kind == "video" || tk.isEmpty()) return SearchRes(emptyList(), null, "MusicBrainz")
        if (kind == "song") {
            val q = tk.joinToString(" AND ") { "(recording:$it OR artist:$it OR release:$it)" }
            val j = get("/recording?query=${enc(q)}&limit=25")
            val seen = HashSet<String>()
            val l = (j.a("recordings") ?: JSONArray()).mapObj { x -> song(x) }.filter { seen.add(knNorm(it.t) + "|" + knNorm(knFirstArtist(it.a))) }
            return SearchRes(l, null, "MusicBrainz")
        }
        if (kind == "album") {
            val q = tk.joinToString(" AND ") { "(release:$it OR artist:$it)" }
            val j = get("/release?query=${enc(q)}&limit=20")
            val seen = HashSet<String>()
            val l = (j.a("releases") ?: JSONArray()).mapObj { it }.sortedByDescending { if (it.s("status") == "Official") 1 else 0 }.mapNotNull { x ->
                val id = x.s("id"); if (id.isEmpty()) return@mapNotNull null
                val nm = x.s("title").ifEmpty { "Album" }; val ar = name(x.a("artist-credit"))
                if (!seen.add(knNorm(nm) + "|" + knNorm(knFirstArtist(ar)))) return@mapNotNull null
                OItem("album", src = "mb", id = id, name = nm, artist = ar, img = cover(id), n = x.n("track-count").toInt(), year = x.s("date").take(4))
            }
            return SearchRes(l, null, "MusicBrainz")
        }
        val q = tk.joinToString(" AND ") { "artist:$it" }
        val j = get("/artist?query=${enc(q)}&limit=12")
        return SearchRes((j.a("artists") ?: JSONArray()).mapObj { x -> if (x.s("id").isEmpty()) null else OItem("artist", src = "mb", id = x.s("id"), name = x.s("name").ifEmpty { "Artis" }) }, null, "MusicBrainz")
    }

    /** Lagu-lagu seorang artis (urutan sesuai skor MusicBrainz). */
    suspend fun artist(it: OItem): Detail {
        val j = get("/recording?query=${enc("arid:" + it.id)}&limit=40")
        val seen = HashSet<String>()
        val l = (j.a("recordings") ?: JSONArray()).mapObj { x -> song(x) }.filter { seen.add(knNorm(it.t) + "|" + knNorm(knFirstArtist(it.a))) }
        return Detail(it.name, "", it.img, l, "Daftar lagu diambil dari MusicBrainz; audionya dicari di YouTube saat diputar.")
    }

    /** Isi sebuah rilisan (album) berdasarkan id MusicBrainz. */
    suspend fun release(it: OItem): Detail {
        val d = get("/release/${enc(it.id)}?inc=recordings+artist-credits")
        val alb = d.s("title").ifEmpty { it.name }
        val ar = name(d.a("artist-credit")).ifEmpty { it.artist }
        val im = it.img.ifEmpty { cover(it.id) }
        val items = ArrayList<OItem>()
        d.a("media")?.each { m -> m.a("tracks")?.each { t ->
            val rec = t.o("recording")
            items.add(OItem("song", key = "mb:" + (rec?.s("id")?.ifEmpty { null } ?: t.s("id")), src = "mb", xid = rec?.s("id")?.ifEmpty { null } ?: t.s("id"), t = t.s("title").trim().ifEmpty { "Tanpa judul" }, a = name(t.a("artist-credit")).ifEmpty { ar.ifEmpty { "Unknown" } }, al = alb, dur = knDur((if (t.n("length") > 0) t.n("length") else (rec?.n("length") ?: 0.0)) / 1000), img = im))
        } }
        return Detail(alb, ar, im, items, "Daftar lagu diambil dari MusicBrainz; audionya dicari di YouTube saat diputar.")
    }

    suspend fun albumTracks(it: OItem): Detail? {
        val nm = knAlbumClean(it.name); val ar = knFirstArtist(it.artist)
        fun q1(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        val q = "release:\"${q1(nm)}\"" + (if (ar.isNotEmpty()) " AND artist:\"${q1(ar)}\"" else "")
        val j = get("/release?query=${enc(q)}&limit=8")
        val rel = (j.a("releases") ?: JSONArray()).mapObj { it }.filter { x ->
            x.s("id").isNotEmpty() && knNameEq(x.s("title"), nm) && (ar.isEmpty() || name(x.a("artist-credit")).isEmpty() || knNameEq(name(x.a("artist-credit")), ar) || (x.a("artist-credit")?.mapObj { c -> c }?.any { c -> knNameEq(c.s("name"), ar) } == true))
        }.sortedByDescending { if (it.s("status") == "Official") 1 else 0 }
        for (r in rel.take(2)) {
            val d = release(OItem("album", src = "mb", id = r.s("id"), name = nm, artist = it.artist, img = it.img))
            if (d.items.isNotEmpty()) return d
        }
        return null
    }
}

// ---------------- Internet Archive ----------------
object Ia {
    private fun cover(id: String) = "https://archive.org/services/img/${enc(id)}"
    private fun toks(qs: String): List<String> = qs.replace(Regex("[+\\-&|!(){}\\[\\]^\"~*?:\\\\/]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(6)
    private fun str(x: JSONObject, k: String): String {
        val v = x.opt(k)
        return when (v) { is JSONArray -> if (v.length() > 0) v.optString(0) else ""; null, JSONObject.NULL -> ""; else -> v.toString() }.trim()
    }
    private suspend fun get(p: String): JSONObject = try { Net.obj("https://archive.org$p", 10000) } catch (e: NetErr) { throw NetErr("Internet Archive tidak bisa dihubungi (${e.message})") }

    suspend fun search(qs: String, kind: String): SearchRes {
        val tk = toks(qs)
        if (kind == "artist" || kind == "video" || tk.isEmpty()) return SearchRes(emptyList(), null, "Internet Archive")
        val q = "(" + tk.joinToString(" AND ") + ") AND mediatype:audio"
        val j = get("/advancedsearch.php?q=${enc(q)}&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&sort%5B%5D=downloads%20desc&rows=25&page=1&output=json")
        val docs = j.o("response")?.a("docs") ?: JSONArray()
        val items = docs.mapObj { x ->
            val id = str(x, "identifier"); if (id.isEmpty()) return@mapObj null
            val t = str(x, "title").ifEmpty { id }; val a = str(x, "creator").ifEmpty { "Internet Archive" }
            if (kind == "album") OItem("album", src = "ia", id = id, name = t, artist = a, img = cover(id))
            else OItem("song", key = "ia:$id", src = "ia", xid = id, t = t, a = a, img = cover(id))
        }
        return SearchRes(items, null, "Internet Archive")
    }

    private fun len(v: String): Int {
        if (v.isEmpty()) return 0
        if (v.contains(":")) { var s = 0.0; for (p in v.split(":")) s = s * 60 + (p.toDoubleOrNull() ?: 0.0); return knDur(s) }
        return knDur(v.toDoubleOrNull() ?: 0.0)
    }

    private fun audioFiles(j: JSONObject): List<JSONObject> {
        val all = (j.a("files") ?: JSONArray()).mapObj { it }.filter { x -> x.s("name").isNotEmpty() && x.s("private") != "true" }
        val mp3 = all.filter { Regex("mp3", RegexOption.IGNORE_CASE).containsMatchIn(it.s("format")) }
        val l = if (mp3.isNotEmpty()) mp3 else all.filter { Regex("ogg vorbis", RegexOption.IGNORE_CASE).containsMatchIn(it.s("format")) }
        return l.sortedWith(compareBy({ x -> x.s("track").substringBefore('/').toIntOrNull() ?: 9999 }, { x -> x.s("name") }))
    }

    suspend fun album(it: OItem): Detail {
        val j = get("/metadata/${enc(it.id)}")
        val md = j.o("metadata")
        val nm = (md?.let { str(it, "title") } ?: "").ifEmpty { it.name }
        val ar = (md?.let { str(it, "creator") } ?: "").ifEmpty { it.artist }
        val im = it.img.ifEmpty { cover(it.id) }
        val items = audioFiles(j).map { f ->
            val file = f.s("name")
            val base = file.substringAfterLast('/').substringBeforeLast('.')
            OItem("song", key = "ia:" + it.id + "/" + file, src = "ia", xid = it.id + "/" + file, t = f.s("title").ifEmpty { base }, a = f.s("creator").ifEmpty { ar }, al = nm, dur = len(f.s("length")), img = im)
        }
        return Detail(nm, ar, im, items, if (items.isEmpty()) "Item ini tidak punya file audio yang bisa diputar." else "")
    }

    suspend fun res(t: Track): Res {
        var id = t.xid; var file = ""
        val i = id.indexOf('/')
        if (i > 0) { file = id.substring(i + 1); id = id.substring(0, i) }
        if (file.isEmpty()) {
            val f = audioFiles(get("/metadata/${enc(id)}")).firstOrNull() ?: throw NetErr("Item Internet Archive ini tidak punya file audio")
            file = f.s("name")
        }
        val u = "https://archive.org/download/${enc(id)}/" + file.split("/").joinToString("/") { enc(it) }
        val ogg = file.endsWith(".ogg", true)
        return Res("", "Internet Archive", listOf(Cand(u, if (ogg) "audio/ogg" else "audio/mpeg", if (ogg) "Vorbis" else "MP3", 0)), emptyList(), emptyList(), t.t, t.a, t.durS.toInt())
    }
}

// ---------------- Wikimedia Commons ----------------
object Wc {
    private const val UA = "DreamingMusic/1.0 (https://github.com/testerrainych-jpg/dreaming-music-native)"
    /** Wikimedia kadang membalas 200 dengan {"error":{"code":"cirrussearch-too-busy-error"}} saat beban tinggi: coba ulang sekali. */
    private suspend fun get(p: String): JSONObject {
        for (i in 0..2) {
            val j = try {
                Net.obj("https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2$p", 10000, headers = mapOf("User-Agent" to UA, "Accept" to "application/json"))
            } catch (e: NetErr) { throw NetErr(if (e.status == 429) "Wikimedia Commons membatasi permintaan, coba lagi sebentar lagi" else "Wikimedia Commons tidak bisa dihubungi (${e.message})") }
            val er = j.o("error") ?: return j
            val busy = er.s("code").contains("busy") || er.s("code").contains("ratelimit") || er.s("code").contains("maxlag")
            if (busy && i < 2) { delay(1400L); continue }
            throw NetErr(if (busy) "Pencarian Wikimedia Commons sedang sibuk, coba lagi sebentar lagi" else "Wikimedia Commons: " + er.s("info").take(80))
        }
        throw NetErr("Wikimedia Commons tidak merespons")
    }

    private fun isAudio(m: String): Boolean { val x = m.lowercase(); return (x.startsWith("audio/") && !x.contains("midi")) || x == "application/ogg" }
    private fun plain(h: String): String = h.replace(Regex("<[^>]*>"), " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace(Regex("\\s+"), " ").trim()
    private fun nm(t: String): String = t.removePrefix("File:").replace('_', ' ').replace(Regex("\\.[A-Za-z0-9]{2,5}$"), "").trim()

    suspend fun search(qs: String, kind: String): SearchRes {
        if (kind != "song" || qs.isBlank()) return SearchRes(emptyList(), null, "Wikimedia Commons")
        val j = get("&generator=search&gsrnamespace=6&gsrlimit=30&gsrsearch=${enc("$qs filetype:audio")}&prop=imageinfo&iiprop=${enc("url|mime|size|extmetadata")}")
        val pg = j.o("query")?.a("pages") ?: JSONArray()
        val rows = ArrayList<Pair<Int, OItem>>()
        for (i in 0 until pg.length()) {
            val x = pg.optJSONObject(i) ?: continue
            val ii = x.a("imageinfo")?.optJSONObject(0) ?: continue
            if (!isAudio(ii.s("mime"))) continue
            val id = x.n("pageid").toLong().toString()
            if (id == "0") continue
            val ar = plain(ii.o("extmetadata")?.o("Artist")?.s("value") ?: "")
            rows.add(x.n("index").toInt() to OItem("song", key = "wc:$id", src = "wc", xid = id, t = nm(x.s("title")).ifEmpty { "Tanpa judul" }, a = ar.ifEmpty { "Wikimedia Commons" }.take(80), al = "", dur = knDur(ii.n("duration")), img = ""))
        }
        return SearchRes(rows.sortedBy { it.first }.map { it.second }, null, "Wikimedia Commons")
    }

    /** Uji (hanya dipakai navigasi debug): jumlah halaman & awal respons mentah untuk satu varian kueri. */
    suspend fun probe(gs: String, ns: Int = 6, lim: Int = 10): String = try {
        val j = get("&generator=search&gsrnamespace=$ns&gsrlimit=$lim&gsrsearch=${enc(gs)}&prop=imageinfo&iiprop=${enc("url|mime|size|extmetadata")}")
        val pg = j.o("query")?.a("pages")
        "[$gs] halaman=${pg?.length()} mime1=${pg?.optJSONObject(0)?.a("imageinfo")?.optJSONObject(0)?.s("mime")} judul1=${pg?.optJSONObject(0)?.s("title")} mentah=" + j.toString().take(260)
    } catch (e: Throwable) { "[$gs] GAGAL ${e.message}" }

    suspend fun res(t: Track): Res {
        val j = get("&pageids=${enc(t.xid)}&prop=imageinfo&iiprop=${enc("url|mime")}")
        val ii = j.o("query")?.a("pages")?.optJSONObject(0)?.a("imageinfo")?.optJSONObject(0) ?: throw NetErr("Berkas tidak ditemukan di Wikimedia Commons")
        val u = ii.s("url")
        if (!u.startsWith("http")) throw NetErr("Wikimedia Commons tidak memberi alamat audio")
        val m = ii.s("mime").lowercase()
        val ogg = m.contains("ogg"); val flac = m.contains("flac"); val wav = m.contains("wav"); val webm = m.contains("webm")
        val mime = if (ogg) "audio/ogg" else if (flac) "audio/flac" else if (wav) "audio/wav" else if (webm) "audio/webm" else "audio/mpeg"
        val codec = if (ogg) "Vorbis" else if (flac) "FLAC" else if (wav) "WAV" else if (webm) "WebM" else "MP3"
        return Res("", "Wikimedia Commons", listOf(Cand(u, mime, codec, 0)), emptyList(), emptyList(), t.t, t.a, t.durS.toInt())
    }
}

// ---------------- gabungan: pencarian, detail, cocokkan, resolusi ----------------
object OnlineApi {
    suspend fun run(s: String, qs: String, kind: String): SearchRes = when (s) {
        "yt" -> Yt.search(qs, kind); "sp" -> Sp.search(qs, kind); "dz" -> Dz.search(qs, kind); "it" -> It.search(qs, kind)
        "mb" -> Mb.search(qs, kind); "ia" -> Ia.search(qs, kind); "wc" -> Wc.search(qs, kind); else -> Au.search(qs, kind)
    }

    class Out(val s: String, val r: SearchRes? = null, val err: Throwable? = null)

    suspend fun runSafe(s: String, qs: String, kind: String): Out = try { Out(s, run(s, qs, kind)) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Out(s, err = e) }

    suspend fun <T> soft(ms: Long, f: suspend () -> T): T = try { withTimeout(ms) { f() } } catch (e: TimeoutCancellationException) { throw NetErr("Waktu habis") }

    class Auto(val outs: List<Out>, val note: String = "")

    /** Otomatis: YouTube dulu (tunggu maks 4,5 dtk); bila gagal/kosong → Deezer → iTunes. */
    suspend fun auto(qs: String, kind: String): Auto = supervisorScope {
        val dzp = async { runSafe("dz", qs, kind) }
        var y: Out? = null
        if (Inst.alive()) y = try { soft(4500) { runSafe("yt", qs, kind) } } catch (e: CancellationException) { throw e } catch (e: Throwable) { null }
        if (y != null && y.err == null && y.r!!.items.isNotEmpty()) return@supervisorScope Auto(listOf(y))
        val why = if (y == null || y.err != null) "YouTube tidak bisa dihubungi / tidak merespons, jadi hasil diambil dari " else ""
        val d = dzp.await()
        if (d.err == null && d.r!!.items.isNotEmpty()) return@supervisorScope Auto(listOf(d), if (why.isNotEmpty()) why + "Deezer." else "")
        val i = runSafe("it", qs, kind)
        if (i.err == null && i.r!!.items.isNotEmpty()) return@supervisorScope Auto(listOf(i), if (why.isNotEmpty()) why.replace("YouTube", "YouTube dan Deezer") + "iTunes." else "")
        val ok = listOfNotNull(y, d, i).filter { it.err == null }
        if (ok.isNotEmpty()) return@supervisorScope Auto(listOf(ok[0]))
        Auto(listOf(y ?: Out("yt", err = NetErr("Server YouTube sedang tidak bisa dihubungi")), d, i))
    }

    suspend fun all(qs: String, kind: String): List<Out> = supervisorScope {
        val ss = listOf("yt", "it", "dz", "au", "mb", "ia", "wc") + (if (OnSet.spOk()) listOf("sp") else emptyList())
        ss.map { s -> async { try { soft(if (s == "yt") 10000 else if (s == "mb") 12000 else 8000) { runSafe(s, qs, kind) } } catch (e: CancellationException) { throw e } catch (e: Throwable) { Out(s, err = NetErr((KN_SN[s] ?: s) + " tidak merespons")) } } }.map { it.await() }
    }

    // ----- detail -----
    private suspend fun first(list: List<suspend () -> Detail?>, fail: String): Detail? {
        var err: Throwable? = null
        for (f in list) {
            try { val r = f(); if (r != null && r.items.isNotEmpty()) return r } catch (e: CancellationException) { throw e } catch (e: Throwable) { err = e }
        }
        if (err != null) throw NetErr(fail + " (" + (err.message ?: "").take(90) + "). Periksa koneksi atau coba lagi.")
        return null
    }

    private fun withNote(d: Detail, nm: String, note: String, img: String? = null) = Detail(nm.ifEmpty { d.name }, d.artist, (img ?: "").ifEmpty { d.img }, d.items, note)

    private suspend fun albumElse(it: OItem): Detail? {
        val nm = knAlbumClean(it.name); val ar = knFirstArtist(it.artist)
        val tries = listOf(if (nm.isNotEmpty()) "$ar $nm".trim() else "", nm).filter { it.isNotEmpty() }.distinct()
        fun okA(x: OItem) = knNameEq(x.name, nm) && (ar.isEmpty() || x.artist.isEmpty() || knNameEq(x.artist, ar))
        if (it.src != "dz") for (q in tries) try { val a = Dz.search(q, "album").items.firstOrNull { x -> okA(x) }; if (a != null) { val r = Dz.album(a); if (r.items.isNotEmpty()) return withNote(r, nm, "Daftar lagu diambil dari Deezer karena server YouTube tidak memberi isi album.") } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (it.src != "it") for (q in tries) try { val a = It.search(q, "album").items.firstOrNull { x -> okA(x) }; if (a != null) { val r = It.album(a); if (r.items.isNotEmpty()) return withNote(r, nm, "Daftar lagu diambil dari iTunes karena server YouTube tidak memberi isi album.") } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        return null
    }

    private suspend fun artistElse(it: OItem): Detail? {
        val nm = it.name
        if (it.src != "dz") try { val a = Dz.search(nm, "artist").items.firstOrNull { x -> knNameEq(x.name, nm) }; if (a != null) { val r = Dz.artist(a); if (r.items.isNotEmpty()) return Detail(nm, "", it.img.ifEmpty { r.img }, r.items, "Lagu teratas diambil dari Deezer karena server YouTube tidak memberi daftar lagu.") } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (it.src != "it") try { val a = It.search(nm, "artist").items.firstOrNull { x -> knNameEq(x.name, nm) }; if (a != null) { val r = It.artist(a); if (r.items.isNotEmpty()) return Detail(nm, "", it.img.ifEmpty { r.img }, r.items, "Lagu teratas diambil dari iTunes karena server YouTube tidak memberi daftar lagu.") } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        return null
    }

    private suspend fun artistBySearch(it: OItem): Detail {
        val r = Yt.search(it.name, "song")
        val f = r.items.filter { x -> knNameEq(x.a, it.name) }
        return Detail(it.name, "", it.img, if (f.isNotEmpty()) f else r.items, if (f.isNotEmpty()) "" else "Daftar ini hasil pencarian nama artis; mungkin ada lagu artis lain.")
    }

    private suspend fun albumSp(it: OItem): Detail? {
        if (!OnSet.spOk() || it.src == "sp") return null
        val nm = knAlbumClean(it.name); val ar = knFirstArtist(it.artist)
        val l = Sp.search("$ar $nm".trim(), "album").items
        val a = l.firstOrNull { x -> knNameEq(x.name, nm) && (ar.isEmpty() || x.artist.isEmpty() || knNameEq(x.artist, ar)) } ?: return null
        return withNote(Sp.album(a), nm, "Daftar lagu diambil dari Spotify karena server YouTube tidak memberi isi album.")
    }

    suspend fun albumTracks(it: OItem): Detail {
        val S = ArrayList<suspend () -> Detail?>()
        when (it.src) { "dz" -> S.add { Dz.album(it) }; "it" -> S.add { It.album(it) }; "sp" -> S.add { Sp.album(it) }; "mb" -> S.add { Mb.release(it) }; "ia" -> S.add { Ia.album(it) }; else -> S.add { Yt.album(it) } }
        S.add { albumElse(it) }; S.add { albumSp(it) }; S.add { Mb.albumTracks(it) }
        val r = first(S, "Tidak bisa memuat isi album")
        val nm = knAlbumClean(r?.name ?: it.name)
        return Detail(nm, r?.artist?.ifEmpty { null } ?: it.artist, r?.img?.ifEmpty { null } ?: it.img, r?.items ?: emptyList(), r?.note ?: "")
    }

    suspend fun artistTracks(it: OItem): Detail {
        val S = ArrayList<suspend () -> Detail?>()
        when (it.src) { "dz" -> S.add { Dz.artist(it) }; "it" -> S.add { It.artist(it) }; "au" -> S.add { Au.artist(it) }; "sp" -> S.add { Sp.artist(it) }; "mb" -> S.add { Mb.artist(it) }; else -> S.add { Yt.artist(it) } }
        S.add { artistElse(it) }
        if (it.src != "au" && it.src != "mb") S.add { artistBySearch(it) }
        val r = first(S, "Tidak bisa memuat lagu artis")
        return Detail(r?.name ?: it.name, "", r?.img?.ifEmpty { null } ?: it.img, r?.items ?: emptyList(), r?.note ?: "")
    }

    // ----- pencocokan ke video YouTube -----
    fun score(t: String, a: String, dur: Int, x: OItem): Int {
        val nt = knNorm(t); val na = knNorm(a.split(Regex("\\s*[,&;]\\s*"))[0]); val xt = knNorm(x.t); val xa = knNorm(x.a)
        var s = 0
        if (xt == nt) s += 40 else if (xt.isNotEmpty() && nt.isNotEmpty() && (xt.contains(nt) || nt.contains(xt))) s += 22
        if (na.isNotEmpty() && (xa.contains(na) || na.contains(xa) || xt.contains(na))) s += 18
        if (dur > 0 && x.dur > 0) { val d = abs(dur - x.dur); s += if (d <= 2) 40 else if (d <= 5) 28 else if (d <= 10) 12 else if (d > 40) -30 else 0 }
        val bad = Regex("live|cover|karaoke|instrumental|remix|slowed|sped", RegexOption.IGNORE_CASE)
        if (bad.containsMatchIn(x.t) && !bad.containsMatchIn(t)) s -= 25
        return s
    }

    suspend fun matchVid(title: String, artist: String, dur: Int, known: String = ""): String {
        if (known.isNotEmpty()) return known
        val a1 = artist.split(Regex("\\s*[,&;]\\s*"))[0]
        val qs = "$a1 $title".trim()
        var items: List<OItem> = emptyList()
        try { items = Yt.search(qs, "song").items } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (items.isEmpty()) try { items = Yt.search("$qs audio", "video").items } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        if (items.isEmpty()) throw NetErr("Tidak menemukan versi YouTube untuk lagu ini")
        return items.sortedByDescending { score(title, artist, dur, it) }[0].vid
    }

    suspend fun match(t: Track): String {
        if (t.vid.isNotEmpty()) return t.vid
        val v = matchVid(t.t, t.a, t.durS.toInt())
        t.vid = v
        return v
    }

    // ----- resolusi stream -----
    private fun codec(mime: String): String = when {
        Regex("opus", RegexOption.IGNORE_CASE).containsMatchIn(mime) -> "Opus"
        Regex("mp4a|aac|m4a", RegexOption.IGNORE_CASE).containsMatchIn(mime) -> "AAC"
        Regex("vorbis", RegexOption.IGNORE_CASE).containsMatchIn(mime) -> "Vorbis"
        Regex("mp3", RegexOption.IGNORE_CASE).containsMatchIn(mime) -> "MP3"
        else -> "Audio"
    }
    private fun pick(l: List<Cand>): List<Cand> {
        fun sc(x: Cand): Double {
            var s = when (x.codec) { "Opus" -> 30.0; "AAC" -> 27.0; else -> 5.0 }
            s -= abs((if (x.kbps > 0) x.kbps else 128) - 140) / 8.0
            if (x.kbps > 210) s -= 25
            return s
        }
        return l.sortedByDescending { sc(it) }
    }

    private fun pipStream(j: JSONObject, b: String): Res {
        val raw = (j.a("audioStreams") ?: JSONArray()).mapObj { it }.filter { it.s("url").isNotEmpty() && it.opt("videoOnly") != true }
        var au = raw.filter { it.s("audioTrackType").isEmpty() || Regex("original", RegexOption.IGNORE_CASE).containsMatchIn(it.s("audioTrackType")) }
        if (au.isEmpty()) au = raw
        val cands = pick(au.map { x ->
            val kb = Math.round(x.n("bitrate") / 1000).toInt().let { v -> if (v > 0) v else (Regex("\\d+").find(x.s("quality"))?.value?.toIntOrNull() ?: 0) }
            Cand(knAbs(x.s("url"), b), x.s("mimeType"), codec(x.s("mimeType") + " " + x.s("codec") + " " + x.s("format")), kb)
        })
        val subs = (j.a("subtitles") ?: JSONArray()).mapObj { s -> if (s.s("url").isEmpty()) null else Sub(knAbs(s.s("url"), b), s.s("name").ifEmpty { s.s("code") }, s.s("code"), s.optBoolean("autoGenerated"), s.s("mimeType")) }
        return Res(b, "Piped", cands, subs, Yt.pipItems(j.a("relatedStreams"), "song"), j.s("title"), j.s("uploader"), knDur(j.n("duration")))
    }

    private fun invStream(j: JSONObject, b: String): Res {
        val au = (j.a("adaptiveFormats") ?: JSONArray()).mapObj { it }.filter { it.s("url").isNotEmpty() && it.s("type").startsWith("audio/") }
        val cands = pick(au.map { x -> Cand(knAbs(x.s("url"), b), x.s("type"), codec(x.s("type")), Math.round(x.n("bitrate") / 1000).toInt()) })
        val subs = (j.a("captions") ?: JSONArray()).mapObj { c -> if (c.s("url").isEmpty()) null else Sub(knAbs(c.s("url"), b), c.s("label").ifEmpty { c.s("language_code") }, c.s("language_code"), Regex("auto", RegexOption.IGNORE_CASE).containsMatchIn(c.s("label")), "text/vtt") }
        val rel = (j.a("recommendedVideos") ?: JSONArray()).mapObj { x -> if (x.s("videoId").isNotEmpty() && x.n("lengthSeconds") > 0) Yt.invSong(x) else null }
        return Res(b, "Invidious", cands, subs, rel, j.s("title"), j.s("author"), knDur(j.n("lengthSeconds")))
    }

    private suspend fun resolveYt(t: Track, ex: String?): Res {
        Inst.ready()
        val vid = match(t)
        var r: Res? = null
        var e1: Throwable? = null
        try {
            val x = Inst.race("pip", ex) { b ->
                val j = Net.obj("$b/streams/$vid", 10000)
                if (j.has("error") && j.s("error").isNotEmpty()) throw NetErr(j.s("message").ifEmpty { "Server menolak" })
                if ((j.a("audioStreams")?.length() ?: 0) == 0) throw NetErr("Tidak ada aliran audio")
                j
            }
            r = pipStream(x.second, x.first)
        } catch (e: CancellationException) { throw e } catch (e: Throwable) { e1 = e }
        if (r == null || r.cands.isEmpty()) {
            try {
                val x = Inst.race("inv", ex) { b ->
                    val j = Net.obj("$b/api/v1/videos/$vid?local=true", 10000)
                    if (j.s("error").isNotEmpty()) throw NetErr(j.s("error"))
                    if ((j.a("adaptiveFormats") ?: JSONArray()).mapObj { it }.none { it.s("type").startsWith("audio/") }) throw NetErr("Tidak ada aliran audio")
                    j
                }
                r = invStream(x.second, x.first)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { if (e1 == null) e1 = e }
        }
        if (r == null || r.cands.isEmpty()) throw NetErr("Tidak bisa mengambil audio dari YouTube saat ini (${e1?.message ?: "semua server gagal"}). Coba lagi nanti atau isi instance sendiri di Pengaturan online.")
        return r
    }

    /** Cadangan bila YouTube gagal: cari lagu yang SAMA PERSIS (judul, artis, durasi) di Audius yang memberi stream penuh. Pratinjau 30 detik tidak pernah dipakai. */
    private suspend fun fullAlt(t: Track): Res? {
        val a1 = t.a.split(Regex("\\s*[,&;]\\s*"))[0]; val qs = "$a1 ${t.t}".trim()
        val c = try { Au.search(qs, "song").items } catch (e: CancellationException) { throw e } catch (e: Throwable) { return null }
        val nt = knNorm(t.t); val na = knNorm(a1); val dur = t.durS.toInt()
        val m = c.filter { x ->
            val xa = knNorm(x.a)
            val am = na.isNotEmpty() && xa.isNotEmpty() && (xa.contains(na) || na.contains(xa))
            val dm = dur > 0 && x.dur > 0 && abs(dur - x.dur) <= 3
            nt.isNotEmpty() && knNorm(x.t) == nt && (am || dm) && (dur <= 0 || x.dur <= 0 || abs(dur - x.dur) <= 8)
        }.maxByOrNull { score(t.t, t.a, dur, it) } ?: return null
        val tmp = Track(0L); tmp.xid = m.xid; tmp.t = m.t; tmp.a = m.a; tmp.durS = m.dur.toFloat()
        return Au.res(tmp)
    }

    suspend fun resolve(t: Track, ex: String? = null): Res {
        if (t.xid.isNotEmpty()) when (t.src) { "au" -> return Au.res(t); "ia" -> return Ia.res(t); "wc" -> return Wc.res(t) }
        var ye: Throwable? = null
        if (Inst.alive()) {
            try { return soft(if (t.src == "dz" || t.src == "it" || t.src == "sp" || t.src == "mb") 14000 else 18000) { resolveYt(t, ex) } } catch (e: CancellationException) { throw e } catch (e: Throwable) { ye = e }
        } else ye = NetErr("Tidak bisa mengambil audio dari YouTube saat ini (semua server gagal). Coba lagi nanti atau isi server sendiri di Pengaturan online.")
        try { fullAlt(t)?.let { return it } } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        throw ye ?: NetErr("Gagal")
    }
}
