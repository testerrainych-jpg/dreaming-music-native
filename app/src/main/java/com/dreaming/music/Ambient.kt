package com.dreaming.music

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// =====================================================================================================
//  Mode ambient + Layar malam: layar penuh yang menggantikan layar kunci (tampil di atas keyguard)
// =====================================================================================================

/** Pengaturan mode ambient / layar malam (tersimpan). */
object AmbCfg {
    var lock by mutableStateOf(true)          // gantikan layar kunci: tetap tampil di atas layar kunci saat layar dinyalakan lagi
    var keepOn by mutableStateOf(true)        // layar tidak mati sendiri saat mode ambient / layar malam tampil
    var rotLock by mutableStateOf(false)      // kunci rotasi
    var mode by mutableIntStateOf(0)          // terakhir dipakai: 0 ambient, 1 layar malam
    var dim by mutableIntStateOf(8)           // kecerahan layar malam (%)
    var fade by mutableIntStateOf(0)          // cara berhenti timer tidur: 0 meredup, 1 langsung
    var offAfterSleep by mutableStateOf(true) // setelah timer tidur selesai, biarkan layar mati sendiri

    private fun sp() = Dm.app.getSharedPreferences("amb_cfg", Context.MODE_PRIVATE)

    fun load() {
        val s = sp()
        lock = s.getBoolean("lock", true)
        keepOn = s.getBoolean("keepOn", true)
        rotLock = s.getBoolean("rotLock", false)
        mode = s.getInt("mode", 0).coerceIn(0, 1)
        dim = s.getInt("dim", 8).coerceIn(1, 60)
        fade = s.getInt("fade", 0).coerceIn(0, 1)
        offAfterSleep = s.getBoolean("offAfterSleep", true)
    }

    fun save() {
        sp().edit().putBoolean("lock", lock).putBoolean("keepOn", keepOn).putBoolean("rotLock", rotLock)
            .putInt("mode", mode).putInt("dim", dim).putInt("fade", fade).putBoolean("offAfterSleep", offAfterSleep).apply()
    }
}

/** Keadaan sesaat layar ambient. */
object Amb {
    var mode by mutableIntStateOf(0)
    var ctl by mutableStateOf(true)
    var ctlSeq by mutableIntStateOf(0)
    var screenOff by mutableStateOf(false)
    var clockMs by mutableLongStateOf(System.currentTimeMillis())
    var open = false
    /** hanya pengujian otomatis: paksa orientasi (ActivityInfo.SCREEN_ORIENTATION_*) / buka pil layar malam */
    var dbgOrient = -1
    var dbgOpen = false

    fun refresh() {
        try { java.util.TimeZone.setDefault(null) } catch (e: Throwable) { }
        clockMs = System.currentTimeMillis()
    }

    fun showCtl() { ctl = true; ctlSeq++ }

    /** Buka layar ambient (mode 0) atau layar malam (mode 1). */
    fun launch(mode: Int) {
        AmbCfg.mode = mode; AmbCfg.save()
        KnSh.close(); Ov.close()
        val c = Dm.app
        val i = Intent(c, AmbientActivity::class.java).putExtra("mode", mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(i) } catch (e: Throwable) { Ov.toast("Tidak bisa membuka layar ini") }
    }
}

