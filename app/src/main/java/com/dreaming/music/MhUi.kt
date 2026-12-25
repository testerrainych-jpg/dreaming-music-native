package com.dreaming.music

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ============ Beranda musik: gaya kaca (mengikuti tema & mode kaca di Pengaturan) ============

/** Efek kecil yang dipakai bersama (animasi masuk hanya sekali per pembukaan Beranda). */
object MhFx { val seen = HashSet<String>() }

/** Satu lagu di Beranda, apa pun asalnya (online / statistik / pustaka perangkat). */
class MhS(val key: String, val t: String, val a: String, val cover: @Composable (Float, Float, Int) -> Unit, val tid: () -> Long?)

fun mhOf(x: OItem): MhS = MhS("o" + x.key.ifEmpty { x.vid + x.xid + x.t }, x.t.ifEmpty { "Tanpa judul" }, x.a, { sz, rad, px -> KnThumb(x.img, sz, rad = rad, px = px) }) { Online.track(x).id }

fun mhOf(s: SongStat): MhS = MhS("s" + s.key, s.t.ifEmpty { "Tanpa judul" }, s.a, { sz, rad, px -> StatCover(s, sz, rad, px) }) { statTrackId(s) }

fun mhOf(t: Track): MhS = MhS("l${t.id}", t.t.ifEmpty { "Tanpa judul" }, t.a, { sz, rad, px ->
    val pal = LocalPal.current
    Box(Modifier.size(sz.dp).clip(RoundedCornerShape(rad.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
        KIc("music", sz * .4f, pal.pd)
        TrackCover(t, px, Modifier.fillMaxSize())
    }
}) { t.id }

fun playMh(list: List<MhS>, i: Int, from: String) {
    val cur = list.getOrNull(i) ?: return
    val id = cur.tid()
    if (id == null) { Ov.toast("Lagu ini sudah tidak ada di pustaka"); return }
    val ids = ArrayList<Long>()
    for (x in list) { val v = if (x === cur) id else x.tid(); if (v != null && !ids.contains(v)) ids.add(v) }
    Player.fromNext = from
    Player.play(id, ids)
}

// ---------------- umpan lagu online (dengan cache agar Beranda langsung terisi) ----------------

val MH_MOODS = listOf(
    "Semua" to "", "Sedih" to "lagu sedih indonesia", "Senang" to "lagu ceria bahagia", "Mengisi energi" to "lagu semangat olahraga",
    "Santai" to "lagu santai chill", "Fokus" to "lofi fokus belajar", "Galau" to "lagu galau indonesia", "Romantis" to "lagu romantis indonesia", "Pesta" to "lagu pesta dance"
)

object MhFeed {
    class F {
        var items by mutableStateOf<List<OItem>>(emptyList())
        var busy by mutableStateOf(false)
        var err by mutableStateOf("")
        var ts = 0L
    }

    private val st = HashMap<String, F>()
    private const val TTL = 30 * 60 * 1000L

    const val Q_POP = "lagu pop indonesia terpopuler"
    const val Q_NEW = "lagu indonesia rilis terbaru"
    const val Q_EMO = "lagu sedih galau terpopuler indonesia"
    const val Q_NOS = "lagu nostalgia 2000an indonesia"

    fun f(key: String): F = st.getOrPut(key) { F().also { readCache(key, it) } }

    private fun readCache(key: String, f: F) {
        try {
            val j = JSONObject(Dm.str("mh_feed_$key", "{}"))
            val a = j.optJSONArray("items") ?: return
            val out = ArrayList<OItem>()
            for (i in 0 until a.length()) {
                val x = a.optJSONObject(i) ?: continue
                out.add(OItem("song", key = x.optString("key"), src = x.optString("src", "yt"), vid = x.optString("vid"), sp = x.optString("sp"), xid = x.optString("xid"),
                    pv = x.optString("pv"), t = x.optString("t"), a = x.optString("a"), al = x.optString("al"), dur = x.optInt("dur"), img = x.optString("img")))
            }
            f.items = out; f.ts = j.optLong("ts")
        } catch (e: Throwable) { }
    }

    private fun writeCache(key: String, f: F) {
        try {
            val a = JSONArray()
            for (x in f.items) a.put(JSONObject().put("key", x.key).put("src", x.src).put("vid", x.vid).put("sp", x.sp).put("xid", x.xid).put("pv", x.pv)
                .put("t", x.t).put("a", x.a).put("al", x.al).put("dur", x.dur).put("img", x.img))
            Dm.putStr("mh_feed_$key", JSONObject().put("ts", f.ts).put("items", a).toString())
        } catch (e: Throwable) { }
    }

    fun load(key: String, qs: String, force: Boolean = false) {
        val f = f(key)
        if (f.busy) return
        if (!force && f.items.isNotEmpty() && System.currentTimeMillis() - f.ts < TTL) return
        f.busy = true; f.err = ""
        AppScope.launch {
            try {
                val a = OnlineApi.auto(qs, "song")
                val ok = a.outs.firstOrNull { it.err == null && it.r != null } ?: throw (a.outs.firstOrNull { it.err != null }?.err ?: NetErr("Pencarian gagal"))
                val songs = ok.r!!.items.filter { it.k == "song" }.take(30)
                if (songs.isEmpty()) throw NetErr("Hasil kosong")
                f.items = songs; f.ts = System.currentTimeMillis()
                writeCache(key, f)
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) { f.err = e.message?.ifEmpty { null } ?: "Gagal memuat" }
            finally { f.busy = false }
        }
    }
}

/** Gabungan lagu pribadi + populer, selang-seling dan tanpa duplikat. */
fun mhMix(): List<MhS> {
    val out = ArrayList<MhS>(); val seen = HashSet<String>()
    fun add(s: MhS) { if (seen.add(s.t.trim().lowercase() + "|" + s.a.trim().lowercase())) out.add(s) }
    val rec = Stats.recentSongs(8).map { mhOf(it) }
    val pop = Lb.r(Lb.cc).items.filter { it.k == "song" }.take(12).map { mhOf(it) }
    val pf = MhFeed.f("pophits").items.take(10).map { mhOf(it) }
    val lib = Lib.tracks.takeLast(8).reversed().map { mhOf(it) }
    val srcs = listOf(rec, pop, pf, lib)
    val mx = srcs.maxOf { it.size }
    for (i in 0 until mx) for (s in srcs) s.getOrNull(i)?.let { add(it) }
    return out
}

// ---------------- komponen kaca ----------------

/** Panel kaca: ikut mode "Kaca blur" / "Biasa" di Pengaturan. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, radius: Float = 24f, content: @Composable ColumnScope.() -> Unit) {
    val pal = LocalPal.current
    Column(modifier.fillMaxWidth().panel(radius, pal.ch, borderW = if (Dm.glass) 1f else 0f, borderColor = Color.Transparent, clip = true), content = content)
}

/** Animasi masuk: naik halus + memudar, hanya saat pertama kali tampil sejak Beranda dibuka. */
@Composable
fun Modifier.mhEnter(key: String, i: Int = 0): Modifier {
    val first = remember(key) { MhFx.seen.add(key) }
    val a = remember(key) { Animatable(if (first) 0f else 1f) }
    LaunchedEffect(key) { if (first) { delay(i.coerceAtMost(6) * 45L); a.animateTo(1f, tween(560, easing = Motion.EmphasizedDecel)) } }
    return this.graphicsLayer { val v = a.value; alpha = v; translationY = (1f - v) * 18f * density }
}

@Composable
private fun GlassCircle(onClick: () -> Unit, size: Float = 40f, content: @Composable BoxScope.() -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.size(size.dp).tap(scale = .9f) { onClick() }.panel(size / 2f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true),
        contentAlignment = Alignment.Center, content = content
    )
}

/** Bilah atas: judul tengah muncul saat daftar digulir; tombol Acak tetap di kanan. */
@Composable
fun MhTopBar(st: LazyListState) {
    val pal = LocalPal.current
    val sub = Mh.tab != "all"
    val a by remember { derivedStateOf { if (sub) 1f else if (st.firstVisibleItemIndex > 0) 1f else (st.firstVisibleItemScrollOffset / 90f).coerceIn(0f, 1f) } }
    val fade = remember(pal.bg) { Brush.verticalGradient(listOf(pal.bg.copy(alpha = .94f), pal.bg.copy(alpha = .94f), pal.bg.copy(alpha = 0f))) }
    Box(
        Modifier.fillMaxWidth().height(66.dp).drawBehind { drawRect(fade, alpha = a) }.padding(start = 12.dp, end = 12.dp, top = 8.dp),
        contentAlignment = Alignment.TopStart
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassCircle({ Sq.back() }, 40f) { KIc("back", 16f, pal.tx, sw = 2.4f) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                T(when (Mh.tab) { "streak" -> "Streak"; "mem" -> "Kenang-kenangan"; else -> "Beranda" }, 17f, weight = 700, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = a })
            }
            if (!sub) {
                Row(
                    Modifier.height(38.dp).tap(scale = .93f) { val l = mhMix(); if (l.isNotEmpty()) playMh(l.shuffled(), 0, "Acak") }
                        .panel(19f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true).padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    KIc("shuffle", 16f, pal.tx, sw = 2.2f)
                    T("Acak", 14f, weight = 600, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(38.dp).tap { Sq.close(); Dm.page = "profile" }) { CharAvatar(Modifier.fillMaxSize()) }
            } else Spacer(Modifier.width(40.dp))
        }
    }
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
    item("mh-title") { BigTitle() }
    item("mh-chips") { MoodChips() }
    item("mh-mix") { MixSection() }
    item("mh-sb") { GlassStreak() }
    if (Stats.isDecember()) item("mh-mb") { GlassMem() }
    item("mh-qt") { Shortcuts() }
    item("mh-trend") { TrendSection() }
    item("mh-rc") { RecentCarousel() }
    item("mh-new") { FeedCarousel("new", MhFeed.Q_NEW, "Rilis baru", 0) }
    item("mh-pop") { FeedCarousel("pophits", MhFeed.Q_POP, "Hits pop Indonesia", 1) }
    item("mh-emo") { FeedCarousel("emo", MhFeed.Q_EMO, "Musik emosional", 2) }
    item("mh-nos") { FeedCarousel("nost", MhFeed.Q_NOS, "Nostalgia 2000-an", 3) }
    item("mh-lb") { LibCarousel() }
    item("mh-ar") { ArtistRow() }
    item("mh-em") { EmptyBeranda() }
}

