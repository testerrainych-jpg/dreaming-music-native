package com.dreaming.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

/** Hasil pencarian satu jenis (lagu / video / album / artis). */
class KRes {
    var items by mutableStateOf<List<OItem>>(emptyList())
    var next by mutableStateOf<Next?>(null)
    var busy by mutableStateOf(false)
    var moreBusy by mutableStateOf(false)
    var err by mutableStateOf("")
    var via by mutableStateOf("")
    var note by mutableStateOf("")
    var done by mutableStateOf(false)
}

class DetailSt(val item: OItem) {
    var busy by mutableStateOf(true)
    var err by mutableStateOf("")
    var d by mutableStateOf<Detail?>(null)
}

val SQ_KINDS = listOf("all" to "Semua", "song" to "Lagu", "video" to "Video", "album" to "Album", "artist" to "Artis")

object Sq {
    var open by mutableStateOf(false)
    var mode by mutableStateOf("home")
    var q by mutableStateOf("")
    var kind by mutableStateOf("all")
    var hist by mutableStateOf<List<String>>(emptyList())
    var sugs by mutableStateOf<List<String>>(emptyList())
    var lbFrom by mutableStateOf(false)
    var fieldFocus by mutableStateOf(false)
    var noFocus = false   // uji: jangan autofokus kolom cari
    var focusTick by mutableIntStateOf(0)
    val res = mutableStateMapOf<String, KRes>()
    val det = mutableStateListOf<DetailSt>()
    private var stamp = 0
    private var sugJob: Job? = null
    private var histLoaded = false

