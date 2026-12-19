package com.dreaming.music

import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Pengaturan Dynamic Island / Notch (disimpan di SharedPreferences "isl_cfg"). */
object IslCfg {
    var on by mutableStateOf(false)
    var style by mutableIntStateOf(0)       // 0 ikuti app, 1 gelap, 2 terang, 3 hitam
    var shape by mutableIntStateOf(0)       // 0 island, 1 notch
    var sb by mutableStateOf(true)          // standby walau tidak ada lagu / dijeda
    var hid by mutableStateOf(false)        // disembunyikan sementara
    var hh by mutableStateOf(true)          // sisakan garis pegangan
    var gr by mutableStateOf(true)          // sapaan saat app dibuka
    var y by mutableIntStateOf(0)           // posisi dari atas (dp), hanya mode island

    private fun sp() = Dm.app.getSharedPreferences("isl_cfg", Context.MODE_PRIVATE)

    fun load() {
        val s = sp()
        on = s.getBoolean("on", false)
        style = s.getInt("style", 0).coerceIn(0, 3)
        shape = s.getInt("shape", 0).coerceIn(0, 1)
        sb = s.getBoolean("sb", true)
        hid = s.getBoolean("hid", false)
        hh = s.getBoolean("hh", true)
        gr = s.getBoolean("gr", true)
        y = s.getInt("y", 0).coerceIn(-20, 160)
    }

    fun save() {
        sp().edit().putBoolean("on", on).putInt("style", style).putInt("shape", shape).putBoolean("sb", sb)
            .putBoolean("hid", hid).putBoolean("hh", hh).putBoolean("gr", gr).putInt("y", y).apply()
    }
}

private class IslOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lr = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    private val vms = ViewModelStore()

    init {
        ssc.performAttach()
        ssc.performRestore(null as Bundle?)
        lr.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle get() = lr
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vms
    fun destroy() { try { lr.currentState = Lifecycle.State.DESTROYED } catch (e: Throwable) { }; vms.clear() }
}

object Island {
    var appVisible by mutableStateOf(false)
    var canDraw by mutableStateOf(false)
    var a11y by mutableStateOf(false)
    var greeting by mutableStateOf(false)
    var pendingLyrics = false
    var wantPerm = false
    var wantAx = false
    /** dipanggil UI island saat ada sentuhan di luar jendela island (ACTION_OUTSIDE) */
    var onOutside: (() -> Unit)? = null
    /** naik setiap ada perubahan izin (agar sheet pengaturan ikut menyegarkan tampilan) */
    var permVer by mutableIntStateOf(0)

    private var started = 0
    private var lastHidden = 0L
    private var inited = false
    private var view: ComposeView? = null
    private var hitView: View? = null      // mode a11y: jendela kecil penangkap sentuhan (jendela visual berukuran tetap & tidak bisa disentuh)
    private var owner: IslOwner? = null
    private var wm: WindowManager? = null
    private var attachedMode = 0
    private val h = Handler(Looper.getMainLooper())
    private var removeR: Runnable? = null

    fun curMode(): Int = if (a11y) 2 else if (canDraw) 1 else 0

    /** Apakah island harus terlihat sekarang. Dibaca juga oleh UI (state snapshot). */
    fun want(): Boolean {
        if (!IslCfg.on) return false
        if (curMode() == 0) return false
        if (greeting) return true
        if (appVisible) return false
        if (IslCfg.hid && !IslCfg.hh) return false
        return if (IslCfg.sb) true else (Player.cur >= 0 && Player.playing)
    }

    private fun keepWanted(): Boolean = IslCfg.on && IslCfg.sb && canDraw && !a11y

