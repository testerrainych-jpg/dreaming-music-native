package com.dreaming.music

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

fun pickCover(cb: (Bitmap) -> Unit) {
    Pick.image(false) { uris ->
        val u = uris.firstOrNull()
        if (u != null) {
            bgWork({
                val src = Imgs.decodeUri(Dm.app, u, 2400)
                if (src == null) null else Imgs.crop(src, 1f, 1f, 600, .5f)
            }) { b -> if (b != null) cb(b) else Ov.toast("Gambar tidak bisa dibaca") }
        }
    }
}

@Composable
private fun CoverBox(sz: Float, icon: String, preview: Bitmap?, fallback: @Composable () -> Unit = {}) {
    val pal = LocalPal.current
    Box(Modifier.size(sz.dp).clip(RoundedCornerShape(18.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
        Ic(icon, 34f, pal.p)
        if (preview != null) {
            val ib = remember(preview) { preview.asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) { drawCover(ib, 0f, 0f, size.width, size.height) }
        } else fallback()
    }
}

/** `.sh small.nt`: 12px, opacity .65, line-height 1.4, margin 8px 0. */
@Composable
private fun Note(t: String, modifier: Modifier) {
    T(t, 12f, alpha = .65f, lh = 16.8f, modifier = modifier.fillMaxWidth())
}

/** `.btn.g.w`: lebar penuh, margin-top 8 (elemen sebaris -> pakai Flow.fi). */
@Composable
private fun Full(text: String, modifier: Modifier, ghost: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Btn(text, ghost = ghost, danger = danger, k = BtnK.Sheet, modifier = modifier.fillMaxWidth(), onClick = onClick)
}

// ---------- playlist ----------
fun newPlaylistSheet() {
    Ov.show {
        var n by remember { mutableStateOf("") }
        val f = Flow()
        SheetTitle("Playlist baru", f.m(0f, 12f))
        Field(n, { n = it }, f.m(0f, 14f), placeholder = "Nama playlist")
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Buat", k = BtnK.Sheet) {
                val nm = n.trim()
                if (nm.isNotEmpty()) {
                    val p = Playlist(System.currentTimeMillis(), nm)
                    Lib.playlists.add(p); Lib.view = "pl:" + p.id; Lib.rl = 150
                    Ov.close(); Lib.save(); Ov.toast("Playlist dibuat ✓")
                }
            }
        }
    }
}

fun renamePlaylistSheet(p: Playlist) {
    Ov.show {
        var n by remember { mutableStateOf(p.name) }
        val f = Flow()
        SheetTitle("Ganti nama playlist", f.m(0f, 12f))
        Field(n, { n = it }, f.m(0f, 14f))
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) { p.name = n.trim().ifEmpty { p.name }; Ov.close(); Lib.save() }
        }
    }
}

fun addToPlaylistSheet(t: Track) {
    if (Lib.playlists.isEmpty()) {
        Ov.show {
            val f = Flow()
            SheetTitle("Belum ada playlist", f.m(0f, 12f))
            T("Buat playlist dulu lewat tombol \"Playlist baru\".", 14f, modifier = f.m(0f, 0f))
            SheetRow(f.m(14f, 0f)) { Btn("OK", k = BtnK.Sheet) { Ov.close() } }
        }
        return
    }
    Ov.show {
        val f = Flow()
        SheetTitle("Tambah \"${t.t}\" ke...", f.m(0f, 12f))
        for (p in Lib.playlists) Full(p.name + (if (p.ids.contains(t.id)) " ✓" else ""), f.fi(8f, 0f)) {
            if (!p.ids.contains(t.id)) p.ids.add(t.id)
            Ov.close(); Lib.save(); Ov.toast("Ditambahkan ke ${p.name} ✓")
        }
    }
}

