package com.dreaming.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// ============ halaman Cari ala video: judul besar, ubin "Jelajahi", baris "Tanya…", "Pencarian kamu" ============

/** Tinggi blok judul besar "Cari" (dp); menyusut saat daftar digulir ke atas. */
const val CARI_TITLE_DP = 52

/** Mode halaman turunan Cari (tombol kembali / tab Cari membawa kembali ke "home"). */
fun cariSubMode(m: String): Boolean = m == "mood" || m == "new" || m == "heard"

private class CariTile(val title: String, val icon: String, val hue: Float)

private val CARI_TILES = listOf(
    CariTile("Suasana dan gaya musik", "radio", 178f),
    CariTile("Tangga lagu", "trophy", 352f),
    CariTile("Rilis baru", "star", 272f),
    CariTile("Yang sudah kamu dengar", "clock", 214f)
)

/** Suasana hati (kiri) dan gaya musik: nama -> kata kunci pencarian, hue ubin. */
private class CariMood(val name: String, val q: String, val hue: Float)

private val CARI_SUASANA = listOf(
    CariMood("Santai", "lagu santai chill", 190f), CariMood("Semangat", "lagu semangat olahraga", 22f),
    CariMood("Galau", "lagu galau indonesia", 262f), CariMood("Romantis", "lagu romantis indonesia", 336f),
    CariMood("Fokus", "lofi fokus belajar", 158f), CariMood("Pesta", "lagu pesta dance", 300f),
    CariMood("Sedih", "lagu sedih indonesia", 226f), CariMood("Senang", "lagu ceria bahagia", 46f),
    CariMood("Tidur", "musik tidur tenang", 240f), CariMood("Perjalanan", "lagu perjalanan road trip", 112f)
)

private val CARI_GAYA = listOf(
    CariMood("Pop Indonesia", "lagu pop indonesia terpopuler", 340f), CariMood("Rock", "lagu rock populer", 8f),
    CariMood("Hip-hop", "hip hop rap indonesia", 36f), CariMood("Dangdut", "lagu dangdut populer", 128f),
    CariMood("K-pop", "k-pop populer", 316f), CariMood("Jazz", "jazz santai", 204f),
    CariMood("Akustik", "lagu akustik indonesia", 84f), CariMood("Anime", "lagu anime populer", 286f),
    CariMood("EDM", "edm populer", 252f), CariMood("Lo-fi", "lofi hip hop", 174f),
    CariMood("Reggae", "reggae populer", 96f), CariMood("Nostalgia 2000-an", "lagu nostalgia 2000an indonesia", 28f)
)

/** Latar ubin berwarna: gradien dua nada + kilau kaca di sudut kiri atas. Mengikuti gelap/terang tema. */
@Composable
private fun Modifier.cariTileBg(hue: Float, radius: Float): Modifier {
    val pal = LocalPal.current
    val gl = Dm.glass
    val a = if (pal.dk) hsl(hue, 58f, 40f) else hsl(hue, 70f, 55f)
    val b = if (pal.dk) hsl(hue + 18f, 62f, 28f) else hsl(hue + 18f, 72f, 43f)
    return this.clip(RoundedCornerShape(radius.dp)).background(Brush.linearGradient(listOf(a, b), Offset.Zero, Offset(520f, 520f)))
        .drawWithContent {
            drawContent()
            if (gl) {
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent), 0f, size.height * .6f), cornerRadius = CornerRadius(radius.dp.toPx()))
                drawRoundRect(Color.White.copy(alpha = .26f), cornerRadius = CornerRadius(radius.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
        }
}

@Composable
private fun BoxScope.TileIcon(icon: String, sz: Float) {
    Box(Modifier.align(Alignment.BottomEnd).offset(x = (sz * .16f).dp, y = (sz * .16f).dp).graphicsLayer { alpha = .30f; rotationZ = -14f }) {
        KIc(icon, sz, Color.White, sw = 1.7f)
    }
}