    fun init(app: Application) {
        if (inited) return
        inited = true
        Dm.init(app)
        IslCfg.load()
        refreshPerm()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { started++; if (started == 1) onFg() }
            override fun onActivityStopped(activity: android.app.Activity) {
                started--
                if (started <= 0) { started = 0; onBg() }
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        AppScope.launch { snapshotFlow { want() }.distinctUntilChanged().collect { apply(it) } }
        AppScope.launch { snapshotFlow { keepWanted() }.distinctUntilChanged().collect { syncService(it) } }
        AppScope.launch { snapshotFlow { curMode() }.distinctUntilChanged().collect { remount() } }
        AppScope.launch { snapshotFlow { Triple(IslCfg.y, IslCfg.shape, 0) }.distinctUntilChanged().collect { relayout() } }
    }

    private fun onFg() {
        val away = SystemClock.elapsedRealtime() - lastHidden
        if (IslCfg.on && IslCfg.gr && !IslCfg.hid && curMode() != 0 && (lastHidden == 0L || away > 30_000L)) greeting = true
        appVisible = true
    }

    private fun onBg() {
        lastHidden = SystemClock.elapsedRealtime()
        // jeda singkat: perubahan konfigurasi (rotasi) menghentikan & memulai activity lagi
        h.postDelayed({ if (started == 0) appVisible = false }, 350)
    }

    fun refreshPerm() {
        canDraw = try { Settings.canDrawOverlays(Dm.app) } catch (e: Throwable) { false }
        a11y = IslandA11y.inst != null
        permVer++
    }

    /** Dipanggil MainActivity.onResume: segarkan izin, tampilkan toast bila baru saja diberi izin, jalankan aksi tertunda. */
    fun onAppResume() {
        val c0 = canDraw; val a0 = a11y
        refreshPerm()
        if (wantAx && a11y && !a0) { wantAx = false; wantPerm = false; Ov.toast("Notch kini tampil di atas bar status ✓ Buka aplikasi lain untuk melihatnya") }
        else if (wantPerm && canDraw && !c0) { wantPerm = false; Ov.toast("Dynamic Island siap ✓ Buka aplikasi lain untuk melihatnya") }
        if (pendingLyrics) {
            pendingLyrics = false
            val t = Lib.tr(Player.cur)
            if (t != null) { openNowPlaying(); lyricsEditor(t, if (Lyr.kind(t) == "plain") "time" else "txt") }
        }
    }

    // ---------- jendela overlay ----------
    private fun apply(w: Boolean) {
        removeR?.let { h.removeCallbacks(it) }
        removeR = null
        if (w) ensureWindow()
        else if (view != null) {
            val r = Runnable { detach() }
            removeR = r
            h.postDelayed(r, 1300)
        }
    }

    private fun typeFor(mode: Int): Int =
        if (mode == 2) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        else if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun statusBarPx(): Int {
        val r = Dm.app.resources
        val id = r.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) r.getDimensionPixelSize(id) else (24 * r.displayMetrics.density).toInt()
    }

    /** Mode izin biasa: jendela berada DI BAWAH bar status (bar status menangkap sentuhan), jadi island digeser turun. */
    private fun topPx(): Int {
        val d = Dm.app.resources.displayMetrics.density
        if (IslCfg.shape == 1) return 0
        return ((6 + IslCfg.y) * d).toInt() + (if (curMode() == 1) statusBarPx() else 0)
    }

    /**
     * Saat ukuran jendela berubah, posisi kirinya ikut bergeser (gravity tengah) dan WindowManager memutar "animasi pindah jendela":
     * isi island tampak bergeser lalu kembali (bergetar). Flag privat NO_MOVE_ANIMATION mematikannya. false = hanya untuk uji pembanding.
     */
    var noMoveAnim = true
    private fun noMove(lp: WindowManager.LayoutParams) {
        if (!noMoveAnim) return
        try {
            val f = WindowManager.LayoutParams::class.java.getField("privateFlags")
            f.setInt(lp, f.getInt(lp) or 0x00000040)   // PRIVATE_FLAG_NO_MOVE_ANIMATION
        } catch (e: Throwable) { Log.w("DMISL", "privateFlags: $e") }
    }

    /** Ukuran jendela (dp). Ditentukan UI: jendela dibuat sepas mungkin supaya area transparan tidak menahan sentuhan. */
    var winW = 0f
    var winH = 0f
    fun setWin(w: Float, h: Float) {
        winW = w; winH = h
        val v = hitView ?: view ?: return
        try {
            val d = Dm.app.resources.displayMetrics.density
            val lp = v.layoutParams as WindowManager.LayoutParams
            lp.width = (w * d).toInt(); lp.height = (h * d).toInt()
            wm?.updateViewLayout(v, lp)
        } catch (e: Throwable) { }
    }

