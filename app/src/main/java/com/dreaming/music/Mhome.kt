package com.dreaming.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

// ============ Beranda musik (ala Spotify) di dalam overlay "kn" ============

/** Keadaan layar Beranda musik: tab aktif (all / streak / mem) dan layar perayaan Desember. */
object Mh {
    var tab by mutableStateOf("all")
    var celeb by mutableStateOf(false)

    /** Buka overlay langsung di Beranda musik (tab [t]). */
    fun open(t: String = "all") {
        Sq.loadHist()
        closeNowPlaying()
        Ov.close()
        Sq.det.clear()
        Sq.open = true
        Sq.mode = "mhome"
        pick(t)
    }

    fun pick(t: String) { tab = if (t == "mem" && !Stats.isDecember()) "all" else t }

    /** Dari Beranda/Leaderboard kembali ke layar Cari. */
    fun toSearch() {
        Sq.det.clear()
        if (Sq.mode == "mhome") {
            if (Sq.q.isNotBlank() && Sq.res.isNotEmpty()) Sq.mode = "res" else { Sq.q = ""; Sq.mode = "home" }
        } else if (Sq.mode == "lbm") Sq.mode = "home"
        Sq.focusTick++
    }

    fun toLeaderboard() {
        Sq.backTo = if (Sq.mode == "mhome") "mhome" else ""
        Sq.det.clear(); Sq.mode = "lbm"; Sq.lbFrom = false; Lb.load(Lb.cc)
    }

    fun greeting(): String {
        val h = java.time.LocalTime.now().hour
        return when (h) { in 4..10 -> "Selamat pagi"; in 11..14 -> "Selamat siang"; in 15..17 -> "Selamat sore"; else -> "Selamat malam" }
    }

    /** Angka streak yang ditampilkan: bila kemarin bolong & belum didengar hari ini, tampilkan streak lama yang masih bisa dipulihkan. */
    fun shown(i: StreakCore.Info): Int = if (i.recoverable && !i.doneToday) i.prev else i.streak

    fun status(i: StreakCore.Info): String = when {
        i.recoverable -> "Kemarin terlewat. Pulihkan streak ${i.prev} hari sekarang!"
        i.atRisk -> "Dengarkan musik hari ini agar streak tidak putus"
        i.doneToday -> "Hari ini sudah tercatat \u2713"
        i.lostStreak > 0 -> "Streak ${i.lostStreak} hari hilang. Mulai lagi hari ini!"
        else -> "Putar lagu 30 detik untuk memulai streak"
    }
}

// ---------------- lagu dari statistik ----------------

/** Lagu perangkat yang cocok dengan statistik (id yang sama, atau judul + artis yang sama). */
fun statLocal(s: SongStat): Track? {
    if (s.on) return null
    val a = Lib.tr(s.lid)
    if (a != null && !a.on) return a
    val k = s.key.removePrefix("l:")
    return Lib.tracks.firstOrNull { !it.on && (it.t.trim().lowercase() + "|" + it.a.trim().lowercase()) == k }
}

private fun statTrackId(s: SongStat): Long? =
    if (s.on) Online.track(OItem("song", key = s.key.removePrefix("o:"), src = s.src.ifEmpty { "yt" }, vid = s.vid, sp = s.sp, xid = s.xid, pv = s.pv, t = s.t, a = s.a, al = s.al, dur = s.dur, img = s.img)).id
    else statLocal(s)?.id

fun playStats(list: List<SongStat>, i: Int, from: String) {
    val cur = list.getOrNull(i) ?: return
    val id = statTrackId(cur)
    if (id == null) { Ov.toast("Lagu ini sudah tidak ada di pustaka"); return }
    val ids = ArrayList<Long>()
    for (x in list) { val v = if (x === cur) id else statTrackId(x); if (v != null && !ids.contains(v)) ids.add(v) }
    Player.fromNext = from
    Player.play(id, ids)
}

