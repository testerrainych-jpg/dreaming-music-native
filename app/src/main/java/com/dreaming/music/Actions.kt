package com.dreaming.music

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha

/** Jalankan kerja berat di thread latar, hasil dikirim ke main thread. */
fun <T : Any> bgWork(work: () -> T?, done: (T?) -> Unit) {
    val h = Handler(Looper.getMainLooper())
    Thread {
        val r: T? = try { work() } catch (e: Throwable) { null }
        h.post { done(r) }
    }.start()
}

fun onSessionStart() {
    Player.reset()
    Ai.reset()
    Lib.load(Dm.sess); Lyr.load(Dm.sess)
    Covers.scan()
    Lib.devPerm = Dev.has()
    Thread { try { Lib.ensureBuiltinFiles() } catch (e: Throwable) { } }.start()
    Dev.auto()
}

fun openMessage() {
    Ov.show {
        var v by remember { mutableStateOf("") }
        SheetTitle("Tulis catatan / pesan")
        Field(v, { v = it }, placeholder = "Ketik pesan...")
        SheetRow {
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) {
                val t = v.trim()
                if (t.isNotEmpty()) {
                    Dm.todos.add(0, Todo(t, false))
                    Dm.saveTodos()
                    Ov.close()
                    Ov.toast("Disimpan ke To-Do (More) ✓")
                }
            }
        }
    }
}

fun openSettings() { Ov.show { SettingsSheet() } }
fun openImageManager() { Ov.show { ImageManagerSheet() } }

private val HUES = listOf(343, 5, 32, 48, 145, 185, 215, 265, 300)

@Composable
private fun SectionHead(t: String) {
    val pal = LocalPal.current
    Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp).drawBehind {
        drawLine(pal.bd, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), 1.dp.toPx())
    }.padding(top = 14.dp)) { T(t, 15f, color = pal.pd, weight = 700) }
}