    fun loadHist() {
        if (histLoaded) return
        histLoaded = true
        try { val a = JSONArray(Dm.str("kn_hist", "[]")); hist = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } } catch (e: Throwable) { }
    }
    private fun saveHist() { Dm.putStr("kn_hist", JSONArray(hist).toString()) }
    fun addHist(s: String) { hist = (listOf(s) + hist.filter { !it.equals(s, true) }).take(14); saveHist() }
    fun delHist(s: String) { hist = hist.filter { it != s }; saveHist() }
    fun clearHist() { hist = emptyList(); saveHist() }

    fun srcLabel(): String = KN_SRC.firstOrNull { it.first == OnSet.src }?.second ?: "Otomatis"

    fun kindsFor(k: String): List<String> = if (k == "all") listOf("song", "album", "artist") else listOf(k)

    fun typed(v: String) {
        q = v
        if (det.isNotEmpty()) det.clear()
        sugJob?.cancel()
        if (v.isBlank()) { mode = "home"; sugs = emptyList(); return }
        mode = "sug"
        val s = v.trim()
        sugJob = AppScope.launch {
            delay(280)
            val l = try { Yt.suggest(s) } catch (e: CancellationException) { throw e } catch (e: Throwable) { emptyList() }
            if (q.trim() == s && mode == "sug") sugs = l
        }
    }

    fun submit(text: String, hist: Boolean = true) {
        val s = text.trim()
        if (s.isEmpty()) return
        sugJob?.cancel()
        q = s
        if (hist) addHist(s)
        stamp++
        res.clear(); det.clear()
        mode = "res"
        for (k in kindsFor(kind)) fetchKind(k)
    }

    fun pickKind(k: String) {
        kind = k
        if (mode == "res" || det.isNotEmpty()) { det.clear(); mode = "res"; for (x in kindsFor(k)) fetchKind(x) }
    }

    fun fetchKind(k: String, force: Boolean = false) {
        val qs = q.trim()
        if (qs.isEmpty()) return
        val old = res[k]
        if (old != null && (old.busy || (old.done && old.err.isEmpty() && !force))) return
        val r = KRes(); r.busy = true; res[k] = r
        val my = stamp
        AppScope.launch {
            try {
                val src = if (k == "video") "yt" else OnSet.src
                var items: List<OItem> = emptyList(); var next: Next? = null; var via = ""; var note = ""
                when (src) {
                    "auto" -> {
                        val a = OnlineApi.auto(qs, k)
                        val ok = a.outs.firstOrNull { it.err == null && it.r != null }
                        if (ok == null) throw (a.outs.firstOrNull { it.err != null }?.err ?: NetErr("Pencarian gagal"))
                        items = ok.r!!.items; next = ok.r.next; via = ok.r.via; note = a.note
                    }
                    "all" -> {
                        val outs = OnlineApi.all(qs, k)
                        val oks = outs.filter { it.err == null && it.r != null }
                        if (oks.isEmpty()) throw (outs.firstOrNull { it.err != null }?.err ?: NetErr("Pencarian gagal"))
                        val seen = HashSet<String>(); val m = ArrayList<OItem>()
                        val lists = oks.map { it.r!!.items }
                        val mx = lists.maxOf { it.size }
                        for (i in 0 until mx) for (l in lists) {
                            val x = l.getOrNull(i) ?: continue
                            val dk = if (x.k == "song") knNorm(x.t) + "|" + knNorm(knFirstArtist(x.a)) else x.k + ":" + x.src + ":" + x.id
                            if (seen.add(dk)) m.add(x)
                        }
                        items = m; via = oks.joinToString(" + ") { it.r!!.via }
                        val bad = outs.filter { it.err != null }.map { KN_SN[it.s] ?: it.s }
                        if (bad.isNotEmpty()) note = "Tidak merespons: " + bad.joinToString(", ") + "."
                    }
                    else -> {
                        if (src == "sp" && !OnSet.spOk()) throw NetErr("Spotify belum diatur")
                        val o = OnlineApi.runSafe(src, qs, k)
                        if (o.err != null) throw o.err
                        items = o.r!!.items; next = o.r.next; via = o.r.via
                    }
                }
                if (my != stamp) return@launch
                r.items = items; r.next = next; r.via = via; r.note = note
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                if (my != stamp) return@launch
                r.err = e.message?.ifEmpty { null } ?: "Pencarian gagal"
            } finally { if (my == stamp) { r.busy = false; r.done = true } }
        }
    }

    fun more(k: String) {
        val r = res[k] ?: return
        val nx = r.next ?: return
        if (r.moreBusy) return
        r.moreBusy = true
        val my = stamp
        AppScope.launch {
            try {
                val sr = if (nx.src == "yt") Yt.more(nx) else Dz.more(nx)
                if (my != stamp) return@launch
                val seen = r.items.map { it.key.ifEmpty { it.k + it.src + it.id } }.toHashSet()
                r.items = r.items + sr.items.filter { seen.add(it.key.ifEmpty { it.k + it.src + it.id }) }
                r.next = sr.next
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { Ov.toast(e.message?.ifEmpty { null } ?: "Gagal memuat lagi") }
            finally { r.moreBusy = false }
        }
    }

    fun openDetail(x: OItem) {
        val d = DetailSt(x)
        det.add(d)
        loadDetail(d)
    }

    fun loadDetail(d: DetailSt) {
        d.busy = true; d.err = ""
        AppScope.launch {
            try {
                val r = if (d.item.k == "album") OnlineApi.albumTracks(d.item) else OnlineApi.artistTracks(d.item)
                d.d = r
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { d.err = e.message?.ifEmpty { null } ?: "Gagal memuat" }
            finally { d.busy = false }
        }
    }

    /** Tombol kembali: tutup detail, atau keluar dari layar. */
    fun back() {
        if (det.isNotEmpty()) { det.removeAt(det.size - 1); return }
        if (mode == "lbm" && !lbFrom) { mode = "home"; return }
        close()
    }

    fun close() { open = false; fieldFocus = false }
}

fun openSearch(q: String) {
    Sq.loadHist()
    closeNowPlaying()
    Ov.close()
    Sq.open = true
    if (q.isNotBlank()) { Sq.mode = "res"; Sq.submit(q) }
    else { if (Sq.mode == "lbm") Sq.mode = "home"; Sq.focusTick++ }
}

fun openLeaderboard(fromHome: Boolean = true) {
    Sq.loadHist()
    closeNowPlaying()
    Ov.close()
    Sq.open = true; Sq.mode = "lbm"; Sq.lbFrom = fromHome; Sq.det.clear()
    Lb.load(Lb.cc)
}

// ---------------- komponen kecil ----------------
@Composable
fun NetCover(url: String, px: Int, modifier: Modifier = Modifier, icon: String = "music") {
    val pal = LocalPal.current
    val bmp = rememberCover(if (url.startsWith("http")) "n:$url" else "", px)
    Box(modifier.background(pal.ch), contentAlignment = Alignment.Center) {
        if (bmp != null) Canvas(Modifier.fillMaxSize()) { drawCover(bmp, 0f, 0f, size.width, size.height) }
        else KIc(icon, 22f, LocalPal.current.pd)
    }
}

/** knBadge: lencana sumber hanya bila sumber "Semua digabung" atau bukan YouTube. */
private fun badgeOf(x: OItem): String = if (OnSet.src == "all" || x.src != "yt") (KN_LAB[x.src] ?: "") else ""

/** knPvHint + catatan hasil (knNoteHTML). */
private fun noteOf(note: String, l: List<OItem>): String {
    val pv = if (l.any { it.k == "song" && (it.src == "dz" || it.src == "it") }) "Lagu Deezer/iTunes diputar penuh dari YouTube bila tersedia; jika tidak, diputar pratinjau 30 detik." else ""
    return listOf(note, pv).filter { it.isNotEmpty() }.joinToString("\n")
}

fun playItems(list: List<OItem>, i: Int, from: String) {
    val songs = list.filter { it.k == "song" }
    val x = list.getOrNull(i) ?: return
    if (x.k != "song") return
    val ids = songs.map { Online.track(it).id }.toMutableList()
    val id = Online.track(x).id
    if (!ids.contains(id)) ids.add(id)
    Player.fromNext = from
    Player.play(id, ids)
}

/** knPlayRow: baris yang sedang diputar -> jeda/lanjut; selain itu putar daftar dari baris ini. */
private fun playRow(list: List<OItem>, x: OItem, from: String) {
    if (x.k != "song") return
    val tk = Online.known(x)
    if (tk != null && Player.cur == tk.id) {
        if (tk.on && (tk.err || tk.u.isEmpty())) playItems(list, maxOf(0, list.indexOf(x)), from) else Player.tg()
        return
    }
    playItems(list, maxOf(0, list.indexOf(x)), from)
}

private fun playAll(list: List<OItem>, from: String) {
    if (Player.mode == 1) Player.mode = 0
    playItems(list, 0, from)
}

private fun shuffleItems(list: List<OItem>, from: String) {
    val songs = list.filter { it.k == "song" }
    if (songs.isEmpty()) return
    Player.mode = 1
    playItems(songs, (Math.random() * songs.size).toInt(), from)
}

private fun KRes?.st(): String = if (this == null || !done) "load" else if (items.isEmpty() && err.isNotEmpty()) "err" else "ok"

// ---------------- baris & kartu ----------------
/** knRowHTML (lagu) / lbRowHTML (rank != 0, tanpa lencana, sub = artis · album). */
@Composable
private fun SongRowK(x: OItem, list: List<OItem>, from: String, rank: Int = 0) {
    val pal = LocalPal.current
    val tk = Online.known(x)
    val on = tk != null && Player.cur == tk.id
    KnRowBox(on, { playRow(list, x, from) }) {
        if (rank > 0) {
            val sz = when (rank) { 1 -> 19f; 2 -> 18f; 3 -> 17f; else -> 15f }
            val c = when (rank) { 1 -> Color(0xFFF0B020); 2 -> Color(0xFFA9B4C4); 3 -> Color(0xFFCF8A4A); else -> pal.tx.copy(alpha = .6f) }
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { T(rank.toString(), sz, color = c, weight = 700, align = TextAlign.Center, feat = "tnum", maxLines = 1, softWrap = false) }
        }
        KnThumb(x.img, 54f)
        if (rank > 0) KnTx(x.t, x.a + (if (x.al.isNotEmpty()) " · " + x.al else ""))
        else KnTx(x.t, x.a + (if (x.dur > 0) " · " + fm(x.dur * 1000L) else ""), badgeOf(x))
        KnIb("more", { itemMenu(x) }, sw = 3.4f, alpha = .8f)
    }
}

/** knRowHTML untuk album/artis. */
@Composable
private fun ItemRowK(x: OItem) {
    val artist = x.k == "artist"
    KnRowBox(false, { Sq.openDetail(x) }) {
        KnThumb(x.img, 54f, round = artist, icon = if (artist) "user" else "disc")
        val sub = if (artist) "Artis" + (if (x.sub > 0) " · " + knNum(x.sub) + " pengikut" else "")
        else "Album" + (if (x.artist.isNotEmpty()) " · " + x.artist else "") + (if (x.year.isNotEmpty()) " · " + x.year else "") + (if (x.n > 0) " · " + x.n + " lagu" else "")
        KnTx(x.name, sub, badgeOf(x))
    }
}

/** knCardHTML (.kn-card). */
@Composable
private fun CardK(x: OItem) {
    val artist = x.k == "artist"
    Column(Modifier.width(128.dp).plainClick { Sq.openDetail(x) }) {
        KnThumb(x.img, 128f, round = artist, rad = 12f, icon = if (artist) "user" else "disc", px = 256)
        T(x.name, 13f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        T(if (artist) "Artis" else x.artist.ifEmpty { "Album" }, 11.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

/** `.kn-top1`. */
@Composable
private fun Top1(top: OItem, sl: List<OItem>, from: String) {
    val pal = LocalPal.current
    val song = top.k == "song"
    val tk = if (song) Online.known(top) else null
    val pl = tk != null && Player.cur == tk.id && Player.playing
    val artist = top.k == "artist"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(pal.ch)
            .plainClick { if (song) playRow(sl, top, from) else Sq.openDetail(top) }.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        KnThumb(top.img, 84f, round = artist, rad = 14f, icon = if (artist) "user" else if (song) "music" else "disc", px = 256)
        if (song) KnTx(top.t, top.a + (if (top.dur > 0) " · " + fm(top.dur * 1000L) else ""), badgeOf(top), tsz = 18f, ssz = 13f)
        else KnTx(top.name, if (artist) "Artis" else "Album · " + top.artist, "", tsz = 18f, ssz = 13f)
        if (song) Box(Modifier.size(48.dp).tap { playRow(sl, top, from) }.clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) { KIc(if (pl) "pause" else "play", 22f, Color.White) }
    }
}

/** `.kn-hist`: riwayat / saran (ikon 14px opacity .55, teks 15px, tombol hapus opsional). */
@Composable
private fun KnHist(icon: String, text: String, onClick: () -> Unit, onDel: (() -> Unit)? = null) {
    val pal = LocalPal.current
    var held by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (held) hsl(pal.h, 30f, 50f, .12f) else Color.Transparent)
            .pointerInput(onClick) { detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }, onTap = { onClick() }) }
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.graphicsLayer { alpha = .55f }) { KIc(icon, 14f, pal.tx) }
        T(text, 15f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onDel != null) KnIb("x", onDel, box = 36f, ic = 16f, alpha = .6f, iconAlpha = .55f)
    }
}

