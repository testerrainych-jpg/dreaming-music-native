package com.dreaming.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val G_OK = Color(0xFF2FB36E)
private val G_WARN = Color(0xFFF2A93B)
private val G_BAD = Color(0xFFE5534B)

private fun stCol(st: Int): Color = when (st) { 0 -> G_OK; 1 -> G_WARN; else -> G_BAD }

private val G_PAD = Modifier.padding(horizontal = 6.dp)

// ---------- Pusat Penjaga ----------
fun guardSheet() {
    Guard.note("buka Pusat Penjaga")
    KnSh.show("Penjaga", "guard") { GuardHome() }
}

@Composable
private fun ColumnScope.GuardHome() {
    val pal = LocalPal.current
    val g = Guard
    val u = g.upd
    val items = g.items
    val bad = items.any { it.st == 2 }
    val warn = items.any { it.st == 1 }
    val (ttl, sub, col) = when {
        u != null -> Triple("Pembaruan tersedia", "Build ${u.code} siap dipasang", pal.p)
        bad -> Triple("Perlu perhatian", "Ada pemeriksaan yang bermasalah", G_BAD)
        warn -> Triple("Hampir semua aman", "Ada hal kecil yang perlu dicek", G_WARN)
        items.isEmpty() -> Triple("Belum diperiksa", "Ketuk \"Periksa kesehatan sekarang\"", pal.tx.copy(alpha = .6f))
        else -> Triple("Semua aman", "Tidak ada masalah ditemukan", G_OK)
    }
    Row(
        G_PAD.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(col.copy(alpha = .14f)).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(col.copy(alpha = .2f)), contentAlignment = Alignment.Center) { KIc("shield", 26f, col) }
        Column(Modifier.weight(1f)) {
            T(ttl, 17f, weight = 700)
            T(sub, 12.5f, alpha = .7f, modifier = Modifier.padding(top = 2.dp))
            T("Versi ${BuildConfig.VERSION_NAME} • build ${BuildConfig.VERSION_CODE}", 11.5f, alpha = .55f, modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (items.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            for (i in items) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 5.dp).size(9.dp).clip(CircleShape).background(stCol(i.st)))
                Column(Modifier.weight(1f)) {
                    T(i.name, 13.5f, weight = 600)
                    T(i.detail, 12f, alpha = .68f, lh = 16f)
                }
            }
        }
    }
    KnIt(
        "Periksa kesehatan sekarang",
        if (g.hBusy) "Memeriksa…" else if (g.hAt > 0) "Terakhir " + Guard.fmt(g.hAt) else "Internet, sumber musik, data, penyimpanan",
        icon = "refresh", subSpin = g.hBusy
    ) { if (!g.hBusy) AppScope.launch { Guard.runHealth(true) } }

    SheetLabel("Pembaruan", Modifier.padding(start = 10.dp, top = 14.dp, bottom = 2.dp))
    KnIt(
        "Cek pembaruan",
        when (g.updState) {
            "cek" -> "Memeriksa di GitHub…"
            "terbaru" -> "Kamu sudah memakai versi terbaru"
            "gagal" -> g.updMsg.ifEmpty { "Gagal memeriksa" }
            "ada", "siap" -> "Build ${u?.code ?: ""} tersedia"
            "unduh" -> "Mengunduh…"
            else -> "Ketuk untuk memeriksa"
        },
        icon = "cloud", subSpin = g.updState == "cek"
    ) { AppScope.launch { Guard.checkUpdate(true) } }
    if (u != null) GuardUpdCard(u)

    SheetLabel("Masalah", Modifier.padding(start = 10.dp, top = 14.dp, bottom = 2.dp))
    KnIt("Laporkan bug", "Tulis masalahnya, lalu salin atau bagikan", icon = "bug") { guardReportSheet() }
    KnIt("Tanya Penjaga AI", "Analisis hasil pemeriksaan dan laporan terakhir", icon = "star") { guardAiSheet(Guard.summaryForAi(), "Analisis Penjaga AI") }
    val n = remember(g.repVer) { Guard.reports().size }
    KnIt("Riwayat laporan", if (n == 0) "Belum ada laporan" else "$n tersimpan", icon = "list") { guardHistorySheet() }

    SheetLabel("Otomatis", Modifier.padding(start = 10.dp, top = 14.dp, bottom = 0.dp))
    CheckRow(g.bgOn, "Pantau di latar belakang tiap ±6 jam (periksa kesehatan, beri tahu bila ada pembaruan atau masalah)", Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) { Guard.setBg(!g.bgOn) }
    CheckRow(g.autoUpd, "Cek pembaruan otomatis saat aplikasi dibuka", Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) { Guard.saveAutoUpd(!g.autoUpd) }
    KnNote("Penjaga merekam crash, memeriksa kesehatan aplikasi, dan memasang pembaruan. Ia tidak mengubah kodenya sendiri: perbaikan datang lewat pembaruan. Android selalu meminta konfirmasimu sebelum memasang.", Modifier.padding(top = 6.dp))
}