/** Satu ubin "Jelajahi" (besar, ikon pudar di sudut kanan bawah). */
@Composable
private fun TileBig(t: CariTile, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(98.dp).tap(scale = .95f, onClick = onClick).cariTileBg(t.hue, 22f).padding(start = 14.dp, top = 12.dp, end = 12.dp)) {
        T(t.title, 16f, color = Color.White, weight = 700, lh = 19f, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(.82f))
        TileIcon(t.icon, 70f)
    }
}

/** Ubin kecil untuk halaman suasana/gaya. */
@Composable
private fun TileSmall(m: CariMood, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(70.dp).tap(scale = .95f, onClick = onClick).cariTileBg(m.hue, 18f).padding(start = 14.dp, end = 10.dp), contentAlignment = Alignment.CenterStart) {
        T(m.name, 15.5f, color = Color.White, weight = 700, lh = 18f, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(.9f))
    }
}

/** Judul besar "Cari" yang menyusut (tinggi & kepekatan) mengikuti [collapsePx] (0 .. tinggi penuh). */
@Composable
fun CariTitle(collapsePx: () -> Float) {
    val full = with(LocalDensity.current) { CARI_TITLE_DP.dp.toPx() }
    Box(
        Modifier.fillMaxWidth().graphicsLayer { alpha = (1f - (collapsePx() / full) * 1.25f).coerceIn(0f, 1f) }
            .clipToBounds()
            .layout { m, c ->
                val p = m.measure(c)
                val h = (p.height - collapsePx()).coerceIn(0f, p.height.toFloat()).toInt()
                layout(p.width, h) { p.place(0, h - p.height) }
            }
            .height(CARI_TITLE_DP.dp),
        contentAlignment = Alignment.CenterStart
    ) { T("Cari", 34f, weight = 800, lh = 40f, maxLines = 1, modifier = Modifier.padding(start = 20.dp, top = 6.dp)) }
}

/** Kepala halaman turunan (tombol kembali + judul + aksi opsional). */
@Composable
fun CariSubHeader(title: String, sub: String = "", action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, end = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        KnIb("back", { Sq.back() }, sw = 2.2f)
        Column(Modifier.weight(1f).padding(start = 2.dp)) {
            T(title, 22f, weight = 700, lh = 25.3f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) T(sub, 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        action?.invoke()
    }
}

fun cariSubTitle(m: String): String = when (m) { "mood" -> "Suasana dan gaya musik"; "new" -> "Rilis baru"; else -> "Yang sudah kamu dengar" }

// ---------------- isi halaman Cari (beranda Cari) ----------------

@Composable
private fun CariTiles() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TileBig(CARI_TILES[0], Modifier.weight(1f)) { Sq.mode = "mood" }
            TileBig(CARI_TILES[1], Modifier.weight(1f)) { Mh.toLeaderboard() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TileBig(CARI_TILES[2], Modifier.weight(1f)) { Sq.mode = "new" }
            TileBig(CARI_TILES[3], Modifier.weight(1f)) { Sq.mode = "heard" }
        }
    }
}

/** Baris "Tanya …" (ikon ?, subjudul, panah) yang membuka asisten perintah. */
@Composable
private fun CariAskRow() {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().tap(scale = .97f) { openAsk() }
            .panel(20f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true, clip = true).padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(hsl(pal.h, if (pal.dk) 55f else 70f, if (pal.dk) 46f else 52f)), contentAlignment = Alignment.Center) {
            T("?", 21f, color = Color.White, weight = 800, align = TextAlign.Center, maxLines = 1, softWrap = false)
        }
        Column(Modifier.weight(1f)) {
            T("Tanya $ASK_NAME", 16f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T("Cari fitur, benahi masalah, atau atur musik dengan kata-kata.", 12.5f, alpha = .7f, lh = 17f, modifier = Modifier.padding(top = 2.dp))
        }
        Box(Modifier.graphicsLayer { alpha = .5f }) { KIc("chev", 18f, pal.tx, sw = 2.4f) }
    }
}