private val HARI_ID = arrayOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
private val BLN_ID = arrayOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")

@Composable
private fun BigTitle() {
    val d = LocalDate.now()
    val ds = HARI_ID[d.dayOfWeek.value % 7] + ", " + d.dayOfMonth + " " + BLN_ID[d.monthValue - 1]
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp).mhEnter("title")) {
        T(ds, 13.5f, alpha = .7f, maxLines = 1)
        T("Beranda", 34f, weight = 800, lh = 40f, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        T(Mh.greeting() + ", " + Dm.name, 13.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun MoodChips() {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()).mhEnter("chips", 1),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        MH_MOODS.forEachIndexed { i, m ->
            val on = Mh.mood == i
            val k by animateFloatAsState(if (on) 1f else 0f, tween(240, easing = Motion.Standard), label = "mood")
            Box(
                Modifier.height(36.dp).tap(scale = .94f) { Mh.mood = i }
                    .drawBehind {
                        val r = CornerRadius(18.dp.toPx())
                        drawRoundRect(pal.p, cornerRadius = r, alpha = .22f * k)
                        drawRoundRect(pal.p, cornerRadius = r, alpha = .55f * k, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) { T(m.first, 14.5f, weight = if (on) 700 else 500, color = mixC(pal.tx.copy(alpha = .62f), pal.tx, k), maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun SecHead(title: String, onPlay: (() -> Unit)? = null, onTitle: (() -> Unit)? = null, sub: String = "") {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).then(if (onTitle != null) Modifier.tap(scale = .97f) { onTitle() } else Modifier)) {
            if (sub.isNotEmpty()) T(sub, 11.5f, alpha = .6f, maxLines = 1, ls = .4f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                T(title, 20f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                if (onTitle != null) KIc("chev", 17f, pal.tx.copy(alpha = .6f), sw = 2.6f)
            }
        }
        if (onPlay != null) GlassCircle(onPlay, 42f) { KIc("play", 20f, pal.pd, fill = true, modifier = Modifier.padding(start = 2.dp)) }
    }
}

@Composable
private fun MhRow(s: MhS, onClick: () -> Unit) {
    val pal = LocalPal.current
    val playing = Lib.tr(Player.cur)?.let { it.t == s.t && it.a == s.a } == true
    Row(
        Modifier.fillMaxWidth().tap(scale = .985f) { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        s.cover(46f, 9f, 112)
        Column(Modifier.weight(1f)) {
            T(s.t, 15.5f, weight = 600, color = if (playing) pal.pd else pal.tx, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T(s.a, 12.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun SongCard(list: List<MhS>, from: String, limit: Int = 5) {
    val pal = LocalPal.current
    var open by remember(from) { mutableStateOf(false) }
    val shown = if (open) list else list.take(limit)
    val rot by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 1f, stiffness = 380f), label = "rot")
    GlassCard(Modifier.animateContentSize(spring(dampingRatio = 1f, stiffness = 380f))) {
        Spacer(Modifier.height(4.dp))
        shown.forEachIndexed { i, s -> key(s.key) { MhRow(s) { playMh(list, i, from) } } }
        if (list.size > limit) {
            Row(
                Modifier.fillMaxWidth().tap(scale = .985f) { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                T(if (open) "Lihat lebih sedikit" else "Lihat semua ${list.size} lagu", 14.5f, weight = 600, modifier = Modifier.weight(1f), maxLines = 1)
                Box(Modifier.graphicsLayer { rotationZ = rot }) { KIc("down", 18f, pal.tx, sw = 2.4f) }
            }
        } else Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Skeleton(n: Int) {
    val pal = LocalPal.current
    val inf = rememberInfiniteTransition(label = "sk")
    val a = inf.animateFloat(.35f, .8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ska")
    GlassCard {
        Spacer(Modifier.height(4.dp))
        repeat(n) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).graphicsLayer { alpha = a.value }, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(9.dp)).background(pal.tx.copy(alpha = .12f)))
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.width(150.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(pal.tx.copy(alpha = .12f)))
                    Box(Modifier.width(90.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(pal.tx.copy(alpha = .09f)))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ErrCard(msg: String, retry: () -> Unit) {
    GlassCard {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Tidak bisa memuat (${msg.take(46)})", 13f, alpha = .75f, modifier = Modifier.weight(1f))
            KnBtn("Coba lagi", retry, ghost = true, icon = "refresh")
        }
    }
}

@Composable
private fun MixSection() {
    val m = Mh.mood
    val qs = MH_MOODS[m].second
    LaunchedEffect(m) {
        if (m == 0) { MhFeed.load("pophits", MhFeed.Q_POP); Lb.load(Lb.cc) } else MhFeed.load("mood$m", qs)
    }
    val list = if (m == 0) mhMix() else MhFeed.f("mood$m").items.map { mhOf(it) }
    Column(Modifier.fillMaxWidth().mhEnter("mix", 2)) {
        SecHead("Mix lagu", if (list.isNotEmpty()) ({ playMh(list, 0, "Mix lagu") }) else null)
        Crossfade(m, animationSpec = tween(260, easing = Motion.Standard), label = "mix") { mm ->
            val l = if (mm == 0) mhMix() else MhFeed.f("mood$mm").items.map { mhOf(it) }
            val f = if (mm == 0) MhFeed.f("pophits") else MhFeed.f("mood$mm")
            when {
                l.isNotEmpty() -> SongCard(l, "Mix lagu")
                f.err.isNotEmpty() && !f.busy -> ErrCard(f.err) { MhFeed.load(if (mm == 0) "pophits" else "mood$mm", if (mm == 0) MhFeed.Q_POP else MH_MOODS[mm].second, true) }
                else -> Skeleton(5)
            }
        }
    }
}

@Composable
private fun TrendSection() {
    LaunchedEffect(Lb.cc) { Lb.load(Lb.cc) }
    val r = Lb.r(Lb.cc)
    val l = r.items.filter { it.k == "song" }.take(30).map { mhOf(it) }
    Column(Modifier.fillMaxWidth().mhEnter("trend")) {
        SecHead("Lagu trending untuk kamu", if (l.isNotEmpty()) ({ playMh(l, 0, "Lagu trending") }) else null, sub = Lb.home(Lb.cc))
        when {
            l.isNotEmpty() -> SongCard(l, "Lagu trending")
            r.err.isNotEmpty() && !r.busy -> ErrCard(r.err) { Lb.load(Lb.cc, true) }
            else -> Skeleton(5)
        }
    }
}

@Composable
private fun GlassStreak() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val tier = StreakCore.tier(shown)
    val fp = if (shown > 0) FireTheme.of(tier) else FireTheme.off
    val glow = remember(fp.glow) { Brush.horizontalGradient(listOf(fp.glow.copy(alpha = .30f), Color.Transparent)) }
    Box(Modifier.padding(top = 22.dp).mhEnter("streak")) {
        GlassCard(Modifier.tap(scale = .97f) { Mh.tab = "streak" }) {
            Row(
                Modifier.fillMaxWidth().background(glow).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { FlameIcon(tier, 40f, shown > 0) }
                Column(Modifier.weight(1f)) {
                    T(if (shown > 0) "Streak $shown hari" else "Streak belum menyala", 18f, weight = 800, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T(Mh.status(info), 12.5f, alpha = .8f, lh = 17f, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                KIc("chev", 18f, pal.tx.copy(alpha = .6f), sw = 2.4f)
            }
        }
    }
}

@Composable
private fun GlassMem() {
    val pal = LocalPal.current
    val tint = remember { Brush.horizontalGradient(listOf(hsl(285f, 70f, 48f, .5f), hsl(335f, 78f, 56f, .42f), hsl(28f, 92f, 58f, .36f))) }
    Box(Modifier.padding(top = 10.dp).mhEnter("mem", 1)) {
        GlassCard(Modifier.tap(scale = .97f) { Mh.tab = "mem" }) {
            Row(
                Modifier.fillMaxWidth().background(tint).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = .22f)), contentAlignment = Alignment.Center) { KIc("gift", 26f, Color.White) }
                Column(Modifier.weight(1f)) {
                    T("Kenang-kenangan", 19f, weight = 800, color = Color.White, maxLines = 1, softWrap = false)
                    T("Rekap musik ${Stats.today().year} sudah siap. Lihat sekarang!", 12.5f, color = Color.White, alpha = .9f, lh = 17f, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                }
                KIc("chev", 18f, Color.White.copy(alpha = .85f), sw = 2.4f)
            }
        }
    }
}

@Composable
private fun Shortcuts() {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).mhEnter("short", 2), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((ic, lab, go) in listOf<Triple<String, String, () -> Unit>>(
            Triple("trophy", "Leaderboard", { Mh.toLeaderboard() }),
            Triple("music", "Pustaka", { Sq.close(); Lib.view = "all"; Dm.page = "playlist" }),
            Triple("heart", "Favorit", { Sq.close(); Lib.view = "fav"; Dm.page = "playlist" })
        )) {
            Row(
                Modifier.weight(1f).height(52.dp).tap(scale = .95f) { go() }.panel(20f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
            ) {
                KIc(ic, 18f, pal.pd, sw = 2.2f)
                T(lab, 12.5f, weight = 600, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---------------- karusel: 2 kartu per halaman, berhenti per kartu, titik penunjuk ----------------

@Composable
private fun DotsRow(page: Int, pages: Int) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until pages) {
            val k by animateFloatAsState(if (i == page) 1f else 0f, tween(220, easing = Motion.Standard), label = "dot")
            Box(Modifier.size((5f + 2f * k).dp).clip(CircleShape).background(pal.tx.copy(alpha = .28f + .6f * k)))
        }
    }
}

@Composable
private fun MhCarousel(list: List<MhS>, from: String) {
    val pal = LocalPal.current
    val ls = rememberLazyListState()
    val sw = LocalConfiguration.current.screenWidthDp.coerceAtMost(520)
    val cw = (sw - 28 - 12) / 2.15f
    val pages = ((list.size + 1) / 2).coerceIn(1, 6)
    val page by remember { derivedStateOf { (ls.firstVisibleItemIndex / 2).coerceIn(0, pages - 1) } }
    LazyRow(
        state = ls, flingBehavior = rememberSnapFlingBehavior(ls),
        horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 0.dp)
    ) {
        itemsIndexed(list, key = { _, s -> s.key }) { i, s ->
            Column(Modifier.width(cw.dp).tap(scale = .96f) { playMh(list, i, from) }) {
                s.cover(cw, 16f, 220)
                T(s.t, 13.5f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                T(s.a, 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (pages > 1) DotsRow(page, pages)
}

@Composable
private fun RecentCarousel() {
    val l = Stats.recentSongs(12).map { mhOf(it) }
    if (l.isEmpty()) return
    Column(Modifier.fillMaxWidth().mhEnter("recent")) {
        SecHead("Terakhir diputar")
        MhCarousel(l, "Terakhir diputar")
    }
}

@Composable
private fun FeedCarousel(key: String, qs: String, title: String, order: Int) {
    LaunchedEffect(key) { delay(250L + order * 350L); MhFeed.load(key, qs) }
    val f = MhFeed.f(key)
    val l = f.items.take(12).map { mhOf(it) }
    if (l.isEmpty()) {
        if (f.busy) Column(Modifier.fillMaxWidth()) { SecHead(title); CarouselSkeleton() }
        return
    }
    Column(Modifier.fillMaxWidth().mhEnter("feed$key")) {
        SecHead(title, onTitle = { openSearch(qs) })
        MhCarousel(l, title)
    }
}

@Composable
private fun CarouselSkeleton() {
    val pal = LocalPal.current
    val inf = rememberInfiniteTransition(label = "csk")
    val a = inf.animateFloat(.35f, .8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "cska")
    val cw = (LocalConfiguration.current.screenWidthDp.coerceAtMost(520) - 28 - 12) / 2.15f
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = a.value }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            Column(Modifier.width(cw.dp)) {
                Box(Modifier.size(cw.dp).clip(RoundedCornerShape(16.dp)).background(pal.tx.copy(alpha = .12f)))
                Box(Modifier.padding(top = 10.dp).width(100.dp).height(11.dp).clip(RoundedCornerShape(6.dp)).background(pal.tx.copy(alpha = .12f)))
            }
        }
    }
}

@Composable
private fun LibCarousel() {
    val n = Lib.tracks.size
    if (n == 0) return
    val l = (maxOf(0, n - 12) until n).map { mhOf(Lib.tracks[it]) }.reversed()
    Column(Modifier.fillMaxWidth().mhEnter("lib")) {
        SecHead("Dari pustakamu", onTitle = { Sq.close(); Lib.view = "all"; Dm.page = "playlist" })
        MhCarousel(l, "Pustaka")
    }
}

@Composable
private fun ArtistRow() {
    val l = Stats.topArtists(10)
    if (l.isEmpty()) return
    Column(Modifier.fillMaxWidth().mhEnter("art")) {
        SecHead("Artis favoritmu")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(l, key = { _, a -> "a" + a.name }) { _, a ->
                Column(Modifier.width(96.dp).tap(scale = .94f) { openSearch(a.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtBubble(a.name, 96f)
                    T(a.name, 13f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    T("Artis", 11.5f, alpha = .7f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun EmptyBeranda() {
    if (Stats.recentSongs(1).isNotEmpty() || Lb.r(Lb.cc).items.isNotEmpty() || MhFeed.f("pophits").items.isNotEmpty()) return
    KnEm("Berandamu masih kosong", "Putar lagu dari Pustaka atau cari musik online. Lagu terakhir dan artis favoritmu akan muncul di sini.") {
        KnBtn("Cari musik", { Mh.toSearch() }, icon = "search", fs = 15f)
    }
}
