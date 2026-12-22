package com.dreaming.music

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

/** Notifikasi pengingat streak: tiap hari pada jam pilihan, hanya bila hari ini belum mendengarkan musik. */
object Reminder {
    const val CH = "dm_streak"
    const val NID = 4401
    const val ACT = "com.dreaming.music.REMIND"

    fun nextAt(h: Int, m: Int, now: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= now + 1000) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    private fun pi(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, 4402, Intent(ctx, ReminderReceiver::class.java).setAction(ACT), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun cancel(ctx: Context) {
        try { (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi(ctx)) } catch (e: Throwable) { }
    }

    /** Pasang alarm berikutnya sesuai pengaturan akun yang sedang masuk (aman dipanggil berulang). */
    fun schedule(ctx: Context) {
        val p = Stats.peek(ctx)
        if (p == null) { cancel(ctx); return }
        scheduleAt(ctx, p.remOn, p.remH, p.remM)
    }

    /** Pasang (atau batalkan) alarm dengan nilai yang diberikan langsung (tanpa membaca berkas, jadi tidak balapan dengan penyimpanan). */
    fun scheduleAt(ctx: Context, on: Boolean, h: Int, m: Int) {
        try {
            if (!on) { cancel(ctx); return }
            val at = nextAt(h, m)
            // setAndAllowWhileIdle: tidak butuh izin alarm tepat; boleh terlambat beberapa menit saat Doze
            (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
            if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "pengingat dijadwalkan $at ($h:$m)")
        } catch (e: Throwable) { }
    }

    fun texts(p: Stats.Peek): Pair<String, String> = when {
        p.recoverable -> "\uD83D\uDD25 Streak bisa dipulihkan" to "Kemarin kamu bolong. Dengarkan musik dan pulihkan streak-mu sebelum hari ini berakhir."
        p.streak > 0 -> "\uD83D\uDD25 Streak ${p.streak} hari terancam putus" to "Kamu belum mendengarkan musik hari ini. Putar satu lagu agar streak-mu tetap menyala!"
        else -> "\uD83D\uDD25 Mulai streak-mu hari ini" to "Belum ada lagu yang kamu dengarkan hari ini. Putar satu lagu favoritmu di Dreaming Music."
    }

    /** Tampilkan notifikasi sekarang (dipakai receiver & uji). Mengembalikan true bila notifikasi dikirim. */
    fun fire(ctx: Context, force: Boolean = false): Boolean {
        val p = Stats.peek(ctx) ?: return false
        if (!force && (!p.remOn || p.todaySec >= StreakCore.QUALIFY_SEC)) return false
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Pengingat streak", NotificationManager.IMPORTANCE_DEFAULT).also { it.description = "Pengingat harian bila kamu belum mendengarkan musik" })
        val (title, text) = texts(p)
        val open = PendingIntent.getActivity(
            ctx, 4403, Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).putExtra("open", "streak").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
        nm.notify(NID, n)
        if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "pengingat tampil: $title")
        return true
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            when (intent.action) {
                Reminder.ACT -> { Reminder.fire(ctx); Reminder.schedule(ctx) }
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Reminder.schedule(ctx)
            }
        } catch (e: Throwable) { }
    }
}
