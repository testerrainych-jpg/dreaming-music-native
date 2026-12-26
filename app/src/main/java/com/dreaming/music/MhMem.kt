package com.dreaming.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// ============ tab "Kenang-kenangan" (Desember) + layar perayaan ============

private val MEDAL = listOf(Color(0xFFF0B020), Color(0xFFA9B4C4), Color(0xFFCF8A4A))

@Composable
fun MemPage() {
    val pal = LocalPal.current
    val sub = Stats.ver
    val year = Stats.today().year
    val total = Stats.totalSec
    val tops = Stats.topSongs(3)
    val tart = Stats.topArtists(3)
    val prog = remember { Animatable(0f) }
    LaunchedEffect(Unit) { prog.animateTo(1f, tween(1700, easing = FastOutSlowInEasing)) }
    val cur = (total * prog.value).toLong()
    val h = cur / 3600; val m = (cur % 3600) / 60; val s = cur % 60
    val big = if (h > 0) "$h jam" else if (m > 0) "$m menit" else "$s detik"
    val small = if (h > 0) "$m menit" else if (m > 0) "$s detik" else ""
    val since = if (Stats.sinceMs > 0) SimpleDateFormat("d MMMM yyyy", Locale("id", "ID")).format(Date(Stats.sinceMs)) else ""
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(hsl(270f, 72f, 40f), hsl(330f, 78f, 52f), hsl(24f, 92f, 56f))))
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp)) {
                T("KENANG-KENANGAN $year", 12f, color = Color.White, alpha = .85f, weight = 700, maxLines = 1)
                T("Total waktu dengarmu", 15f, color = Color.White, alpha = .9f, modifier = Modifier.padding(top = 14.dp))
                T(big, 50f, color = Color.White, weight = 800, lh = 56f, maxLines = 1, softWrap = false, feat = "tnum")
                if (small.isNotEmpty()) T(small, 22f, color = Color.White, weight = 700, lh = 28f, maxLines = 1, softWrap = false, feat = "tnum")
                val eq = total / 210
                T(
                    (if (eq >= 1) "Setara \u00b1$eq lagu penuh. " else "") + (if (since.isNotEmpty()) "Dihitung sejak $since." else ""),
                    12.5f, color = Color.White, alpha = .85f, lh = 17.5f, modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
        KnH("3 lagu terfavorit")
        if (tops.isEmpty()) KnBodyNote("Belum ada lagu yang dihitung. Dengarkan sebuah lagu minimal 30 detik agar masuk daftar ini.")
        for ((i, x) in tops.withIndex()) {
            KnRowBox(false, { playStats(tops, i, "Kenang-kenangan") }) {
                Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { T((i + 1).toString(), 19f, color = MEDAL[i], weight = 800, align = TextAlign.Center, maxLines = 1, softWrap = false) }
                StatCover(x, 54f)
                KnTx(x.t.ifEmpty { "Tanpa judul" }, x.a.ifEmpty { "Artis tidak diketahui" })
                Column(horizontalAlignment = Alignment.End) {
                    T("${x.n}\u00d7", 15f, weight = 800, color = pal.pd, maxLines = 1, softWrap = false)
                    T(Stats.fmtDurShort(x.s.toLong()), 11f, alpha = .65f, maxLines = 1, softWrap = false)
                }
            }
        }
        KnH("3 artis terfavorit")
        if (tart.isEmpty()) KnBodyNote("Belum ada artis yang dihitung.")
        for ((i, a) in tart.withIndex()) {
            KnRowBox(false, { openSearch(a.name) }) {
                Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { T((i + 1).toString(), 19f, color = MEDAL[i], weight = 800, align = TextAlign.Center, maxLines = 1, softWrap = false) }
                ArtBubble(a.name, 54f)
                KnTx(a.name, "${a.n} lagu diputar")
                T(Stats.fmtDurShort(a.s.toLong()), 12f, alpha = .65f, maxLines = 1, softWrap = false)
            }
        }
        KnH("Ringkasan")
        val info = Stats.info()
        val diffSongs = Stats.songs.values.count { it.n > 0 }
        val diffArts = Stats.artists.values.count { it.n > 0 }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemStat("Hari mendengar", Stats.daysListened().toString() + " hari", Modifier.weight(1f))
                MemStat("Streak terpanjang", info.best.toString() + " hari", Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemStat("Lagu berbeda", diffSongs.toString(), Modifier.weight(1f))
                MemStat("Artis berbeda", diffArts.toString(), Modifier.weight(1f))
            }
        }
        Box(Modifier.padding(top = 16.dp)) { KnBtn("Putar ulang perayaan", { Mh.celeb = true }, ghost = true, icon = "gift", fs = 15f) }
        KnBodyNote("Kenang-kenangan hanya tampil di bulan Desember. Waktu dengar dihitung dari saat fitur ini aktif di akunmu; lagu dihitung sebagai \u201cdiputar\u201d bila didengarkan minimal 30 detik.")
    }
}

