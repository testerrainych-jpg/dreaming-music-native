package com.dreaming.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

fun fm(ms: Long): String {
    val s = (ms / 1000).toInt().coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

fun toggleFav(t: Track) {
    t.f = !t.f
    if (t.on && t.f) t.sv = true
    Lib.onlineVer++
    Lib.save()
}

fun playFromList(id: Long) {
    val t = Lib.tr(id) ?: return
    if (id == Player.cur) {
        if (t.on && (t.err || t.u.isEmpty())) Online.play(t)
        openNowPlaying()
    } else {
        Player.fromNext = "Pustaka"
        Player.play(id, Lib.viewList())
        openNowPlaying()
    }
}

@Composable
fun PlaylistPage() {
    val c = Lib.tr(Player.cur)
    val pl = c != null && Player.playing
    val view = Lib.view
    PageCol {
        val ab = if (Lib.isAlb) 1 else 0
        H2("Playlist", 0)
        NowCard(c, pl)
        DevCard()
        ActionButtons()
        Tabs()
        if (Lib.isAlb) AlbHead()
        BigField(Lib.fq, { Lib.fq = it }, if (view == "alb") "cari album..." else "cari lagu...", modifier = Modifier.popIf(5 + ab))
        Column(Modifier.fillMaxWidth().popIf(6 + ab)) { if (view == "alb") AlbGrid() else TrackList() }
    }
}

// ---------- kartu sedang diputar (.np) ----------
@Composable
private fun SpinCover(c: Track?, pl: Boolean) {
    val pal = LocalPal.current
    val rot = if (pl) {
        val inf = rememberInfiniteTransition(label = "sp")
        inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart), label = "r")
    } else null
    Box(
        Modifier.size(150.dp).softShadow(75.dp, pal.shadowStrong, 20.dp, 8.dp)
            .graphicsLayer { rotationZ = rot?.value ?: 0f }
            .clip(CircleShape).background(pal.wh)
    ) {
        TrackCover(c, 512, Modifier.padding(6.dp).fillMaxSize().clip(CircleShape), fallbackDefault = true)
    }
}

@Composable
private fun CtBtn(modifier: Modifier = Modifier, size: Float = 64f, bg: Color? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier.size(size.dp).tap(onClick = onClick).clip(CircleShape).then(if (bg != null) Modifier.background(bg) else Modifier),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Baris geser posisi: ruang lingkup & lapisan sendiri, jadi lagu yang berjalan tidak merakit/merekam ulang seluruh kartu dan halaman. */
@Composable
private fun NowSeek() {
    // seek
    var drag by remember { mutableStateOf<Float?>(null) }
    val frac = Player.progress
    val shown = drag ?: (frac * 1000f)
    val durMs = Player.dur
    val sec by remember { derivedStateOf { Player.pos / 1000 } }
    Row(Modifier.fillMaxWidth().graphicsLayer { }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        T(fm(if (drag != null) (drag!! / 1000f * durMs).toLong() else sec * 1000), 18f, softWrap = false)
        // web: input[type=range] tingginya 10px (jempol 30px meluap), jadi tinggi baris ditentukan teks (27px), bukan jempol
        DmSlider(shown, 0f, 1000f, { drag = it }, Modifier.weight(1f).height(27.dp).wrapContentHeight(align = Alignment.CenterVertically, unbounded = true), onDone = {
            val d = drag
            if (d != null && durMs > 0) Player.seekMs((d / 1000f * durMs).toLong())
            drag = null
        })
        T(fm(durMs), 18f, softWrap = false)
    }
}

@Composable
private fun NowCard(c: Track?, pl: Boolean) {
    val pal = LocalPal.current
    FlCard(pop = 1) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            SpinCover(c, pl)
            Column(Modifier.weight(1f)) {
                T(c?.t ?: "Belum ada lagu", 30f, weight = 700)
                T(c?.a ?: "Tambah musik atau pilih lagu", 20f)
                if (c != null) {
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ic("disc", 17f, pal.pd)
                        T(Lib.aname(c), 17f, color = pal.pd, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    }
                    LyChip(c)
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        NowSeek()
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val mi = listOf("list", "shuffle", "repeat")[Player.mode]
            val ml = listOf("Urut", "Acak", "Ulang 1")[Player.mode]
            CtBtn(onClick = { Player.cycleMode() }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Ic(mi, 28f, pal.pd); T(ml, 12f, color = pal.pd, weight = 600) }
            }
            CtBtn(onClick = { Player.back10() }) { T("−10", 28f, color = pal.pd, weight = 600) }
            CtBtn(onClick = { Player.prev() }) { Ic("prev", 28f, pal.pd) }
            CtBtn(size = 86f, bg = pal.p, onClick = { Player.tg() }) { Ic(if (pl) "pause" else "play", 40f, Color.White) }
            CtBtn(onClick = { Player.next() }) { Ic("next", 28f, pal.pd) }
            CtBtn(onClick = { Player.fwd10() }) { T("+10", 28f, color = pal.pd, weight = 600) }
            CtBtn(onClick = { c?.let { toggleFav(it) } }) { Ic("heart", 28f, pal.p, fill = c?.f == true) }
        }
    }
}