/** knErrHTML. */
@Composable
private fun KnErrK(msg: String, onRetry: () -> Unit) {
    val sp = msg == "Spotify belum diatur"
    KnEm(if (sp) "Spotify belum diatur" else "Pencarian gagal", msg.ifEmpty { "Coba lagi nanti" }) {
        if (sp) KnBtn("Atur Spotify", { onlineSettingsSheet() }, icon = "sliders", fs = 15f)
        else { KnBtn("Coba lagi", onRetry, icon = "refresh", fs = 15f); KnBtn("Pengaturan", { onlineSettingsSheet() }, ghost = true, icon = "sliders", fs = 15f) }
    }
}

// ---------------- isi daftar ----------------
private fun LazyListScope.homeBody() {
    if (Sq.hist.isNotEmpty()) {
        item("hh") { KnH("Riwayat pencarian") }
        itemsIndexed(Sq.hist, key = { i, _ -> "h$i" }) { _, h -> KnHist("clock", h, { Sq.submit(h) }, { Sq.delHist(h) }) }
        item("hc") { Box(Modifier.padding(horizontal = 2.dp, vertical = 10.dp)) { KnBtn("Hapus riwayat", { Sq.clearHist() }, ghost = true) } }
    } else item("hn") { KnEm("Cari musik online", "Ketik judul lagu, album, atau nama artis.") }
    item("hnote") {
        val src = KN_SRC.firstOrNull { it.first == OnSet.src } ?: KN_SRC[0]
        val tail = " · " + src.third + ". Ganti lewat tombol Sumber di atas." + (if (OnSet.spOk()) "" else " Spotify bisa disambungkan lewat ikon pengaturan di kanan atas.")
        KnBodyNote("Sumber: " + src.second + tail, knRich("Sumber: " to false, src.second to true, tail to false))
    }
}

