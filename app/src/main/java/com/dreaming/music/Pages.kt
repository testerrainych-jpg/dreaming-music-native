package com.dreaming.music

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.launch

@Composable
fun PageCol(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(735.dp).heightIn(min = 1041.dp).padding(start = 30.dp, end = 30.dp, top = 130.dp, bottom = 125.dp), content = content)
}

@Composable
fun H2(t: String, pop: Int = -1) {
    val pal = LocalPal.current
    T(t, 44f, color = pal.pd, weight = 700, modifier = Modifier.padding(bottom = 22.dp).popIf(pop),
        shadow = if (Dm.hasBg) Shadow(Color(0x61000000), Offset(0f, 1f), 12f) else null)
}

@Composable
fun H3(t: String, extra: String? = null) {
    val pal = LocalPal.current
    // web: <h3>judul <small style="font-size:18px">extra</small></h3> -> satu baris sebaris (baseline sama), small mewarisi tebal & warna h3
    val txt = if (extra == null) t else "$t $extra"
    val rich = if (extra == null) null else androidx.compose.ui.text.buildAnnotatedString {
        append("$t ")
        withStyle(androidx.compose.ui.text.SpanStyle(fontSize = 18.sp)) { append(extra) }
    }
    T(txt, 27f, color = pal.pd, weight = 700, rich = rich, modifier = Modifier.padding(bottom = 16.dp))
}

/** label di halaman (.pg label). */
@Composable
fun PgLabel(t: String, first: Boolean = false) {
    // CSS: label{margin:6px 0 8px}; margin atas 6px runtuh (collapse) dengan margin bawah input 14px di atasnya -> hanya label pertama yang punya 6px
    T(t, 19f, alpha = .75f, modifier = Modifier.padding(top = if (first) 6.dp else 0.dp, bottom = 8.dp))
}

@Composable
fun BigField(v: String, onV: (String) -> Unit, placeholder: String = "", click: (() -> Unit)? = null, modifier: Modifier = Modifier, trailing: (@Composable BoxScope.() -> Unit)? = null) {
    Field(v, onV, modifier.padding(bottom = 14.dp), placeholder, h = 62f, fs = 22f, rd = 22f, padX = 22f, readOnlyClick = click, trailing = trailing)
}

/** <input type=date> Chromium menampilkan nilai dengan format tanggal lokal (id: dd/mm/yyyy, en-US: mm/dd/yyyy) */
fun dateDisp(iso: String): String {
    val p = iso.split("-")
    val y = p.getOrNull(0)?.toIntOrNull(); val m = p.getOrNull(1)?.toIntOrNull(); val d = p.getOrNull(2)?.toIntOrNull()
    if (y == null || m == null || d == null) return iso
    return try {
        val df = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, java.util.Locale.getDefault()) as java.text.SimpleDateFormat
        val pat = df.toPattern().replace(Regex("y+"), "yyyy").replace(Regex("M+"), "MM").replace(Regex("d+"), "dd")
        val c = java.util.Calendar.getInstance(); c.clear(); c.set(y, m - 1, d)
        java.text.SimpleDateFormat(pat, java.util.Locale.getDefault()).format(c.time)
    } catch (e: Exception) { "%02d/%02d/%04d".format(d, m, y) }
}

/** ikon pemilih tanggal Chromium (kalender 19x19) */
@Composable
fun BoxScope.CalIcon() {
    val c = LocalPal.current.tx
    Canvas(Modifier.align(Alignment.CenterEnd).size(19.dp)) {
        val u = size.width / 19f
        val st = 2f * u
        drawRoundRect(c, topLeft = Offset(1f * u, 3.5f * u), size = androidx.compose.ui.geometry.Size(17f * u, 14.5f * u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
            style = androidx.compose.ui.graphics.drawscope.Stroke(st))
        drawRect(c, topLeft = Offset(1f * u, 3.5f * u), size = androidx.compose.ui.geometry.Size(17f * u, 4f * u))
        drawRoundRect(c, topLeft = Offset(4.2f * u, .5f * u), size = androidx.compose.ui.geometry.Size(2f * u, 4f * u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * u))
        drawRoundRect(c, topLeft = Offset(12.8f * u, .5f * u), size = androidx.compose.ui.geometry.Size(2f * u, 4f * u), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * u))
    }
}