@Composable
private fun GuardUpdCard(u: GuardUpd) {
    val pal = LocalPal.current
    val g = Guard
    Column(
        G_PAD.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(pal.ch).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        T(u.name.ifEmpty { "Build ${u.code}" }, 14.5f, weight = 700)
        val notes = u.notes.replace(Regex("[#*`>]"), "").trim()
        if (notes.isNotEmpty()) T(notes.take(420), 12.5f, alpha = .75f, lh = 17f)
        if (g.updState == "unduh") {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(pal.tx.copy(alpha = .12f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(g.updProg.coerceIn(0.03f, 1f)).clip(RoundedCornerShape(3.dp)).background(pal.p))
            }
            T("Mengunduh ${(g.updProg * 100).toInt()}%", 12f, alpha = .7f)
        } else {
            if (g.updMsg.isNotEmpty() && g.updState != "gagal") T(g.updMsg, 12f, color = G_BAD)
            KnBtn(
                if (g.updState == "siap") "Pasang sekarang" else "Unduh & pasang" + (if (u.size > 0) " · ${u.size / 1_000_000} MB" else ""),
                { AppScope.launch { Guard.downloadAndInstall() } }, Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------- Laporkan bug ----------
fun guardReportSheet() {
    KnSh.show("Laporkan bug", "gbug") {
        var busy by remember { mutableStateOf(false) }
        KnIt("Kembali", icon = "back") { guardSheet() }
        T("Ceritakan apa yang terjadi: di layar mana, apa yang kamu lakukan, dan apa yang salah.", 13f, alpha = .72f, lh = 18f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
        Box(G_PAD.padding(vertical = 8.dp)) {
            Field(Guard.draft, { Guard.draft = it }, placeholder = "Contoh: setelah membuka Tampilan pemutar, layar jadi hitam", multiline = true, minLines = 4, maxLines = 8, h = 110f, fs = 14f)
        }
        CheckRow(Guard.withLogs, "Sertakan info perangkat dan jejak aplikasi (disarankan agar masalah mudah dilacak)", Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) { Guard.withLogs = !Guard.withLogs }
        Row(G_PAD.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KnBtn(if (busy) "Menyiapkan…" else "Salin laporan", {
                if (!busy) { busy = true; AppScope.launch { val t = Guard.composeBug(Guard.draft, Guard.withLogs); busy = false; Guard.copy(t) } }
            }, Modifier.weight(1f))
            KnBtn("Bagikan", {
                if (!busy) { busy = true; AppScope.launch { val t = Guard.composeBug(Guard.draft, Guard.withLogs); busy = false; Guard.share(t) } }
            }, Modifier.weight(1f), ghost = true)
        }
        KnBtn("Analisis dengan AI", {
            if (!busy) { busy = true; AppScope.launch { val t = Guard.composeBug(Guard.draft, Guard.withLogs); busy = false; guardAiSheet(t, "Analisis laporanmu") } }
        }, G_PAD.fillMaxWidth().padding(top = 10.dp), ghost = true)
        KnNote("Laporan tidak dikirim otomatis. Setelah disalin, tempel ke chat pengembang. Kunci rahasia (API key, token) dihapus dari laporan, dan namamu tidak ikut.", Modifier.padding(top = 10.dp))
    }
}

// ---------- riwayat ----------
fun guardHistorySheet() {
    KnSh.show("Riwayat laporan", "ghist") {
        val list = remember(Guard.repVer) { Guard.reports() }
        KnIt("Kembali", icon = "back") { guardSheet() }
        if (list.isEmpty()) KnNote("Belum ada laporan. Crash, galat kecil, dan laporan buatanmu akan tersimpan di sini (maksimal 40).")
        for (r in list) {
            val hard = r.kind == "crash" || r.kind == "native" || r.kind == "anr"
            KnIt(
                r.title.ifEmpty { Guard.kindName(r.kind) }.take(70), Guard.fmt(r.ts) + " · " + Guard.kindName(r.kind),
                icon = if (r.kind == "bug") "bug" else if (hard) "x" else "list", tint = if (hard) G_BAD else null
            ) { guardRepSheet(r) }
        }
        if (list.isNotEmpty()) KnIt("Hapus semua riwayat", icon = "trash") { Guard.deleteAll(); Ov.toast("Riwayat dihapus") }
    }
}

fun guardRepSheet(r: GuardRep) {
    KnSh.show(Guard.kindName(r.kind), "grep") {
        val pal = LocalPal.current
        val txt = remember(r.ts) { Guard.readReport(r) }
        KnIt("Kembali", icon = "back") { guardHistorySheet() }
        Box(G_PAD.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(12.dp)) {
            T(txt.take(5000) + (if (txt.length > 5000) "\n… (tampilan dipotong; saat disalin, laporan ikut lengkap)" else ""), 10.5f, alpha = .85f, lh = 14f)
        }
        Row(G_PAD.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KnBtn("Salin", { Guard.copy(txt) }, Modifier.weight(1f))
            KnBtn("Bagikan", { Guard.share(txt) }, Modifier.weight(1f), ghost = true)
        }
        Row(G_PAD.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KnBtn("Analisis AI", { guardAiSheet(txt, "Analisis laporan") }, Modifier.weight(1f), ghost = true)
            KnBtn("Hapus", { Guard.delete(r); guardHistorySheet() }, Modifier.weight(1f), ghost = true)
        }
    }
}

// ---------- analisis AI ----------
fun guardAiSheet(src: String, title: String) {
    KnSh.show(title, "gai") {
        val pal = LocalPal.current
        var out by remember { mutableStateOf("") }
        var err by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(true) }
        LaunchedEffect(src) {
            busy = true; err = ""
            try { out = Guard.askAi(src) } catch (e: CancellationException) { throw e } catch (e: Throwable) { err = e.message ?: "Gagal menganalisis" }
            busy = false
        }
        KnIt("Kembali", icon = "back") { guardSheet() }
        if (busy) {
            Row(G_PAD.padding(vertical = 14.dp, horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                KnSpin(16f, pal.tx)
                T("Penjaga sedang membaca laporan…", 13.5f, alpha = .8f)
            }
        } else if (err.isNotEmpty()) {
            T(err, 13.5f, color = G_BAD, lh = 19f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp))
        } else {
            val clean = out.replace("**", "").replace(Regex("(?m)^\\s*[*-] "), "• ").replace(Regex("(?m)^#+\\s*"), "")
            Box(G_PAD.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(14.dp)) { T(clean, 13.5f, lh = 20f) }
            KnBtn("Salin hasil analisis", { Guard.copy(clean) }, G_PAD.fillMaxWidth().padding(top = 12.dp), ghost = true)
            KnNote("Analisis dibuat AI dari data laporan; bisa keliru. Perbaikan kode tetap datang lewat pembaruan aplikasi.", Modifier.padding(top = 8.dp))
        }
    }
}

// ---------- layar setelah aplikasi sempat crash ----------
fun guardCrashSheet(r: GuardRep) {
    Guard.note("tampil sheet crash tertunda")
    KnSh.show("Aplikasi sempat tertutup", "gcrash") {
        val pal = LocalPal.current
        val txt = remember(r.ts) { Guard.readReport(r) }
        T("Dreaming Music tertutup mendadak pada ${Guard.fmt(r.ts)}. Penjaga sudah merekam penyebabnya supaya bisa diperbaiki.", 13.5f, lh = 19f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
        Box(G_PAD.padding(vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(12.dp)) {
            T(r.title.ifEmpty { Guard.kindName(r.kind) }, 12f, weight = 600, lh = 16f)
        }
        Row(G_PAD.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KnBtn("Salin laporan", { Guard.copy(txt) }, Modifier.weight(1f))
            KnBtn("Bagikan", { Guard.share(txt) }, Modifier.weight(1f), ghost = true)
        }
        KnBtn("Analisis dengan AI", { guardAiSheet(txt, "Analisis crash") }, G_PAD.fillMaxWidth().padding(top = 10.dp), ghost = true)
        KnBtn("Nanti saja", { KnSh.close() }, G_PAD.fillMaxWidth().padding(top = 10.dp), ghost = true)
        KnNote("Tempel laporan ke chat pengembang. Perbaikannya akan datang sebagai pembaruan yang bisa dipasang dari Pengaturan → Penjaga.", Modifier.padding(top = 8.dp))
    }
}