class AmbientActivity : ComponentActivity() {
    private var rcv: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Dm.init(application)
        AmbCfg.load()
        Player.init(application)
        if (Dm.sess.isNotEmpty() && !sessionStarted) { onSessionStart(); ambStarted = true }
        Amb.mode = intent?.getIntExtra("mode", AmbCfg.mode)?.coerceIn(0, 1) ?: AmbCfg.mode
        Amb.screenOff = false
        Amb.open = true
        Amb.ctl = true; Amb.ctlSeq++
        applyLock()
        applyOrient()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
        applyBars()
        setContent { AmbientRoot(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Amb.mode = intent.getIntExtra("mode", AmbCfg.mode).coerceIn(0, 1)
        Amb.screenOff = false
        Amb.showCtl()
    }

    override fun onStart() {
        super.onStart()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { Amb.refresh() } }
        rcv = r
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_EXPORTED) else registerReceiver(r, f)
        Amb.refresh()
    }

    override fun onStop() {
        super.onStop()
        try { rcv?.let { unregisterReceiver(it) } } catch (e: Throwable) { }
        rcv = null
    }

    override fun onResume() {
        super.onResume()
        Amb.refresh()
        applyBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) { applyBars(); Amb.refresh() }
    }

    override fun onDestroy() {
        Amb.open = false
        KnSh.close()
        super.onDestroy()
    }

    /** Tetap tampil di atas layar kunci (menggantikan layar kunci) bila diaktifkan. */
    fun applyLock() {
        val on = AmbCfg.lock
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(on)
        else if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    fun applyOrient() {
        if (BuildConfig.DEBUG_NAV && Amb.dbgOrient >= 0) { requestedOrientation = Amb.dbgOrient; return }
        requestedOrientation = if (AmbCfg.rotLock) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    }

    fun applyKeep(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** v < 0 = kecerahan bawaan sistem. */
    fun applyBrightness(v: Float) {
        val lp = window.attributes
        lp.screenBrightness = if (v < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else v.coerceIn(0.01f, 1f)
        window.attributes = lp
    }

    private fun applyBars() {
        try {
            val c = WindowCompat.getInsetsController(window, window.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } catch (e: Throwable) { }
    }
}

// ---------- tanggal & jam ----------
private val HARI = arrayOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
private val BULAN = arrayOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")

private class AmbClk(val hh: String, val mm: String, val date: String, val min: Int) {
    val hhmm: String get() = "$hh:$mm"
}

@Composable
private fun rememberAmbClk(): AmbClk {
    LaunchedEffect(Unit) {
        while (true) {
            Amb.refresh()
            delay(60000L - System.currentTimeMillis() % 60000L + 30L)
        }
    }
    val ms = Amb.clockMs
    return remember(ms / 60000L) {
        val c = java.util.Calendar.getInstance()
        c.timeInMillis = ms
        fun two(n: Int) = if (n < 10) "0$n" else "$n"
        AmbClk(two(c.get(java.util.Calendar.HOUR_OF_DAY)), two(c.get(java.util.Calendar.MINUTE)),
            HARI[c.get(java.util.Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(java.util.Calendar.DAY_OF_MONTH) + " " + BULAN[c.get(java.util.Calendar.MONTH)],
            c.get(java.util.Calendar.MINUTE))
    }
}

// ---------- warna dari cover ----------
private class AmbArt(val key: String, val bg: ImageBitmap, val hue: Float, val sat: Float)

private object AmbArtCache {
    private val m = java.util.LinkedHashMap<String, AmbArt?>()
    @Synchronized
    fun get(k: String, mk: () -> AmbArt?): AmbArt? {
        if (m.containsKey(k)) return m[k]
        val v = mk()
        if (m.size > 20) m.clear()
        m[k] = v
        return v
    }
}

private fun ambAdj(r: Float, g: Float, b: Float): Int {
    val hsl = FloatArray(3)
    ColorUtils.RGBToHSL(r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255), hsl)
    hsl[1] = (hsl[1] * 1.2f + .06f).coerceIn(.38f, .82f)
    hsl[2] = hsl[2].coerceIn(.30f, .50f)
    return ColorUtils.HSLToColor(hsl)
}

/** Cover -> kisi warna 3x3 -> bitmap gradien halus (interpolasi smoothstep). Juga mengembalikan hue/saturasi rata-rata. */
private fun buildAmbArt(key: String, img: ImageBitmap): AmbArt? = try {
    var b = img.asAndroidBitmap()
    if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
    var cur = b
    while (cur.width > 96 && cur.height > 96) cur = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
    val S = 48
    val sm = Bitmap.createScaledBitmap(cur, S, S, true)
    val px = IntArray(S * S)
    sm.getPixels(px, 0, S, 0, 0, S, S)
    val GW = 3; val GH = 3
    val acc = Array(GW * GH) { FloatArray(3) }
    val cnt = IntArray(GW * GH)
    var tr = 0f; var tg = 0f; var tb = 0f
    for (y in 0 until S) for (x in 0 until S) {
        val c = px[y * S + x]
        val i = (y * GH / S) * GW + (x * GW / S)
        val r = ((c shr 16) and 255).toFloat(); val g = ((c shr 8) and 255).toFloat(); val bl = (c and 255).toFloat()
        acc[i][0] += r; acc[i][1] += g; acc[i][2] += bl; cnt[i]++
        tr += r; tg += g; tb += bl
    }
    val cells = IntArray(GW * GH) { i -> val n = maxOf(1, cnt[i]); ambAdj(acc[i][0] / n, acc[i][1] / n, acc[i][2] / n) }
    val tot = (S * S).toFloat()
    val hs = FloatArray(3)
    ColorUtils.RGBToHSL((tr / tot).toInt().coerceIn(0, 255), (tg / tot).toInt().coerceIn(0, 255), (tb / tot).toInt().coerceIn(0, 255), hs)
    val W = 48; val H = 48
    val out = IntArray(W * H)
    fun ch(c: Int, sh: Int) = (c shr sh) and 255
    for (y in 0 until H) {
        val v = y.toFloat() / (H - 1) * (GH - 1)
        val iy = minOf(Math.floor(v.toDouble()).toInt(), GH - 2)
        var fy = v - iy; fy = fy * fy * (3 - 2 * fy)
        for (x in 0 until W) {
            val u = x.toFloat() / (W - 1) * (GW - 1)
            val ix = minOf(Math.floor(u.toDouble()).toInt(), GW - 2)
            var fx = u - ix; fx = fx * fx * (3 - 2 * fx)
            val c00 = cells[iy * GW + ix]; val c10 = cells[iy * GW + ix + 1]
            val c01 = cells[(iy + 1) * GW + ix]; val c11 = cells[(iy + 1) * GW + ix + 1]
            var res = 0xFF shl 24
            for (sh in intArrayOf(16, 8, 0)) {
                val a = ch(c00, sh) + (ch(c10, sh) - ch(c00, sh)) * fx
                val bb = ch(c01, sh) + (ch(c11, sh) - ch(c01, sh)) * fx
                val vv = (a + (bb - a) * fy).toInt().coerceIn(0, 255)
                res = res or (vv shl sh)
            }
            out[y * W + x] = res
        }
    }
    val bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    bm.setPixels(out, 0, W, 0, 0, W, H)
    AmbArt(key, bm.asImageBitmap(), hs[0], hs[1])
} catch (e: Throwable) { null }

// ---------- akar ----------
@Composable
private fun AmbientRoot(act: AmbientActivity) {
    val d0 = LocalDensity.current
    val dens = remember(d0.density) { Density(d0.density, 1f) }
    val pal = remember(Dm.hue, Dm.dark) { Pal(Dm.hue.toFloat(), Dm.dark) }
    CompositionLocalProvider(LocalPal provides pal, LocalDensity provides dens, LocalFnt provides IslFnt) {
        val t = Lib.tr(Player.cur)
        val d = Covers.desc(t)
        val big = rememberCover(d, 640)
        val art by produceState<AmbArt?>(null, d, big) {
            val key = d.ifEmpty { "default" } + (if (big == null) "-" else "+")
            value = withContext(Dispatchers.Default) { AmbArtCache.get(key) { buildAmbArt(key, big ?: defaultCoverImage(64)) } }
        }
        val night = Amb.mode == 1
        LaunchedEffect(t?.id) { if (t != null) Lyr.track(t) }
        // kecerahan: layar malam diredupkan, ambient mengikuti sistem
        LaunchedEffect(night, AmbCfg.dim) { act.applyBrightness(if (night) AmbCfg.dim / 100f else -1f) }
        // layar tetap menyala (kecuali setelah timer tidur selesai)
        val seen = remember { Player.sleepFired }
        LaunchedEffect(Player.sleepFired) { if (Player.sleepFired != seen && AmbCfg.offAfterSleep) Amb.screenOff = true }
        LaunchedEffect(Player.playing) { if (Player.playing) Amb.screenOff = false }
        LaunchedEffect(AmbCfg.keepOn, Amb.screenOff) { act.applyKeep(AmbCfg.keepOn && !Amb.screenOff) }
        LaunchedEffect(AmbCfg.lock) { act.applyLock() }
        // kontrol layar malam hilang sendiri
        LaunchedEffect(Amb.ctlSeq) { delay(4500); Amb.ctl = false }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val clk = rememberAmbClk()
            if (night) {
                NightBg(art)
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { NightScreen(act, t, big, art, clk) }
            } else {
                AmbBg(art)
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { AmbientScreen(act, t, big, clk) }
            }
            KnSheetHost()
            ToastHost()
        }
    }
}

// ---------- latar ----------
@Composable
private fun AmbBg(art: AmbArt?) {
    val pal = LocalPal.current
    Crossfade(targetState = art, animationSpec = tween(800), label = "ambbg") { a ->
        if (a == null) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(hsl(pal.h, 55f, 36f), hsl(pal.h + 40f, 60f, 28f)))))
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(a.bg, IntOffset.Zero, IntSize(a.bg.width, a.bg.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High)
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = .16f)))
            }
        }
    }
}

