package com.dreaming.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ONLINE = Color(0xFF2FBF71)
private val OFFLINE = Color(0xFF8B93A1)
private val DANGER = Color(0xFFD64545)

fun agoTxt(sec: Long): String = when {
    sec < 90 -> "baru saja"
    sec < 3600 -> "${(sec / 60).coerceAtLeast(1)} menit lalu"
    sec < 86400 -> "${sec / 3600} jam lalu"
    else -> "${sec / 86400} hari lalu"
}

/** Avatar bulat dari foto base64 (atau huruf pertama nickname) + titik status. [dot]: -1 tanpa titik, 0 offline, 1 online. */
@Composable
fun FriendAvatar(photo: String, nick: String, dia: Dp, dot: Int = -1) {
    val pal = LocalPal.current
    val img = remember(photo) { Prof.decode(photo) }
    Box(Modifier.size(dia)) {
        Box(Modifier.size(dia).clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) {
            if (img != null) Canvas(Modifier.size(dia)) { drawCover(img, 0f, 0f, this.size.width, this.size.height) }
            else T((nick.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), dia.value * .46f, color = Color.White, weight = 700, lh = dia.value * .6f)
        }
        if (dot >= 0) {
            val d = (dia.value * .27f).coerceAtLeast(14f)
            Box(
                Modifier.align(Alignment.BottomEnd).size(d.dp).clip(CircleShape).background(pal.cw).padding(2.5.dp)
                    .clip(CircleShape).background(if (dot == 1) ONLINE else OFFLINE)
            )
        }
    }
}