@Composable
private fun SliderRow(value: Float, min: Float, max: Float, suffix: String, onChange: (Float) -> Unit, onDone: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DmSlider(value, min, max, onChange, Modifier.weight(1f), onDone = onDone)
        T("${value.toInt()}$suffix", 12f, weight = 600, alpha = .8f, align = TextAlign.End, modifier = Modifier.width(44.dp))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SettingsSheet() {
    val pal = LocalPal.current
    var nm by remember { mutableStateOf(Dm.name) }
    var ht by remember { mutableStateOf(Dm.heroText) }
    var hp by remember { mutableStateOf(Dm.heroPill) }
    SheetTitle("Pengaturan")
    SheetLabel("Nama profil")
    Field(nm, { nm = it; Dm.name = it.ifEmpty { "kaoruko waguri" }; Dm.saveSettings() })
    SheetLabel("Warna tampilan")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (h in HUES) {
            val on = Dm.hue == h
            Box(
                Modifier.size(36.dp).tap { Dm.hue = h; Dm.saveSettings() }.drawBehind {
                    if (on) drawCircle(pal.tx, radius = 19.dp.toPx(), style = Stroke(2.dp.toPx()))
                },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(hsl(h.toFloat(), 82f, 70f)).border(3.dp, pal.wh, CircleShape))
            }
        }
    }
    SheetLabel("Mode tampilan")
    Segmented(listOf("☀ Terang", "☾ Gelap"), if (Dm.dark) 1 else 0, { Dm.dark = it == 1; Dm.saveSettings() })

    SectionHead("Tampilan halaman utama")
    SheetLabel("Teks besar di halaman utama (satu baris = satu baris teks)")
    Field(ht, { ht = it.replace("\r", "").take(80); Dm.heroText = ht; Dm.saveSettings() }, multiline = true, minLines = 3, maxLines = 4, h = 100f)
    SheetLabel("Teks tombol")
    Field(hp, { hp = it.take(24); Dm.heroPill = hp; Dm.saveSettings() })
    Spacer(Modifier.height(8.dp))
    Btn("Kembalikan teks bawaan", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        ht = "let’s\nbe\nfriends"; hp = "onii-chan"
        Dm.heroText = ht; Dm.heroPill = hp; Dm.saveSettings()
        Ov.toast("Teks dikembalikan ✓")
    }
    SheetLabel("Background aplikasi")
    Box(
        Modifier.fillMaxWidth().height(112.dp).padding(bottom = 0.dp).clip(RoundedCornerShape(16.dp)).background(pal.ch)
            .drawBehind {
                if (!Dm.hasBg) drawRoundRect(
                    pal.bd, cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                )
            }
            .then(if (Dm.hasBg) Modifier.border(2.dp, pal.p, RoundedCornerShape(16.dp)) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val bgb = Dm.bgBmp
        if (Dm.hasBg && bgb != null) Canvas(Modifier.fillMaxSize()) { drawCover(bgb, 0f, 0f, size.width, size.height) }
        else T("Belum ada background · memakai warna tema", 12f, align = TextAlign.Center, modifier = Modifier.padding(8.dp))
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Btn("Pilih gambar", k = BtnK.Sheet, modifier = Modifier.weight(1f)) {
            Pick.image { us ->
                val u = us.firstOrNull() ?: return@image
                bgWork({ Dm.setBgFromUri(u) }) { ok ->
                    if (ok == true) Ov.toast("Background diganti ✓") else Ov.toast("Gambar tidak bisa dibaca")
                }
            }
        }
        Btn("Hapus", ghost = true, k = BtnK.Sheet, modifier = Modifier.weight(1f)) {
            if (!Dm.hasBg) Ov.toast("Belum ada background") else { Dm.clearBg(); Ov.toast("Background dihapus") }
        }
    }
    SheetLabel("Redupkan background")
    SliderRow(Dm.bgDim.toFloat(), 0f, 80f, "%", { Dm.bgDim = it.toInt() }, { Dm.saveSettings() })
    SheetLabel("Panel kaca blur")
    Segmented(listOf("Kaca blur", "Biasa"), if (Dm.glass) 0 else 1, { Dm.glass = it == 0; Dm.saveSettings() })
    if (Dm.glass) {
        SheetLabel("Kekuatan blur")
        SliderRow(Dm.glassBlur.toFloat(), 0f, 30f, " px", { Dm.glassBlur = it.toInt() }, { Dm.saveSettings(); Dm.rebuildBgBlur() })
        SheetLabel("Kepekatan panel")
        SliderRow((if (Dm.glassAlpha >= 0) Dm.glassAlpha else if (Dm.dark) 42 else 58).toFloat(), 5f, 92f, "%", { Dm.glassAlpha = it.toInt() }, { Dm.saveSettings() })
    }
    SheetLabel("Karakter besar di halaman utama")
    Segmented(listOf("Tampilkan", "Sembunyikan"), if (Dm.hideChar) 1 else 0, { Dm.hideChar = it == 1; Dm.saveSettings() })

    SheetLabel("Gambar karakter di halaman utama")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Btn("Pilih gambar", k = BtnK.Sheet) {
            Pick.image { us ->
                val u = us.firstOrNull() ?: return@image
                bgWork({ Dm.setCharFromUri(u) }) { ok ->
                    if (ok == true) Ov.toast("Gambar karakter diganti ✓") else Ov.toast("Gambar tidak bisa dibaca")
                }
            }
        }
        Btn("Reset", ghost = true, k = BtnK.Sheet) { Dm.resetChar(); Ov.toast("Gambar dikembalikan") }
    }
    SheetLabel("Gambar panel, kartu tanggal & media")
    Btn("Kelola gambar", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth()) { openImageManager() }
    IslandSection()
    SheetRow { Btn("Selesai", k = BtnK.Sheet) { Ov.close() } }
}