private fun LazyListScope.sugBody() {
    item("sq") { KnHist("search", "Cari “${Sq.q.trim()}”", { Sq.submit(Sq.q) }) }
    itemsIndexed(Sq.sugs, key = { i, _ -> "s$i" }) { _, s -> KnHist("search", s, { Sq.submit(s) }) }
}

private fun LazyListScope.resBody() {
    val k = Sq.kind
    val from = "Hasil pencarian"
    if (k == "all") {
        val s = Sq.res["song"]; val a = Sq.res["album"]; val r = Sq.res["artist"]
        val sts = listOf(s, a, r).map { it.st() }
        if (s != null && a != null && r != null && sts.all { it == "err" }) { item("er") { KnErrK(s.err) { Sq.submit(Sq.q, false) } }; return }
        if (sts.all { it == "load" }) { item("ld") { KnLoad() }; return }
        val sl = s?.items ?: emptyList(); val al = a?.items ?: emptyList(); val ar = r?.items ?: emptyList()
        val qn = knNorm(Sq.q)
        val top = ar.firstOrNull { knNorm(it.name) == qn } ?: sl.firstOrNull() ?: al.firstOrNull { knNorm(it.name) == qn } ?: ar.firstOrNull() ?: al.firstOrNull()
        val sLoad = s != null && sts[0] == "load"
        if (sl.isNotEmpty()) { val nt = noteOf(s?.note ?: "", sl); if (nt.isNotEmpty()) item("nt") { KnBodyNote(nt) } }
        if (top != null) {
            item("th") { KnH("Hasil teratas") }
            item("top") { Top1(top, sl, from) }
        }
        if (sl.isNotEmpty()) {
            item("sh") { KnH("Lagu") }
            itemsIndexed(sl.take(6), key = { i, _ -> "a$i" }) { _, x -> SongRowK(x, sl, from) }
            if (sl.size > 6) item("sa") { Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { KnBtn("Lihat semua lagu", { Sq.pickKind("song") }, Modifier.fillMaxWidth(), ghost = true) } }
        } else if (sLoad) { item("sh") { KnH("Lagu") }; item("sl") { KnLoad() } }
        if (al.isNotEmpty()) {
            item("ah") { KnH("Album") }
            item("al") { LazyRow(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 6.dp)) { itemsIndexed(al.take(10), key = { i, _ -> "al$i" }) { _, x -> CardK(x) } } }
        }
        if (ar.isNotEmpty()) {
            item("rh") { KnH("Artis") }
            item("ar") { LazyRow(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 6.dp)) { itemsIndexed(ar.take(10), key = { i, _ -> "ar$i" }) { _, x -> CardK(x) } } }
        }
        if (top == null && sl.isEmpty() && !sLoad && al.isEmpty() && ar.isEmpty()) {
            val e = if (s != null && s.err.isNotEmpty()) s.err else listOfNotNull(s, a, r).firstOrNull { it.err.isNotEmpty() && it.items.isEmpty() && it.done }?.err ?: ""
            item("er") { KnErrK(e) { Sq.submit(Sq.q, false) } }
        }
        return
    }
    val x = Sq.res[k]
    val st = x.st()
    if (x == null || st == "load") { item("ld") { KnLoad() }; return }
    if (st == "err") { item("er") { KnErrK(x.err) { Sq.fetchKind(k, true) } }; return }
    if (x.items.isEmpty()) { item("em") { KnEm("Tidak ada hasil", "Coba kata kunci lain.") }; return }
    if (k == "video" && OnSet.src != "yt" && OnSet.src != "auto" && OnSet.src != "all") item("vn") { KnBodyNote("Video selalu dicari dari YouTube.") }
    val nt = noteOf(x.note, x.items)
    if (nt.isNotEmpty()) item("nt") { KnBodyNote(nt) }
    val list = x.items
    if (k == "song" || k == "video") itemsIndexed(list, key = { i, _ -> "s$i" }) { _, y -> SongRowK(y, list, from) }
    else itemsIndexed(list, key = { i, _ -> "x$i" }) { _, y -> ItemRowK(y) }
    if (x.next != null) {
        if (x.moreBusy) item("mo") { KnLoad("Memuat…") }
        else item("mo") { Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) { KnBtn("Muat lainnya", { Sq.more(k) }, Modifier.fillMaxWidth(), ghost = true) } }
    }
}