@Composable
fun EqBars(color: Color, h: Dp = 16.dp) {
    val inf = rememberInfiniteTransition(label = "eq")
    val a by inf.animateFloat(.3f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by inf.animateFloat(1f, .3f, infiniteRepeatable(tween(430, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c by inf.animateFloat(.45f, 1f, infiniteRepeatable(tween(610, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    Canvas(Modifier.size(15.dp, h)) {
        val w = size.width / 5f
        val hs = listOf(a, b, c)
        for (i in 0 until 3) {
            val bh = size.height * hs[i]
            drawRoundRect(color, Offset(i * 2 * w, size.height - bh), Size(w, bh), CornerRadius(w / 2))
        }
    }
}

/** Baris status teman: online/offline + lagu yang sedang didengar. */
@Composable
fun StatusLine(p: FP, fs: Float = 15f, lines: Int = 2) {
    val pal = LocalPal.current
    when {
        !p.exists -> T("Profil belum tersedia", fs, alpha = .6f)
        !p.show -> T("Status disembunyikan", fs, alpha = .6f)
        p.playing -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EqBars(pal.p, (fs + 1f).dp)
            T("Mendengarkan: " + p.title + (if (p.artist.isNotEmpty()) " \u2014 " + p.artist else ""), fs, color = pal.p, weight = 600,
                maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        p.online -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(ONLINE))
            T("Online", fs, color = ONLINE, weight = 600)
        }
        else -> T("Offline" + (if (p.ageSec >= 0) " \u00b7 aktif " + agoTxt(p.ageSec) else ""), fs, alpha = .6f, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CloudNeeded() {
    val pal = LocalPal.current
    FlCard(pop = 1) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Ic("users", 44f, pal.p)
            T("Sambungkan akunmu ke cloud", 26f, weight = 700, color = pal.pd, align = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
            T(
                if (Cloud.enabled) "Fitur teman butuh akun cloud supaya profil, status online, dan lagu yang kamu dengarkan bisa dilihat temanmu."
                else "Fitur teman butuh Firebase, yang belum aktif di versi ini.",
                18f, alpha = .75f, align = TextAlign.Center, lh = 26f, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp)
            )
            if (Cloud.enabled && Dm.sess.isNotEmpty() && !Acct.isGoogle()) Btn("Sambungkan ke cloud", icon = "users") { connectCloudSheet() }
        }
    }
}

// ---------------- halaman Teman ----------------
@Composable
fun FriendsPage() {
    val pal = LocalPal.current
    val sv = Dm.sess; val st = Cloud.status   // baca agar halaman menyegarkan diri setelah tersambung
    val canUse = Cloud.enabled && Cloud.signedIn
    LaunchedEffect(canUse, sv) {
        if (!canUse) return@LaunchedEffect
        Friends.refresh()
        while (true) { delay(20_000); Friends.refresh(silent = true) }
    }
    PageCol {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            H2("Teman", 0)
            if (canUse) Box(Modifier.padding(top = 13.dp)) { Btn("Cari teman", icon = "search", k = BtnK.Sm) { Dm.page = "fsearch" } }
        }
        if (!canUse) { CloudNeeded(); return@PageCol }

        // kartu profilku
        FlCard(pop = 1) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(78.dp).border(3.dp, Color.White, CircleShape).clip(CircleShape)) { CharAvatar(Modifier.size(78.dp)) }
                Column(Modifier.weight(1f)) {
                    T(Prof.effective(), 26f, weight = 700, color = pal.pd, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val h = Prof.handle()
                    if (h.isNotEmpty()) T("@$h", 16f, alpha = .65f, maxLines = 1)
                    T(if (Prof.show) "Temanmu bisa melihat status & lagumu" else "Status & lagumu disembunyikan", 14f, alpha = .6f, modifier = Modifier.padding(top = 2.dp))
                }
            }
            CheckRow(Prof.show, "Tampilkan status online & lagu yang sedang kudengar ke teman", Modifier.padding(top = 16.dp, bottom = 2.dp)) { Prof.toggleShow(!Prof.show) }
            Box(Modifier.padding(top = 14.dp)) { Btn("Ubah foto & nickname", ghost = true, icon = "edit", k = BtnK.Sm) { Dm.page = "profile" } }
        }

        val l = Friends.list
        H3("Daftar teman", if (l.isNotEmpty()) "(${l.size})" else null)
        if (Friends.err.isNotEmpty()) {
            FlCard {
                T(Friends.err, 17f, color = DANGER, lh = 24f)
                Box(Modifier.padding(top = 14.dp)) { Btn("Coba lagi", ghost = true, icon = "retry", k = BtnK.Sm) { AppScope.launch { Friends.refresh() } } }
            }
        } else if (!Friends.loaded) {
            T("Memuat teman\u2026", 18f, alpha = .6f, modifier = Modifier.padding(bottom = 16.dp))
        } else if (l.isEmpty()) {
            FlCard(pop = 2) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Ic("userplus", 40f, pal.p)
                    T("Belum ada teman", 24f, weight = 700, color = pal.pd, modifier = Modifier.padding(top = 12.dp))
                    T("Cari akun temanmu lewat nickname, lalu tambahkan. Kamu bisa melihat siapa yang online dan lagu apa yang sedang ia dengarkan.", 17f, alpha = .75f, align = TextAlign.Center, lh = 24f,
                        modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                    Btn("Cari teman", icon = "search") { Dm.page = "fsearch" }
                }
            }
        } else {
            for ((i, p) in l.withIndex()) FriendCard(p, minOf(i + 2, 9), trailing = null) { openFriendSheet(p.uid, p) }
        }
    }
}

@Composable
private fun FriendCard(p: FP, pop: Int, trailing: (@Composable () -> Unit)?, onClick: () -> Unit) {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 16.dp).popIf(pop).tap(onClick = onClick).panel(30f, pal.cw, 2f, pal.bd).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FriendAvatar(p.photo, p.nick, 68.dp, dot = if (p.online) 1 else 0)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(p.nick, 24f, weight = 700, color = pal.pd, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.handle.isNotEmpty()) T("@" + p.handle, 15f, alpha = .6f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 2.dp)) { StatusLine(p) }
        }
        if (trailing != null) trailing()
    }
}