// ---------- Dynamic Island / Notch ----------
@Composable
private fun IslandHint(t: String) {
    T(t, 12f, alpha = .65f, lh = 17f, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
}

@Composable
private fun ColumnScope.IslandSection() {
    val pal = LocalPal.current
    Island.permVer
    val canDraw = Island.canDraw
    val ax = Island.a11y
    SectionHead("Dynamic Island / Notch (saat di luar app)")
    CheckRow(IslCfg.on, "Tampilkan di atas layar ketika aplikasi lain dibuka") {
        IslCfg.on = !IslCfg.on; IslCfg.save()
        if (IslCfg.on && Island.curMode() == 0) { Ov.toast("Beri izin dulu ya \u2661"); Island.requestPermission() }
    }
    if (!canDraw) {
        IslandHint("Perlu izin Tampil di atas aplikasi lain, atau cukup nyalakan layanan Aksesibilitas di bawah.")
        Btn("Beri izin", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth()) { Island.requestPermission() }
    }
    SheetLabel("Di atas bar status")
    if (ax) {
        IslandHint("\u2713 Aktif: notch/island tampil di atas jam, sinyal & baterai (layanan Aksesibilitas \u201cDreaming Music Notch\u201d). Layanan ini tidak membaca layar.")
        Btn("Kelola layanan", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth()) { Island.openA11y() }
    } else {
        IslandHint("Di banyak HP, bar status (jam, sinyal, baterai) tergambar di atas notch. Nyalakan layanan Aksesibilitas \u201cDreaming Music Notch\u201d supaya notch menutupinya. Layanan ini hanya untuk menampilkan notch, tidak membaca layar.")
        Btn("Nyalakan di Aksesibilitas", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth()) { Island.openA11y() }
        IslandHint("Layanan abu-abu atau \u201csetelan dibatasi\u201d? Buka Info aplikasi \u203a \u22ee \u203a Izinkan setelan terbatas, lalu coba lagi.")
        Btn("Buka Info aplikasi", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth()) { Island.openAppInfo() }
    }
    SheetLabel("Mode")
    Segmented(listOf("Dynamic Island", "Notch"), IslCfg.shape, {
        IslCfg.shape = it
        // notch meniru gambar referensi (hitam): bila gaya masih "Ikuti app", otomatis pilih "Hitam"
        if (it == 1 && IslCfg.style == 0) IslCfg.style = 3
        IslCfg.save()
    })
    SheetLabel("Gaya warna")
    Segmented(listOf("Ikuti app", "Gelap", "Terang", "Hitam"), IslCfg.style, { IslCfg.style = it; IslCfg.save() })
    Spacer(Modifier.height(4.dp))
    CheckRow(IslCfg.sb, "Selalu standby di atas: tetap tampil walau lagu dijeda atau belum ada lagu (ada notifikasi kecil saat aktif)") { IslCfg.sb = !IslCfg.sb; IslCfg.save() }
    CheckRow(IslCfg.hid, "Sembunyikan sementara") { IslCfg.hid = !IslCfg.hid; IslCfg.save() }
    Box(Modifier.graphicsLayer { alpha = if (IslCfg.hid) 1f else .6f }) {
        CheckRow(IslCfg.hh, "Sisakan garis kecil di atas untuk memunculkannya lagi") { IslCfg.hh = !IslCfg.hh; IslCfg.save() }
    }
    CheckRow(IslCfg.gr, "Sapaan saat app dibuka: notch/island menampilkan \"Selamat pagi / siang / sore / malam!\"") {
        IslCfg.gr = !IslCfg.gr; IslCfg.save()
        if (IslCfg.gr && Island.curMode() == 0) { Ov.toast("Beri izin dulu ya \u2661"); Island.requestPermission() }
    }
    Btn("Coba sapaan", ghost = true, k = BtnK.Sheet, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Island.greetTest() }
    if (IslCfg.shape == 0) {
        SheetLabel("Posisi dari atas: ${IslCfg.y} dp")
        SliderRow(IslCfg.y.toFloat(), -20f, 160f, " dp", { IslCfg.y = it.toInt() }, { IslCfg.save() })
    }
}

// ---------- Kelola gambar ----------
@Composable
private fun ImgTile(img: ImageBitmap?, ratio: Float, modifier: Modifier, add: Boolean = false, onPick: () -> Unit, onDel: (() -> Unit)? = null) {
    val pal = LocalPal.current
    Box(modifier.aspectRatio(ratio).clip(RoundedCornerShape(14.dp)).background(pal.ch).border(2.dp, pal.bd, RoundedCornerShape(14.dp))) {
        Box(Modifier.fillMaxSize().tap(scale = .96f, onClick = onPick), contentAlignment = Alignment.Center) {
            if (add) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Ic("plus", 22f, pal.pd)
                    T("Tambah", 12f, color = pal.pd, alpha = .9f)
                }
            } else if (img != null) {
                Canvas(Modifier.fillMaxSize()) { drawCover(img, 0f, 0f, size.width, size.height) }
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp).clip(CircleShape).background(pal.p),
                    contentAlignment = Alignment.Center
                ) { Ic("upload", 14f, Color.White) }
            }
        }
        if (onDel != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).tap(onClick = onDel).clip(CircleShape).background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) { T("✕", 12f, color = Color.White) }
        }
    }
}