/** Sampul lagu dari statistik (lagu perangkat -> sampul perangkat; online -> gambar daring). */
@Composable
fun StatCover(s: SongStat, sz: Float, rad: Float = 10f, px: Int = 128, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    val loc = statLocal(s)
    Box(modifier.size(sz.dp).clip(RoundedCornerShape(rad.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
        KIc("music", 22f, pal.pd)
        if (loc != null) TrackCover(loc, px, Modifier.fillMaxSize())
        else {
            val d = if (s.img.startsWith("http")) "n:" + s.img else s.cv
            val bmp = rememberCover(d, px)
            if (bmp != null) Canvas(Modifier.fillMaxSize()) { drawCover(bmp, 0f, 0f, size.width, size.height) }
        }
    }
}

// ---------------- kepala & chip ----------------

@Composable
fun MhHeader() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val tier = StreakCore.tier(shown)
    val dec = Stats.isDecember()
    LaunchedEffect(dec, Mh.tab) { if (Mh.tab == "mem" && !dec) Mh.tab = "all" }
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, end = 14.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        KnIb("back", { Sq.back() }, sw = 2.2f)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MhChip("Semua", Mh.tab == "all") { Mh.tab = "all" }
            MhChip("Streak $shown", Mh.tab == "streak", lead = { FlameIcon(tier, 17f, shown > 0) }) { Mh.tab = "streak" }
            if (dec) MhIconChip(Mh.tab == "mem", "Kenang-kenangan") { Mh.tab = "mem" }
        }
        Box(Modifier.size(38.dp).tap { Sq.close(); Dm.page = "profile" }) { CharAvatar(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun MhChip(label: String, on: Boolean, lead: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.height(36.dp).tap { onClick() }.clip(RoundedCornerShape(18.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (lead != null) lead()
        T(label, 14f, color = if (on) Color.White else pal.tx, softWrap = false, maxLines = 1)
    }
}

/** Chip bulat berisi ikon hadiah (muat di sebelah avatar); teks aksesibilitas "Kenang-kenangan". */
@Composable
private fun MhIconChip(on: Boolean, desc: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.size(36.dp).tap { onClick() }.clip(CircleShape).background(if (on) pal.p else pal.ch)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) { KIc("gift", 18f, if (on) Color.White else pal.pd) }
}

// ---------------- isi ----------------

fun LazyListScope.mhBody() {
    when (Mh.tab) {
        "streak" -> item("mh-streak") { StreakPage() }
        "mem" -> item("mh-mem") { MemPage() }
        else -> allBody()
    }
}

private fun LazyListScope.allBody() {
    item("mh-g") { Greeting() }
    item("mh-sb") { StreakBanner() }
    if (Stats.isDecember()) item("mh-mb") { MemBanner() }
    item("mh-qt") { QuickTiles() }
    item("mh-rc") { RecentSection() }
    item("mh-pp") { PopularSection() }
    item("mh-lb") { LibrarySection() }
    item("mh-ar") { ArtistSection() }
    item("mh-em") { EmptyHome() }
}

@Composable
private fun Greeting() {
    Column(Modifier.fillMaxWidth().padding(start = 2.dp, top = 6.dp, bottom = 10.dp)) {
        T(Mh.greeting(), 27f, weight = 800, lh = 32f, maxLines = 1, overflow = TextOverflow.Ellipsis)
        T(Dm.name, 14f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun StreakBanner() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val tier = StreakCore.tier(shown)
    val fp = if (shown > 0) FireTheme.of(tier) else FireTheme.off
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).tap(scale = .97f) { Mh.tab = "streak" }
            .clip(RoundedCornerShape(22.dp)).background(Brush.horizontalGradient(listOf(fp.glow.copy(alpha = .34f), pal.ch)))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { FlameIcon(tier, 40f, shown > 0) }
        Column(Modifier.weight(1f)) {
            T(if (shown > 0) "Streak $shown hari" else "Streak belum menyala", 18f, weight = 800, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T(Mh.status(info), 12.5f, alpha = .8f, lh = 17f, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        KIc("chev", 18f, pal.tx.copy(alpha = .6f), sw = 2.4f)
    }
}

@Composable
private fun MemBanner() {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).tap(scale = .97f) { Mh.tab = "mem" }
            .clip(RoundedCornerShape(22.dp)).background(Brush.horizontalGradient(listOf(hsl(285f, 70f, 48f), hsl(335f, 78f, 56f), hsl(28f, 92f, 58f))))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)), contentAlignment = Alignment.Center) { KIc("gift", 26f, Color.White) }
        Column(Modifier.weight(1f)) {
            T("Kenang-kenangan", 19f, weight = 800, color = Color.White, maxLines = 1, softWrap = false)
            T("Rekap musik ${Stats.today().year} sudah siap. Lihat sekarang!", 12.5f, color = Color.White, alpha = .9f, lh = 17f, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
        }
        KIc("chev", 18f, Color.White.copy(alpha = .85f), sw = 2.4f)
    }
}

private class MhT(val title: String, val onClick: () -> Unit, val lead: @Composable () -> Unit)

@Composable
private fun QuickTiles() {
    val pal = LocalPal.current
    val recents = Stats.recentSongs(8)
    val tiles = ArrayList<MhT>()
    val grad = Brush.linearGradient(listOf(hsl(pal.h, 75f, 64f), hsl(pal.h + 40f, 70f, 50f)))
    @Composable fun ic(name: String) { Box(Modifier.fillMaxSize().background(grad), contentAlignment = Alignment.Center) { KIc(name, 24f, Color.White) } }
    tiles.add(MhT("Leaderboard", { Mh.toLeaderboard() }) { ic("trophy") })
    tiles.add(MhT("Pustaka", { Sq.close(); Lib.view = "all"; Dm.page = "playlist" }) { ic("music") })
    tiles.add(MhT("Favorit", { Sq.close(); Lib.view = "fav"; Dm.page = "playlist" }) { ic("heart") })
    for (p in Lib.playlists.take(3)) tiles.add(MhT(p.name, { Sq.close(); Lib.view = "pl:" + p.id; Dm.page = "playlist" }) { ic("pl") })
    var ri = 0
    while (tiles.size < 8 && ri < recents.size) {
        val s = recents[ri]; val idx = ri; ri++
        tiles.add(MhT(s.t.ifEmpty { "Lagu" }, { playStats(recents, idx, "Beranda") }) { StatCover(s, 56f, 0f, 96, Modifier.fillMaxSize()) })
    }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in tiles.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in row) MhTile(t.title, Modifier.weight(1f), t.onClick, t.lead)
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MhTile(title: String, modifier: Modifier, onClick: () -> Unit, lead: @Composable () -> Unit) {
    val pal = LocalPal.current
    Row(
        modifier.height(56.dp).tap(scale = .97f) { onClick() }.clip(RoundedCornerShape(12.dp)).background(pal.ch),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(56.dp)) { lead() }
        T(title, 13f, weight = 700, lh = 16.5f, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
    }
}

@Composable
private fun MhSec(title: String, action: String = "", onAction: () -> Unit = {}) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(start = 2.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 19f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (action.isNotEmpty()) Box(Modifier.tap { onAction() }.padding(horizontal = 6.dp, vertical = 4.dp)) { T(action, 13f, color = pal.pd, weight = 600, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun MhCard(title: String, sub: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Column(Modifier.width(128.dp).plainClick(onClick)) {
        cover()
        T(title, 13f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        T(sub, 11.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun RecentSection() {
    val l = Stats.recentSongs(12)
    if (l.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MhSec("Terakhir diputar")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            itemsIndexed(l, key = { _, s -> "r" + s.key }) { i, s ->
                MhCard(s.t.ifEmpty { "Tanpa judul" }, s.a, { playStats(l, i, "Terakhir diputar") }) { StatCover(s, 128f, 12f, 160) }
            }
        }
    }
}

@Composable
private fun PopularSection() {
    LaunchedEffect(Lb.cc) { Lb.load(Lb.cc) }
    val r = Lb.r(Lb.cc)
    val its = r.items.filter { it.k == "song" }.take(12)
    Column(Modifier.fillMaxWidth()) {
        MhSec("Lagu populer \u00b7 " + Lb.home(Lb.cc), "Lihat semua") { Mh.toLeaderboard() }
        when {
            its.isNotEmpty() -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                itemsIndexed(its, key = { i, _ -> "p$i" }) { i, x ->
                    MhCard(x.t, x.a, { playItems(its, i, "Lagu populer " + Lb.name(Lb.cc)) }) { KnThumb(x.img, 128f, rad = 12f, px = 160) }
                }
            }
            r.busy -> KnLoad("Memuat lagu populer\u2026")
            r.err.isNotEmpty() -> Row(Modifier.padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                T("Tidak bisa memuat (${r.err.take(40)})", 12.5f, alpha = .7f, modifier = Modifier.weight(1f, false))
                KnBtn("Coba lagi", { Lb.load(Lb.cc, true) }, ghost = true, icon = "refresh")
            }
        }
    }
}

@Composable
private fun LibrarySection() {
    val n = Lib.tracks.size
    if (n == 0) return
    val l = (maxOf(0, n - 12) until n).map { Lib.tracks[it] }.reversed()
    Column(Modifier.fillMaxWidth()) {
        MhSec("Dari pustakamu", "Semua") { Sq.close(); Lib.view = "all"; Dm.page = "playlist" }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            itemsIndexed(l, key = { _, t -> "l" + t.id }) { _, t ->
                MhCard(t.t, t.a, { Player.fromNext = "Pustaka"; Player.play(t.id, l.map { it.id }) }) {
                    Box(Modifier.size(128.dp).clip(RoundedCornerShape(12.dp)).background(LocalPal.current.ch), contentAlignment = Alignment.Center) {
                        KIc("music", 28f, LocalPal.current.pd)
                        TrackCover(t, 160, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/** Gelembung artis: lingkaran gradien (warna dari nama) + huruf awal. */
@Composable
fun ArtBubble(name: String, sz: Float, modifier: Modifier = Modifier) {
    val hue = ((name.lowercase().hashCode() and 0x7fffffff) % 360).toFloat()
    Box(
        modifier.size(sz.dp).clip(CircleShape).background(Brush.linearGradient(listOf(hsl(hue, 70f, 62f), hsl(hue + 40f, 68f, 40f)))),
        contentAlignment = Alignment.Center
    ) { T(name.trim().take(1).uppercase().ifEmpty { "?" }, sz * .42f, color = Color.White, weight = 800, maxLines = 1, softWrap = false) }
}

@Composable
private fun ArtistSection() {
    val l = Stats.topArtists(10)
    if (l.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        MhSec("Artis favoritmu")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            itemsIndexed(l, key = { _, a -> "a" + a.name }) { _, a ->
                Column(Modifier.width(100.dp).plainClick { openSearch(a.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtBubble(a.name, 100f)
                    T(a.name, 13f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    T("Artis", 11.5f, alpha = .7f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun EmptyHome() {
    if (Stats.recentSongs(1).isNotEmpty()) return
    KnEm("Berandamu masih kosong", "Putar lagu dari Pustaka atau cari musik online. Lagu terakhir dan artis favoritmu akan muncul di sini.") {
        KnBtn("Cari musik", { Mh.toSearch() }, icon = "search", fs = 15f)
    }
}
