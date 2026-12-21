package com.dreaming.music

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// =====================================================================================================
//  Menu lagu (titik tiga), panel keluaran, timer tidur — mengikuti tata letak video referensi
// =====================================================================================================

// ---------- timer tidur ----------
private fun sleepStopLabel(min: Int): String {
    val c = java.util.Calendar.getInstance()
    c.add(java.util.Calendar.MINUTE, min)
    val h = c.get(java.util.Calendar.HOUR_OF_DAY); val m = c.get(java.util.Calendar.MINUTE)
    return "Berhenti pukul " + (if (h < 10) "0$h" else "$h") + "." + (if (m < 10) "0$m" else "$m")
}

/** Dial 60 menit: seret / ketuk cincin untuk memilih 1–60 menit. */
@Composable
private fun SleepDial(mins: Int, onChange: (Int) -> Unit) {
    val pal = LocalPal.current
    var sizePx by remember { mutableStateOf(1f) }
    val cur by rememberUpdatedState(mins)
    val cb by rememberUpdatedState(onChange)
    fun setAt(p: Offset) {
        val dx = p.x - sizePx / 2f; val dy = p.y - sizePx / 2f
        var a = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())) + 90.0
        if (a < 0) a += 360.0
        var m = Math.round(a / 6.0).toInt()
        val c0 = cur
        if (c0 > 45 && m < 15) m = 60
        else if (c0 < 15 && m > 45) m = 1
        if (m == 0) m = if (c0 > 30) 60 else 1
        cb(m.coerceIn(1, 60))
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(214.dp).onSizeChanged { sizePx = it.width.toFloat() }
                .pointerInput(Unit) { detectTapGestures(onTap = { setAt(it) }) }
                .pointerInput(Unit) { detectDragGestures(onDragStart = { setAt(it) }, onDrag = { ch, _ -> ch.consume(); setAt(ch.position) }) },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 16.dp.toPx()
                val r = (size.width - sw) / 2f
                drawCircle(pal.ch, r, style = Stroke(sw))
                drawArc(pal.p, -90f, 360f * mins / 60f, false, Offset(sw / 2f, sw / 2f), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
                val ang = Math.toRadians(-90.0 + 360.0 * mins / 60.0)
                val tc = Offset(center.x + (r * Math.cos(ang)).toFloat(), center.y + (r * Math.sin(ang)).toFloat())
                drawCircle(Color.White, 11.dp.toPx(), tc)
                drawCircle(pal.p, 11.dp.toPx(), tc, style = Stroke(3.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T("$mins menit", 26f, weight = 700, color = pal.pd)
                T(sleepStopLabel(mins), 12.5f, alpha = .7f, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

fun sleepSheet() {
    KnSh.show("Timer tidur", "sleep") {
        val pal = LocalPal.current
        Player.sleepTick
        val on = Player.sleepEnd > 0 || Player.sleepEot
        var tab by remember { mutableIntStateOf(if (Player.sleepEot) 1 else 0) }
        var mins by remember { mutableIntStateOf(if (Player.sleepEnd > 0) Math.ceil(Player.sleepLeftMs() / 60000.0).toInt().coerceIn(1, 60) else 20) }
        if (on) Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(hsl(pal.h, 60f, 60f, .16f)).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            T(if (Player.sleepEot) "Berhenti di akhir lagu" else "Berhenti dalam " + fm(Player.sleepLeftMs()), 14f, weight = 700, modifier = Modifier.weight(1f))
            Box(Modifier.height(32.dp).tap { Player.clearSleep(); KnSh.close(); Ov.toast("Timer tidur dimatikan") }.clip(RoundedCornerShape(16.dp)).background(pal.p).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                T("Matikan", 14f, color = Color.White, weight = 500, maxLines = 1, softWrap = false)
            }
        }
        Segmented(listOf("Waktu", "Lagu ini"), tab, { tab = it }, Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 4.dp), h = 36f, fs = 14f)
        if (tab == 0) {
            SleepDial(mins) { mins = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in listOf(5, 10, 15, 30, 45, 60)) {
                    val sel = m == mins
                    Box(
                        Modifier.weight(1f).height(34.dp).tap(scale = .94f) { mins = m }.clip(RoundedCornerShape(17.dp)).background(if (sel) pal.p else pal.ch),
                        contentAlignment = Alignment.Center
                    ) { T("$m", 13f, weight = 700, color = if (sel) Color.White else pal.pd, maxLines = 1) }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                KIc("music", 38f, pal.pd)
                T("Musik berhenti setelah lagu ini selesai", 15f, weight = 600, align = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                T(Lib.tr(Player.cur)?.t ?: "Belum ada lagu", 13f, alpha = .7f, align = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        val fl = Flow()
        KnLabel("Cara berhenti", fl.m(14f, 4f))
        Segmented(listOf("Meredup", "Langsung"), AmbCfg.fade, { AmbCfg.fade = it; AmbCfg.save() }, Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 2.dp), h = 34f, fs = 13f)
        T(if (AmbCfg.fade == 0) "Volume turun perlahan beberapa detik sebelum berhenti." else "Musik langsung berhenti saat waktunya habis.", 12f, alpha = .6f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
        KnRw {
            KnBtn(if (on) "Mulai ulang" else "Mulai", {
                if (tab == 0) { Player.setSleep(mins); KnSh.close(); Ov.toast("Timer tidur: $mins menit 🌙") }
                else { Player.setSleepEot(); KnSh.close(); Ov.toast("Musik berhenti setelah lagu ini 🌙") }
            }, Modifier.weight(1f))
        }
        Box(Modifier.height(6.dp))
        KnIt("Layar malam", "Jam gelap + pemutar mini untuk tidur", icon = "moon") { Amb.launch(1) }
        KnIt("Mode ambient", "Jam besar dan pemutar layar penuh", icon = "full") { Amb.launch(0) }
        var cv by remember { mutableStateOf("") }
        val f2 = Flow()
        KnLabel("Atur sendiri (menit)", f2.m(8f, 2f))
        KnIn(cv, { cv = it.filter { c -> c.isDigit() }.take(3) }, f2.m(4f, 8f), placeholder = "mis. 90",
            keyboard = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        KnRw {
            KnBtn("Mulai timer", {
                val v = cv.toIntOrNull() ?: 0
                if (v in 1..720) { Player.setSleep(v); KnSh.close(); Ov.toast("Timer tidur: $v menit 🌙") } else Ov.toast("Isi 1–720 menit")
            }, Modifier.weight(1f), ghost = true)
        }
    }
}

// ---------- panel keluaran ----------
private fun openOutputPicker() {
    val c = Dm.app
    val tries = ArrayList<Intent>()
    if (android.os.Build.VERSION.SDK_INT >= 29) tries.add(Intent(Settings.Panel.ACTION_VOLUME))
    tries.add(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    for (i in tries) {
        try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); return } catch (e: Throwable) { }
    }
    Ov.toast("Pengalih perangkat tidak tersedia di HP ini")
}

fun outputSheet() {
    KnSh.show("Keluaran audio", "out") {
        val pal = LocalPal.current
        Player.sleepTick
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            KIc(if (Player.vol <= 0f) "vol0" else "vol1", 22f, pal.pd)
            DmSlider(Player.vol, 0f, 1f, { Player.changeVol(it) }, Modifier.weight(1f).height(18.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true), onDone = { Player.saveVol() })
            T("${Math.round(Player.vol * 100)}%", 12f, weight = 600, alpha = .8f, align = TextAlign.End, modifier = Modifier.padding(start = 2.dp))
        }
        KnIt("Speaker ponsel", "Ganti perangkat", icon = "phone") { openOutputPicker() }
        KnIt("Dengar Bersama", "Ajak teman", icon = "users") {
            val t = Lib.tr(Player.cur)
            if (t != null) shareSheet(t) else Ov.toast("Belum ada lagu")
        }
        val sub = if (Player.sleepEot) "Akhir lagu" else if (Player.sleepEnd > 0) "${Math.ceil(Player.sleepLeftMs() / 60000.0).toInt()} mnt lagi" else "Mati"
        KnIt("Timer tidur", sub, icon = "moon") { sleepSheet() }
    }
}

// ---------- menu lagu ----------
@Composable
private fun RowScope.QTile(icon: String, label: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    var held by remember { mutableStateOf(false) }
    Column(
        Modifier.weight(1f).heightIn(min = 78.dp).tap(onHold = { held = it }, onClick = onClick).clip(RoundedCornerShape(16.dp))
            .background(if (held) hsl(pal.h, 30f, 50f, .2f) else pal.ch).padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
        KIc(icon, 22f, pal.pd)
        T(label, 11.5f, weight = 600, align = TextAlign.Center, lh = 14f, maxLines = 2)
    }
}

/** "Putar lagu serupa": lagu terkait (online) atau lagu lain dari artis yang sama di pustaka. */
fun playSimilar(t: Track) {
    KnSh.close()
    val rel = if (t.on) t.rs?.rel else null
    if (rel != null && rel.isNotEmpty()) {
        val ids = rel.take(12).map { Online.track(it).id }
        Player.q = ArrayList(listOf(t.id) + ids)
        Player.fromNext = "Serupa " + t.t
        Player.play(ids[0])
        return
    }
    val sp = Online.split(t)
    val artist = (if (t.on) sp.second else t.a).ifEmpty { t.a }.lowercase()
    val same = Lib.all().filter { id -> id != t.id && Lib.tr(id)?.a?.lowercase() == artist }
    if (same.isNotEmpty()) {
        val ids = same.shuffled()
        Player.q = ArrayList(listOf(t.id) + ids)
        Player.fromNext = "Serupa " + t.t
        Player.play(ids[0])
    } else Ov.toast("Belum ada lagu serupa. Coba cari artisnya.")
}

fun trackMenuSheet(t: Track) {
    KnSh.show("Menu lagu", "tm") {
        val pal = LocalPal.current
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(pal.ch), contentAlignment = Alignment.Center) {
                KIc("music", 26f, pal.pd)
                TrackCover(t, 128, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                T(t.t, 16f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(t.a, 13.5f, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                if (t.al.isNotEmpty() && t.al != t.t) T(t.al, 12.5f, alpha = .6f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Eq.load()
        KnIt("Atur suara", if (Eq.active) "Diubah" else "Standar", icon = "eq") { eqSheet() }
        KnIt("Mode ambient", "Jam besar + pemutar layar penuh", icon = "full") { Amb.launch(0) }
        KnIt("Layar malam", "Jam gelap untuk tidur", icon = "moon") { Amb.launch(1) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QTile("queue", "Putar setelah ini") { KnSh.close(); Player.queueNext(t) }
            QTile("ins", "Selipkan ke antrean") { KnSh.close(); Player.queueSlip(t) }
            QTile("pl", "Tambah di akhir") { KnSh.close(); Player.queueAdd(t) }
        }
        KnIt("Putar lagu serupa", "Campuran dari lagu ini", icon = "radio") { playSimilar(t) }
        KnIt("Masukkan ke playlist", icon = "pl") { playlistSheet(t) }
        KnIt("Unduh", Dl.sub(t), icon = "dl", dim = !Dl.supported(t) && t.on) { Dl.start(t) }
        val fl = Flow()
        KnLabel("Ada di", fl.m(10f, 2f))
        KnIt("Lagu disukai", icon = "heart", ck = t.f) { toggleFav(t) }
        KnIt("Pustaka", icon = "music", ck = (!t.on || t.sv)) {
            if (!t.on) Ov.toast("Lagu ini sudah ada di pustaka")
            else { KnSh.close(); Online.save(t, !t.sv) }
        }
        KnIt("Bagikan", icon = "share") { shareSheet(t) }
        KnIt("Buat poster", "Gambar lagu untuk dibagikan", icon = "image") { KnSh.close(); Pst.start(t) }
        KnLabel("Lainnya", fl.m(10f, 2f))
        KnIt("Cari artis", icon = "search") { KnSh.close(); openSearch(Online.split(t).second.ifEmpty { t.a }) }
        KnIt("Edit info lagu", icon = "edit") { KnSh.close(); editTrackSheet(t) }
        KnIt("Sumber lirik", icon = "lyr") { lyricsSourceSheet() }
        val lk = if (t.on) Online.anyLink(t) else ""
        if (lk.isNotEmpty()) KnIt("Salin link", icon = "link") { Ov.toast(if (Online.copy(lk)) "Link disalin \u2713" else "Gagal menyalin link") }
    }
}