@Composable
private fun CariSecHead(title: String, action: String = "", onAction: () -> Unit = {}) {
    val pal = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(start = 2.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 21f, weight = 700, maxLines = 1, modifier = Modifier.weight(1f))
        if (action.isNotEmpty()) Box(Modifier.tap(scale = .92f, onClick = onAction).padding(horizontal = 8.dp, vertical = 6.dp)) { T(action, 14f, color = pal.pd, weight = 600, maxLines = 1, softWrap = false) }
    }
}

/** Bagian atas beranda Cari: Jelajahi + Tanya. Riwayat ("Pencarian kamu") dirakit oleh Search.kt agar memakai baris riwayatnya. */
fun LazyListScope.cariTop() {
    item("cj") { CariSecHead("Jelajahi") }
    item("ct") { CariTiles() }
    item("ca") { Box(Modifier.padding(top = 14.dp)) { CariAskRow() } }
}

fun LazyListScope.cariHistHead(onClear: () -> Unit) {
    item("chh") { CariSecHead("Pencarian kamu", "Hapus semua", onClear) }
}

// ---------------- halaman turunan ----------------

private fun LazyListScope.moodGrid(l: List<CariMood>) {
    val rows = l.chunked(2)
    itemsIndexed(rows, key = { _, r -> "m" + r[0].name }) { _, r ->
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (m in r) TileSmall(m, Modifier.weight(1f)) { Sq.submit(m.q, false) }
            if (r.size == 1) Box(Modifier.weight(1f))
        }
    }
}

fun LazyListScope.cariMoodBody() {
    item("mh1") { CariSecHead("Suasana") }
    moodGrid(CARI_SUASANA)
    item("mh2") { CariSecHead("Gaya musik") }
    moodGrid(CARI_GAYA)
}

fun LazyListScope.cariNewBody() {
    item("nl") {
        LaunchedEffect(Unit) { MhFeed.load("new", MhFeed.Q_NEW) }
    }
    val f = MhFeed.f("new")
    val songs = f.items
    if (songs.isEmpty()) {
        if (f.busy) item("nb") { KnLoad("Memuat rilis terbaru…") }
        else if (f.err.isNotEmpty()) item("ne") { KnEm("Gagal memuat", f.err) { KnBtn("Coba lagi", { MhFeed.load("new", MhFeed.Q_NEW, true) }, icon = "refresh", fs = 15f) } }
        else item("n0") { KnLoad("Memuat rilis terbaru…") }
        return
    }
    item("np") { Box(Modifier.padding(start = 2.dp, top = 4.dp, bottom = 6.dp)) { KnBtn("Putar semua", { playItems(songs, 0, "Rilis baru") }, icon = "play", fs = 15f) } }
    itemsIndexed(songs, key = { i, x -> "n$i" + x.key }) { _, x -> SongRowK(x, songs, "Rilis baru") }
}

fun LazyListScope.cariHeardBody() {
    val l = Stats.recentSongs(30)
    if (l.isEmpty()) { item("h0") { KnEm("Belum ada yang didengar", "Lagu yang kamu putar akan muncul di sini, lengkap dengan jumlah putarnya.") }; return }
    item("hp") { Box(Modifier.padding(start = 2.dp, top = 4.dp, bottom = 6.dp)) { KnBtn("Putar semua", { playStats(l, 0, "Yang sudah kamu dengar") }, icon = "play", fs = 15f) } }
    itemsIndexed(l, key = { _, s -> "hr" + s.key }) { i, s ->
        KnRowBox(false, { playStats(l, i, "Yang sudah kamu dengar") }) {
            StatCover(s, 54f, 10f)
            KnTx(s.t.ifEmpty { "Tanpa judul" }, s.a + (if (s.n > 0) " · " + s.n + "× diputar" else ""))
        }
    }
}