private fun LazyListScope.detBody() {
    val d = Sq.det.lastOrNull() ?: return
    val x = d.item
    val dd = d.d
    val artist = x.k == "artist"
    val name = dd?.name?.ifEmpty { null } ?: x.name
    val img = dd?.img?.ifEmpty { null } ?: x.img
    val items = dd?.items ?: emptyList()
    val ok = !d.busy && d.err.isEmpty() && dd != null
    item("dh") {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, top = 6.dp, end = 2.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            KnThumb(img, 110f, round = artist, rad = 14f, icon = if (artist) "user" else "disc", px = 256)
            val sub = (if (artist) "Artis" else (dd?.artist?.ifEmpty { null } ?: x.artist.ifEmpty { "Album" })) + (if (ok && items.isNotEmpty()) " · ${items.size} lagu" else "")
            KnTx(name, sub, "", tsz = 19f, ssz = 13f, subMt = 3f)
        }
    }
    if (d.busy) { item("dl") { KnLoad("Memuat…") }; return }
    if (d.err.isNotEmpty()) { item("de") { KnEm("Gagal memuat", d.err) { KnBtn("Coba lagi", { Sq.loadDetail(d) }, icon = "refresh", fs = 15f) } }; return }
    if (items.isEmpty()) { item("dm") { KnEm("Kosong", "Tidak ada lagu ditemukan.") }; return }
    val from = name
    item("da") {
        Row(Modifier.padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KnBtn("Putar semua", { playAll(items, from) }, icon = "play")
            KnBtn("Acak", { shuffleItems(items, from) }, ghost = true, icon = "shuffle")
        }
    }
    val nt = noteOf(dd?.note ?: "", items)
    if (nt.isNotEmpty()) item("dn") { KnBodyNote(nt) }
    itemsIndexed(items, key = { i, _ -> "d$i" }) { _, y -> SongRowK(y, items, from) }
}

private fun LazyListScope.lbBody() {
    val c = Lb.cc
    val r = Lb.r(c)
    val its = r.items
    if (its.isEmpty()) {
        if (r.err.isNotEmpty() && !r.busy) item("lbe") { KnEm("Leaderboard belum bisa dimuat", r.err) { KnBtn("Coba lagi", { Lb.load(c, true) }, icon = "refresh", fs = 15f) } }
        else item("lbl") { KnLoad("Memuat lagu populer…") }
        return
    }
    val from = "Leaderboard " + Lb.name(c)
    val n = minOf(Lb.show, its.size)
    item("lba") {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KnBtn("Putar semua", { playAll(its, from) }, Modifier.weight(1f), icon = "play")
            KnBtn("Acak", { shuffleItems(its, from) }, Modifier.weight(1f), ghost = true, icon = "shuffle")
        }
    }
    if (r.err.isNotEmpty() && !r.busy) item("lber") { Box(Modifier.padding(top = 4.dp)) { KnErrBox("Gagal memperbarui: ${r.err} Menampilkan data tersimpan.") } }
    itemsIndexed(its.take(n), key = { i, _ -> "r$i" }) { i, x -> SongRowK(x, its, from, rank = i + 1) }
    if (n < its.size) item("lbmore") { Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) { KnBtn("Tampilkan lebih banyak (${its.size - n})", { Lb.show += 50 }, ghost = true) } }
    val nt = noteOf("", its)
    if (nt.isNotEmpty()) item("lbnt") { KnBodyNote(nt) }
}