/** Lembar profil teman / hasil pencarian: foto, nickname, bio, status, dan tombol tambah/hapus. */
fun openFriendSheet(uid: String, first: FP) {
    Ov.show {
        val pal = LocalPal.current
        val cur = Friends.list.firstOrNull { it.uid == uid } ?: Friends.results.firstOrNull { it.uid == uid } ?: first
        val isFriend = uid in Friends.friendIds
        var busy by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            FriendAvatar(cur.photo, cur.nick, 104.dp, dot = if (cur.online) 1 else 0)
            T(cur.nick, 24f, weight = 700, color = pal.pd, align = TextAlign.Center, modifier = Modifier.padding(top = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (cur.handle.isNotEmpty()) T("@" + cur.handle, 14f, alpha = .6f, modifier = Modifier.padding(top = 1.dp))
            if (cur.bio.isNotEmpty()) T(cur.bio, 14f, alpha = .8f, lh = 20f, align = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Box(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(18.dp)).background(pal.ch).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column(Modifier.fillMaxWidth()) { StatusLine(cur, 15f, 3) }
            }
        }
        SheetRow(Modifier.padding(top = 18.dp)) {
            Btn("Tutup", ghost = true, k = BtnK.Sheet) { Ov.close() }
            if (isFriend) {
                Btn(if (busy) "Menghapus\u2026" else if (confirm) "Yakin hapus?" else "Hapus teman", ghost = true, danger = true, k = BtnK.Sheet) {
                    if (busy) return@Btn
                    if (!confirm) { confirm = true; return@Btn }
                    busy = true
                    AppScope.launch {
                        val e = Friends.remove(uid)
                        busy = false
                        if (e == null) { Ov.close(); Ov.toast("${cur.nick} dihapus dari teman") } else Ov.toast(e)
                    }
                }
            } else {
                Btn(if (busy) "Menambahkan\u2026" else "Tambah teman", icon = "userplus", k = BtnK.Sheet) {
                    if (busy) return@Btn
                    busy = true
                    AppScope.launch {
                        val e = Friends.add(uid)
                        busy = false
                        if (e == null) Ov.toast("${cur.nick} ditambahkan \u2713") else Ov.toast(e)
                    }
                }
            }
        }
    }
}

// ---------------- halaman Cari teman ----------------
@Composable
fun FriendSearchPage() {
    val pal = LocalPal.current
    val sv = Dm.sess; val st = Cloud.status
    val canUse = Cloud.enabled && Cloud.signedIn
    var q by remember { mutableStateOf(Friends.dbgQ) }
    val busy = remember { mutableStateListOf<String>() }
    LaunchedEffect(canUse, sv) {
        Friends.clearSearch()
        if (canUse) try { Friends.ensureIds() } catch (e: Cloud.CloudErr) { }
    }
    LaunchedEffect(q, canUse) {
        if (!canUse) return@LaunchedEffect
        if (q.isBlank()) { Friends.clearSearch(); return@LaunchedEffect }
        delay(350)
        Friends.search(q)
    }
    PageCol {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            H2("Cari teman", 0)
            Box(Modifier.padding(top = 13.dp)) { Btn("Teman", ghost = true, icon = "users", k = BtnK.Sm) { Dm.page = "friends" } }
        }
        if (!canUse) { CloudNeeded(); return@PageCol }
        FlCard(pop = 1) {
            PgLabel("Nickname", first = true)
            BigField(q, { q = it.take(24) }, placeholder = "Ketik nickname temanmu\u2026", trailing = { Box(Modifier.align(Alignment.CenterEnd)) { Ic("search", 22f, pal.tx.copy(alpha = .55f)) } })
            T("Pencarian memakai awalan nickname, tidak peka huruf besar/kecil. Contoh: ketik \u201Ckao\u201D untuk menemukan \u201CKaoruko\u201D.", 15f, alpha = .6f, lh = 21f)
        }
        val res = Friends.results
        when {
            Friends.searchErr.isNotEmpty() -> FlCard { T(Friends.searchErr, 17f, color = DANGER, lh = 24f) }
            q.isBlank() -> {}
            Friends.searching && res.isEmpty() -> T("Mencari\u2026", 18f, alpha = .6f)
            res.isEmpty() && Friends.searched.isNotEmpty() -> T("Tidak ada akun dengan nickname yang diawali \u201C" + Friends.searched + "\u201D.", 18f, alpha = .6f, lh = 25f)
            else -> {
                if (res.isNotEmpty()) H3("Hasil", "(${res.size})")
                for (p in res) {
                    val isFriend = p.uid in Friends.friendIds
                    FriendCard(p, -1, trailing = {
                        if (isFriend) Btn("Teman", ghost = true, icon = "check", k = BtnK.Sm) { openFriendSheet(p.uid, p) }
                        else Btn(if (p.uid in busy) "\u2026" else "Tambah", icon = if (p.uid in busy) null else "userplus", k = BtnK.Sm) {
                            if (p.uid in busy) return@Btn
                            busy.add(p.uid)
                            AppScope.launch {
                                val e = Friends.add(p.uid)
                                busy.remove(p.uid)
                                if (e == null) Ov.toast("${p.nick} ditambahkan \u2713") else Ov.toast(e)
                            }
                        }
                    }) { openFriendSheet(p.uid, p) }
                }
            }
        }
    }
}