@Composable
private fun NightBg(art: AmbArt?) {
    val h = art?.hue ?: Dm.hue.toFloat()
    val s = ((art?.sat ?: .4f) * 100f).coerceIn(22f, 52f)
    val c1 by animateColorAsState(hsl(h, s, 6f), tween(900), label = "nc1")
    val c2 by animateColorAsState(hsl(h, s + 6f, 14f), tween(900), label = "nc2")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c1, c2))))
}

// ---------- komponen kecil ----------
@Composable
private fun AmbBtn(
    icon: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Float = 44f, ic: Float = 20f, bg: Float = .18f,
    tint: Color = Color.White, sw: Float = 2.2f, fill: Boolean = false
) {
    Box(
        modifier.size(size.dp).tap(onClick = onClick).clip(CircleShape).background(Color.White.copy(alpha = bg)),
        contentAlignment = Alignment.Center
    ) { KIc(icon, ic, tint, sw = sw, fill = fill) }
}

/** Bilah geser tipis + waktu (tanpa gagang), ketuk / seret untuk melompat. */
@Composable
private fun AmbSeek(tint: Color = Color.White, modifier: Modifier = Modifier) {
    val dur = Player.dur
    var drag by remember { mutableStateOf<Float?>(null) }
    var wPx by remember { mutableStateOf(1f) }
    val frac = if (dur > 0) (Player.pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val shown = drag ?: frac
    val p = if (drag != null) (drag!! * dur).toLong() else Player.pos
    fun at(x: Float) = (x / wPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(24.dp).onSizeChanged { wPx = it.width.toFloat() }
                .pointerInput(Unit) { detectTapGestures(onTap = { val d = Player.dur; if (d > 0) Player.seekMs((at(it.x) * d).toLong()) }) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = at(it.x) },
                        onDragEnd = { val dd = drag; val d = Player.dur; if (dd != null && d > 0) Player.seekMs((dd * d).toLong()); drag = null },
                        onDragCancel = { drag = null },
                        onHorizontalDrag = { ch, _ -> ch.consume(); drag = at(ch.position.x) })
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val bh by animateDpAsState(if (drag != null) 8.dp else 5.dp, tween(150), label = "bh")
            Box(Modifier.fillMaxWidth().height(bh).clip(RoundedCornerShape(4.dp)).background(tint.copy(alpha = .28f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(tint))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            T(fm(p), 12f, color = tint, alpha = .75f, weight = 600)
            T("-" + fm(maxOf(0L, dur - p)), 12f, color = tint, alpha = .75f, weight = 600)
        }
    }
}

@Composable
private fun AmbCtl(t: Track?, big: Float, small: Float, modifier: Modifier = Modifier, dark: Color = Color(0xFF111111)) {
    val busy = t != null && Player.busy == t.id
    val pl = Player.playing && !busy
    Row(modifier, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        AmbBtn("prev", { Player.pv() }, size = small, ic = small * .48f, bg = 0f)
        Box(
            Modifier.size(big.dp).tap { if (!busy) Player.tg() }.clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center
        ) { if (busy) KnSpin(big * .4f, dark) else KIc(if (pl) "pause" else "play", big * .42f, dark) }
        AmbBtn("next", { Player.nx() }, size = small, ic = small * .48f, bg = 0f)
    }
}

/** Baris lirik sekarang (berwaktu); null = tidak ada lirik berwaktu; "" = jeda instrumental. */
@Composable
private fun ambLyric(t: Track?): String? {
    if (t == null) return null
    val L = Lyr.get(t)
    val timed = remember(L) { L.filter { it.t >= 0 }.sortedBy { it.t } }
    if (timed.isEmpty()) return null
    val p = Player.pos + Lyr.off(t)
    val i = timed.indexOfLast { it.t <= p }
    return if (i >= 0) timed[i].s else ""
}

@Composable
private fun AmbArtBox(big: ImageBitmap?, dim: Dp, radius: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(dim).clip(RoundedCornerShape(radius)).background(Color.White.copy(alpha = .12f))) {
        Canvas(Modifier.fillMaxSize()) { if (big != null) drawCover(big, 0f, 0f, size.width, size.height) else drawDefaultCover() }
    }
}

