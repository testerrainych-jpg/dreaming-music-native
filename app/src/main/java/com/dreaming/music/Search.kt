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
        else KIc(icon, 22f, pal.pd)
    }
}

@Composable
private fun Badge(s: String) {
    val pal = LocalPal.current
    Box(Modifier.padding(end = 6.dp).clip(RoundedCornerShape(5.dp)).background(pal.ch).padding(horizontal = 5.dp, vertical = 1.dp)) {
        T(s, 9.5f, color = pal.pd, weight = 700, lh = 12f)
    }
}

private fun subText(x: OItem): String {
    val l = ArrayList<String>()
    if (x.a.isNotEmpty()) l.add(x.a)
    if (x.al.isNotEmpty() && !knNameEq(x.al, x.t)) l.add(x.al)
    if (x.dur > 0) l.add(fm(x.dur * 1000L))
    return l.joinToString(" · ")
}

fun playItems(list: List<OItem>, i: Int, from: String) {
    val songs = list.filter { it.k == "song" }
    val x = list.getOrNull(i) ?: return
    if (x.k != "song") return
    val ids = songs.map { Online.track(it).id }
    Player.fromNext = from
    Player.play(Online.track(x).id, ids)
}

private fun shuffleItems(list: List<OItem>, from: String) {
    val songs = list.filter { it.k == "song" }
    if (songs.isEmpty()) return
    val ids = songs.map { Online.track(it).id }.shuffled()
    Player.fromNext = from
    Player.play(ids[0], ids)
}

@Composable
fun SongRow(x: OItem, onPlay: () -> Unit, showBadge: Boolean, rank: Int = 0) {
    val pal = LocalPal.current
    val tk = Online.known(x)
    val cur = tk != null && Player.cur == tk.id
    val busy = cur && Player.busy == tk!!.id
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(14.dp))
            .background(if (cur) hsl(Dm.hue.toFloat(), 60f, 60f, .16f) else Color.Transparent)
            .plainClick(onPlay).padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (rank > 0) {
            val c = when (rank) { 1 -> Color(0xFFF0B020); 2 -> Color(0xFFA9B4C4); 3 -> Color(0xFFCF8A4A); else -> pal.tx.copy(alpha = .55f) }
            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { T(rank.toString(), if (rank <= 3) 18f else 15f, color = c, weight = 700, align = TextAlign.Center) }
        }
        NetCover(x.img, 128, Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f)) {
            T(x.t, 15f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (cur) pal.pd else pal.tx)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showBadge) Badge(KN_LAB[x.src] ?: x.src.uppercase())
                T(subText(x), 12.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
            }
        }
        if (busy) Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { KnSpin(18f, pal.p) }
        Box(Modifier.size(40.dp).tap { itemMenu(x) }, contentAlignment = Alignment.Center) { KIc("more", 20f, pal.tx.copy(alpha = .7f), sw = 3.4f) }
    }
}

@Composable
private fun CardItem(x: OItem, onClick: () -> Unit) {
    val pal = LocalPal.current
    val artist = x.k == "artist"
    Column(Modifier.width(128.dp).tap(scale = .95f, onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NetCover(x.img, 256, Modifier.size(128.dp).clip(if (artist) CircleShape else RoundedCornerShape(16.dp)), if (artist) "user" else "music")
        T(x.name, 13.5f, weight = 600, maxLines = 2, overflow = TextOverflow.Ellipsis, lh = 17f, align = if (artist) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
        val sub = if (artist) (if (x.sub > 0) knNum(x.sub) + (if (x.src == "yt") " pelanggan" else if (x.src == "dz") " penggemar" else " pengikut") else "")
        else listOf(x.artist, x.year).filter { it.isNotEmpty() }.joinToString(" · ")
        if (sub.isNotEmpty()) T(sub, 11.5f, alpha = .65f, maxLines = 1, overflow = TextOverflow.Ellipsis, align = if (artist) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ListItemRow(x: OItem, onClick: () -> Unit) {
    val pal = LocalPal.current
    val artist = x.k == "artist"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(14.dp)).plainClick(onClick).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        NetCover(x.img, 128, Modifier.size(54.dp).clip(if (artist) CircleShape else RoundedCornerShape(10.dp)), if (artist) "user" else "music")
        Column(Modifier.weight(1f)) {
            T(x.name, 15f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = if (artist) (if (x.sub > 0) knNum(x.sub) + (if (x.src == "yt") " pelanggan" else if (x.src == "dz") " penggemar" else " pengikut") else "Artis")
            else listOf(x.artist, if (x.n > 0) "${x.n} lagu" else "", x.year).filter { it.isNotEmpty() }.joinToString(" · ")
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (OnSet.src == "all" || x.src != "yt") Badge(KN_LAB[x.src] ?: x.src.uppercase())
                T(sub, 12.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
            }
        }
        KIc("next", 16f, pal.tx.copy(alpha = .4f))
    }
}

@Composable
private fun Loading(msg: String = "Mencari…") {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        KnSpin(20f, pal.p); T(msg, 14f, alpha = .75f)
    }
}

@Composable
private fun ErrBox(msg: String, onRetry: (() -> Unit)?) {
    val pal = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp).clip(RoundedCornerShape(18.dp)).background(pal.ch).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(msg, 13.5f, lh = 19f, align = TextAlign.Center, alpha = .9f)
        if (onRetry != null) Btn("Coba lagi", k = BtnK.Sheet, icon = "retry") { onRetry() }
    }
}

@Composable
private fun MoreBtn(label: String, busy: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        if (busy) Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) { KnSpin(20f, LocalPal.current.p) }
        else Btn(label, ghost = true, k = BtnK.Sheet, onClick = onClick)
    }
}