// ---------------- sheet ----------------
fun countrySheet() {
    KnSh.show("Pilih negara", "lbc") {
        var f by remember { mutableStateOf("") }
        Field(f, { f = it }, placeholder = "Cari negara…", modifier = Modifier.padding(bottom = 6.dp))
        val q = f.trim().lowercase()
        val l = Lb.LBC.filter { q.isEmpty() || it.second.lowercase().contains(q) || it.first == q }
        if (l.isEmpty()) KnNote("Negara tidak ditemukan.")
        for ((code, nm) in l) KnItemCk(Lb.flag(code) + "  " + nm, "", Lb.cc == code) { Lb.pickCc(code); KnSh.close() }
    }
}

fun sourceSheet() {
    KnSh.show("Sumber pencarian", "src") {
        for ((id, lab, desc) in KN_SRC) KnItemCk(lab, desc, OnSet.src == id) {
            val ch = OnSet.src != id
            OnSet.src = id; OnSet.save(); KnSh.close()
            if (ch && (Sq.mode == "res" || Sq.det.isNotEmpty()) && Sq.q.isNotBlank()) Sq.submit(Sq.q, false)
        }
    }
}

fun itemMenu(x: OItem) {
    if (x.k != "song") return
    KnSh.show(x.t, "im") {
        val t = Online.track(x)
        KnItem("play", "Putar") { KnSh.close(); Player.fromNext = "Pencarian"; Player.play(t.id, listOf(t.id)) }
        KnItem("queue", "Putar berikutnya") { KnSh.close(); Player.queueNext(t) }
        KnItem("list", "Tambahkan ke antrean") { KnSh.close(); Player.queueAdd(t) }
        KnItem(if (t.sv) "trash" else "heart", if (t.sv) "Hapus dari pustaka" else "Simpan ke pustaka") { KnSh.close(); Online.save(t, !t.sv) }
        KnItem("pl", "Tambah ke playlist") { playlistSheet(t) }
        KnItem("share", "Bagi link") { shareSheet(t) }
        val lk = Online.anyLink(t)
        if (lk.isNotEmpty()) KnItem("link", "Salin link") { KnSh.close(); Ov.toast(if (Online.copy(lk)) "Link disalin ✓" else "Gagal menyalin link") }
    }
}

fun shareSheet(t: Track) {
    KnSh.show("Bagi link", "share") {
        val text = t.t + (if (t.a.isNotEmpty()) " — " + t.a else "")
        if (!t.on) { KnNote("Lagu dari perangkat tidak punya link untuk dibagikan."); return@show }
        val yt = Online.link(t, "yt"); val ytm = Online.link(t, "ytm"); val sp = Online.link(t, "sp"); val dz = Online.link(t, "dz")
        val main = Online.anyLink(t)
        if (main.isEmpty()) KnNote("Lagu ini belum punya link. Cari link YouTube-nya dulu.")
        if (yt.isNotEmpty()) KnItem("link", "Salin link YouTube", yt) { Ov.toast(if (Online.copy(yt)) "Link disalin ✓" else "Gagal menyalin link") }
        if (ytm.isNotEmpty()) KnItem("link", "Salin link YouTube Music", ytm) { Ov.toast(if (Online.copy(ytm)) "Link disalin ✓" else "Gagal menyalin link") }
        if (sp.isNotEmpty()) KnItem("link", "Salin link Spotify", sp) { Ov.toast(if (Online.copy(sp)) "Link disalin ✓" else "Gagal menyalin link") }
        if (dz.isNotEmpty()) KnItem("link", "Salin link Deezer", dz) { Ov.toast(if (Online.copy(dz)) "Link disalin ✓" else "Gagal menyalin link") }
        if (main.isEmpty() || (t.vid.isEmpty() && t.src != "yt")) KnItem("search", "Cari link YouTube", "Mencocokkan lagu ini di YouTube") {
            Ov.toast("Mencari di YouTube…")
            AppScope.launch {
                try { OnlineApi.match(t); if (t.sv) Lib.save(); shareSheet(t) }
                catch (e: CancellationException) { throw e }
                catch (e: Throwable) { Ov.toast(e.message?.ifEmpty { null } ?: "Tidak menemukan link") }
            }
        }
        if (main.isNotEmpty()) {
            KnItem("wa", "Kirim lewat WhatsApp") { KnSh.close(); Online.open("https://wa.me/?text=" + enc("$text $main")) }
            KnItem("tg", "Kirim lewat Telegram") { KnSh.close(); Online.open("https://t.me/share/url?url=" + enc(main) + "&text=" + enc(text)) }
            KnItem("share", "Bagikan lewat aplikasi lain") { KnSh.close(); Online.systemShare(text, main) }
            KnItem("ext", "Buka link") { KnSh.close(); Online.open(main) }
        }
    }
}