fun moveToPlaylistSheet(t: Track, cp: Playlist) {
    val ot = Lib.playlists.filter { it !== cp }
    if (ot.isEmpty()) {
        Ov.show {
            val f = Flow()
            SheetTitle("Belum ada playlist lain", f.m(0f, 12f))
            T("Buat playlist baru dulu lewat tombol \"Playlist baru\", lalu pindahkan lagunya.", 14f, modifier = f.m(0f, 0f))
            SheetRow(f.m(14f, 0f)) { Btn("OK", k = BtnK.Sheet) { Ov.close() } }
        }
        return
    }
    Ov.show {
        val f = Flow()
        SheetTitle("Pindahkan \"${t.t}\" ke...", f.m(0f, 12f))
        for (p in ot) Full("${p.name} (${p.ids.size})", f.fi(8f, 0f)) {
            cp.ids.remove(t.id)
            if (!p.ids.contains(t.id)) p.ids.add(t.id)
            Ov.close(); Lib.save(); Ov.toast("Dipindahkan ke ${p.name} ✓")
        }
        SheetRow(f.m(14f, 0f)) { Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() } }
    }
}

// ---------- musik perangkat ----------
fun devSetSheet() {
    Ov.show {
        var min by remember { mutableStateOf(Lib.devMin) }
        val f = Flow()
        SheetTitle("Musik di perangkat", f.m(0f, 12f))
        CheckRow(min, "Sembunyikan audio pendek (< 30 detik, mis. rekaman singkat)", f.m(12f, 4f)) { min = !min }
        Note("${Lib.tracks.count { it.dev }} lagu terbaca · ${Lib.devHidden.size} disembunyikan. Semua file audio di HP dibaca otomatis; file aslinya tidak diubah atau dihapus.", f.m(8f, 8f))
        if (Lib.devHidden.isNotEmpty()) Full("Tampilkan lagi lagu yang disembunyikan", f.fi(8f, 0f)) {
            Lib.devHidden.clear(); Ov.close(); Lib.save(); Dev.scan(false)
        }
        SheetRow(f.m(14f, 0f)) {
            Btn("Tutup", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Pindai ulang", k = BtnK.Sheet) { Lib.devMin = min; Ov.close(); Lib.save(); Dev.scan(false) }
        }
    }
}

// ---------- edit lagu ----------
fun editTrackSheet(t: Track) {
    Ov.show {
        val pal = LocalPal.current
        var e1 by remember { mutableStateOf(t.t) }
        var e2 by remember { mutableStateOf(t.a) }
        var e3 by remember { mutableStateOf(t.al) }
        var chg by remember { mutableIntStateOf(0) }
        var nc by remember { mutableStateOf<Bitmap?>(null) }
        var albF by remember { mutableStateOf(false) }
        val f = Flow()
        SheetTitle("Edit lagu", f.m(0f, 12f))
        SheetLabel("Judul", f.m(10f, 4f))
        Field(e1, { e1 = it }, f.m(0f, 14f))
        SheetLabel("Artis", f.m(10f, 4f))
        Field(e2, { e2 = it }, f.m(0f, 14f))
        SheetLabel("Album", f.m(10f, 4f))
        Field(e3, { e3 = it }, f.m(0f, 14f), placeholder = "Tanpa album", onFocus = { albF = it })
        val al = Lib.albums().filter { it.key.isNotEmpty() }
        // web: <datalist> -> saran muncul hanya saat kolom Album difokuskan (tidak mengubah tata letak saat diam)
        if (albF && al.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (a in al) {
                    val on = e3.trim().lowercase() == a.key
                    Box(Modifier.tap { e3 = a.name }.clip(RoundedCornerShape(16.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        T(a.name, 13f, color = if (on) androidx.compose.ui.graphics.Color.White else pal.pd, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        SheetLabel("Cover lagu (opsional)", f.m(10f, 4f))
        Row(f.m(4f, 8f), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverBox(84f, "music", if (chg == 2) nc else null) { if (chg == 0) TrackCover(t, 300, Modifier.fillMaxSize()) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Pilih gambar", ghost = true, k = BtnK.Sheet) { pickCover { nc = it; chg = 2 } }
                Btn("Hapus", ghost = true, k = BtnK.Sheet) { nc = null; chg = 1 }
            }
        }
        Note((if (t.dev) "Perubahan hanya berlaku di aplikasi; file asli di perangkat tidak diubah. " else "") + "Cover lagu menggantikan cover album untuk lagu ini saja.", f.m(8f, 8f))
        lyricsButton(t, f.fi(8f, 0f), { chg != 0 || e1.trim() != t.t || e2.trim() != t.a || e3.trim() != t.al }) {
            t.t = e1.trim().ifEmpty { t.t }; t.a = e2.trim().ifEmpty { "Unknown" }; t.al = e3.trim()
            if (chg != 0) {
                if (t.cv.isNotEmpty()) { Covers.delUser(t.cv); t.cv = "" }
                if (chg == 2 && nc != null) { t.cv = "t" + t.id; Covers.set(t.cv, nc!!) }
            }
            Lib.save(); Player.libChanged()
        }
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) {
                t.t = e1.trim().ifEmpty { t.t }; t.a = e2.trim().ifEmpty { "Unknown" }; t.al = e3.trim()
                if (chg != 0) {
                    if (t.cv.isNotEmpty()) { Covers.delUser(t.cv); t.cv = "" }
                    if (chg == 2 && nc != null) { t.cv = "t" + t.id; Covers.set(t.cv, nc!!) }
                }
                Ov.close(); Lib.save(); Player.libChanged(); Ov.toast("Lagu diperbarui ✓")
            }
        }
    }
}

// ---------- album ----------
fun albumEditSheet(a0: AlbumView) {
    if (a0.key.isEmpty()) { Ov.toast("Kelompok \"Tanpa album\" tidak bisa diedit"); return }
    Ov.show {
        var e1 by remember { mutableStateOf(a0.name) }
        var chg by remember { mutableIntStateOf(0) }
        var nc by remember { mutableStateOf<Bitmap?>(null) }
        val f = Flow()
        SheetTitle("Edit album", f.m(0f, 12f))
        SheetLabel("Nama album", f.m(10f, 4f))
        Field(e1, { e1 = it }, f.m(0f, 14f))
        SheetLabel("Cover album", f.m(10f, 4f))
        Row(f.m(4f, 8f), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverBox(84f, "disc", if (chg == 2) nc else null) { if (chg == 0) AlbumCover(Lib.albByKey(a0.key) ?: a0, 300, Modifier.fillMaxSize()) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Pilih gambar", ghost = true, k = BtnK.Sheet) { pickCover { nc = it; chg = 2 } }
                Btn("Hapus", ghost = true, k = BtnK.Sheet) { nc = null; chg = 1 }
            }
        }
        Note("Cover ini dipakai semua lagu di album (kecuali lagu yang punya cover sendiri).", f.m(8f, 8f))
        Full("Pilih lagu di album…", f.fi(8f, 0f)) { Ov.close(); pickTracksSheet(Lib.albByKey(a0.key) ?: a0) }
        Full("Hapus album", f.fi(8f, 0f), danger = true) {
            Ov.ask("Hapus album \"${a0.name}\"? Lagu tidak dihapus, hanya dikeluarkan dari album.") {
                for (t in Lib.tracks) if (Lib.akey(t) == a0.key) t.al = ""
                Lib.albumDefs.removeAll { it.name.trim().lowercase() == a0.key }
                Lib.acv[a0.key]?.let { Covers.delUser(it) }
                Lib.acv.remove(a0.key)
                Lib.view = "alb"; Lib.save(); Ov.toast("Album dihapus")
            }
        }
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) {
                val nn = e1.trim()
                if (nn.isEmpty()) { Ov.toast("Isi nama album dulu"); return@Btn }
                val nk = nn.lowercase()
                if (nk != a0.key && Lib.albums().any { it.key == nk }) { Ov.toast("Nama album sudah dipakai"); return@Btn }
                if (nn != a0.name) {
                    for (t in Lib.tracks) if (Lib.akey(t) == a0.key) t.al = nn
                    val i = Lib.albumDefs.indexOfFirst { it.name.trim().lowercase() == a0.key }
                    if (i >= 0) Lib.albumDefs[i] = AlbumDef(Lib.albumDefs[i].id, nn)
                    if (nk != a0.key) { val k = Lib.acv.remove(a0.key); if (k != null) Lib.acv[nk] = k }
                    if (Lib.view == "a:" + a0.key) Lib.view = "a:$nk"
                }
                if (chg != 0) {
                    Lib.acv[nk]?.let { Covers.delUser(it) }
                    Lib.acv.remove(nk)
                    if (chg == 2 && nc != null) {
                        val ck = "a" + java.lang.Long.toString(System.currentTimeMillis(), 36)
                        Lib.acv[nk] = ck; Covers.set(ck, nc!!)
                    }
                }
                Ov.close(); Lib.save(); Ov.toast("Album diperbarui ✓")
            }
        }
    }
}

fun newAlbumSheet() {
    Ov.show {
        var e1 by remember { mutableStateOf("") }
        var nc by remember { mutableStateOf<Bitmap?>(null) }
        val f = Flow()
        SheetTitle("Album baru", f.m(0f, 12f))
        SheetLabel("Nama album", f.m(10f, 4f))
        Field(e1, { e1 = it }, f.m(0f, 14f), placeholder = "Nama album")
        SheetLabel("Cover album (opsional)", f.m(10f, 4f))
        Row(f.m(4f, 8f), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverBox(84f, "disc", nc)
            Btn("Pilih gambar", ghost = true, k = BtnK.Sheet) { pickCover { nc = it } }
        }
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Buat & pilih lagu", k = BtnK.Sheet) {
                val nn = e1.trim()
                if (nn.isEmpty()) { Ov.toast("Isi nama album dulu"); return@Btn }
                val nk = nn.lowercase()
                if (Lib.albums().any { it.key == nk }) { Ov.toast("Album itu sudah ada"); return@Btn }
                Lib.albumDefs.add(AlbumDef(System.currentTimeMillis(), nn))
                if (nc != null) {
                    val ck = "a" + java.lang.Long.toString(System.currentTimeMillis(), 36)
                    Lib.acv[nk] = ck; Covers.set(ck, nc!!)
                }
                Lib.view = "a:$nk"; Lib.rl = 150; Lib.fq = ""
                Ov.close(); Lib.save()
                Lib.albByKey(nk)?.let { pickTracksSheet(it) }
            }
        }
    }
}

fun pickTracksSheet(a: AlbumView) {
    Ov.show {
        val pal = LocalPal.current
        val sel = remember { mutableStateListOf<Long>().also { it.addAll(a.ids) } }
        var q2 by remember { mutableStateOf("") }
        val f = Flow()
        SheetTitle("Lagu di \"${a.name}\"", f.m(0f, 12f))
        Field(q2, { q2 = it }, f.m(0f, 14f), placeholder = "cari lagu...")
        val ql = q2.lowercase()
        val arr = Lib.tracks.filter { ql.isEmpty() || (it.t + " " + it.a + " " + Lib.aname(it)).lowercase().contains(ql) }.take(300)
        val maxH = (LocalConfiguration.current.screenHeightDp * 0.48f).dp
        // .pkl{max-height:48vh;overflow:auto;margin-top:6px} (runtuh dengan margin-bawah .in 14) ; .em{padding:30px;opacity:.6}
        Column(f.m(6f, 0f).fillMaxWidth().heightIn(max = maxH).verticalScroll(rememberScrollState())) {
            if (arr.isEmpty()) T("Tidak ada lagu", 14f, alpha = .6f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp))
            for (t in arr) {
                val on = sel.contains(t.id)
                // label.pk{display:flex;gap:12px;align-items:center;padding:9px 2px;border-bottom:1px solid var(--bd)}
                Row(
                    Modifier.fillMaxWidth().plainClick { if (on) sel.remove(t.id) else sel.add(t.id) }
                        .drawBehind { drawRect(pal.bd, Offset(0f, size.height - 1.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
                        .padding(horizontal = 2.dp, vertical = 9.dp).padding(bottom = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    ChromeCheck(on, 20f)
                    Column(Modifier.weight(1f)) {
                        T(t.t, 14f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(t.a + (if (t.al.isNotEmpty()) " · " + t.al else ""), 12f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        SheetRow(f.m(14f, 0f)) {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) {
                for (t in Lib.tracks) {
                    val inn = sel.contains(t.id)
                    val was = Lib.akey(t) == a.key
                    if (inn && !was) t.al = a.name else if (!inn && was) t.al = ""
                }
                Ov.close(); Lib.save(); Ov.toast("Album diperbarui ✓")
            }
        }
    }
}
