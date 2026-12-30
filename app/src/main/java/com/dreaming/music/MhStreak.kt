package com.dreaming.music

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ============ tab Streak ============

private val NAMES = listOf("Jingga", "Merah", "Biru", "Ungu", "Emas")
private val NEED = listOf(1, 30, 100, 200, 300)
private val DAYS = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")

@Composable
private fun MhBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val pal = LocalPal.current
    Column(modifier.fillMaxWidth().panel(20f, pal.ch, borderW = if (Dm.glass) 1f else 0f, noShadow = true, clip = true).padding(14.dp), content = content)
}

/** Sakelar bulat (aktif = warna utama). */
@Composable
fun MhSwitch(on: Boolean, onColor: Color? = null, onChange: (Boolean) -> Unit) {
    val pal = LocalPal.current
    val x by animateDpAsState(if (on) 22.dp else 2.dp, tween(160), label = "mhsw")
    Box(
        Modifier.size(50.dp, 30.dp).plainClick { onChange(!on) }.clip(RoundedCornerShape(15.dp)).background(if (on) (onColor ?: pal.p) else pal.tx.copy(alpha = .22f))
    ) {
        Box(Modifier.offset(x, 3.dp).size(24.dp).clip(CircleShape).background(Color.White))
    }
}

/** Minta izin notifikasi; bila sudah pernah ditolak, buka pengaturan notifikasi aplikasi. */
fun askNotifPerm() {
    if (Dev.hasNotif()) return
    val asked = Dm.str("notif_asked", "") == "1"
    if (!asked) { Dm.putStr("notif_asked", "1"); Dev.askNotif(); return }
    try {
        val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, Dm.app.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        Dm.app.startActivity(i)
    } catch (e: Throwable) { Dev.askNotif() }
}

@Composable
fun StreakPage() {
    val pal = LocalPal.current
    val info = Stats.info()
    val streak = Mh.shown(info)
    val tier = StreakCore.tier(streak)
    val lit = streak > 0
    val fp = if (lit) FireTheme.of(tier) else FireTheme.off
    LaunchedEffect(Unit) {
        // pertama kali membuka tab Streak: minta izin notifikasi untuk pengingat
        if (Stats.remOn && !Dev.hasNotif() && Dm.str("notif_asked", "") != "1") { delay(600); askNotifPerm() }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(220.dp)) { FireView(tier, Modifier.fillMaxWidth().fillMaxHeight(), lit) }
        T(streak.toString(), 72f, color = fp.icon, weight = 800, lh = 76f, align = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth())
        T(if (lit) "hari berturut-turut" else "belum ada streak", 17f, weight = 700, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        if (lit) Box(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(fp.icon.copy(alpha = .18f)).padding(horizontal = 12.dp, vertical = 4.dp)) {
            T("Api " + FireTheme.tierName(tier), 12.5f, color = fp.icon, weight = 700, maxLines = 1, softWrap = false)
        }
        if (!info.recoverable) T(Mh.status(info), 13.5f, alpha = .82f, lh = 20f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 10.dp, end = 10.dp))
        Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (info.recoverable) RecoverCard(info)
            TodayBar(info)
            if (info.lostStreak > 0 && !info.recoverable) LostCard(info)
            MhBox { WeekStrip(tier) }
            MhBox { Legend(streak, tier) }
            MhBox { NextTier(streak) }
            StatsRow()
            ReminderCard()
            CloudCard()
        }
        KnBodyNote("Aturan streak: dengarkan musik minimal 30 detik dalam sehari agar hari itu tercatat. Terlewat 1 hari: streak tidak hilang dan bisa dipulihkan. Terlewat 2 hari berturut-turut: streak kembali ke 0. Warna api: merah mulai 30 hari, biru 100, ungu 200, emas 300 hari atau lebih.")
    }
}