    /**
     * Mode aksesibilitas (jendela tepercaya) dan mode izin biasa di Android 11 ke bawah: jendela VISUAL dibuat selebar layar dengan tinggi tetap & tidak bisa disentuh, jadi frame-nya
     * tidak pernah berubah saat island membesar/mengecil (tidak ada animasi pindah jendela = tidak bergetar). Sentuhan ditangkap jendela
     * kecil (ukuran = area island) yang meneruskannya ke jendela visual. Mode izin biasa tetap satu jendela (jendela yang menutupi layar
     * dan tak bisa disentuh akan memblokir sentuhan ke aplikasi di bawahnya pada Android 12+). false = hanya untuk uji pembanding.
     */
    var splitWin = true
    /** Uji saja: paksa mode dua-jendela juga di mode izin biasa pada Android 12+ (di sana sentuhan ke aplikasi di bawah jadi terblokir). */
    var forceSplit = false
    private const val VIS_H_DP = 410

    /** Penangkap sentuhan: meneruskan MotionEvent ke jendela visual (dengan koreksi posisi), dan menyalurkan ACTION_OUTSIDE. */
    private class HitView(ctx: Context, val target: () -> View?) : View(ctx) {
        private val a = IntArray(2)
        private val b = IntArray(2)
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) { Island.onOutside?.invoke(); return true }
            val t = target() ?: return true
            getLocationOnScreen(a); t.getLocationOnScreen(b)
            val c = MotionEvent.obtain(ev)
            try {
                c.offsetLocation((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat())
                t.dispatchTouchEvent(c)
            } catch (e: Throwable) { Log.w("DMISL", "teruskan sentuhan: $e") }
            finally { c.recycle() }
            return true
        }
    }

    private fun ensureWindow() {
        val mode = curMode()
        if (mode == 0) return
        if (view != null && attachedMode == mode) return
        detach()
        val ctx: Context = if (mode == 2) (IslandA11y.inst ?: return) else Dm.app
        val man = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val o = IslOwner()
        val v = ComposeView(ctx)
        v.setViewTreeLifecycleOwner(o)
        v.setViewTreeSavedStateRegistryOwner(o)
        v.setViewTreeViewModelStoreOwner(o)
        v.setContent { IslandRoot() }
        // ketuk di luar kartu (di mana saja) -> kartu island mengecil lagi, seperti versi web; sentuhan tetap diteruskan ke aplikasi di belakang
        v.setOnTouchListener { _, ev -> if (ev.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE) { onOutside?.invoke(); true } else false }
        winW = 0f; winH = 0f
        val dn = ctx.resources.displayMetrics.density
        val split = splitWin && (mode == 2 || (mode == 1 && (Build.VERSION.SDK_INT < 31 || forceSplit)))
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        val touch = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val lp = if (split) WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, (VIS_H_DP * dn).toInt(), typeFor(mode),
            base or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT
        ) else WindowManager.LayoutParams(
            (240 * dn).toInt(), (90 * dn).toInt(), typeFor(mode), base or touch, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = topPx()
        lp.title = "DreamingIsland"
        noMove(lp)
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try {
            man.addView(v, lp)
            view = v; owner = o; wm = man; attachedMode = mode
        } catch (e: Throwable) {
            Log.w("DMISL", "addView gagal: " + e)
            o.destroy()
            return
        }
        if (split) {
            try {
                val hv = HitView(ctx) { view }
                val hl = WindowManager.LayoutParams(
                    (240 * dn).toInt(), (90 * dn).toInt(), typeFor(mode), base or touch, PixelFormat.TRANSLUCENT
                )
                hl.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                hl.y = topPx()
                hl.title = "DreamingIslandHit"
                noMove(hl)
                if (Build.VERSION.SDK_INT >= 28) hl.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                man.addView(hv, hl)
                hitView = hv
            } catch (e: Throwable) {
                // gagal membuat penangkap sentuhan: kembali ke satu jendela yang bisa disentuh
                Log.w("DMISL", "addView hit gagal: " + e)
                try {
                    val vl = v.layoutParams as WindowManager.LayoutParams
                    vl.flags = (vl.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()) or touch
                    vl.width = (240 * dn).toInt(); vl.height = (90 * dn).toInt()
                    man.updateViewLayout(v, vl)
                } catch (e2: Throwable) { Log.w("DMISL", "pemulihan gagal: " + e2) }
            }
        }
    }

    private fun detach() {
        val v = view
        val hv = hitView
        if (hv != null) try { wm?.removeViewImmediate(hv) } catch (e: Throwable) { }
        if (v != null) try { wm?.removeViewImmediate(v) } catch (e: Throwable) { }
        owner?.destroy()
        view = null; hitView = null; owner = null; attachedMode = 0; winW = 0f; winH = 0f
    }

    private fun remount() {
        if (view != null && attachedMode != curMode()) {
            detach()
            if (want()) ensureWindow()
        }
    }

    private fun relayout() {
        for (v in listOfNotNull(view, hitView)) {
            try {
                val lp = v.layoutParams as WindowManager.LayoutParams
                lp.y = topPx()
                wm?.updateViewLayout(v, lp)
            } catch (e: Throwable) { }
        }
    }

    /** Layanan foreground: tidak boleh di-stop sebelum sempat memanggil startForeground() (kalau tidak, aplikasi crash). */
    @Volatile var keepFlag = false
    @Volatile var svcUp = false

    private fun syncService(on: Boolean) {
        val ctx = Dm.app
        keepFlag = on
        try {
            val i = Intent(ctx, IslandKeepService::class.java)
            if (on) ContextCompat.startForegroundService(ctx, i)
            else if (svcUp) ctx.stopService(i)   // belum jalan: layanan akan berhenti sendiri setelah startForeground()
        } catch (e: Throwable) { Log.w("DMISL", "service: " + e) }
    }

    // ---------- aksi dari island ----------
    fun openApp() {
        val ctx = Dm.app
        try {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (e: Throwable) { Log.w("DMISL", "openApp: " + e) }
    }

    fun openLyrics() { pendingLyrics = true; openApp() }

    fun endGreet() { greeting = false }

    fun hide(v: Boolean) { IslCfg.hid = v; IslCfg.save() }

    fun requestPermission() {
        wantPerm = true
        val ctx = Dm.app
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) {
            try { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Throwable) { }
        }
    }

    fun openA11y() {
        wantAx = true
        try { Dm.app.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Throwable) { }
    }

    fun openAppInfo() {
        wantAx = true
        val ctx = Dm.app
        try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Throwable) { }
    }

    /** Tombol "Coba sapaan". */
    fun greetTest() {
        if (curMode() == 0) { Ov.toast("Beri izin dulu ya ♡"); requestPermission(); return }
        if (!IslCfg.on) { Ov.toast("Nyalakan Dynamic Island dulu ya"); return }
        if (IslCfg.hid) { Ov.toast("Matikan \"Sembunyikan sementara\" dulu ya"); return }
        greeting = true
    }
}

