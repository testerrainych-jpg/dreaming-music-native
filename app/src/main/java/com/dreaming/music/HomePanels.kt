package com.dreaming.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// ============ Halaman utama: panel tambahan (saat karakter disembunyikan) + mode musik untuk panel besar ============

private val DAY_LET = arrayOf("S", "S", "R", "K", "J", "S", "M")

/** Titik pekan streak: nyala = tercatat/dipulihkan. */
@Composable
private fun WeekDots(sz: Float, gap: Float, letters: Boolean, glow: Color) {
    val pal = LocalPal.current
    val w = Stats.week()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0 until 7) {
            val st = w.getOrElse(i) { 4 }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
                Box(
                    Modifier.size(sz.dp).clip(CircleShape).background(
                        when (st) { 0, 1 -> glow; 3 -> pal.p.copy(alpha = .28f); 2 -> pal.tx.copy(alpha = .16f); else -> pal.tx.copy(alpha = .08f) }
                    ), contentAlignment = Alignment.Center
                ) { if (st == 0 || st == 1) KIc("check", sz * .6f, Color.White, sw = 3.4f) }
                if (letters) T(DAY_LET[i], 10f, alpha = if (i == Stats.today().dayOfWeek.value - 1) .95f else .5f, weight = if (i == Stats.today().dayOfWeek.value - 1) 700 else 500)
            }
        }
    }
}

@Composable
fun HomeExtraPanels() {
    if (!Dm.hideChar || !Dm.homePanels || Dm.sess.isEmpty()) return
    val canUse = Cloud.enabled && Cloud.signedIn
    LaunchedEffect(canUse, Dm.sess) { if (canUse && !Friends.loaded) Friends.refresh(silent = true) }
    PanelStreak()
    PanelFriends(canUse)
    PanelMusic()
    PanelStats()
}

@Composable
private fun PanelStreak() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val tier = StreakCore.tier(shown)
    val fp = if (shown > 0) FireTheme.of(tier) else FireTheme.off
    Pane(Modifier.at(398, 104).sz(256, 150).pop(11).tap(scale = .97f) { Mh.open("streak") }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { FlameIcon(tier, 40f, shown > 0) }
                Column(Modifier.weight(1f)) {
                    T("Streak", 12f, alpha = .7f, maxLines = 1)
                    T(if (shown > 0) "$shown hari" else "Belum menyala", if (shown > 0) 26f else 17f, weight = 800, lh = 30f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                KIc("chev", 16f, pal.tx.copy(alpha = .55f), sw = 2.6f)
            }
            WeekDots(21f, 3f, true, fp.glow)
        }
    }
}