@Composable
fun ProfilePage() {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var nickF by remember { mutableStateOf(Prof.nick) }
    var f0 by remember { mutableStateOf(Dm.name) }
    var f1 by remember { mutableStateOf(Dm.pfRole) }
    var f2 by remember { mutableStateOf(Dm.pfPer) }
    var f3 by remember { mutableStateOf(Dm.pfBd) }
    var f4 by remember { mutableStateOf(Dm.pfBio) }
    var f5 by remember { mutableStateOf(Dm.pfAb) }
    var f6 by remember { mutableStateOf(Dm.pfHb) }
    PageCol {
        H2("My Profile", 0)
        FlCard(pop = 1) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                CharAvatar(Modifier.size(150.dp).border(6.dp, Color.White, CircleShape))
                Spacer(Modifier.height(14.dp))
                T(Dm.name, 34f, weight = 700, align = TextAlign.Center)
                T("@" + Dm.sess, 20f, alpha = .8f, align = TextAlign.Center)
                T("Nickname \u00b7 " + Prof.effective(), 18f, color = pal.p, weight = 600, align = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Btn("Ubah foto", icon = "image", k = BtnK.Sm) {
                        Pick.image { us ->
                            val u = us.firstOrNull()
                            if (u != null) AiCrop.startBitmap(u, "Atur foto profil") { b -> Prof.setPhoto(b); Ov.toast("Foto profil diperbarui \u2713") }
                        }
                    }
                    if (Prof.photo != null) Btn("Hapus foto", ghost = true, k = BtnK.Sm) { Prof.clearPhoto(); Ov.toast("Foto profil dihapus") }
                }
            }
        }
        FlCard(pop = 2) {
            PgLabel("Nickname (nama yang dilihat teman)", first = true); BigField(nickF, { nickF = it.take(24) }, placeholder = Prof.defaultNick())
            PgLabel("Nama tampilan"); BigField(f0, { f0 = it })
            PgLabel("Role"); BigField(f1, { f1 = it })
            PgLabel("Kepribadian"); BigField(f2, { f2 = it })
            PgLabel("Tanggal lahir")
            BigField(dateDisp(f3), { }, trailing = { CalIcon() }, click = {
                val p = f3.split("-")
                val y = p.getOrNull(0)?.toIntOrNull() ?: 2011
                val m = (p.getOrNull(1)?.toIntOrNull() ?: 6) - 1
                val d = p.getOrNull(2)?.toIntOrNull() ?: 29
                DatePickerDialog(ctx, { _, yy, mm, dd -> f3 = "%04d-%02d-%02d".format(yy, mm + 1, dd) }, y, m.coerceIn(0, 11), d).show()
            })
            PgLabel("Bio"); BigField(f4, { f4 = it })
            PgLabel("About me"); BigField(f5, { f5 = it })
            PgLabel("Hobi (pisahkan koma)"); BigField(f6, { f6 = it })
            Box(Modifier.padding(top = 8.dp)) {
                Btn("Simpan", icon = "check") {
                    val er = Prof.check(nickF)
                    if (er != null) { Ov.toast(er); return@Btn }
                    Prof.setNick(nickF)
                    nickF = Prof.nick
                    Dm.name = f0.trim().ifEmpty { Dm.name }
                    Dm.pfRole = f1.trim().ifEmpty { Dm.pfRole }
                    Dm.pfPer = f2.trim().ifEmpty { Dm.pfPer }
                    Dm.pfBd = f3.trim().ifEmpty { Dm.pfBd }
                    Dm.pfBio = f4.trim().ifEmpty { Dm.pfBio }
                    Dm.pfAb = f5.trim().ifEmpty { Dm.pfAb }
                    Dm.pfHb = f6.trim().ifEmpty { Dm.pfHb }
                    Dm.saveSettings(); Dm.saveProfile()
                    Friends.profileChanged()
                    Ov.toast("Profil disimpan ✓")
                }
            }
        }
    }
}

