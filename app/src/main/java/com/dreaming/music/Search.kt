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
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
    /** layar tujuan saat tombol kembali ditekan di Leaderboard yang dibuka dari Beranda musik ("mhome") */
    var backTo = ""
    /** asal lingkaran pembuka (koordinat akar px); < 0 = belum diketahui */
    var ox = -1f
    var oy = -1f
    /** kemajuan buka/tutup halaman musik 0..1 (dibaca juga oleh App untuk gerak paralaks halaman di bawahnya) */
    val prog = androidx.compose.animation.core.Animatable(0f)
    /** true = masuk geser dari kanan ala iOS (push); false = lingkaran dari tombol Cari */
    @JvmField var push = true
    /** kecepatan (px/dtk) jari saat tarikan kembali dilepas: gerak menutup melanjutkan kecepatan itu */
    @JvmField var relVel = 0f
    var dragging by mutableStateOf(false)
    /** pusat tombol Cari di Beranda utama (diisi oleh Home.kt) */
    var btnX = -1f
    var btnY = -1f

    /** Menetapkan titik asal animasi sebelum overlay dibuka (diabaikan bila overlay sudah terbuka). */
    fun markOrigin(x: Float = -1f, y: Float = -1f) {
        if (open) return
        // dari tombol bundar (Cari) = lingkaran dari tombol itu; selain itu geser masuk ala iOS
        if (x >= 0f && y >= 0f) { ox = x; oy = y; push = false } else { ox = -1f; oy = -1f; push = true }
    }
    var fieldFocus by mutableStateOf(false)
    var noFocus = false   // uji: jangan autofokus kolom cari
    /** halaman Cari ala video tidak memunculkan papan ketik sendiri; ketuk kolom untuk mengetik */
    var autoFocus = false
    var focusTick by mutableIntStateOf(0)
    /** bilah bawah memadat saat daftar digulir ke bawah (navigasi menyusut, pemutar mini turun ke barisnya) */
    var compact by mutableStateOf(false)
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
        if (cariSubMode(mode)) { mode = "home"; return }
        if (mode == "lbm" && !lbFrom) { mode = backTo.ifEmpty { "home" }; backTo = ""; return }
        if (mode == "mhome" && Mh.tab != "all") { Mh.tab = "all"; return }
        close()
    }

    fun close() { open = false; fieldFocus = false }
}

fun openSearch(q: String, ox: Float = -1f, oy: Float = -1f) {
    Sq.loadHist()
    closeNowPlaying()
    Ov.close()
    Sq.markOrigin(ox, oy)
    Sq.open = true
    if (q.isNotBlank()) { Sq.mode = "res"; Sq.submit(q) }
    else { if (Sq.mode == "lbm" || Sq.mode == "mhome") Sq.mode = "home"; Sq.focusTick++ }
}