@Composable
private fun AmbPill(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(34.dp).tap(scale = .96f, onClick = onClick).clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = .16f)).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
    ) {
        KIc("phone", 14f, Color.White, sw = 2.2f)
        T("Speaker ponsel", 13f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
    }
}

/** Titik "•••" / lirik sebagai pengisi baris lirik. */
@Composable
private fun AmbLyricLine(t: Track?, size: Float, maxLines: Int, modifier: Modifier = Modifier) {
    val ly = ambLyric(t)
    if (ly.isNullOrEmpty()) T("•••", size, color = Color.White, alpha = .5f, weight = 700, modifier = modifier, maxLines = 1)
    else T(ly, size, color = Color.White, alpha = .95f, weight = 700, maxLines = maxLines, overflow = TextOverflow.Ellipsis, lh = size * 1.3f, modifier = modifier)
}

// ---------- layar ambient ----------
@Composable
private fun AmbientScreen(act: AmbientActivity, t: Track?, big: ImageBitmap?, clk: AmbClk) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val land = maxWidth > maxHeight
        if (land) AmbLand(t, big, clk) else AmbPort(t, big, clk)
        // tombol atas: potret = X di kiri, putar/bulan di kanan; lanskap = semuanya di kiri atas (kanan dipakai ikon lagu)
        val rotBtn: @Composable () -> Unit = {
            AmbBtn(if (AmbCfg.rotLock) "lock" else "rot", { AmbCfg.rotLock = !AmbCfg.rotLock; AmbCfg.save(); act.applyOrient(); Ov.toast(if (AmbCfg.rotLock) "Rotasi dikunci" else "Rotasi otomatis") })
        }
        val moonBtn: @Composable () -> Unit = {
            AmbBtn("moon", { Amb.mode = 1; AmbCfg.mode = 1; AmbCfg.save(); Amb.showCtl() })
        }
        Row(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmbBtn("x", { act.finish() })
            if (land) { rotBtn(); moonBtn() }
        }
        if (!land) Row(Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            rotBtn(); moonBtn()
        }
    }
}