@Composable
private fun TodayBar(info: StreakCore.Info) {
    val pal = LocalPal.current
    val sec = Stats.todaySec()
    val q = StreakCore.QUALIFY_SEC
    if (info.doneToday) {
        T("Total hari ini: " + Stats.fmtDur(sec.toLong()), 12.5f, alpha = .7f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T("Hari ini: $sec dtk dari $q dtk", 12.5f, alpha = .75f)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(pal.tx.copy(alpha = .14f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((sec.toFloat() / q).coerceIn(0f, 1f)).clip(RoundedCornerShape(3.dp)).background(pal.p))
        }
    }
}

@Composable
private fun RecoverCard(info: StreakCore.Info) {
    val bg = Color(0xFFFFB300).copy(alpha = .2f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).border(1.5.dp, Color(0xFFFFB300).copy(alpha = .7f), RoundedCornerShape(20.dp)).padding(14.dp)) {
        T("Streak ${info.prev} hari bisa dipulihkan", 16f, weight = 800)
        T("Kemarin terlewat. Pulihkan hari ini agar streak lanjut jadi ${info.ifRecovered} hari. Kesempatan ini hanya berlaku hari ini.", 12.5f, alpha = .85f, lh = 17.5f, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
        KnBtn("Pulihkan streak", {
            val n = Stats.recover()
            if (n >= 0) Ov.toast("Streak dipulihkan! \uD83D\uDD25 $n hari") else Ov.toast("Streak sudah tidak bisa dipulihkan")
        }, icon = "flame", fs = 15f)
    }
}

@Composable
private fun LostCard(info: StreakCore.Info) {
    MhBox {
        T("Streak ${info.lostStreak} hari hilang", 15f, weight = 800)
        T("Kamu melewatkan 2 hari berturut-turut, jadi streak kembali dari 0. Mulai lagi hari ini, api-mu bisa menyala lagi!", 13f, alpha = .8f, lh = 18.5f, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun WeekStrip(tier: Int) {
    val pal = LocalPal.current
    val wk = Stats.week()
    val todayIdx = Stats.today().dayOfWeek.value - 1
    val col = FireTheme.of(tier).icon
    T("Pekan ini", 13f, weight = 700, alpha = .8f, modifier = Modifier.padding(bottom = 10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0 until 7) {
            val st = wk.getOrElse(i) { 4 }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val ring = if (st == 3) Modifier.border(2.dp, pal.p, CircleShape) else if (st == 1) Modifier.border(2.dp, col, CircleShape) else Modifier
                Box(
                    Modifier.size(36.dp).then(ring).clip(CircleShape).background(if (st == 0) col.copy(alpha = .22f) else if (st == 4) pal.tx.copy(alpha = .06f) else pal.tx.copy(alpha = .1f)),
                    contentAlignment = Alignment.Center
                ) {
                    when (st) {
                        0, 1 -> KIc("flame", 19f, col, fill = true, sw = 1.6f)
                        2 -> KIc("x", 14f, pal.tx.copy(alpha = .4f), sw = 2.4f)
                        3 -> KIc("flame", 17f, pal.p.copy(alpha = .6f), sw = 1.8f)
                        else -> {}
                    }
                }
                T(DAYS[i], 11f, weight = if (i == todayIdx) 800 else 500, alpha = if (i == todayIdx) 1f else .65f, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun Legend(streak: Int, tier: Int) {
    val pal = LocalPal.current
    T("Tingkat api", 13f, weight = 700, alpha = .8f, modifier = Modifier.padding(bottom = 10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (t in 0..4) {
            val reached = streak >= NEED[t]
            val cur = streak > 0 && t == tier
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(FireTheme.of(t).icon.copy(alpha = if (reached) .2f else .08f))
                        .then(if (cur) Modifier.border(2.dp, FireTheme.of(t).icon, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.offset(y = 0.dp)) { FlameIcon(t, 26f, true) } }
                T(NAMES[t], 12f, weight = 700, alpha = if (reached) 1f else .45f, maxLines = 1, softWrap = false)
                T(if (t == 0) "mulai" else if (t == 4) "300+ hari" else NEED[t].toString() + " hari", 10.5f, alpha = if (reached) .75f else .4f, maxLines = 1, softWrap = false, color = pal.tx)
            }
        }
    }
}

@Composable
private fun NextTier(streak: Int) {
    val pal = LocalPal.current
    val nx = StreakCore.nextTier(streak)
    if (nx == 0) {
        T("Tingkat tertinggi: api emas \u2728 Terus jaga nyalanya!", 13.5f, weight = 700, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        return
    }
    val t = StreakCore.tier(streak)
    val start = if (streak < 30) 0 else NEED[t]
    val frac = ((streak - start).toFloat() / (nx - start)).coerceIn(0f, 1f)
    val nc = FireTheme.of(if (streak < 30) 1 else t + 1).icon
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T("Menuju api " + FireTheme.tierName(if (streak < 30) 1 else t + 1), 13.5f, weight = 700, modifier = Modifier.weight(1f))
        T("$streak / $nx hari", 12.5f, alpha = .75f, maxLines = 1, softWrap = false)
    }
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(pal.tx.copy(alpha = .14f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(4.dp)).background(nc))
    }
}

@Composable
private fun StatsRow() {
    val pal = LocalPal.current
    val info = Stats.info()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((v, lab) in listOf(info.best.toString() to "Terpanjang", Stats.daysListened().toString() to "Total hari", Stats.fmtDurShort(Stats.totalSec) to "Total dengar")) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(pal.ch).padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                T(v, 20f, weight = 800, maxLines = 1, softWrap = false)
                T(lab, 11f, alpha = .7f, align = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun ReminderCard() {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    var perm by remember { mutableStateOf(Dev.hasNotif()) }
    LaunchedEffect(Unit) { while (true) { perm = Dev.hasNotif(); delay(700) } }
    val sub = Stats.ver
    val on = Stats.remOn
    MhBox {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KIc("bell", 22f, pal.pd)
            Column(Modifier.weight(1f)) {
                T("Pengingat harian", 15f, weight = 700)
                T("Notifikasi bila hari itu kamu belum mendengarkan musik", 12f, alpha = .7f, lh = 16.5f, modifier = Modifier.padding(top = 1.dp))
            }
            MhSwitch(on) { v -> Stats.setReminder(v, Stats.remH, Stats.remM); if (v) askNotifPerm() }
        }
        if (on) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T("Jam pengingat", 13.5f, modifier = Modifier.weight(1f))
                Box(
                    Modifier.tap {
                        try { android.app.TimePickerDialog(ctx, { _, h, m -> Stats.setReminder(true, h, m) }, Stats.remH, Stats.remM, true).show() } catch (e: Throwable) { }
                    }.clip(RoundedCornerShape(14.dp)).background(pal.p.copy(alpha = .22f)).padding(horizontal = 14.dp, vertical = 6.dp)
                ) { T(String.format("%02d:%02d", Stats.remH, Stats.remM), 15f, weight = 800, color = pal.pd, feat = "tnum", maxLines = 1, softWrap = false) }
            }
            if (!perm) {
                T("Izin notifikasi belum diberikan, pengingat tidak akan muncul.", 12f, color = Color(0xFFE08A00), lh = 17f, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                KnBtn("Izinkan notifikasi", { askNotifPerm() }, icon = "bell", fs = 14f)
            }
        }
    }
}

@Composable
private fun CloudCard() {
    val pal = LocalPal.current
    val signed = Cloud.signedIn
    val busy = Cloud.syncing
    MhBox {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KIc("cloud", 22f, pal.pd)
            Column(Modifier.weight(1f)) {
                T(if (signed) "Progress tersimpan di cloud" else "Progress tersimpan di perangkat ini", 15f, weight = 700)
                val sub = if (signed) "Akun " + Acct.display() + (if (Cloud.status.isNotEmpty()) " \u00b7 " + Cloud.status else "")
                else if (Cloud.enabled) "Sambungkan akun ke cloud agar streak dan rekapmu aman selamanya, juga di HP lain."
                else "Penyimpanan cloud belum aktif di versi ini."
                T(sub, 12f, alpha = .7f, lh = 16.5f, modifier = Modifier.padding(top = 1.dp))
            }
        }
        if (signed) Box(Modifier.padding(top = 10.dp)) {
            KnBtn(if (busy) "Menyinkronkan\u2026" else "Sinkronkan sekarang", { if (!busy) AppScope.launch { Cloud.syncNow() } }, ghost = true, icon = "refresh", fs = 14f)
        } else if (Cloud.enabled && Dm.sess.isNotEmpty() && !Acct.isGoogle()) Box(Modifier.padding(top = 10.dp)) {
            KnBtn("Sambungkan ke cloud", { connectCloudSheet() }, icon = "cloud", fs = 14f)
        }
    }
}
