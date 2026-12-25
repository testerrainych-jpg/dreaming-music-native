package com.dreaming.music

import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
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

/** Panel tambahan aktif: karakter disembunyikan + opsi menyala + sudah masuk akun. Saat aktif, teks hero ("let's be friends" + pil) disembunyikan. */
fun homePanelsOn(): Boolean = Dm.hideChar && Dm.homePanels && Dm.sess.isNotEmpty()

/**
 * Tiga panel di ruang kosong sebelah kanan (koordinat desain 735 lebar). Tepi atas/bawah rata dengan kartu di kiri:
 *   Beranda musik (374x175)  sejajar kartu Birthday
 *   Streak besar berwarna sesuai api (446x254)  sejajar kartu pemutar
 *   Daftar teman (254x143)  sejajar kartu profil
 */
@Composable
fun HomeExtraPanels() {
    if (!homePanelsOn()) return
    val canUse = (Cloud.enabled && Cloud.signedIn) || Friends.dbgFake
    LaunchedEffect(canUse, Dm.sess) { if (canUse && !Friends.loaded && !Friends.dbgFake) Friends.refresh(silent = true) }
    PanelHero()
    PanelStreak()
    PanelFriends(canUse)
}

@Composable
private fun PanelHero() {
    val pal = LocalPal.current
    val rec = Stats.recentSongs(3)
    val tint = remember(pal.p, pal.pd) { Brush.linearGradient(listOf(pal.p.copy(alpha = .38f), pal.pd.copy(alpha = .08f))) }
    Pane(Modifier.at(268, 120).sz(374, 175).pop(11).tap(scale = .98f) { Mh.open("all") }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Box(Modifier.fillMaxSize().background(tint)) {
            Row(Modifier.fillMaxSize().padding(start = 20.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.width(140.dp).height(120.dp)) {
                    if (rec.isEmpty()) Box(Modifier.at(10, 14).size(92.dp).clip(RoundedCornerShape(24.dp)).background(pal.p), contentAlignment = Alignment.Center) { KIc("music", 42f, Color.White) }
                    else rec.reversed().forEachIndexed { i, sg ->
                        val k = rec.size - 1 - i
                        Box(Modifier.at(k * 24, 14 + k * 5).rotate((k - 1) * 6f).size(90.dp).clip(RoundedCornerShape(20.dp))) { StatCover(sg, 90f, 20f, 160) }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    T("Beranda musik", 20f, weight = 800, lh = 24f, maxLines = 1, softWrap = false)
                    T("Mix harian, trending & rekomendasi lagu untukmu", 12f, alpha = .75f, lh = 16f, maxLines = 3)
                    Row(
                        Modifier.padding(top = 5.dp).height(34.dp).clip(RoundedCornerShape(17.dp)).background(pal.p).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        KIc("play", 13f, Color.White, fill = true)
                        T("Buka", 13f, color = Color.White, weight = 700, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

private val TIER_AT = intArrayOf(30, 100, 200, 300)

/** Panel Streak besar: latar berwarna sesuai tingkat api, api besar, angka, status, kemajuan menuju api berikutnya, titik pekan. */
@Composable
private fun PanelStreak() {
    val pal = LocalPal.current
    val info = Stats.info()
    val shown = Mh.shown(info)
    val lit = shown > 0
    val tier = StreakCore.tier(shown)
    val fp = if (lit) FireTheme.of(tier) else FireTheme.off
    val top = fp.outer[0]; val bot = fp.outer[1]
    val bg = remember(tier, lit) { Brush.linearGradient(listOf(mixC(top, bot, .38f).copy(alpha = .94f), bot.copy(alpha = .96f))) }
    val halo = remember(tier, lit) { Brush.radialGradient(listOf(fp.glow.copy(alpha = .62f), fp.glow.copy(alpha = .0f))) }
    val sh = remember { androidx.compose.ui.graphics.Shadow(Color(0x55000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f) }
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "hpfire")
    val pulse by inf.animateFloat(.82f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1800, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "p")
    val next = if (lit && tier < 4) TIER_AT[tier] else 0
    Pane(Modifier.at(196, 311).sz(446, 254).pop(12).tap(scale = .98f) { Mh.open("streak") }, 30f, pal.cw, 2.5f, fp.glow.copy(alpha = .75f), clip = true) {
        Box(Modifier.fillMaxSize().background(bg)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth().height(158.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(128.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(150.dp).graphicsLayer { alpha = pulse; scaleX = .94f + .06f * pulse; scaleY = .94f + .06f * pulse }.background(halo, CircleShape))
                        FlameIcon(tier, 112f, lit)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T("Streak", 14f, color = Color.White, alpha = .88f, weight = 700, modifier = Modifier.weight(1f), maxLines = 1, shadow = sh)
                            KIc("chev", 16f, Color.White.copy(alpha = .85f), sw = 2.6f)
                        }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            T("$shown", if (shown >= 1000) 50f else 64f, color = Color.White, weight = 800, lh = 66f, maxLines = 1, softWrap = false, shadow = sh)
                            T(if (lit) "hari" else "belum menyala", 17f, color = Color.White, alpha = .9f, weight = 600, lh = 22f, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 9.dp), shadow = sh)
                        }
                        T(Mh.status(info), 12.5f, color = Color.White, alpha = .93f, lh = 16f, maxLines = 2, overflow = TextOverflow.Ellipsis, shadow = sh)
                        if (next > 0) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = .26f))) {
                                    Box(Modifier.fillMaxHeight().fillMaxWidth((shown.toFloat() / next).coerceIn(.04f, 1f)).clip(CircleShape).background(Color.White))
                                }
                                T("${next - shown} hari lagi menuju api ${FireTheme.tierName(tier + 1)}", 11f, color = Color.White, alpha = .9f, maxLines = 1, overflow = TextOverflow.Ellipsis, shadow = sh)
                            }
                        } else T(if (lit) "Api emas \u2014 tingkat tertinggi" else "Dengarkan lagu 30 detik untuk menyalakan api", 11f, color = Color.White, alpha = .9f, maxLines = 1, overflow = TextOverflow.Ellipsis, shadow = sh)
                    }
                }
                TintWeek(fp.icon.let { mixC(it, bot, .35f) })
            }
        }
    }
}