@Composable
fun ColumnScope.ImageManagerSheet() {
    val pal = LocalPal.current
    var title by remember { mutableStateOf(Dm.ttl) }
    val L = Dm.banners
    val canDel = L.size > 1
    SheetTitle("Kelola gambar")
    SheetLabel("Judul kartu tanggal")
    Field(title, { title = it; Dm.ttl = it.trim(); Dm.saveSettings() }, placeholder = "otomatis dari nama profil")
    SheetLabel("Panel besar (geser otomatis) · ${L.size}/8 gambar")
    val cells = L.size + (if (L.size < 8) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        var i = 0
        while (i < cells) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (c in 0 until 2) {
                    val idx = i + c
                    if (idx < L.size) {
                        ImgTile(L[idx], 632f / 269f, Modifier.weight(1f), onPick = {
                            Pick.image { us -> val u = us.firstOrNull() ?: return@image; ImgOps.replaceBanner(idx, u) }
                        }, onDel = if (canDel) ({ ImgOps.deleteBanner(idx) }) else null)
                    } else if (idx == L.size && L.size < 8) {
                        ImgTile(null, 632f / 269f, Modifier.weight(1f), add = true, onPick = {
                            Pick.image(true) { us -> ImgOps.addBanners(us) }
                        })
                    } else Spacer(Modifier.weight(1f))
                }
            }
            i += 2
        }
    }
    SheetLabel("Foto kartu tanggal (1:1)")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ImgTile(Dm.avatar, 1f, Modifier.weight(1f), onPick = { Pick.image { us -> val u = us.firstOrNull() ?: return@image; ImgOps.setAvatar(u) } })
        Spacer(Modifier.weight(1f)); Spacer(Modifier.weight(1f))
    }
    SheetLabel("Media & Gallery (2:3)")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val md = Dm.media
        for (i in 0 until 3) {
            ImgTile(md[i], 2f / 3f, Modifier.weight(1f), onPick = { Pick.image { us -> val u = us.firstOrNull() ?: return@image; ImgOps.setMedia(i, u) } })
        }
    }
    SheetRow {
        Btn("Reset gambar", ghost = true, k = BtnK.Sheet) {
            Ov.ask("Kembalikan semua gambar ke bawaan?") {
                ImgOps.resetAll(); Dm.ttl = ""; Dm.saveSettings()
                openImageManager(); Ov.toast("Gambar dikembalikan ✓")
            }
        }
        Btn("Selesai", k = BtnK.Sheet) { Ov.close() }
    }
}

object ImgOps {
    private var n = 0
    private fun nm(p: String) = p + java.lang.Long.toString(System.currentTimeMillis(), 36) + (n++) + ".jpg"
    private fun tokens(): List<String> = Dm.csFiles ?: listOf("@0", "@1", "@2")

    private fun persist() {
        Dm.saveUserImgs(Dm.csFiles, Dm.avFile, Dm.mdFiles)
        Dm.refreshUserImgs()
    }

    private fun toastErr() = Ov.toast("Gambar tidak bisa dibaca")

    fun addBanners(us: List<Uri>) = bgWork({
        val l = tokens().toMutableList()
        var bad = false
        for (u in us) {
            if (l.size >= 8) break
            val f = Dm.saveCropped(u, 632f, 269f, 1400, .3f, nm("cs"))
            if (f == null) bad = true else l.add(f)
        }
        Dm.csFiles = l
        persist0()
        bad
    }) { bad -> if (bad == true) toastErr() else Ov.toast("Gambar diganti ✓"); Dm.refreshUserImgs() }

    private fun persist0() { Dm.saveUserImgs(Dm.csFiles, Dm.avFile, Dm.mdFiles) }

    fun replaceBanner(i: Int, u: Uri) = bgWork({
        val l = tokens().toMutableList()
        val f = Dm.saveCropped(u, 632f, 269f, 1400, .3f, nm("cs"))
        if (f != null && i < l.size) { l[i] = f; Dm.csFiles = l; persist0() }
        f != null
    }) { ok -> if (ok == true) { Dm.refreshUserImgs(); Ov.toast("Gambar diganti ✓") } else toastErr() }

    fun deleteBanner(i: Int) {
        val l = tokens().toMutableList()
        if (i < l.size && l.size > 1) {
            val t = l.removeAt(i)
            if (!t.startsWith("@")) java.io.File(Dm.userDir(), t).delete()
            Dm.csFiles = l
            persist()
        }
    }

    fun setAvatar(u: Uri) = bgWork({
        val f = Dm.saveCropped(u, 1f, 1f, 600, .25f, nm("av"))
        if (f != null) { Dm.avFile = f; persist0() }
        f != null
    }) { ok -> if (ok == true) { Dm.refreshUserImgs(); Ov.toast("Gambar diganti ✓") } else toastErr() }

    fun setMedia(i: Int, u: Uri) = bgWork({
        val f = Dm.saveCropped(u, 2f, 3f, 900, .2f, nm("md$i"))
        if (f != null) { Dm.mdFiles[i] = f; persist0() }
        f != null
    }) { ok -> if (ok == true) { Dm.refreshUserImgs(); Ov.toast("Gambar diganti ✓") } else toastErr() }

    fun resetAll() {
        Dm.csFiles = null; Dm.avFile = null; Dm.mdFiles = mutableListOf(null, null, null)
        java.io.File(Dm.userDir(), "img.json").delete()
        Dm.refreshUserImgs()
    }
}