fun openLeaderboard(fromHome: Boolean = true) {
    Sq.loadHist()
    closeNowPlaying()
    Ov.close()
    Sq.markOrigin()
    Sq.open = true; Sq.mode = "lbm"; Sq.lbFrom = fromHome; Sq.backTo = ""; Sq.det.clear()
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
    val pv = if (l.any { it.k == "song" && (it.src == "dz" || it.src == "it" || it.src == "mb" || it.src == "sp") }) "Lagu dari Deezer / Apple Music / MusicBrainz / Spotify diputar penuh dari YouTube. Pratinjau 30 detik tidak dipakai." else ""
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
internal fun SongRowK(x: OItem, list: List<OItem>, from: String, rank: Int = 0) {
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
        Modifier.fillMaxWidth().panel(20f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true, clip = true)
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
    cariTop()
    if (Sq.hist.isNotEmpty()) {
        cariHistHead { Sq.clearHist() }
        itemsIndexed(Sq.hist, key = { i, _ -> "h$i" }) { _, h -> KnHist("clock", h, { Sq.submit(h) }, { Sq.delHist(h) }) }
    }
    item("hnote") {
        val src = KN_SRC.firstOrNull { it.first == OnSet.src } ?: KN_SRC[0]
        val tail = " · " + src.third + ". Ganti lewat tombol Sumber di atas." + (if (OnSet.spOk()) "" else " Spotify bisa disambungkan lewat ikon pengaturan di kanan atas.")
        Box(Modifier.padding(top = 10.dp)) { KnBodyNote("Sumber: " + src.second + tail, knRich("Sumber: " to false, src.second to true, tail to false)) }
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
        val fl = Flow()
        KnIn(f, { f = it }, fl.m(4f, 8f), placeholder = "Cari negara…")
        val q = f.trim().lowercase()
        val l = Lb.LBC.filter { q.isEmpty() || it.second.lowercase().contains(q) || it.first == q }
        if (l.isEmpty()) KnNote("Negara tidak ditemukan.")
        for ((code, nm) in l) KnIt(nm, lead = { KnFlag(Lb.flag(code)) }, ck = Lb.cc == code) { Lb.pickCc(code); KnSh.close() }
        KnNote("Chart lagu populer diambil dari iTunes (cadangan: Deezer). Pilihan ini juga dipakai panel “Lagu Populer” di halaman utama.")
    }
}

fun sourceSheet() {
    KnSh.show("Sumber pencarian", "src") {
        for ((id, lab, desc) in KN_SRC) KnIt(lab, desc, ck = OnSet.src == id) {
            OnSet.src = id; OnSet.save(); KnSh.close()
            if (id == "sp" && !OnSet.spOk()) { Ov.toast("Isi Client ID & Secret Spotify dulu"); onlineSettingsSheet(); return@KnIt }
            if ((Sq.mode == "res" || Sq.det.isNotEmpty()) && Sq.q.isNotBlank()) Sq.submit(Sq.q, false)
        }
    }
}

fun itemMenu(x: OItem) {
    if (x.k != "song") return
    KnSh.show(x.t, "im") {
        val sv = Online.known(x)?.sv == true
        KnIt("Putar berikutnya", icon = "next1") { KnSh.close(); Player.queueNext(Online.track(x)) }
        KnIt("Tambahkan ke antrean", icon = "queue") { KnSh.close(); Player.queueAdd(Online.track(x)) }
        KnIt(if (sv) "Hapus dari pustaka" else "Simpan ke pustaka", icon = if (sv) "trash" else "heart") { KnSh.close(); val t = Online.track(x); Online.save(t, !t.sv) }
        KnIt("Tambah ke playlist", icon = "pl") { playlistSheet(Online.track(x)) }
        KnIt("Bagi link video", icon = "share") { shareSheet(Online.track(x)) }
        KnIt("Salin link", icon = "link") {
            val lk = Online.anyLink(Online.track(x))
            Ov.toast(if (lk.isEmpty()) "Link belum tersedia" else if (Online.copy(lk)) "Link disalin ✓" else "Gagal menyalin link")
        }
    }
}

private class ShSt {
    var links by mutableStateOf<List<Triple<String, String, String>>>(emptyList())
    var note by mutableStateOf("")
    var err by mutableStateOf("")
}

private fun shLinks(t: Track): List<Triple<String, String, String>> {
    val l = ArrayList<Triple<String, String, String>>()
    if (t.vid.isNotEmpty()) { l.add(Triple("yt", "Link video YouTube", Online.link(t, "yt"))); l.add(Triple("ytm", "Link YouTube Music", Online.link(t, "ytm"))) }
    if (t.sp.isNotEmpty()) l.add(Triple("sp", "Link Spotify", Online.link(t, "sp")))
    if (t.src == "dz" && t.xid.isNotEmpty()) l.add(Triple("dz", "Link Deezer", Online.link(t, "dz")))
    for ((k, lab) in listOf("ia" to "Link Internet Archive", "mb" to "Link MusicBrainz", "wc" to "Link Wikimedia Commons")) { val u = Online.link(t, k); if (u.isNotEmpty()) l.add(Triple(k, lab, u)) }
    return l
}

fun shareSheet(t: Track) {
    val text = t.t + " — " + t.a
    KnSh.show("Bagi link video", "share") {
        val st = remember(t) { ShSt() }
        LaunchedEffect(t) {
            try {
                if (t.on && t.vid.isEmpty() && t.src != "yt") {
                    val base = shLinks(t)
                    st.links = base; st.note = if (base.isNotEmpty()) "Lagu ini belum dicocokkan ke video YouTube." else ""
                    try { OnlineApi.match(t); if (t.sv) Lib.save(); st.links = shLinks(t); st.note = "" }
                    catch (e: CancellationException) { throw e }
                    catch (e: Throwable) { if (base.isEmpty()) st.err = "Tidak menemukan link video untuk lagu ini: " + (e.message ?: e.toString()) }
                } else if (t.on && t.vid.isNotEmpty()) {
                    st.links = shLinks(t)
                } else {
                    val tmp = Track(0L); val sp = Online.split(t)
                    tmp.t = sp.first; tmp.a = sp.second; tmp.durS = t.durS
                    try { OnlineApi.match(tmp); st.links = shLinks(tmp); st.note = "Lagu ini dari perangkat. Link adalah kecocokan terbaik di YouTube." }
                    catch (e: CancellationException) { throw e }
                    catch (e: Throwable) { st.err = "Tidak menemukan versi online untuk lagu ini: " + (e.message ?: e.toString()) }
                }
            } catch (e: CancellationException) { throw e }
        }
        fun copy(u: String) = Ov.toast(if (Online.copy(u)) "Link disalin ✓" else "Gagal menyalin link")
        if (st.err.isNotEmpty()) KnNote(st.err)
        else {
            val fl = Flow()
            val main = st.links.firstOrNull()
            KnLk(main?.third ?: "", main == null, fl.m(4f, 8f))
            if (st.note.isNotEmpty()) KnNote(st.note)
            if (main != null) {
                val u = main.third
                KnIt("Salin link", main.second, icon = "link") { copy(u) }
                for (l in st.links.drop(1)) KnIt("Salin " + l.second.replace(Regex("^Link"), "link"), icon = "link") { copy(l.third) }
                KnIt("WhatsApp", icon = "wa") { Online.open("https://wa.me/?text=" + enc(text + "\n" + u)) }
                KnIt("Telegram", icon = "tg") { Online.open("https://t.me/share/url?url=" + enc(u) + "&text=" + enc(text)) }
                KnIt("Bagikan lewat aplikasi lain…", icon = "share") { Online.systemShare(text, u) }
                val mu = st.links.firstOrNull { it.second.contains("Music") }
                KnIt(if (mu != null) "Buka di YouTube Music" else "Buka tautan", icon = "ext") { Online.open(mu?.third ?: u) }
            }
        }
    }
}

fun onlineSettingsSheet() {
    KnSh.show("Pengaturan online", "onset") {
        var pip by remember { mutableStateOf(OnSet.pip) }
        var inv by remember { mutableStateOf(OnSet.inv) }
        var sid by remember { mutableStateOf(OnSet.sid) }
        var ssec by remember { mutableStateOf(OnSet.ssec) }
        var au by remember { mutableStateOf(OnSet.aukey) }
        var radio by remember { mutableStateOf(OnSet.radio) }
        var lya by remember { mutableStateOf(OnSet.lyAuto) }
        var busy by remember { mutableStateOf(false) }
        var res by remember { mutableStateOf("") }
        fun commit() {
            OnSet.pip = Inst.urls(pip).joinToString(", "); OnSet.inv = Inst.urls(inv).joinToString(", ")
            OnSet.sid = sid.trim(); OnSet.ssec = ssec.trim(); OnSet.aukey = au.trim()
            OnSet.radio = radio; OnSet.lyAuto = lya
            OnSet.spTok = ""; OnSet.spExp = 0L
            OnSet.save(); Inst.clear()
        }
        val fl = Flow()
        KnLabel("Server Piped kustom (opsional, pisahkan dengan koma)", fl.m(8f, 2f))
        KnIn(pip, { pip = it }, fl.m(4f, 8f), "https://pipedapi.contoh.com")
        KnLabel("Server Invidious kustom (opsional)", fl.m(8f, 2f))
        KnIn(inv, { inv = it }, fl.m(4f, 8f), "https://inv.contoh.com")
        KnNote("Aplikasi mencoba beberapa server publik secara otomatis. Bila semuanya sedang bermasalah, isi server milikmu sendiri di sini.", fl.m(0f, 0f))
        KnLabel("Spotify Client ID", fl.m(8f, 2f))
        KnIn(sid, { sid = it }, fl.m(4f, 8f))
        KnLabel("Spotify Client Secret", fl.m(8f, 2f))
        KnIn(ssec, { ssec = it }, fl.m(4f, 8f), password = true)
        KnNote("Buat aplikasi gratis di developer.spotify.com/dashboard lalu salin Client ID & Secret. Spotify hanya memberi data lagu (judul, artis, cover); audio diputar dari YouTube. Kunci disimpan di perangkat ini saja.", fl.m(0f, 0f))
        KnLabel("Audius API key (opsional)", fl.m(8f, 2f))
        KnIn(au, { au = it }, fl.m(4f, 8f))
        KnNote("Audius bisa meminta API key; buat gratis di api.audius.co/plans bila pencarian Audius menolak akses.", fl.m(0f, 0f))
        KnIt("Radio otomatis", "Lanjut memutar lagu serupa saat antrean habis", ck = radio, modifier = fl.m(0f, 0f)) { radio = !radio }
        KnIt("Cari lirik otomatis", "Cari lirik online saat lagu diputar", ck = lya, modifier = fl.m(0f, 0f)) { lya = !lya }
        if (busy) Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) { KnSpin(12f, LocalPal.current.tx); T(" Menguji koneksi…", 12f, alpha = .7f, lh = 18f) }
        else if (res.isNotEmpty()) KnNote(res)
        else Spacer(Modifier.height(8.dp))
        KnRw {
            KnBtn("Tes koneksi", {
                if (!busy) { commit(); busy = true
                AppScope.launch {
                    val L = ArrayList<String>()
                    try { val r = OnlineApi.soft(12000) { Yt.search("lofi", "song") }; L.add("✓ YouTube (${r.via}): ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ YouTube: " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(9000) { Dz.search("lofi", "song") }; L.add("✓ Deezer: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(9000) { It.search("lofi", "song") }; L.add("✓ Apple Music: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(14000) { Mb.search("lofi", "song") }; L.add("✓ MusicBrainz: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(11000) { Ia.search("lofi", "song") }; L.add("✓ Internet Archive: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(10000) { Wc.search("lofi", "song") }; L.add("✓ Wikimedia Commons: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    try { val r = OnlineApi.soft(10000) { Au.search("lofi", "song") }; L.add("✓ Audius: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ " + (e.message ?: e.toString())) }
                    if (OnSet.spOk()) { try { OnlineApi.soft(10000) { Sp.token() }; val r = OnlineApi.soft(10000) { Sp.search("lofi", "song") }; L.add("✓ Spotify: ${r.items.size} hasil") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ Spotify: " + (e.message ?: e.toString())) } }
                    else L.add("• Spotify: belum diisi")
                    try { OnlineApi.soft(7000) { Net.json("https://lrclib.net/api/search?q=lofi", 7000) }; L.add("✓ Lirik (LrcLib): terhubung") } catch (e: CancellationException) { throw e } catch (e: Throwable) { L.add("✗ Lirik (LrcLib): " + (e.message ?: e.toString())) }
                    res = L.joinToString("\n"); busy = false
                } }
            }, Modifier.weight(1f), ghost = true)
            KnBtn("Simpan", {
                commit(); KnSh.close(); Ov.toast("Pengaturan online disimpan ✓")
                if ((Sq.mode == "res" || Sq.det.isNotEmpty()) && Sq.q.isNotBlank() && OnSet.src != "yt") Sq.submit(Sq.q, false)
            }, Modifier.weight(1f))
        }
    }
}

// ---------------- layar utama ----------------
@Composable
fun SearchHost() {
    // lingkaran dari tombol Cari membesar menjadi halaman musik; saat ditutup mengecil kembali ke tombol
    // (bila tujuan penutupan bukan Beranda, halaman memudar saja)
    val prog = Sq.prog
    val fade = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(Sq.open) {
        if (Sq.open) {
            fade.snapTo(1f)
            // halaman musik dirakit & digambar pertama kali di frame ini: biarkan frame berat itu lewat dulu supaya tidak memakan durasi animasi
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (Sq.push) prog.animateTo(1f, Motion.pushIn()) else prog.animateTo(1f, Motion.reveal())
        } else if (Sq.push) {
            fade.snapTo(1f)
            val v = Sq.relVel; Sq.relVel = 0f
            prog.animateTo(0f, Motion.pushOut(), initialVelocity = v)
        } else if (Dm.page == "home") {
            fade.snapTo(1f)
            prog.animateTo(0f, Motion.unreveal())
        } else {
            fade.animateTo(0f, androidx.compose.animation.core.tween(220, easing = Motion.StandardAccel))
            prog.snapTo(0f)
        }
    }
    // dibaca lewat derivedStateOf: halaman tidak dirakit ulang tiap frame selama animasi menutup
    val gone by remember { androidx.compose.runtime.derivedStateOf { !Sq.open && (prog.value <= 0.002f || fade.value <= 0.002f) } }
    if (gone) return
    val pal = LocalPal.current
    val kb = LocalSoftwareKeyboardController.current
    val fman = LocalFocusManager.current
    BackHandler(enabled = Sq.open) { kb?.hide(); fman.clearFocus(); Sq.back() }
    val lbm = Sq.mode == "lbm"
    val mh = Sq.mode == "mhome"
    val det = Sq.det.isNotEmpty()
    val sub = cariSubMode(Sq.mode) && !det
    val homeM = Sq.mode == "home" && !det
    // judul besar "Cari" menyusut dulu sebelum daftar bergulir (seperti judul besar iOS)
    val titleFull = with(androidx.compose.ui.platform.LocalDensity.current) { CARI_TITLE_DP.dp.toPx() }
    var titleCol by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val homeNow = androidx.compose.runtime.rememberUpdatedState(homeM)
    val titleNsc = remember(titleFull) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (!homeNow.value || available.y >= 0f || titleCol >= titleFull) return Offset.Zero
                val c = minOf(-available.y, titleFull - titleCol)
                titleCol += c
                return Offset(0f, -c)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (!homeNow.value || available.y <= 0f || titleCol <= 0f) return Offset.Zero
                val c = minOf(available.y, titleCol)
                titleCol -= c
                return Offset(0f, c)
            }
        }
    }
    LaunchedEffect(Sq.mode, det) { titleCol = 0f }
    val sheetOn = KnSh.content != null || Ov.sheet != null
    LaunchedEffect(sheetOn) { if (sheetOn) { fman.clearFocus(); kb?.hide() } }
    val bgb = Dm.bgBmp
    val bd = rememberBackdrop()
    val st = rememberLazyListState()
    val hasMini = Lib.tr(Player.cur) != null
    val cp by animateFloatAsState(if (Sq.compact && hasMini && (mh || lbm)) 1f else 0f, spring(dampingRatio = .9f, stiffness = 380f), label = "compact")
    LaunchedEffect(mh, lbm, Sq.mode, Mh.tab) { Sq.compact = false }
    LaunchedEffect(st) { snapshotFlow { st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset < 8 }.collect { if (it) Sq.compact = false } }
    if (BuildConfig.DEBUG_NAV) LaunchedEffect(st) { snapshotFlow { Triple(st.firstVisibleItemIndex, st.firstVisibleItemScrollOffset, Sq.compact) }.collect { android.util.Log.i("DMTEST", "beranda gulir idx=${it.first} off=${it.second} compact=${it.third}") } }
    val navNsc = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (available.y < -8f) Sq.compact = true else if (available.y > 8f) Sq.compact = false
                return Offset.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
    // pemudar & redup halaman di bawahnya (iOS): hanya saat masuk geser
    if (Sq.push) Box(Modifier.fillMaxSize().graphicsLayer { alpha = .24f * prog.value }.background(Color.Black))
    Box(
        Modifier.fillMaxSize().plainClick { }.graphicsLayer {
            if (Sq.push) {
                translationX = size.width * (1f - prog.value)
                shadowElevation = 0f
                alpha = fade.value
            } else {
                val o = if (Sq.ox >= 0f) Offset(Sq.ox, Sq.oy) else Offset(size.width / 2f, size.height - 90f * density)
                val r0 = 20f * density
                val rMax = kotlin.math.hypot(maxOf(o.x, size.width - o.x), maxOf(o.y, size.height - o.y)) + 2f
                val r = r0 + (rMax - r0) * prog.value
                shape = RevealShape(o.x, o.y, r)
                clip = true
                alpha = fade.value
            }
        }.drawBehind {
            // bayangan tepi kiri halaman yang masuk (seperti push iOS)
            if (Sq.push) {
                val w = 22.dp.toPx()
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .22f * prog.value)), startX = -w, endX = 0f),
                    topLeft = Offset(-w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height)
                )
            }
        }
    ) {
      Box(
        Modifier.fillMaxSize().backdropSource(bd).background(pal.bg).drawBehind {
            // mode kaca: cahaya warna tema di belakang panel kaca (sama seperti Beranda utama)
            if (mh && Dm.glass && !Dm.hasBg) {
                val h = pal.h
                glowBlob(.12f, .06f, .62f, .36f, hsl(h, 88f, 64f, .30f), .72f)
                glowBlob(.96f, .38f, .58f, .34f, hsl(h + 38f, 82f, 62f, .22f), .74f)
                glowBlob(.24f, .96f, .70f, .40f, hsl(h - 32f, 82f, 60f, .20f), .76f)
            }
        }
      ) {
        // html.hasbg #kns: gradien --ovl di atas gambar latar
        if (Dm.hasBg && bgb != null) Canvas(Modifier.fillMaxSize()) {
            drawCover(bgb, 0f, 0f, size.width, size.height)
            drawRect(if (pal.dk) Color(9 / 255f, 13 / 255f, 22 / 255f, .76f) else Color(1f, 1f, 1f, .74f))
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)) {
            if (mh) Unit
            else if (lbm) LbHeader()
            else if (sub) CariSubHeader(cariSubTitle(Sq.mode)) {
                if (Sq.mode == "new") KnIb("refresh", { MhFeed.load("new", MhFeed.Q_NEW, true) }, spin = MhFeed.f("new").busy)
            }
            else {
                if (homeM) CariTitle { titleCol }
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
            LaunchedEffect(Sq.mode, Sq.kind, Sq.q, Sq.det.size, Mh.tab) { try { st.scrollToItem(0) } catch (e: Throwable) { } }
            // ganti tab Beranda (Beranda/Streak/Kenang): isi baru muncul dari separuh (tidak pernah kosong) lalu memudar naik, bukan langsung penuh
            val tabSeen = remember { booleanArrayOf(false) }
            val tabA = remember(Mh.tab) { androidx.compose.animation.core.Animatable(if (tabSeen[0]) .5f else 1f).also { tabSeen[0] = true } }
            LaunchedEffect(tabA) { if (tabA.value < 1f) { androidx.compose.runtime.withFrameNanos { }; tabA.animateTo(1f, androidx.compose.animation.core.tween(300, easing = Motion.EmphasizedDecel)) } }
            Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(titleNsc)) {
                LazyColumn(
                    Modifier.fillMaxSize().nestedScroll(navNsc).graphicsLayer { val v = tabA.value; alpha = v; translationY = (1f - v) * 20f * density }, st,
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = if (mh) 62.dp else 4.dp, bottom = 170.dp)
                ) {
                    when {
                        det -> detBody()
                        mh -> mhBody()
                        lbm -> lbBody()
                        Sq.mode == "sug" -> sugBody()
                        Sq.mode == "res" -> resBody()
                        Sq.mode == "mood" -> cariMoodBody()
                        Sq.mode == "new" -> cariNewBody()
                        Sq.mode == "heard" -> cariHeardBody()
                        else -> homeBody()
                    }
                }
                if (mh) MhTopBar(st)
            }
        }
      }
        Box(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.BottomCenter)) {
            val dn = androidx.compose.ui.platform.LocalDensity.current.density
            // pemutar mini turun ke baris navigasi dan menyempit (memberi tempat tombol rumah); navigasi memudar & menyusut
            KnMini(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp, start = 12.dp, end = 12.dp)
                    .compactShift({ cp }, 66f * dn).offset { androidx.compose.ui.unit.IntOffset(0, (72f * dn * cp).toInt()) },
                bd
            )
            KnNav(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
                    .graphicsLayer { val k = cp; alpha = 1f - k; translationY = k * 26f * density; scaleX = 1f - .1f * k; scaleY = 1f - .1f * k }
                    .then(if (cp > .5f) Modifier.blockTouches() else Modifier),
                searchOn = !lbm && !mh, lbOn = lbm, homeOn = mh, backdrop = bd
            ) { id ->
                when (id) {
                    "home" -> { kb?.hide(); fman.clearFocus(); Sq.det.clear(); Sq.mode = "mhome"; Mh.pick("all") }
                    "search" -> { Mh.toSearch() }
                    "lib" -> { kb?.hide(); fman.clearFocus(); Sq.close(); Lib.view = "all"; Dm.page = "playlist" }
                    else -> { kb?.hide(); fman.clearFocus(); Mh.toLeaderboard() }
                }
            }
            if (cp > .01f) Box(
                Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp).size(58.dp)
                    .graphicsLayer { val k = cp; alpha = k; scaleX = .6f + .4f * k; scaleY = .6f + .4f * k }
                    .then(if (cp < .5f) Modifier.blockTouches() else Modifier)
                    .panel(29f, pal.nb, borderW = if (Dm.glass) 1f else 0f, borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, backdrop = bd)
                    .tap(scale = .92f) { kb?.hide(); fman.clearFocus(); Sq.det.clear(); Sq.mode = "mhome"; Mh.pick("all"); Sq.compact = false },
                contentAlignment = Alignment.Center
            ) { KIc("home", 24f, pal.pd) }
        }
        // cakram warna tombol yang memudar saat lingkaran membesar (hanya untuk lingkaran dari tombol Cari)
        if (!Sq.push) Box(Modifier.fillMaxSize().drawBehind {
            val a = 1f - ((prog.value - .06f) / .42f).coerceIn(0f, 1f)
            if (a > 0.004f) drawRect(pal.p, alpha = a)
        })
    }
    // geser dari tepi kiri = kembali (halaman mengikuti jari, dilepas dengan kecepatan jari)
    if (Sq.push && Sq.open) SwipeBackEdge(prog)
    }
}