@Composable
private fun PanelFriends(canUse: Boolean) {
    val pal = LocalPal.current
    val l = Friends.list
    val online = l.count { it.online }
    val playing = l.firstOrNull { it.show && it.playing && it.title.isNotEmpty() }
    Pane(Modifier.at(398, 268).sz(256, 160).pop(12).tap(scale = .97f) { Dm.page = "friends" }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Teman", 15f, weight = 700, modifier = Modifier.weight(1f), maxLines = 1)
                if (canUse && l.isNotEmpty()) T("${l.size} teman", 11.5f, alpha = .65f, maxLines = 1)
                KIc("chev", 16f, pal.tx.copy(alpha = .55f), sw = 2.6f, modifier = Modifier.padding(start = 6.dp))
            }
            if (canUse && l.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    for (f in l.take(5)) Box(Modifier.size(44.dp).clip(CircleShape).background(pal.cw).padding(2.dp)) { FriendAvatar(f.photo, f.nick, 40.dp, if (f.show) (if (f.online) 1 else 0) else -1) }
                    if (l.size > 5) Box(Modifier.size(44.dp).clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) { T("+${l.size - 5}", 13f, color = Color.White, weight = 700) }
                }
                if (playing != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        KIc("music", 13f, pal.pd, sw = 2.4f)
                        T(playing.nick + " \u00b7 " + playing.title, 12f, alpha = .85f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else T(if (online > 0) "$online teman online" else "Tidak ada yang online", 12f, alpha = .7f, maxLines = 1)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T(if (!canUse) "Masuk akun cloud untuk menambah & melihat temanmu." else "Belum ada teman. Cari dan tambahkan temanmu!", 12.5f, alpha = .75f, lh = 17f, maxLines = 3)
                }
                Box(Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(pal.p).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    T(if (canUse) "Cari teman" else "Buka Teman", 12f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun PanelMusic() {
    val pal = LocalPal.current
    val rec = Stats.recentSongs(3)
    val tint = remember(pal.p) { Brush.linearGradient(listOf(pal.p.copy(alpha = .34f), pal.pd.copy(alpha = .06f))) }
    Pane(Modifier.at(404, 470).sz(246, 118).pop(13).tap(scale = .97f) { Mh.open("all") }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Box(Modifier.fillMaxSize().background(tint)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(78.dp).height(64.dp)) {
                    if (rec.isEmpty()) Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(pal.p), contentAlignment = Alignment.Center) { KIc("music", 28f, Color.White) }
                    else rec.reversed().forEachIndexed { i, s ->
                        val k = rec.size - 1 - i
                        Box(Modifier.at(k * 12, k * 3).rotate((k - 1) * 5f).size(52.dp).clip(RoundedCornerShape(12.dp))) { StatCover(s, 52f, 12f, 96) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    T("Beranda musik", 15.5f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T("Mix, trending & rekomendasi", 11f, alpha = .72f, lh = 14f, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun PanelStats() {
    val pal = LocalPal.current
    val v = Stats.ver
    val top = Stats.topSongs(1).firstOrNull()
    Pane(Modifier.at(404, 600).sz(246, 120).pop(14).tap(scale = .97f) { Mh.open("streak") }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            T("Statistik dengar", 12f, alpha = .7f, maxLines = 1)
            T(if (v >= 0) Stats.fmtDurShort(Stats.totalSec) else "", 30f, weight = 800, lh = 34f, color = pal.pd, maxLines = 1)
            T(if (top != null) "Teratas: " + top.t.ifEmpty { "Tanpa judul" } else "Putar lagu untuk mulai", 12f, alpha = .8f, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ============ Panel besar mode musik: Hits pop Indonesia -> Statistik -> Streak ============

@Composable
fun MusicHeroSlide(i: Int) {
    val pal = LocalPal.current
    val bg = remember(pal.p, pal.pd) { Brush.linearGradient(listOf(pal.p.copy(alpha = .30f), pal.pd.copy(alpha = .10f))) }
    Box(Modifier.fillMaxSize().background(bg)) {
        when (i) {
            0 -> HeroHits()
            1 -> HeroStats()
            else -> HeroStreak()
        }
    }
}

@Composable
private fun HeroHits() {
    val pal = LocalPal.current
    LaunchedEffect(Unit) { Lb.load("id"); MhFeed.load("pophits", MhFeed.Q_POP) }
    val chart = Lb.r("id").items.filter { it.k == "song" }
    val src = chart.ifEmpty { MhFeed.f("pophits").items }.take(5)
    val l = src.map { mhOf(it) }
    val scrim = remember { Brush.verticalGradient(0f to Color.Transparent, 1f to Color(0xCC000000)) }
    Row(Modifier.fillMaxSize().padding(22.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        Box(Modifier.size(225.dp).clip(RoundedCornerShape(28.dp)).background(pal.ch).tap(scale = .97f) { if (l.isNotEmpty()) playMh(l, 0, "Hits pop Indonesia") }) {
            if (l.isNotEmpty()) {
                l[0].cover(225f, 28f, 360)
                Box(Modifier.fillMaxSize().background(scrim))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    T("#1 minggu ini", 11f, color = Color.White, alpha = .85f, weight = 600, maxLines = 1)
                    T(l[0].t, 18f, color = Color.White, weight = 700, lh = 22f, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    T(l[0].a, 12f, color = Color.White, alpha = .8f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { KIc("music", 54f, pal.pd) }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Hits pop Indonesia", 21f, weight = 700, lh = 25f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T("Paling banyak diputar", 11.5f, alpha = .65f, maxLines = 1)
                }
                Box(Modifier.size(40.dp).tap(scale = .9f) { if (l.isNotEmpty()) playMh(l, 0, "Hits pop Indonesia") }.clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) {
                    KIc("play", 18f, Color.White, fill = true, modifier = Modifier.padding(start = 2.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            if (l.size > 1) { for (k in 1 until l.size.coerceAtMost(5)) {
                Row(Modifier.fillMaxWidth().height(44.dp).tap(scale = .98f) { playMh(l, k, "Hits pop Indonesia") }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    T("${k + 1}", 15f, color = pal.pd, weight = 800, modifier = Modifier.width(18.dp), align = TextAlign.Center, maxLines = 1)
                    l[k].cover(38f, 9f, 96)
                    Column(Modifier.weight(1f)) {
                        T(l[k].t, 14f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(l[k].a, 11.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } } } else T(if (Lb.r("id").busy || MhFeed.f("pophits").busy) "Memuat lagu pop Indonesia\u2026" else "Hubungkan internet untuk melihat lagu populer", 13f, alpha = .7f, modifier = Modifier.padding(top = 18.dp))
        }
    }
}

@Composable
private fun HeroStats() {
    val pal = LocalPal.current
    val v = Stats.ver
    val top = Stats.topSongs(3)
    Row(Modifier.fillMaxSize().padding(22.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(250.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                T("Statistik dengar", 14f, weight = 600, alpha = .7f, maxLines = 1)
                T(if (v >= 0) Stats.fmtDurShort(Stats.totalSec) else "", 54f, color = pal.pd, weight = 800, lh = 62f, maxLines = 1)
                T("total waktu mendengarkan", 12.5f, alpha = .7f, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((n, lab) in listOf(Stats.songs.size to "lagu", Stats.daysListened() to "hari", Stats.artists.size to "artis")) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(pal.tx.copy(alpha = .08f)).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        T("$n", 20f, weight = 800, lh = 24f, maxLines = 1)
                        T(lab, 11f, alpha = .65f, maxLines = 1)
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            T("Lagu teratas", 16f, weight = 700, maxLines = 1, modifier = Modifier.padding(bottom = 8.dp))
            if (top.isEmpty()) T("Putar lagu minimal 30 detik untuk mulai mengisi statistikmu.", 13f, alpha = .7f, lh = 18f)
            top.forEachIndexed { k, s ->
                val m = mhOf(s)
                Row(Modifier.fillMaxWidth().height(56.dp).tap(scale = .98f) { playMh(top.map { mhOf(it) }, k, "Statistik") }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    T("${k + 1}", 16f, color = pal.pd, weight = 800, modifier = Modifier.width(18.dp), align = TextAlign.Center, maxLines = 1)
                    m.cover(44f, 10f, 96)
                    Column(Modifier.weight(1f)) {
                        T(m.t, 14.5f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(m.a, 11.5f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    T("${s.n}\u00d7", 13f, color = pal.pd, weight = 700, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HeroStreak() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val tier = StreakCore.tier(shown)
    val fp = if (shown > 0) FireTheme.of(tier) else FireTheme.off
    Row(Modifier.fillMaxSize().padding(22.dp).tap(scale = .99f) { Mh.open("streak") }, horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) { FlameIcon(tier, 170f, shown > 0) }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                T("Streak", 14f, weight = 600, alpha = .7f, maxLines = 1)
                T(if (shown > 0) "$shown hari" else "Belum menyala", if (shown > 0) 50f else 30f, weight = 800, lh = 56f, color = pal.pd, maxLines = 1)
                T(Mh.status(info), 12.5f, alpha = .8f, lh = 17f, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            WeekDots(30f, 4f, true, fp.glow)
        }
    }
}