fun onlineSettingsSheet() {
    KnSh.show("Pengaturan online", "onset") {
        val pal = LocalPal.current
        var pip by remember { mutableStateOf(OnSet.pip) }
        var inv by remember { mutableStateOf(OnSet.inv) }
        var sid by remember { mutableStateOf(OnSet.sid) }
        var ssec by remember { mutableStateOf(OnSet.ssec) }
        var au by remember { mutableStateOf(OnSet.aukey) }
        var radio by remember { mutableStateOf(OnSet.radio) }
        var lya by remember { mutableStateOf(OnSet.lyAuto) }
        val tests = remember { mutableStateMapOf<String, String>() }
        fun commit() {
            OnSet.pip = pip.trim(); OnSet.inv = inv.trim(); OnSet.sid = sid.trim(); OnSet.ssec = ssec.trim(); OnSet.aukey = au.trim()
            OnSet.radio = radio; OnSet.lyAuto = lya
            OnSet.spTok = ""; OnSet.spExp = 0L
            OnSet.save(); Inst.clear()
        }
        @Composable fun lbl(s: String) = T(s, 12f, alpha = .7f, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp))
        KnNote("Server pencarian & streaming YouTube memakai instance publik Piped / Invidious. Isi sendiri bila server bawaan sedang bermasalah (pisahkan dengan koma).")
        lbl("Piped (API)"); Field(pip, { pip = it }, placeholder = "https://pipedapi.contoh.com", fs = 14f)
        lbl("Invidious"); Field(inv, { inv = it }, placeholder = "https://invidious.contoh.com", fs = 14f)
        lbl("Spotify Client ID"); Field(sid, { sid = it }, placeholder = "opsional", fs = 14f)
        lbl("Spotify Client Secret"); Field(ssec, { ssec = it }, placeholder = "opsional", fs = 14f, password = true)
        lbl("Audius API key"); Field(au, { au = it }, placeholder = "opsional", fs = 14f)
        Column(Modifier.padding(top = 10.dp, start = 4.dp)) {
            CheckRow(radio, "Radio otomatis (lanjut ke lagu terkait saat antrean habis)") { radio = !radio }
            CheckRow(lya, "Cari lirik otomatis saat lagu diputar") { lya = !lya }
        }
        Btn("Tes koneksi", ghost = true, k = BtnK.Sheet, icon = "retry", modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            commit()
            val names = listOf("YouTube", "Deezer", "iTunes", "Audius", "Spotify", "LrcLib")
            for (n in names) tests[n] = "…"
            for (n in names) AppScope.launch {
                val t0 = System.currentTimeMillis()
                try {
                    val info: String = when (n) {
                        "YouTube" -> { val r = OnlineApi.soft(12000) { Yt.search("lagu", "song") }; "${r.via} · ${r.items.size} hasil" }
                        "Deezer" -> { val r = OnlineApi.soft(9000) { Dz.search("lagu", "song") }; "${r.items.size} hasil" }
                        "iTunes" -> { val r = OnlineApi.soft(9000) { It.search("lagu", "song") }; "${r.items.size} hasil" }
                        "Audius" -> { val r = OnlineApi.soft(10000) { Au.search("lagu", "song") }; "${r.items.size} hasil" }
                        "Spotify" -> { if (!OnSet.spOk()) "belum diisi (opsional)" else { OnlineApi.soft(10000) { Sp.token() }; "token OK" } }
                        else -> { OnlineApi.soft(9000) { Net.json("https://lrclib.net/api/search?q=lagu", 9000) }; "OK" }
                    }
                    tests[n] = "✓ $info · ${System.currentTimeMillis() - t0} ms"
                } catch (e: CancellationException) { throw e }
                catch (e: Throwable) { tests[n] = "✗ " + (e.message ?: "gagal").take(70) }
            }
        }
        for ((n, v) in tests.entries.sortedBy { listOf("YouTube", "Deezer", "iTunes", "Audius", "Spotify", "LrcLib").indexOf(it.key) }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(n, 13f, weight = 700, modifier = Modifier.width(72.dp))
                T(v, 12.5f, alpha = .85f, lh = 17f, modifier = Modifier.weight(1f), color = if (v.startsWith("✓")) pal.pd else pal.tx)
            }
        }
        Btn("Simpan", k = BtnK.Sheet, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { commit(); KnSh.close(); Ov.toast("Pengaturan online disimpan ✓") }
    }
}