// ---------------- isi daftar ----------------
private fun LazyListScope.homeBody() {
    item("hn") {
        Column(Modifier.fillMaxWidth()) {
            T("Sumber: ${Sq.srcLabel()} · " + (KN_SRC.firstOrNull { it.first == OnSet.src }?.third ?: ""), 12f, alpha = .65f, lh = 17f, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp))
            if (Sq.hist.isEmpty()) T("Belum ada riwayat pencarian. Ketik judul lagu, artis, atau album di atas.", 13.5f, alpha = .7f, lh = 20f, modifier = Modifier.padding(4.dp))
        }
    }
    items(Sq.hist, key = { "h$it" }) { h ->
        val pal = LocalPal.current
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).plainClick { Sq.submit(h) }.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            KIc("clock", 19f, pal.tx.copy(alpha = .6f))
            T(h, 15f, modifier = Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(44.dp).tap { Sq.delHist(h) }, contentAlignment = Alignment.Center) { KIc("x", 17f, pal.tx.copy(alpha = .55f)) }
        }
    }
    if (Sq.hist.isNotEmpty()) item("hc") { MoreBtn("Hapus riwayat", false) { Sq.clearHist() } }
}

private fun LazyListScope.sugBody() {
    item("sq") {
        val pal = LocalPal.current
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).plainClick { Sq.submit(Sq.q) }.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            KIc("search", 19f, pal.p)
            T("Cari “${Sq.q.trim()}”", 15f, weight = 600, color = pal.pd, modifier = Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    items(Sq.sugs, key = { "s$it" }) { s ->
        val pal = LocalPal.current
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).plainClick { Sq.submit(s) }.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            KIc("search", 19f, pal.tx.copy(alpha = .55f))
            T(s, 15f, modifier = Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun LazyListScope.resBody() {
    val k = Sq.kind
    val from = "Pencarian · " + Sq.q
    val showB = OnSet.src == "all"
    if (k == "all") {
        val s = Sq.res["song"]; val a = Sq.res["album"]; val r = Sq.res["artist"]
        val all = listOfNotNull(s, a, r)
        val busyAll = all.isEmpty() || all.all { it.busy }
        val anyItems = all.any { it.items.isNotEmpty() }
        val errAll = all.isNotEmpty() && all.all { it.done && it.err.isNotEmpty() }
        if (!anyItems && busyAll) { item("ld") { Loading() }; return }
        if (!anyItems && errAll) { item("er") { ErrBox(s?.err ?: "Pencarian gagal") { Sq.fetchKind("song", true); Sq.fetchKind("album", true); Sq.fetchKind("artist", true) } }; return }
        if (!anyItems && all.all { it.done }) { item("em") { T("Tidak ada hasil untuk “${Sq.q}”.", 14f, alpha = .75f, modifier = Modifier.padding(18.dp)) }; return }
        val note = (s?.note?.ifEmpty { null } ?: a?.note?.ifEmpty { null } ?: r?.note ?: "")
        if (note.isNotEmpty()) item("nt") { KnNote(note) }
        val songs = s?.items ?: emptyList()
        if (songs.isNotEmpty()) {
            item("top") {
                val pal = LocalPal.current
                val x = songs[0]
                Column(Modifier.fillMaxWidth()) {
                T("Hasil teratas", 16f, weight = 700, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(pal.ch).plainClick { playItems(songs, 0, from) }.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    NetCover(x.img, 256, Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        T(x.t, 17f, weight = 700, maxLines = 2, overflow = TextOverflow.Ellipsis, lh = 21f)
                        T(subText(x), 13f, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.size(46.dp).tap { playItems(songs, 0, from) }.clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) { KIc("play", 20f, Color.White) }
                }
                T("Lagu", 16f, weight = 700, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))
                }
            }
            items(songs.take(6), key = { "a" + it.key }) { x -> SongRow(x, { playItems(songs, songs.indexOf(x), from) }, showB) }
            if (songs.size > 6 || s?.next != null) item("sa") { MoreBtn("Lihat semua lagu", false) { Sq.pickKind("song") } }
        } else if (s != null && s.busy) item("sl") { Loading() }
        val albums = a?.items ?: emptyList()
        if (albums.isNotEmpty()) item("alb") {
            Column(Modifier.fillMaxWidth()) {
                T("Album", 16f, weight = 700, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                    items(albums.take(12), key = { "al" + it.src + it.id }) { x -> CardItem(x) { Sq.openDetail(x) } }
                }
            }
        }
        val arts = r?.items ?: emptyList()
        if (arts.isNotEmpty()) item("art") {
            Column(Modifier.fillMaxWidth()) {
                T("Artis", 16f, weight = 700, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                    items(arts.take(12), key = { "ar" + it.src + it.id }) { x -> CardItem(x) { Sq.openDetail(x) } }
                }
            }
        }
        return
    }
    val r = Sq.res[k]
    if (r == null || (r.busy && r.items.isEmpty())) { item("ld") { Loading() }; return }
    if (r.err.isNotEmpty() && r.items.isEmpty()) { item("er") { ErrBox(r.err) { Sq.fetchKind(k, true) } }; return }
    if (r.items.isEmpty()) {
        item("em") { T(if (k == "video") "Tidak ada video untuk “${Sq.q}”." else "Tidak ada hasil untuk “${Sq.q}”.", 14f, alpha = .75f, modifier = Modifier.padding(18.dp)) }
        return
    }
    if (r.note.isNotEmpty()) item("nt") { KnNote(r.note) }
    val list = r.items
    if (k == "song" || k == "video") {
        items(list, key = { "s" + it.key }) { x -> SongRow(x, { playItems(list, list.indexOf(x), from) }, showB || x.src != "yt") }
    } else {
        items(list, key = { "x" + it.k + it.src + it.id }) { x -> ListItemRow(x) { Sq.openDetail(x) } }
    }
    if (r.next != null) item("mo") { MoreBtn("Muat lainnya", r.moreBusy) { Sq.more(k) } }
}

private fun LazyListScope.detBody() {
    val d = Sq.det.lastOrNull() ?: return
    item("dh") {
        val pal = LocalPal.current
        val x = d.item
        val artist = x.k == "artist"
        val dd = d.d
        val name = dd?.name?.ifEmpty { null } ?: x.name
        val img = dd?.img?.ifEmpty { null } ?: x.img
        Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            NetCover(img, 256, Modifier.size(110.dp).clip(if (artist) CircleShape else RoundedCornerShape(18.dp)), if (artist) "user" else "music")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                T(name, 20f, weight = 700, maxLines = 3, overflow = TextOverflow.Ellipsis, lh = 24f)
                val sub = if (artist) "Artis" else listOf(dd?.artist?.ifEmpty { null } ?: x.artist, if (dd != null) "${dd.items.size} lagu" else "").filter { it.isNotEmpty() }.joinToString(" · ")
                if (sub.isNotEmpty()) T(sub, 13.5f, alpha = .75f, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val items = dd?.items ?: emptyList()
        if (items.isNotEmpty()) {
            val from = (if (artist) "Artis " else "Album ") + name
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Putar semua", k = BtnK.Sheet, icon = "play", modifier = Modifier.weight(1f)) { playItems(items, 0, from) }
                Btn("Acak", ghost = true, k = BtnK.Sheet, icon = "shuffle", modifier = Modifier.weight(1f)) { shuffleItems(items, from) }
            }
            if (dd!!.note.isNotEmpty()) KnNote(dd.note)
        }
        }
    }
    if (d.busy) { item("dl") { Loading("Memuat…") }; return }
    if (d.err.isNotEmpty()) { item("de") { ErrBox(d.err) { Sq.loadDetail(d) } }; return }
    val dd = d.d ?: return
    if (dd.items.isEmpty()) { item("dm") { T("Tidak ada lagu yang bisa ditampilkan.", 14f, alpha = .75f, modifier = Modifier.padding(18.dp)) }; return }
    val from = (if (d.item.k == "artist") "Artis " else "Album ") + (dd.name.ifEmpty { d.item.name })
    val showB = OnSet.src == "all"
    items(dd.items, key = { "d" + it.key }) { x -> SongRow(x, { playItems(dd.items, dd.items.indexOf(x), from) }, showB || x.src != "yt") }
}

private fun LazyListScope.lbBody() {
    val c = Lb.cc
    val r = Lb.r(c)
    item("lbh") {
        val pal = LocalPal.current
        Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).tap { Sq.back() }, contentAlignment = Alignment.Center) { KIc("back", 22f, pal.tx) }
            Column(Modifier.weight(1f)) {
                T("Lagu Populer", 21f, weight = 700)
                val sub = listOf(Lb.name(c), if (r.via.isNotEmpty()) "via ${r.via}" else "", if (r.ts > 0) "diperbarui ${Lb.whenStr(r.ts)}" else "").filter { it.isNotEmpty() }.joinToString(" · ")
                T(sub, 12f, alpha = .7f, maxLines = 2, overflow = TextOverflow.Ellipsis, lh = 16f)
            }
            Box(Modifier.size(44.dp).tap { Lb.load(c, true) }, contentAlignment = Alignment.Center) {
                if (r.busy) KnSpin(20f, pal.p) else KIc("refresh", 21f, pal.tx)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp).height(46.dp).clip(RoundedCornerShape(23.dp)).background(pal.ch).plainClick { countrySheet() }.padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            T(Lb.flag(c), 20f)
            T(Lb.name(c), 15f, weight = 600, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            KIc("down", 18f, pal.pd)
        }
        }
    }
    val its = r.items
    if (its.isEmpty()) {
        if (r.busy) item("lbl") { Loading("Memuat chart…") }
        else item("lbe") { ErrBox(r.err.ifEmpty { "Chart belum dimuat." }) { Lb.load(c, true) } }
        return
    }
    val from = "Leaderboard " + Lb.name(c)
    item("lba") {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Putar semua", k = BtnK.Sheet, icon = "play", modifier = Modifier.weight(1f)) { playItems(its, 0, from) }
            Btn("Acak", ghost = true, k = BtnK.Sheet, icon = "shuffle", modifier = Modifier.weight(1f)) { shuffleItems(its, from) }
        }
    }
    val n = minOf(Lb.show, its.size)
    items(its.take(n).withIndex().toList(), key = { "r" + it.value.key }) { iv -> SongRow(iv.value, { playItems(its, iv.index, from) }, true, rank = iv.index + 1) }
    if (n < its.size) item("lbmore") { MoreBtn("Tampilkan lebih banyak (${its.size - n})", false) { Lb.show += 50 } }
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
    val sheetOn = KnSh.content != null || Ov.sheet != null
    LaunchedEffect(sheetOn) { if (sheetOn) { fman.clearFocus(); kb?.hide() } }
    Box(Modifier.fillMaxSize().background(pal.bg).plainClick { }) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)) {
            if (!lbm) {
                SearchTop(kb) { fman.clearFocus() }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    for ((id, lab) in SQ_KINDS) {
                        val on = Sq.kind == id
                        Box(
                            Modifier.height(36.dp).tap { Sq.pickKind(id) }.clip(RoundedCornerShape(18.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) { T(lab, 13.5f, color = if (on) Color.White else pal.tx, weight = 600, softWrap = false) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Sumber", 12.5f, alpha = .7f)
                    Row(Modifier.height(28.dp).tap(scale = .94f) { sourceSheet() }.clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(Sq.srcLabel(), 12.5f, color = pal.pd, weight = 600, softWrap = false)
                        KIc("down", 14f, pal.pd)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(36.dp).tap { onlineSettingsSheet() }, contentAlignment = Alignment.Center) { KIc("sliders", 20f, pal.tx.copy(alpha = .8f)) }
                }
            }
            val st = rememberLazyListState()
            LaunchedEffect(Sq.mode, Sq.kind, Sq.q, Sq.det.size) { try { st.scrollToItem(0) } catch (e: Throwable) { } }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), st,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = if (lbm) 8.dp else 4.dp, bottom = if (Sq.fieldFocus) 24.dp else 170.dp)
            ) {
                when {
                    Sq.det.isNotEmpty() -> detBody()
                    lbm -> lbBody()
                    Sq.mode == "sug" -> sugBody()
                    Sq.mode == "res" -> resBody()
                    else -> homeBody()
                }
            }
        }
        if (!Sq.fieldFocus) {
            Box(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.BottomCenter)) {
                SearchMini(Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp, start = 12.dp, end = 12.dp))
                SearchNav(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 12.dp, end = 12.dp))
            }
        }
    }
}

