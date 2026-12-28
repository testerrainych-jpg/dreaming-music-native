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
import androidx.compose.runtime.mutableIntStateOf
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
    /** indeks suasana yang dipilih di Beranda (0 = Semua) */
    var mood by mutableIntStateOf(0)

    /** Buka overlay langsung di Beranda musik (tab [t]). */
    fun open(t: String = "all") {
        Sq.loadHist()
        closeNowPlaying()
        Ov.close()
        Sq.det.clear()
        Sq.markOrigin()   // buka dengan geser masuk ala iOS (titik asal lama tidak dipakai lagi)
        Sq.open = true
        Sq.mode = "mhome"
        MhFx.seen.clear()
        pick(t)
    }

    fun pick(t: String) { tab = if (t == "mem" && !Stats.isDecember()) "all" else t }

    /** Dari Beranda/Leaderboard kembali ke layar Cari. */
    fun toSearch() {
        Sq.det.clear()
        if (Sq.mode == "mhome") {
            if (Sq.q.isNotBlank() && Sq.res.isNotEmpty()) Sq.mode = "res" else { Sq.q = ""; Sq.mode = "home" }
        } else if (Sq.mode == "lbm" || cariSubMode(Sq.mode)) Sq.mode = "home"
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

internal fun statTrackId(s: SongStat): Long? =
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

/** Gelembung artis: lingkaran gradien (warna dari nama) + huruf awal. */
@Composable
fun ArtBubble(name: String, sz: Float, modifier: Modifier = Modifier) {
    val hue = ((name.lowercase().hashCode() and 0x7fffffff) % 360).toFloat()
    Box(
        modifier.size(sz.dp).clip(CircleShape).background(Brush.linearGradient(listOf(hsl(hue, 70f, 62f), hsl(hue + 40f, 68f, 40f)))),
        contentAlignment = Alignment.Center
    ) { T(name.trim().take(1).uppercase().ifEmpty { "?" }, sz * .42f, color = Color.White, weight = 800, maxLines = 1, softWrap = false) }
}
