package com.dreaming.music

import kotlinx.coroutines.launch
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
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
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

/** Sesi sudah dimuat di proses ini (agar layar ambient yang membuka proses baru tidak memuat ulang / menghentikan pemutar). */
@Volatile var sessionStarted = false
/** Layar ambient yang memuat sesi lebih dulu; MainActivity lalu tidak mereset pemutar. */
@Volatile var ambStarted = false

fun onSessionStart() {
    sessionStarted = true
    Player.reset()
    Ai.reset()
    Lib.load(Dm.sess); Lyr.load(Dm.sess)
    Stats.load(Dm.sess)
    Reminder.schedule(Dm.app)
    Covers.scan()
    Lib.devPerm = Dev.has()
    Thread { try { Lib.ensureBuiltinFiles() } catch (e: Throwable) { } }.start()
    Dev.auto()
}

fun openMessage() {
    Ov.show {
        var v by remember { mutableStateOf("") }
        val f = Flow()
        SheetTitle("Tulis catatan / pesan", f.m(0f, 12f))
        Field(v, { v = it }, f.m(0f, 14f), placeholder = "Ketik pesan...")
        SheetRow(f.m(14f, 0f)) {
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

/** .uih: margin 18 0 2, border-atas 1 + padding-atas 14, <b> 15px (kotak 38 tinggi). */
@Composable
private fun SectionHead(t: String, modifier: Modifier) {
    val pal = LocalPal.current
    Box(modifier.fillMaxWidth().drawBehind {
        drawLine(pal.bd, androidx.compose.ui.geometry.Offset(0f, .5.dp.toPx()), androidx.compose.ui.geometry.Offset(size.width, .5.dp.toPx()), 1.dp.toPx())
    }.padding(top = 15.dp)) { T(t, 15f, color = pal.pd, weight = 700) }
}

/** .uis: baris slider 18 tinggi (range 10 + nilai 12px) */
@Composable
private fun SliderRow(value: Float, min: Float, max: Float, suffix: String, modifier: Modifier, onChange: (Float) -> Unit, onDone: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DmSlider(value, min, max, onChange, Modifier.weight(1f).height(18.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), onDone = onDone)
        T("${value.toInt()}$suffix", 12f, weight = 600, alpha = .8f, align = TextAlign.End, modifier = Modifier.width(44.dp))
    }
}

/** small.hn: 12px, opacity .65; bagian tebal dikirim lewat [bold]. */
@Composable
internal fun Hint(t: String, bold: List<String>, modifier: Modifier) {
    val rich = androidx.compose.ui.text.buildAnnotatedString {
        var i = 0
        while (i < t.length) {
            var hit: String? = null
            for (b in bold) if (t.startsWith(b, i)) { hit = b; break }
            if (hit != null) {
                withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(hit) }
                i += hit.length
            } else { append(t[i]); i++ }
        }
    }
    T(t, 12f, alpha = .65f, modifier = modifier, rich = rich)
}

/** label.btn tanpa display:flex (halaman karakter): teks menempel di atas kotak 44. */
@Composable
private fun TopLabelBtn(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(modifier.height(44.dp).tap(onClick = onClick).clip(RoundedCornerShape(22.dp)).background(pal.p).padding(horizontal = 20.dp)) {
        T(text, 15f, color = Color.White, weight = 600, maxLines = 1)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.SettingsSheet() {
    val pal = LocalPal.current
    var nm by remember { mutableStateOf(Dm.name) }
    var ht by remember { mutableStateOf(Dm.heroText) }
    var hp by remember { mutableStateOf(Dm.heroPill) }
    val f = Flow()
    SheetTitle("Pengaturan", f.m(0f, 12f))
    SheetLabel("Nama profil", f.m(10f, 4f))
    Field(nm, { nm = it; Dm.name = it.ifEmpty { "kaoruko waguri" }; Dm.saveSettings() }, f.m(0f, 14f))
    SheetLabel("Warna tampilan", f.m(10f, 4f))
    FlowRow(f.m(0f, 0f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (h in HUES) {
            val on = Dm.hue == h
            Box(
                Modifier.size(36.dp).tap { Dm.hue = h; Dm.saveSettings() }.drawBehind {
                    if (on) drawCircle(pal.tx, radius = 20.dp.toPx() - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(hsl(h.toFloat(), 82f, 70f)).border(3.dp, pal.wh, CircleShape))
            }
        }
    }
    SheetLabel("Mode tampilan", f.m(10f, 4f))
    Segmented(listOf("☀ Terang", "☾ Gelap"), if (Dm.dark) 1 else 0, { Dm.dark = it == 1; Dm.saveSettings() }, f.m(0f, 16f))

    SectionHead("Tampilan halaman utama", f.m(18f, 2f))
    SheetLabel("Teks besar di halaman utama (satu baris = satu baris teks)", f.m(10f, 4f))
    Field(ht, { ht = it.replace("\r", "").take(80); Dm.heroText = ht; Dm.saveSettings() }, f.m(0f, 14f), multiline = true, minLines = 3, maxLines = 20, h = 104f, lh = 22.4f, fixedH = true)
    SheetLabel("Teks tombol", f.m(10f, 4f))
    Field(hp, { hp = it.take(24); Dm.heroPill = hp; Dm.saveSettings() }, f.m(0f, 14f))
    SheetLabel("Outline putih teks besar", f.m(10f, 4f))
    Segmented(listOf("Tampil", "Sembunyi"), if (Dm.heroOutline) 0 else 1, { Dm.heroOutline = it == 0; Dm.saveSettings() }, f.m(0f, if (Dm.heroOutline) 8f else 14f))
    if (Dm.heroOutline) {
        SheetLabel("Tebal outline", f.m(2f, 4f))
        Segmented(listOf("Tipis", "Sedang", "Tebal"), Dm.heroOutW, { Dm.heroOutW = it; Dm.saveSettings() }, f.m(0f, 14f))
    }
    Btn("Kembalikan teks bawaan", ghost = true, k = BtnK.Sheet, modifier = f.fi(8f, 6f).fillMaxWidth()) {
        ht = "let’s\nbe\nfriends"; hp = "onii-chan"
        Dm.heroText = ht; Dm.heroPill = hp; Dm.heroOutline = true; Dm.heroOutW = 1; Dm.saveSettings()
        Ov.toast("Teks dikembalikan ✓")
    }
    SheetLabel("Background aplikasi", f.m(10f, 4f))
    Box(
        f.m(0f, 10f).fillMaxWidth().height(112.dp).clip(RoundedCornerShape(16.dp)).background(pal.ch)
            .drawBehind {
                if (!Dm.hasBg) drawRoundRect(
                    pal.bd, topLeft = androidx.compose.ui.geometry.Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(15.dp.toPx()),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())))
                )
            }
            .then(if (Dm.hasBg) Modifier.border(2.dp, pal.p, RoundedCornerShape(16.dp)) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        val bgb = Dm.bgBmp
        if (Dm.hasBg && bgb != null) Canvas(Modifier.fillMaxSize()) { drawCover(bgb, 0f, 0f, size.width, size.height) }
        else T("Belum ada background · memakai warna tema", 12f, align = TextAlign.Center, modifier = Modifier.padding(8.dp))
    }
    Row(f.m(0f, 6f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
    SheetLabel("Redupkan background", f.m(10f, 4f))
    SliderRow(Dm.bgDim.toFloat(), 0f, 80f, "%", f.m(0f, 10f), { Dm.bgDim = it.toInt() }, { Dm.saveSettings() })
    SheetLabel("Panel kaca blur", f.m(10f, 4f))
    Segmented(listOf("Kaca blur", "Biasa"), if (Dm.glass) 0 else 1, { Dm.glass = it == 0; Dm.saveSettings() }, f.m(0f, 16f))
    if (Dm.glass) {
        SheetLabel("Kekuatan blur", f.m(10f, 4f))
        SliderRow(Dm.glassBlur.toFloat(), 0f, 30f, " px", f.m(0f, 10f), { Dm.glassBlur = it.toInt() }, { Dm.saveSettings(); Dm.rebuildBgBlur() })
        SheetLabel("Kepekatan panel", f.m(10f, 4f))
        SliderRow((if (Dm.glassAlpha >= 0) Dm.glassAlpha else if (Dm.dark) 42 else 58).toFloat(), 5f, 92f, "%", f.m(0f, 10f), { Dm.glassAlpha = it.toInt() }, { Dm.saveSettings() })
    }
    SheetLabel("Karakter besar di halaman utama", f.m(10f, 4f))
    Segmented(listOf("Tampilkan", "Sembunyikan"), if (Dm.hideChar) 1 else 0, { Dm.hideChar = it == 1; Dm.saveSettings() }, f.m(0f, 16f))

    SheetLabel("Panel tambahan di sebelah kanan (muncul saat karakter disembunyikan; teks hero ikut disembunyikan)", f.m(0f, 4f))
    Segmented(listOf("Tampilkan", "Sembunyikan"), if (Dm.homePanels) 0 else 1, { Dm.homePanels = it == 0; Dm.saveSettings() }, f.m(0f, 16f))
    SheetLabel("Panel besar di halaman utama", f.m(0f, 4f))
    Segmented(listOf("Galeri gambar", "Musik"), Dm.heroMode, { Dm.heroMode = it; Dm.saveSettings() }, f.m(0f, 6f))
    T("Mode Musik menampilkan hits pop Indonesia, lalu statistik, lalu streak (geser untuk berpindah).", 12f, alpha = .65f, lh = 16f, modifier = f.m(0f, 16f))

    SheetLabel("Gambar karakter di halaman utama", f.m(10f, 4f))
    Row(f.m(0f, 0f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TopLabelBtn("Pilih gambar") {
            Pick.image { us ->
                val u = us.firstOrNull() ?: return@image
                bgWork({ Dm.setCharFromUri(u) }) { ok ->
                    if (ok == true) Ov.toast("Gambar karakter diganti ✓") else Ov.toast("Gambar tidak bisa dibaca")
                }
            }
        }
        Btn("Reset", ghost = true, k = BtnK.Sheet) { Dm.resetChar(); Ov.toast("Gambar dikembalikan") }
    }
    SheetLabel("Gambar panel, kartu tanggal & media", f.m(10f, 4f))
    Btn("Kelola gambar", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { openImageManager() }
    SheetLabel("Tampilan pemutar (layout, latar, kata di sampul, foto sendiri, Gerak 3D)", f.m(10f, 4f))
    Btn("Atur tampilan pemutar", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) {
        Ov.close()
        AppScope.launch { kotlinx.coroutines.delay(260); npViewSheet() }
    }
    SheetLabel("Penjaga aplikasi (crash, laporan bug, pembaruan, pemeriksaan berkala)", f.m(10f, 4f))
    Btn(if (Guard.upd != null) "Pusat Penjaga · ada pembaruan" else "Pusat Penjaga", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) {
        Ov.close()
        AppScope.launch { kotlinx.coroutines.delay(260); guardSheet() }
    }
    IslandSection(f)
    AmbientSection(f)
    SheetRow(f.m(14f, 0f)) { Btn("Selesai", k = BtnK.Sheet) { Ov.close() } }
}

// ---------- Dynamic Island / Notch ----------
/** ikon bentuk (svg 36x15, viewBox 40x16) untuk segmen Mode. */
@Composable
private fun ShapeIcon(shape: Int, color: Color) {
    Canvas(Modifier.size(36.dp, 15.dp)) {
        val u = size.width / 40f
        val oy = (size.height - 16f * u) / 2f
        drawLine(color.copy(alpha = color.alpha * .35f), androidx.compose.ui.geometry.Offset(2f * u, oy + .75f * u), androidx.compose.ui.geometry.Offset(38f * u, oy + .75f * u), 1.5f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        if (shape == 0) {
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(11f * u, oy + 4f * u), androidx.compose.ui.geometry.Size(18f * u, 8f * u), androidx.compose.ui.geometry.CornerRadius(4f * u))
        } else {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(7f * u, oy + .75f * u); quadraticBezierTo(11f * u, oy + .75f * u, 11f * u, oy + 4.75f * u)
                lineTo(11f * u, oy + 8f * u); quadraticBezierTo(11f * u, oy + 12f * u, 15f * u, oy + 12f * u)
                lineTo(25f * u, oy + 12f * u); quadraticBezierTo(29f * u, oy + 12f * u, 29f * u, oy + 8f * u)
                lineTo(29f * u, oy + 4.75f * u); quadraticBezierTo(29f * u, oy + .75f * u, 33f * u, oy + .75f * u); close()
            }
            drawPath(p, color)
        }
    }
}

@Composable
private fun IslandSection(f: Flow) {
    val pal = LocalPal.current
    Island.permVer
    val canDraw = Island.canDraw
    val ax = Island.a11y
    SheetLabel("Dynamic Island / Notch (saat di luar app)", f.m(10f, 4f))
    CheckRow(IslCfg.on, "Tampilkan di atas layar ketika aplikasi lain dibuka", f.m(12f, 4f)) {
        IslCfg.on = !IslCfg.on; IslCfg.save()
        if (IslCfg.on && Island.curMode() == 0) { Ov.toast("Beri izin dulu ya ♡"); Island.requestPermission() }
    }
    if (!canDraw) {
        Hint("Perlu izin Tampil di atas aplikasi lain, atau cukup nyalakan layanan Aksesibilitas di bawah.", listOf("Tampil di atas aplikasi lain"), f.m(-8f, 6f))
        Btn("Beri izin", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Island.requestPermission() }
    }
    SheetLabel("Di atas bar status", f.m(10f, 4f))
    if (ax) {
        Hint("✓ Aktif: notch/island tampil di atas jam, sinyal & baterai (layanan Aksesibilitas “Dreaming Music Notch”). Layanan ini tidak membaca layar.", emptyList(), f.m(-8f, 6f))
        Btn("Kelola layanan", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Island.openA11y() }
    } else {
        Hint("Di banyak HP, bar status (jam, sinyal, baterai) tergambar di atas notch. Nyalakan layanan Aksesibilitas “Dreaming Music Notch” supaya notch menutupinya. Layanan ini hanya untuk menampilkan notch, tidak membaca layar.", listOf("di atas", "“Dreaming Music Notch”"), f.m(-8f, 6f))
        Btn("Nyalakan di Aksesibilitas", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Island.openA11y() }
        Hint("Layanan abu-abu atau “setelan dibatasi”? Buka Info aplikasi › ⋮ › Izinkan setelan terbatas, lalu coba lagi.", listOf("Izinkan setelan terbatas"), f.m(-8f, 6f))
        Btn("Buka Info aplikasi", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Island.openAppInfo() }
    }
    SheetLabel("Mode", f.m(10f, 4f))
    val shNames = listOf("Dynamic Island", "Notch")
    Segmented(shNames, IslCfg.shape, {
        IslCfg.shape = it
        // notch meniru gambar referensi (hitam): bila gaya masih "Ikuti app", otomatis pilih "Hitam"
        if (it == 1 && IslCfg.style == 0) IslCfg.style = 3
        IslCfg.save()
    }, f.m(0f, 8f), h = 40f, content = { i, c ->
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            ShapeIcon(i, c)
            T(shNames[i], 13f, color = c, align = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
        }
    })
    SheetLabel("Gaya warna", f.m(10f, 4f))
    val stNames = listOf("Ikuti app", "Gelap", "Terang", "Hitam")
    Segmented(stNames, IslCfg.style, { IslCfg.style = it; IslCfg.save() }, f.m(0f, 8f), h = 34f, fs = 12f, padX = 4f)
    CheckRow(IslCfg.sb, "Selalu standby di atas: tetap tampil walau lagu dijeda atau belum ada lagu (ada notifikasi kecil saat aktif)", f.m(12f, 4f)) { IslCfg.sb = !IslCfg.sb; IslCfg.save() }
    CheckRow(IslCfg.hid, "Sembunyikan sementara", f.m(12f, 4f)) { IslCfg.hid = !IslCfg.hid; IslCfg.save() }
    CheckRow(IslCfg.hh, "Sisakan garis kecil di atas untuk memunculkannya lagi", f.m(12f, 4f).graphicsLayer { alpha = if (IslCfg.hid) 1f else .6f }) { IslCfg.hh = !IslCfg.hh; IslCfg.save() }
    CheckRow(IslCfg.gr, "Sapaan saat app dibuka: notch/island menampilkan \"Selamat pagi / siang / sore / malam!\"", f.m(12f, 4f)) {
        IslCfg.gr = !IslCfg.gr; IslCfg.save()
        if (IslCfg.gr && Island.curMode() == 0) { Ov.toast("Beri izin dulu ya ♡"); Island.requestPermission() }
    }
    Btn("Coba sapaan", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Island.greetTest() }
    if (IslCfg.shape == 0) {
        SheetLabel("Posisi dari atas: ${IslCfg.y} dp", f.m(10f, 4f))
        // input[type=range] sebaris: garis 21 tinggi, range 10 mulai 5 px dari atas (margin tepi 2 + baseline)
        Box(f.m(0f, 0f).fillMaxWidth().height(21.dp)) {
            DmSlider(IslCfg.y.toFloat(), -20f, 160f, { IslCfg.y = it.toInt() }, Modifier.height(21.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), onDone = { IslCfg.save() })
        }
        Hint("Hanya tampil saat app di luar layar. Geser ke atas pada island/notch untuk menyembunyikan; ketuk garis kecilnya untuk memunculkan lagi. Notch menempel di tepi atas; dengan layanan Aksesibilitas aktif ia menutupi isi bar status (jam, sinyal, baterai) di belakangnya.", emptyList(), f.m(2f, 6f))
    } else {
        Hint("Hanya tampil saat app di luar layar. Geser ke atas pada island/notch untuk menyembunyikan; ketuk garis kecilnya untuk memunculkan lagi. Notch menempel di tepi atas; dengan layanan Aksesibilitas aktif ia menutupi isi bar status (jam, sinyal, baterai) di belakangnya.", emptyList(), f.m(2f, 6f))
    }
}

// ---------- Mode ambient & Layar malam ----------
@Composable
private fun AmbientSection(f: Flow) {
    SheetLabel("Mode ambient & Layar malam", f.m(10f, 4f))
    CheckRow(AmbCfg.lock, "Gantikan layar kunci: layar dimatikan lalu dinyalakan lagi tetap menampilkan mode ambient / layar malam", f.m(12f, 4f)) { AmbCfg.lock = !AmbCfg.lock; AmbCfg.save() }
    CheckRow(AmbCfg.keepOn, "Layar tetap menyala selama mode ambient / layar malam tampil", f.m(12f, 4f)) { AmbCfg.keepOn = !AmbCfg.keepOn; AmbCfg.save() }
    CheckRow(AmbCfg.offAfterSleep, "Setelah timer tidur selesai, biarkan layar mati sendiri", f.m(12f, 4f)) { AmbCfg.offAfterSleep = !AmbCfg.offAfterSleep; AmbCfg.save() }
    SheetLabel("Kecerahan layar malam", f.m(10f, 4f))
    SliderRow(AmbCfg.dim.toFloat(), 1f, 60f, "%", f.m(0f, 10f), { AmbCfg.dim = it.toInt() }, { AmbCfg.save() })
    Hint("Untuk keluar ketuk X (layar malam: ketuk layar dulu); layar kunci biasa muncul di baliknya. Ketuk bulan / ikon layar penuh untuk berpindah antara mode ambient dan layar malam.", emptyList(), f.m(-4f, 8f))
    Btn("Buka mode ambient", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 8f).fillMaxWidth()) { Amb.launch(0) }
    Btn("Buka layar malam", ghost = true, k = BtnK.Sheet, modifier = f.m(0f, 0f).fillMaxWidth()) { Amb.launch(1) }
}

// ---------- Kelola gambar ----------
/** .it: border 2 + tombol/gambar mengisi kotak dalam (inset 0), pojok dalam 12. */
@Composable
private fun ImgTile(img: ImageBitmap?, ratio: Float, modifier: Modifier, add: Boolean = false, onPick: () -> Unit, onDel: (() -> Unit)? = null) {
    val pal = LocalPal.current
    Box(modifier.aspectRatio(ratio).clip(RoundedCornerShape(14.dp)).background(pal.ch).border(2.dp, pal.bd, RoundedCornerShape(14.dp))) {
        Box(Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(12.dp))) {
            Box(Modifier.fillMaxSize().tap(scale = .96f, onClick = onPick), contentAlignment = Alignment.Center) {
                if (add) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
}

@Composable
fun ColumnScope.ImageManagerSheet() {
    val pal = LocalPal.current
    var title by remember { mutableStateOf(Dm.ttl) }
    val L = Dm.banners
    val canDel = L.size > 1
    val f = Flow()
    SheetTitle("Kelola gambar", f.m(0f, 12f))
    SheetLabel("Judul kartu tanggal", f.m(10f, 4f))
    Field(title, { title = it; Dm.ttl = it.trim(); Dm.saveSettings() }, f.m(0f, 14f), placeholder = "otomatis dari nama profil")
    SheetLabel("Panel besar (geser otomatis) · ${L.size}/8 gambar", f.m(10f, 4f))
    val cells = L.size + (if (L.size < 8) 1 else 0)
    Column(f.m(0f, 6f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    SheetLabel("Foto kartu tanggal (1:1)", f.m(10f, 4f))
    Row(f.m(0f, 6f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ImgTile(Dm.avatar, 1f, Modifier.weight(1f), onPick = { Pick.image { us -> val u = us.firstOrNull() ?: return@image; ImgOps.setAvatar(u) } })
        Spacer(Modifier.weight(1f)); Spacer(Modifier.weight(1f))
    }
    SheetLabel("Media & Gallery (2:3)", f.m(10f, 4f))
    Row(f.m(0f, 6f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val md = Dm.media
        for (i in 0 until 3) {
            ImgTile(md[i], 2f / 3f, Modifier.weight(1f), onPick = { Pick.image { us -> val u = us.firstOrNull() ?: return@image; ImgOps.setMedia(i, u) } })
        }
    }
    SheetRow(f.m(14f, 0f)) {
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