/** Titik pekan di atas latar berwarna: putih = tercatat, redup = terlewat / belum. */
@Composable
private fun TintWeek(check: Color) {
    val w = Stats.week()
    val td = Stats.today().dayOfWeek.value - 1
    Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(21.dp)).background(Color.White.copy(alpha = .17f)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 7) {
            val st = w.getOrElse(i) { 4 }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(when (st) { 0, 1 -> Color.White; 3 -> Color.White.copy(alpha = .38f); 2 -> Color.White.copy(alpha = .22f); else -> Color.White.copy(alpha = .13f) }),
                    contentAlignment = Alignment.Center
                ) { if (st == 0 || st == 1) KIc("check", 12f, check, sw = 3.6f) }
                T(DAY_LET[i], 9.5f, color = Color.White, alpha = if (i == td) 1f else .65f, weight = if (i == td) 800 else 500, lh = 11f, maxLines = 1)
            }
        }
    }
}

/** Daftar teman: yang sedang memutar lagu & online di atas. */
@Composable
private fun PanelFriends(canUse: Boolean) {
    val pal = LocalPal.current
    val l = Friends.list
    val ordered = remember(l.toList()) { l.sortedWith(compareByDescending<FP> { it.show && it.playing && it.title.isNotEmpty() }.thenByDescending { it.online }) }
    Pane(Modifier.at(388, 577).sz(254, 143).pop(13).tap(scale = .97f) { Dm.page = "friends" }, 30f, pal.cw, 2f, pal.bd, clip = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                KIc("users", 16f, pal.pd, sw = 2.2f)
                T("Teman", 14.5f, weight = 700, modifier = Modifier.weight(1f).padding(start = 7.dp), maxLines = 1)
                if (canUse && l.isNotEmpty()) T("${l.count { it.online }}/${l.size} online", 11f, alpha = .65f, maxLines = 1)
                KIc("chev", 15f, pal.tx.copy(alpha = .5f), sw = 2.6f, modifier = Modifier.padding(start = 6.dp))
            }
            if (canUse && l.isNotEmpty()) {
                for (f in ordered.take(3)) {
                    Row(Modifier.fillMaxWidth().height(31.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.size(28.dp)) { FriendAvatar(f.photo, f.nick, 28.dp, if (f.show) (if (f.online) 1 else 0) else -1) }
                        Column(Modifier.weight(1f)) {
                            T(f.nick, 12.5f, weight = 600, lh = 14f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            T(if (f.show && f.playing && f.title.isNotEmpty()) "\u266a " + f.title else if (!f.show) "Status disembunyikan" else if (f.online) "Online" else "Offline", 10.5f, alpha = .68f, lh = 12f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                T(if (!canUse) "Masuk akun cloud untuk menambah & melihat daftar temanmu." else "Belum ada teman. Cari dan tambahkan temanmu!", 12f, alpha = .75f, lh = 16f, maxLines = 3)
                Spacer(Modifier.weight(1f))
                Box(Modifier.height(28.dp).clip(RoundedCornerShape(14.dp)).background(pal.p).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    T(if (canUse) "Cari teman" else "Buka Teman", 12f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
                }
            }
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
                    T("#1 saat ini", 11f, color = Color.White, alpha = .85f, weight = 600, maxLines = 1)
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