// ---------- musik perangkat (.dvc) ----------
@Composable
private fun DvRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 22.dp).popIf(2).panel(32f, pal.cw, 2f, pal.bd).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

@Composable
private fun DevCard() {
    val pal = LocalPal.current
    if (Lib.devBusy) {
        DvRow { Column(Modifier.weight(1f)) { T("Memindai musik di perangkat…", 24f, color = pal.pd, weight = 700); T("Mohon tunggu sebentar", 17f, lh = 23f) } }
    } else if (!Lib.devPerm) {
        DvRow {
            Column(Modifier.weight(1f)) {
                T("Musik di perangkat", 24f, color = pal.pd, weight = 700)
                T("Izinkan akses file audio agar semua lagu di HP muncul otomatis, tanpa tambah satu per satu.", 17f, lh = 23f)
            }
            Btn("Izinkan", k = BtnK.Dvc, icon = "folder") { Dev.ask() }
        }
    } else {
        DvRow {
            Column(Modifier.weight(1f)) {
                T("${Lib.tracks.count { it.dev }} lagu dari perangkat", 24f, color = pal.pd, weight = 700)
                T("Terbaca otomatis dari penyimpanan HP", 17f, lh = 23f)
            }
            Btn("Pindai", k = BtnK.Dvc, ghost = true, icon = "scan") { Dev.scan(false) }
            Btn("", k = BtnK.Dvc, ghost = true, icon = "gear") { devSetSheet() }
        }
    }
}

// ---------- tombol aksi & tab ----------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionButtons() {
    val cu = Lib.curPlaylist
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 18.dp).popIf(3), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Btn("Tambah musik", icon = "upload") { Pick.audio { Lib.addAudio(it) } }
        Btn("Playlist baru", ghost = true, icon = "plus") { newPlaylistSheet() }
        Btn("Album baru", ghost = true, icon = "disc") { newAlbumSheet() }
        if (cu != null) {
            Btn("", ghost = true, icon = "edit") { renamePlaylistSheet(cu) }
            Btn("", ghost = true, icon = "trash") {
                Ov.ask("Hapus playlist ini?") { Lib.playlists.remove(cu); Lib.view = "all"; Lib.save() }
            }
        }
    }
}

@Composable
private fun Chip2(text: String, on: Boolean, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.tap(onClick = onClick).clip(RoundedCornerShape(24.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 24.dp, vertical = 12.dp)
    ) { T(text, 20f, color = if (on) Color.White else pal.pd, softWrap = false, maxLines = 1) }
}

@Composable
private fun Tabs() {
    val v = Lib.view
    val ia = Lib.isAlb
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).popIf(4).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        fun go(x: String) { Lib.view = x; Lib.rl = 150 }
        Chip2("Semua (${Lib.tracks.size})", v == "all") { go("all") }
        Chip2("♥ Favorit", v == "fav") { go("fav") }
        Chip2("Online (${Online.saved()})", v == "onl") { go("onl") }
        Chip2("Album", v == "alb" || ia) { go("alb") }
        for (p in Lib.playlists) Chip2("${p.name} (${p.ids.size})", v == "pl:" + p.id) { go("pl:" + p.id) }
    }
    Spacer(Modifier.height(10.dp))
}

// ---------- kepala album (.ah) ----------
@Composable
private fun Thumb(modifier: Modifier, radius: Float, iconSz: Float, content: @Composable () -> Unit) {
    val pal = LocalPal.current
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
        Ic("disc", iconSz, pal.p)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbHead() {
    val pal = LocalPal.current
    val a = Lib.albByKey(Lib.view.substring(2)) ?: return
    val ar = a.ar.filter { it.isNotEmpty() }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 22.dp).popIf(5).panel(32f, pal.cw, 2f, pal.bd).padding(26.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(170.dp).tap { albumEditSheet(a) }) {
            Thumb(Modifier.fillMaxSize(), 26f, 70f) { AlbumCover(a, 512, Modifier.fillMaxSize()) }
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) { Ic("edit", 17f, Color.White) }
        }
        Column(Modifier.weight(1f)) {
            T(a.name, 30f, weight = 700, lh = 36f)
            T((if (ar.size > 2) "Berbagai artis" else ar.joinToString(", ").ifEmpty { "—" }) + " · ${a.ids.size} lagu", 19f, modifier = Modifier.padding(top = 2.dp))
            FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Putar", k = BtnK.Ah, icon = "play") {
                    val ids = Lib.albIds(a)
                    if (ids.isNotEmpty()) Player.play(ids[0], ids) else Ov.toast("Album ini belum punya lagu")
                }
                Btn("", k = BtnK.Ah, ghost = true, icon = "edit") { albumEditSheet(a) }
                Btn("", k = BtnK.Ah, ghost = true, icon = "plus") { pickTracksSheet(a) }
            }
        }
    }
}