@Composable
fun GalleryPage() {
    val pal = LocalPal.current
    val md = Dm.media
    PageCol {
        H2("Gallery", 0)
        Box(Modifier.padding(bottom = 18.dp).popIf(1)) { Btn("Ganti gambar", ghost = true, icon = "upload") { openImageManager() } }
        val cw = (675f - 22f) / 2f
        @Composable
        fun Tile(i: Int, m: Modifier) {
            val img = md[i]
            Box(
                m.aspectRatio(2f / 3f).softShadow(30.dp, pal.shadowStrong.copy(alpha = .25f), 26.dp, 10.dp)
                    .tap(scale = .97f) { Ov.lb = i }.clip(RoundedCornerShape(30.dp))
            ) { Canvas(Modifier.fillMaxSize()) { drawCover(img, 0f, 0f, size.width, size.height) } }
        }
        Column(Modifier.fillMaxWidth().popIf(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Tile(0, Modifier.weight(1f)); Tile(1, Modifier.weight(1f))
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Tile(2, Modifier.width(cw.dp)) }
        }
    }
}

@Composable
fun MorePage() {
    val pal = LocalPal.current
    var ti by remember { mutableStateOf("") }
    val todos = Dm.todos
    val n = todos.count { !it.d }
    PageCol {
        H2("More", 0)
        FlCard(pop = 1) {
            H3("To-Do & Catatan", "$n belum selesai")
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(ti, { ti = it }, Modifier.weight(1f), "tulis sesuatu...", h = 62f, fs = 22f, rd = 22f, padX = 22f)
                Box(
                    Modifier.height(60.dp).tap {
                        val v = ti.trim()
                        if (v.isNotEmpty()) { Dm.todos.add(0, Todo(v, false)); Dm.saveTodos(); ti = "" }
                    }.clip(RoundedCornerShape(30.dp)).background(pal.p).padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center
                ) { Ic("plus", 21f, Color.White) }
            }
            if (todos.isEmpty()) {
                T("Kosong ✨", 21f, alpha = .6f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp))
            } else {
                for ((i, x) in todos.withIndex()) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 12.dp).plainClick {
                            todos[i] = Todo(x.t, !x.d); Dm.saveTodos()
                        }.clip(RoundedCornerShape(26.dp)).background(pal.rowBg).padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterStart) {
                            if (x.d) Ic("check", 28f, pal.p) else T("○", 28f, color = pal.p)
                        }
                        T(x.t, 23f, weight = 700, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            alpha = if (x.d) .5f else 1f, deco = if (x.d) TextDecoration.LineThrough else null)
                        Box(Modifier.size(52.dp).tap { todos.removeAt(i); Dm.saveTodos() }, contentAlignment = Alignment.Center) { Ic("trash", 25f, pal.pd) }
                    }
                }
            }
            if (todos.any { it.d }) {
                Btn("Hapus yang selesai", ghost = true) {
                    val keep = todos.filter { !it.d }
                    todos.clear(); todos.addAll(keep); Dm.saveTodos()
                }
            }
        }
        FlCard(pop = 2) {
            H3("Akun")
            val who = Acct.display()
            T("Masuk sebagai " + who, 21f, modifier = Modifier.padding(bottom = 6.dp), rich = androidx.compose.ui.text.buildAnnotatedString {
                append("Masuk sebagai ")
                withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) { append(who) }
            })
            T(
                if (Cloud.signedIn) "Streak & rekap tersimpan di cloud" + (if (Cloud.status.isNotEmpty()) " \u00b7 " + Cloud.status else "") else "Streak & rekap hanya tersimpan di HP ini",
                17f, alpha = .7f, modifier = Modifier.padding(bottom = 16.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Btn("Pengaturan", ghost = true) { openSettings() }
                Btn("Keluar", icon = "logout") {
                    Ov.ask("Keluar dari akun?") { logout() }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Btn("Beranda musik", ghost = true) { Mh.open("all") }
                Btn("Streak", ghost = true) { Mh.open("streak") }
            }
            if (!Acct.isGoogle() || (Cloud.enabled && !Cloud.signedIn)) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!Acct.isGoogle()) Btn("Ganti password", ghost = true) { changePasswordSheet() }
                if (Cloud.enabled && !Cloud.signedIn && !Acct.isGoogle()) Btn("Sambung cloud", ghost = true) { connectCloudSheet() }
            }
        }
        FlCard(pop = 3) {
            H3("Mode ambient & Layar malam")
            T("Jam besar dengan pemutar lagu layar penuh. Tampil di atas layar kunci, jadi saat layar dimatikan lalu dinyalakan lagi tampilannya tetap ada.", 19f, alpha = .8f, modifier = Modifier.padding(bottom = 16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Btn("Mode ambient", icon = "play") { Amb.launch(0) }
                Btn("Layar malam", ghost = true) { Amb.launch(1) }
            }
        }
    }
}