@Composable
private fun SearchTop(kb: androidx.compose.ui.platform.SoftwareKeyboardController?, clearFocus: () -> Unit) {
    val pal = LocalPal.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(Sq.focusTick) {
        if (Sq.mode == "home" && Sq.q.isEmpty() && Sq.det.isEmpty()) { delay(250); try { fr.requestFocus() } catch (e: Throwable) { } }
    }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).tap { kb?.hide(); clearFocus(); Sq.back() }, contentAlignment = Alignment.Center) { KIc("back", 22f, pal.tx) }
        Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(pal.ch).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (Sq.q.isEmpty()) T("Cari lagu, artis, album…", 15.5f, alpha = .5f, maxLines = 1)
                BasicTextField(
                    Sq.q, { Sq.typed(it) },
                    Modifier.fillMaxWidth().focusRequester(fr).onFocusChanged { Sq.fieldFocus = it.isFocused },
                    textStyle = TextStyle(color = pal.tx, fontFamily = DmFont, fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(pal.p), singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { kb?.hide(); clearFocus(); Sq.submit(Sq.q) })
                )
            }
            if (Sq.q.isNotEmpty()) Box(Modifier.size(44.dp).tap { Sq.typed(""); try { fr.requestFocus() } catch (e: Throwable) { } }, contentAlignment = Alignment.Center) { KIc("x", 18f, pal.tx.copy(alpha = .7f)) }
        }
    }
}