// ---------- grid album (.alg) ----------
@Composable
private fun AlbGrid() {
    val pal = LocalPal.current
    val q = Lib.fq.lowercase()
    val L = Lib.albums().filter { q.isEmpty() || it.name.lowercase().contains(q) }
    val sh = L.take(Lib.rl)
    if (sh.isEmpty()) { Em("Belum ada album ♪"); return }
    for (pair in sh.chunked(2)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            for (a in pair) {
                Column(
                    Modifier.weight(1f).tap(scale = .94f) { Lib.view = "a:" + a.key; Lib.rl = 150; Lib.fq = "" }
                        .clip(RoundedCornerShape(30.dp)).background(pal.rowBg).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Thumb(Modifier.fillMaxWidth().aspectRatio(1f), 26f, 70f) { AlbumCover(a, 300, Modifier.fillMaxSize()) }
                    T(a.name, 22f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false, modifier = Modifier.padding(top = 4.dp))
                    T("${a.ids.size} lagu" + (if (a.custom) " · kustom" else ""), 17f)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    if (L.size > sh.size) Btn("Tampilkan lebih banyak (${L.size - sh.size})", ghost = true, modifier = Modifier.fillMaxWidth().padding(top = 0.dp)) { Lib.rl += 150 }
}

@Composable
private fun Em(t: String) {
    T(t, 21f, alpha = .6f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp))
}

// ---------- daftar lagu (.rw) ----------
@Composable
private fun TrackList() {
    val inP = Lib.curPlaylist
    val q = Lib.fq.lowercase()
    Lib.onlineVer
    val fl = Lib.viewList().filter { id ->
        val t = Lib.tr(id)
        t != null && (q.isEmpty() || (t.t + " " + t.a + " " + Lib.aname(t)).lowercase().contains(q))
    }
    val ids = fl.take(Lib.rl)
    if (ids.isEmpty()) { Em("Belum ada lagu di sini ♪"); return }
    val cur = Player.cur
    val playing = Player.playing
    for (id in ids) {
        val t = Lib.tr(id) ?: continue
        TrackRow(t, inP, cur, playing)
    }
    if (fl.size > ids.size) Btn("Tampilkan lebih banyak (${fl.size - ids.size})", ghost = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Lib.rl += 150 }
}

@Composable
private fun EqNote() {
    val inf = rememberInfiniteTransition(label = "eq")
    val y = inf.animateFloat(0f, -8f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "y")
    T("♪", 30f, color = Color.White, modifier = Modifier.graphicsLayer { translationY = y.value * density },
        shadow = Shadow(Color(0x99000000), Offset(0f, 1f), 6f))
}

@Composable
private fun RowBtn(icon: String, size: Float, color: Color, fill: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).tap(onClick = onClick), contentAlignment = Alignment.Center) { Ic(icon, 25f, color, fill = fill) }
}

@Composable
private fun TrackRow(t: Track, inP: Playlist?, cur: Long, playing: Boolean) {
    val pal = LocalPal.current
    val on = t.id == cur
    val bs = if (inP != null) 44f else 52f
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(26.dp))
            .background(if (on) pal.ch else pal.rowBg).plainClick { playFromList(t.id) }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(if (inP != null) 4.dp else 8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.padding(end = 6.dp).size(68.dp).clip(RoundedCornerShape(18.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
            Ic("music", 30f, pal.p)
            TrackCover(t, 128, Modifier.fillMaxSize())
            if (on && playing) EqNote()
        }
        Column(Modifier.weight(1f)) {
            T(t.t, 23f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            T(t.a + (if (t.al.isNotEmpty()) " · " + t.al else "") + Lyr.tag(t), 17f)
        }
        RowBtn("heart", bs, pal.p, fill = t.f) { toggleFav(t) }
        RowBtn("edit", bs, pal.pd) { editTrackSheet(t) }
        RowBtn("list", bs, pal.pd) { addToPlaylistSheet(t) }
        if (inP != null) RowBtn("move", bs, pal.pd) { moveToPlaylistSheet(t, inP) }
        RowBtn("trash", bs, pal.pd) {
            Ov.ask(
                if (inP != null) "Keluarkan dari playlist?" else if (t.on) "Hapus lagu ini dari pustaka online?"
                else if (t.dev) "Sembunyikan lagu ini dari aplikasi? File aslinya di perangkat tidak dihapus." else "Hapus lagu ini dari penyimpanan?"
            ) {
                if (inP != null) { inP.ids.remove(t.id); Lib.save() } else Lib.delete(t.id)
            }
        }
    }
}