fun logout() {
    // simpan statistik & tangkap data cloud yang belum terkirim SEBELUM data akun dikosongkan
    Stats.flushNow()
    val pend = Cloud.detachForLogout()
    if (pend != null) AppScope.launch { Cloud.pushPending(pend) }
    Stats.unload()
    Reminder.cancel(Dm.app)
    Mh.celeb = false; Mh.tab = "all"; Sq.close()
    Friends.reset()
    if (Dm.page == "friends" || Dm.page == "fsearch") Dm.page = "home"
    Player.reset()
    Lib.resetState()
    Dm.sess = ""
    Dm.putStr("sess", "")
    Dm.loadUserImgs()
}

@Composable
fun LeaderboardPanel() {
    val pal = LocalPal.current
    val c = Lb.cc
    val r = Lb.r(c)
    LaunchedEffect(c) { Lb.load(c) }
    Pane(Modifier.at(527, 750).sz(183, 172).pop(11).tap(scale = .98f) { if (r.items.isEmpty() && !r.busy) Lb.load(c, true); openLeaderboard(true) }, 32f, pal.cw, 2f, pal.bd) {
        Row(Modifier.at(14, 10), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic("trophy", 14f, pal.pd)
            T("Lagu Populer", 12.5f, color = pal.pd, softWrap = false)
        }
        if (r.items.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Ic("trophy", 20f, pal.p)
                T(if (r.busy) "Memuat\u2026" else "Belum bisa dimuat", 11.5f, weight = 600)
                T(if (r.busy) "Mohon tunggu" else "Ketuk untuk membuka", 9.5f, alpha = .7f)
            }
        } else {
            T(Lb.home(c), 9.5f, alpha = .7f, softWrap = false, modifier = Modifier.at(14, 30))
            for (i in 0 until 3) {
                val x = r.items.getOrNull(i) ?: continue
                val rc = when (i) { 0 -> Color(0xFFF0B020); 1 -> Color(0xFFA9B4C4); else -> Color(0xFFCF8A4A) }
                Row(Modifier.at(14, 50 + i * 40).width(155.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    T((i + 1).toString(), 15f, color = rc, weight = 700, modifier = Modifier.width(12.dp))
                    Column {
                        T(x.t, 11f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(132.dp))
                        T(x.a, 9.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(132.dp))
                    }
                }
            }
        }
    }
}