@Composable
private fun AmbPort(t: Track?, big: ImageBitmap?, clk: AmbClk) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value
        val cs = minOf(104f, (w - 56f) / 2.9f)
        Column(Modifier.fillMaxSize().padding(top = 66.dp, bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 28.dp)) {
                T(clk.date, 17f, color = Color.White, alpha = .9f, weight = 600, maxLines = 1)
                T(clk.hhmm, cs, color = Color.White, weight = 700, lh = cs * 1.05f, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(10.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                val inner = maxWidth - 36.dp
                val art = minOf(inner, maxHeight - 36.dp - 218.dp).coerceAtLeast(84.dp)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(Color.White.copy(alpha = .14f))
                        .border(1.dp, Color.White.copy(alpha = .22f), RoundedCornerShape(34.dp)).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AmbArtBox(big, art, 24.dp)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T(t?.t ?: "Belum ada lagu", 21f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            T(t?.a ?: "Pilih lagu di Dreaming Music", 15f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (t != null) AmbBtn("heart", { toggleFav(t) }, size = 40f, ic = 22f, bg = 0f, fill = t.f)
                    }
                    Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.CenterStart) { AmbLyricLine(t, 15f, 1) }
                    AmbSeek()
                    AmbCtl(t, 66f, 48f, Modifier.fillMaxWidth().padding(top = 6.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                AmbPill { outputSheet() }
                if (t != null) AmbBtn("queue", { queueSheet() }, size = 34f, ic = 16f)
            }
        }
    }
}

@Composable
private fun AmbLand(t: Track?, big: ImageBitmap?, clk: AmbClk) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val leftW = w * .27f
        val cs = minOf(88f, (leftW - 8f) / 2.9f).coerceAtLeast(40f)
        Row(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(leftW.dp), verticalArrangement = Arrangement.Center) {
                T(clk.date, if (h < 340f) 13f else 15f, color = Color.White, alpha = .9f, weight = 700, maxLines = 1, softWrap = false)
                T(clk.hhmm, cs, color = Color.White, weight = 700, lh = cs * 1.05f, maxLines = 1, softWrap = false)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                val cardH = minOf(maxHeight, 300.dp)
                val inner = cardH - 28.dp
                val art = minOf(inner, maxWidth * .42f)
                val roomy = inner.value >= 236f
                Row(
                    Modifier.fillMaxWidth().height(cardH).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = .14f))
                        .border(1.dp, Color.White.copy(alpha = .22f), RoundedCornerShape(28.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AmbArtBox(big, art, 18.dp)
                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp), verticalArrangement = Arrangement.Center) {
                        T(t?.t ?: "Belum ada lagu", 18f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(t?.a ?: "Pilih lagu di Dreaming Music", 13.5f, color = Color.White, alpha = .75f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(if (roomy) 44.dp else 22.dp), contentAlignment = Alignment.CenterStart) { AmbLyricLine(t, 14f, if (roomy) 2 else 1) }
                        AmbSeek()
                        AmbCtl(t, 52f, 42f, Modifier.fillMaxWidth())
                        if (roomy) Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) { AmbPill { outputSheet() } }
                    }
                }
            }
            Column(Modifier.padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (t != null) AmbBtn("heart", { toggleFav(t) }, size = 42f, ic = 21f, bg = 0f, fill = t.f)
                if (t != null) AmbBtn("queue", { queueSheet() }, size = 42f, ic = 21f, bg = 0f)
                AmbBtn("cast", { outputSheet() }, size = 42f, ic = 21f, bg = 0f)
            }
        }
    }
}