/** Jalur sempit di tepi kiri: tarik ke kanan untuk kembali, seperti gestur pop UINavigationController. */
@Composable
private fun BoxScope.SwipeBackEdge(prog: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val kb = LocalSoftwareKeyboardController.current
    Box(
        Modifier.align(Alignment.CenterStart).fillMaxHeight().width(20.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
                vt.addPosition(down.uptimeMillis, down.position)
                val slop = viewConfiguration.touchSlop
                var started = false
                var dx = 0f
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    dx = ch.position.x - down.position.x
                    val dy = ch.position.y - down.position.y
                    vt.addPosition(ch.uptimeMillis, ch.position)
                    if (!started && dx > slop && kotlin.math.abs(dy) < dx) { started = true; Sq.dragging = true; kb?.hide() }
                    if (started) {
                        ch.consume()
                        val f = (1f - dx / Dm.rootW.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        scope.launch { prog.snapTo(f) }
                    }
                }
                if (started) {
                    val vx = vt.calculateVelocity().x
                    val f = (1f - dx / Dm.rootW.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    Sq.dragging = false
                    val commit = vx > 900f || (f < .5f && vx > -400f)
                    scope.launch {
                        if (commit) {
                            // kecepatan jari (px/dtk) -> kecepatan kemajuan (per dtk); menurun = menutup
                            Sq.relVel = -(vx / Dm.rootW.coerceAtLeast(1f)).coerceIn(0f, 12f)
                            Sq.back()
                            if (Sq.open) prog.animateTo(1f, Motion.settle())
                        } else prog.animateTo(1f, Motion.settle(), initialVelocity = (-vx / Dm.rootW.coerceAtLeast(1f)).coerceIn(-12f, 0f))
                    }
                }
            }
        }
    )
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
        if (Sq.autoFocus && !Sq.noFocus && Sq.mode == "home" && Sq.q.isEmpty() && Sq.det.isEmpty()) { delay(250); try { fr.requestFocus() } catch (e: Throwable) { } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, end = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        KnIb("back", { kb?.hide(); clearFocus(); Sq.back() }, sw = 2.2f)
        Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(pal.ch).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (Sq.q.isEmpty()) T("Lagu, album, atau artis", 16f, alpha = .55f, maxLines = 1, softWrap = false)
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