/** Layanan Aksesibilitas: hanya dipakai untuk menggambar notch/island DI ATAS bar status. Tidak membaca layar. */
class IslandA11y : AccessibilityService() {
    companion object { @Volatile var inst: IslandA11y? = null }

    override fun onServiceConnected() {
        super.onServiceConnected()
        inst = this
        try { Island.init(application) } catch (e: Throwable) { Log.w("DMISL", "init: " + e) }
        Island.refreshPerm()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        inst = null
        try { Island.refreshPerm() } catch (e: Throwable) { }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        inst = null
        super.onDestroy()
    }
}

/** Menjaga proses tetap hidup agar island standby tetap tampil (mode izin "tampil di atas aplikasi lain"). */
class IslandKeepService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("island", "Dynamic Island", NotificationManager.IMPORTANCE_MIN))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, "island")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Dynamic Island aktif")
            .setContentText("Ketuk untuk membuka Dreaming Music")
            .setOngoing(true).setSilent(true).setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(7001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7001, n)
            Island.svcUp = true
        } catch (e: Throwable) { stopSelf(); return START_NOT_STICKY }
        if (!Island.keepFlag) {   // sudah tidak diperlukan saat layanan baru sempat mulai
            Island.svcUp = false
            try { stopForeground(true) } catch (e: Throwable) { }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() { Island.svcUp = false; super.onDestroy() }
}