@Composable
private fun SearchMini(modifier: Modifier) {
    val t = Lib.tr(Player.cur) ?: return
    val pal = LocalPal.current
    val busy = Player.busy == t.id
    val shape = RoundedCornerShape(29.dp)
    Box(modifier.fillMaxWidth().height(58.dp).shadow(6.dp, shape, clip = false).clip(shape).background(pal.nb.compositeOver(pal.bg)).plainClick { openNowPlaying() }) {
        Row(Modifier.fillMaxSize().padding(start = 6.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(pal.ch), contentAlignment = Alignment.Center) {
                KIc("music", 20f, pal.pd)
                TrackCover(t, 96, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                T(t.t, 14f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(t.a, 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(42.dp).tap { if (!busy) Player.tg() }.clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) {
                if (busy) KnSpin(20f, Color.White) else KIc(if (Player.playing) "pause" else "play", 20f, Color.White)
            }
            Box(Modifier.size(40.dp).tap { Player.nx() }, contentAlignment = Alignment.Center) { KIc("next", 20f, pal.tx) }
        }
        val fr = if (Player.dur > 0) (Player.pos.toFloat() / Player.dur).coerceIn(0f, 1f) else 0f
        Box(Modifier.align(Alignment.BottomStart).padding(start = 26.dp, end = 26.dp).fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(pal.tx.copy(alpha = .1f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fr).background(pal.p))
        }
    }
}

@Composable
private fun SearchNav(modifier: Modifier) {
    val pal = LocalPal.current
    val shape = RoundedCornerShape(32.dp)
    Row(modifier.fillMaxWidth().height(64.dp).shadow(6.dp, shape, clip = false).clip(shape).background(pal.nb.compositeOver(pal.bg)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        fun on(id: String) = when (id) { "lb" -> Sq.mode == "lbm"; "s" -> Sq.mode != "lbm"; else -> false }
        for ((id, ic, lab) in listOf(Triple("home", "home", "Beranda"), Triple("s", "search", "Cari"), Triple("lib", "music", "Pustaka"), Triple("lb", "trophy", "Leaderboard"))) {
            val sel = on(id)
            Column(
                Modifier.weight(1f).fillMaxHeight().tap(scale = .92f) {
                    when (id) {
                        "home" -> { Sq.close(); Dm.page = "home" }
                        "s" -> { Sq.det.clear(); if (Sq.mode == "lbm") { Sq.mode = "home" }; Sq.focusTick++ }
                        "lib" -> { Sq.close(); Lib.view = "all"; Dm.page = "playlist" }
                        else -> { Sq.det.clear(); Sq.mode = "lbm"; Sq.lbFrom = false; Lb.load(Lb.cc) }
                    }
                }.clip(RoundedCornerShape(26.dp)).background(if (sel) pal.ch else Color.Transparent),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                KIc(ic, 20f, if (sel) pal.pd else pal.tx.copy(alpha = .75f))
                T(lab, 10.5f, color = if (sel) pal.pd else pal.tx, weight = 600, alpha = if (sel) 1f else .75f, softWrap = false, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