// ---------------- layar utama ----------------
@Composable
fun SearchHost() {
    if (!Sq.open) return
    val pal = LocalPal.current
    val kb = LocalSoftwareKeyboardController.current
    val fman = LocalFocusManager.current
    BackHandler { kb?.hide(); fman.clearFocus(); Sq.back() }
    val lbm = Sq.mode == "lbm"
    val det = Sq.det.isNotEmpty()
    val sheetOn = KnSh.content != null || Ov.sheet != null
    LaunchedEffect(sheetOn) { if (sheetOn) { fman.clearFocus(); kb?.hide() } }
    val bgb = Dm.bgBmp
    Box(Modifier.fillMaxSize().background(pal.bg).plainClick { }) {
        // html.hasbg #kns: gradien --ovl di atas gambar latar
        if (Dm.hasBg && bgb != null) Canvas(Modifier.fillMaxSize()) {
            drawCover(bgb, 0f, 0f, size.width, size.height)
            drawRect(if (pal.dk) Color(9 / 255f, 13 / 255f, 22 / 255f, .76f) else Color(1f, 1f, 1f, .74f))
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)) {
            if (lbm) LbHeader()
            else {
                SearchTop(kb) { fman.clearFocus() }
                if (Sq.mode == "res" && !det) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        for ((id, lab) in SQ_KINDS) {
                            val on = Sq.kind == id
                            Box(
                                Modifier.height(36.dp).tap { Sq.pickKind(id) }.clip(RoundedCornerShape(18.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 13.dp),
                                contentAlignment = Alignment.Center
                            ) { T(lab, 14f, color = if (on) Color.White else pal.tx, softWrap = false, maxLines = 1) }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = .9f }.padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    T("Sumber", 12f)
                    Row(
                        Modifier.height(28.dp).tap { sourceSheet() }.clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(start = 12.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        T(Sq.srcLabel(), 12.5f, color = pal.tx, softWrap = false, maxLines = 1)
                        KIc("down", 14f, pal.tx, sw = 2.4f)
                    }
                    Spacer(Modifier.weight(1f))
                    KnIb("sliders", { onlineSettingsSheet() }, box = 36f, ic = 19f)
                }
            }
            val st = rememberLazyListState()
            LaunchedEffect(Sq.mode, Sq.kind, Sq.q, Sq.det.size) { try { st.scrollToItem(0) } catch (e: Throwable) { } }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), st,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 170.dp)
            ) {
                when {
                    det -> detBody()
                    lbm -> lbBody()
                    Sq.mode == "sug" -> sugBody()
                    Sq.mode == "res" -> resBody()
                    else -> homeBody()
                }
            }
        }
        Box(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.BottomCenter)) {
            KnMini(Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp, start = 12.dp, end = 12.dp))
            KnNav(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 12.dp, end = 12.dp), searchOn = !lbm, lbOn = lbm) { id ->
                when (id) {
                    "home" -> { kb?.hide(); fman.clearFocus(); Sq.close(); Dm.page = "home" }
                    "search" -> { Sq.det.clear(); if (Sq.mode == "lbm") Sq.mode = "home"; Sq.focusTick++ }
                    "lib" -> { kb?.hide(); fman.clearFocus(); Sq.close(); Lib.view = "all"; Dm.page = "playlist" }
                    else -> { kb?.hide(); fman.clearFocus(); Sq.det.clear(); Sq.mode = "lbm"; Sq.lbFrom = false; Lb.load(Lb.cc) }
                }
            }
        }
    }
}

/** `.lb-h`: kepala Leaderboard (tetap, tidak ikut gulir). */
@Composable
private fun LbHeader() {
    val pal = LocalPal.current
    val c = Lb.cc
    val r = Lb.r(c)
    val sub = if (r.items.isNotEmpty()) r.via.ifEmpty { "Chart" } + " · diperbarui " + Lb.whenStr(r.ts) + (if (r.busy) " · memperbarui…" else "")
    else if (r.busy) "Memuat lagu populer…" else if (r.err.isNotEmpty()) "Gagal memuat" else "Lagu populer saat ini"
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp, end = 14.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            KnIb("back", { Sq.back() }, sw = 2.2f)
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                T("Leaderboard", 22f, weight = 700, lh = 25.3f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(sub, 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            KnIb("refresh", { Lb.load(c, true) }, spin = r.busy)
        }
        Row(
            Modifier.padding(top = 8.dp, start = 6.dp).fillMaxWidth().height(46.dp).tap { countrySheet() }.panel(23f, pal.ch, noShadow = true).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            T(Lb.flag(c), 21f, lh = 21f, maxLines = 1, softWrap = false)
            T(Lb.name(c), 14f, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.graphicsLayer { alpha = .7f }) { KIc("down", 14f, pal.tx, sw = 2.4f) }
        }
    }
}

@Composable
private fun SearchTop(kb: androidx.compose.ui.platform.SoftwareKeyboardController?, clearFocus: () -> Unit) {
    val pal = LocalPal.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(Sq.focusTick) {
        if (!Sq.noFocus && Sq.mode == "home" && Sq.q.isEmpty() && Sq.det.isEmpty()) { delay(250); try { fr.requestFocus() } catch (e: Throwable) { } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, end = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        KnIb("back", { kb?.hide(); clearFocus(); Sq.back() }, sw = 2.2f)
        Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(pal.ch).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (Sq.q.isEmpty()) T("Cari lagu, album, artis…", 16f, alpha = .55f, maxLines = 1, softWrap = false)
                BasicTextField(
                    Sq.q, { Sq.typed(it) },
                    Modifier.fillMaxWidth().focusRequester(fr).onFocusChanged { Sq.fieldFocus = it.isFocused },
                    textStyle = TextStyle(color = pal.tx, fontFamily = DmFont, fontSize = 16.sp, fontWeight = FontWeight.Medium).fine(),
                    cursorBrush = SolidColor(pal.tx), singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { kb?.hide(); clearFocus(); Sq.submit(Sq.q) })
                )
            }
            if (Sq.q.isNotEmpty()) KnIb("x", { Sq.typed(""); try { fr.requestFocus() } catch (e: Throwable) { } }, box = 40f, ic = 18f, alpha = .7f)
        }
    }
}