@Composable
private fun MemStat(label: String, value: String, modifier: Modifier) {
    val pal = LocalPal.current
    Column(modifier.panel(18f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true, clip = true).padding(horizontal = 14.dp, vertical = 12.dp)) {
        T(value, 22f, weight = 800, maxLines = 1, overflow = TextOverflow.Ellipsis)
        T(label, 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
    }
}

// ---------------- perayaan ----------------

/** Dipasang di akar aplikasi: tampil otomatis sekali per tahun saat pertama membuka aplikasi di bulan Desember. */
@Composable
fun KenangHost() {
    LaunchedEffect(Dm.sess, Dm.splash, Stats.dayTick, Stats.ver) {
        delay(600)
        val y = Stats.today().year
        // build uji: jangan menutupi layar-layar uji lain; perayaan otomatis hanya bila tanggal uji dipasang
        if (BuildConfig.DEBUG_NAV && Stats.testToday == null) return@LaunchedEffect
        if (Dm.sess.isNotEmpty() && !Dm.splash && Stats.loaded && Stats.isDecember() && !Stats.celebrated(y) && !Mh.celeb) {
            Mh.celeb = true
            Stats.markCelebrated(y)
        }
    }
    if (!Mh.celeb || Dm.sess.isEmpty()) return
    Celebration()
}

private fun hh(a: Int, b: Int = 0): Float {
    var x = a * 374761393 + b * 668265263 + 1013904223
    x = (x xor (x ushr 13)) * 1274126177
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

private val FW = listOf(Color(0xFFFFD54A), Color(0xFFFF4F8B), Color(0xFF45C4FF), Color(0xFFB36BFF), Color(0xFF5CFFA8), Color(0xFFFF8A3D))

private fun DrawScope.fireworks(t: Float) {
    val w = size.width; val hgt = size.height
    val d = density
    for (b in 0 until 6) {
        val period = 3.2f
        val tt = t - b * .5f
        if (tt < 0f) continue
        val cyc = (tt / period).toInt()
        val age = tt - cyc * period
        val life = 2.3f
        if (age > life) continue
        val seed = b * 101 + cyc * 7919
        val cx = w * (.14f + .72f * hh(seed, 1))
        val cy = hgt * (.08f + .34f * hh(seed, 2))
        val base = FW[(seed and 0x7fffffff) % FW.size]
        val alt = FW[((seed ushr 3) and 0x7fffffff) % FW.size]
        val a = (1f - age / life).coerceIn(0f, 1f)
        val n = 44
        // halo saat meledak
        if (age < .5f) {
            val k = age / .5f
            drawCircle(Brush.radialGradient(listOf(base.copy(alpha = .55f * (1f - k)), Color.Transparent), Offset(cx, cy), 110f * d * (.4f + k)), 110f * d * (.4f + k), Offset(cx, cy))
        }
        for (i in 0 until n) {
            val ang = (i / n.toFloat()) * 6.2831853f + hh(seed, 10 + i) * .25f
            val sp = (90f + 120f * hh(seed, 40 + i)) * d
            val col = if (i % 3 == 0) alt else base
            // jejak (ekor) : titik-titik di posisi usia sebelumnya
            for (k in 0..4) {
                val ak = (age - k * .035f).coerceAtLeast(0f)
                val dist = sp * (1f - exp(-2.2f * ak)) / 2.2f
                val x = cx + cos(ang) * dist
                val y = cy + sin(ang) * dist + 34f * d * ak * ak
                val fade = (1f - k / 5f)
                drawCircle(col.copy(alpha = (a * a * fade).coerceIn(0f, 1f)), (2.4f + 2.4f * a) * d * (1f - k * .12f), Offset(x, y))
            }
        }
        if (age < .16f) drawCircle(Color.White.copy(alpha = (1f - age / .16f) * .8f), 26f * d * (age / .16f + .3f), Offset(cx, cy))
    }
}

private val CONF = listOf(Color(0xFFFFD54A), Color(0xFFFF6E9C), Color(0xFF6EC8FF), Color(0xFFB388FF), Color(0xFF7CFFB2), Color(0xFFFFFFFF))

private fun DrawScope.confetti(t: Float) {
    val w = size.width; val hgt = size.height
    val d = density
    val span = hgt + 40f * d
    for (i in 0 until 70) {
        val sp = 50f + 70f * hh(i, 1)
        val x0 = w * hh(i, 2)
        val y = ((t * sp * d + hh(i, 3) * span) % span) - 20f * d
        val x = x0 + sin(t * (1f + hh(i, 4) * 2f) + i) * 18f * d
        val cw = (5f + 5f * hh(i, 5)) * d
        val ch = cw * .55f
        val rot = (t * (120f + 240f * hh(i, 6)) + i * 30f) % 360f
        rotate(rot, Offset(x, y)) { drawRect(CONF[i % CONF.size].copy(alpha = .9f), Offset(x - cw / 2f, y - ch / 2f), Size(cw, ch)) }
    }
}

@Composable
private fun Celebration() {
    val year = Stats.today().year
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var t0 = -1L
        while (true) withFrameNanos { if (t0 < 0) t0 = it; clock.floatValue = (it - t0) / 1_000_000_000f }
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(500)) }
    val pop = remember { Animatable(.6f) }
    LaunchedEffect(Unit) { delay(250); pop.animateTo(1f, spring(dampingRatio = .55f, stiffness = 260f)) }
    BackHandler { Mh.celeb = false }
    val gold = Brush.horizontalGradient(listOf(Color(0xFFFFE082), Color(0xFFFFB300)))
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = appear.value }
            .background(Brush.verticalGradient(listOf(Color(0xFF0E0724), Color(0xFF2B0B46), Color(0xFF5A1749))))
            .plainClick { }
    ) {
        Canvas(Modifier.fillMaxSize()) { val t = clock.floatValue; fireworks(t); confetti(t) }
        Column(
            Modifier.align(Alignment.Center).padding(28.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(96.dp).graphicsLayer { val s = 1f + .06f * sin(clock.floatValue * 3.2f); scaleX = s; scaleY = s }
                    .clip(CircleShape).background(gold),
                contentAlignment = Alignment.Center
            ) { KIc("gift", 50f, Color(0xFF3A1450), sw = 1.8f) }
            T("Selamat Desember!", 32f, color = Color.White, weight = 800, lh = 38f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp))
            T(
                "Setahun penuh ditemani musik.\nKenang-kenangan $year milikmu sudah siap dilihat.",
                15f, color = Color.White, alpha = .86f, lh = 22f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )
            if (Stats.totalSec >= 60) Box(Modifier.padding(top = 16.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .14f)).padding(horizontal = 16.dp, vertical = 8.dp)) {
                T("Kamu mendengarkan " + Stats.fmtDur(Stats.totalSec), 13.5f, color = Color.White, weight = 700, align = TextAlign.Center)
            }
            Box(
                Modifier.padding(top = 28.dp).fillMaxWidth().height(52.dp).tap { Mh.celeb = false; Mh.open("mem") }
                    .clip(RoundedCornerShape(26.dp)).background(gold),
                contentAlignment = Alignment.Center
            ) { T("Lihat kenang-kenangan", 16f, color = Color(0xFF3A1450), weight = 800, maxLines = 1, softWrap = false) }
            Box(Modifier.padding(top = 8.dp).height(44.dp).tap { Mh.celeb = false }.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                T("Nanti saja", 14f, color = Color.White, alpha = .8f, weight = 600)
            }
        }
    }
}