// ---------- layar malam ----------
private val SHIFT_X = intArrayOf(0, 6, -6, 4, -4)
private val SHIFT_Y = intArrayOf(0, 4, 8, -6, -4)

@Composable
private fun NightScreen(act: AmbientActivity, t: Track?, big: ImageBitmap?, art: AmbArt?, clk: AmbClk) {
    val hue = art?.hue ?: Dm.hue.toFloat()
    val ck = hsl(hue, 72f, 90f)
    val sub = hsl(hue, 55f, 80f)
    var open by remember { mutableStateOf(BuildConfig.DEBUG_NAV && Amb.dbgOpen) }
    val sx by animateDpAsState(SHIFT_X[clk.min % 5].dp, tween(1800), label = "sx")
    val sy by animateDpAsState(SHIFT_Y[clk.min % 5].dp, tween(1800), label = "sy")
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { Amb.showCtl() }) }) {
        val land = maxWidth > maxHeight
        val w = maxWidth.value
        val h = maxHeight.value
        if (land) {
            val cs = minOf(h * .5f, (w - 120f) / 2.9f).coerceAtLeast(48f)
            Column(Modifier.fillMaxSize().offset(sx, sy), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                T(clk.date, if (h < 340f) 13f else 15f, color = sub, alpha = .85f, weight = 700, maxLines = 1, align = TextAlign.Center)
                T(clk.hhmm, cs, color = ck, weight = 700, lh = cs * 1.05f, maxLines = 1, softWrap = false, align = TextAlign.Center)
                Spacer(Modifier.height((h * .12f).dp))
            }
            NightPill(t, big, open, { open = !open; Amb.showCtl() }, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).width(minOf(360f, w * .5f).dp))
        } else {
            val cs = minOf(210f, h * .25f, (w - 64f) / 1.4f).coerceAtLeast(60f)
            Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 24.dp, top = 74.dp, bottom = 104.dp).offset(sx, sy)) {
                T(clk.date, 16f, color = sub, alpha = .85f, weight = 700, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                T(clk.hh, cs, color = ck, weight = 700, lh = cs * .92f, maxLines = 1, softWrap = false)
                T(clk.mm, cs, color = ck, weight = 700, lh = cs * .92f, maxLines = 1, softWrap = false)
            }
            NightPill(t, big, open, { open = !open; Amb.showCtl() }, Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 26.dp).width(minOf(330f, w - 48f).dp))
        }
        // kontrol yang muncul saat layar diketuk
        AnimatedVisibility(Amb.ctl, Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 12.dp), enter = fadeIn(tween(250)), exit = fadeOut(tween(400))) {
            AmbBtn("x", { act.finish() }, bg = .14f, tint = ck)
        }
        AnimatedVisibility(Amb.ctl, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = if (land) 18.dp else 26.dp), enter = fadeIn(tween(250)), exit = fadeOut(tween(400))) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AmbBtn(if (AmbCfg.rotLock) "lock" else "rot", { AmbCfg.rotLock = !AmbCfg.rotLock; AmbCfg.save(); act.applyOrient(); Amb.showCtl(); Ov.toast(if (AmbCfg.rotLock) "Rotasi dikunci" else "Rotasi otomatis") }, size = 40f, ic = 18f, bg = .14f, tint = ck)
                AmbBtn("full", { Amb.mode = 0; AmbCfg.mode = 0; AmbCfg.save() }, size = 40f, ic = 18f, bg = .14f, tint = ck)
            }
        }
    }
}

@Composable
private fun NightPill(t: Track?, big: ImageBitmap?, open: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(30.dp)).background(Color.White.copy(alpha = .11f)).border(1.dp, Color.White.copy(alpha = .10f), RoundedCornerShape(30.dp))
            .tap(scale = .97f, onClick = onToggle).padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AmbArtBox(big, 46.dp, 14.dp)
            Column(Modifier.weight(1f)) {
                T(t?.t ?: "Belum ada lagu", 15f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                T(t?.a ?: "Ketuk untuk memutar", 12.5f, color = Color.White, alpha = .72f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(6.dp))
        }
        if (open) {
            AmbCtl(t, 46f, 40f, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}
