package com.dreaming.music

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Log
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** uji: slide awal panel besar mode musik */
var hpSlide = 0

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lanskap: lubang kamera di tepi samping tidak boleh menyisakan pita warna (gambar pemutar memenuhi layar); inset atas/bawah tetap
        try {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
                val c = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())
                if (c.left == 0 && c.right == 0) androidx.core.view.ViewCompat.onApplyWindowInsets(v, insets)
                else androidx.core.view.ViewCompat.onApplyWindowInsets(
                    v,
                    androidx.core.view.WindowInsetsCompat.Builder(insets)
                        .setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(), androidx.core.graphics.Insets.of(0, c.top, 0, c.bottom))
                        .build()
                )
            }
        } catch (e: Throwable) { android.util.Log.w("DM", "insets", e) }
        Guard.init(application)
        // bilah status + navigasi disembunyikan (muncul sementara saat usap dari tepi); area lubang kamera diisi warna latar halaman
        try {
            val lp = window.attributes
            if (android.os.Build.VERSION.SDK_INT >= 30) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        } catch (e: Throwable) { }
        hideBars()
        Dm.init(application)
        Dm.act = this
        Cloud.init(application)
        Island.init(application)
        OnSet.load(); Lb.init(); Inst.kick(); AmbCfg.load()
        Pick.multi = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { l: List<Uri> ->
            if (l.isNotEmpty()) Pick.cb?.invoke(l)
        }
        Pick.single = registerForActivityResult(ActivityResultContracts.GetContent()) { u: Uri? ->
            if (u != null) Pick.cb?.invoke(listOf(u))
        }
        Dev.launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r: Map<String, Boolean> -> Dev.onPerm(r) }
        Player.init(application)
        Guard.schedule(this)
        if (Dm.sess.isNotEmpty() && !ambStarted) onSessionStart()
        ambStarted = false
        handleNav(intent)
        handleOpen(intent)
        setContent { App() }
    }

    /** Mode imersif: bilah sistem tersembunyi; usap dari tepi layar memunculkannya sebentar lalu hilang sendiri. */
    private fun hideBars() {
        try {
            val c = WindowCompat.getInsetsController(window, window.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } catch (e: Throwable) { }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onStart() {
        super.onStart()
        Pres.fg = true
        Pres.start()
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        Dev.onResume()
        Island.onAppResume()
        Stats.dayTick++
        if (Dm.sess.isNotEmpty()) { Reminder.schedule(Dm.app); Cloud.syncIfStale() }
    }

    override fun onStop() {
        super.onStop()
        Pres.fg = false
        Stats.flushNow()
        Cloud.pushSoon()
    }

    override fun onDestroy() {
        if (Dm.act === this) Dm.act = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNav(intent)
        handleOpen(intent)
    }

    /** Ketuk notifikasi pengingat streak: buka Beranda musik di tab Streak. */
    private fun handleOpen(i: Intent?) {
        if (i?.getBooleanExtra("guard", false) == true) {
            i.removeExtra("guard")
            lifecycleScope.launch { delay(1200); if (Dm.sess.isNotEmpty()) guardSheet() }
        }
        if (i?.getStringExtra("open") != "streak") return
        i.removeExtra("open")
        if (Dm.sess.isNotEmpty()) Mh.open("streak")
    }

    /** Pintasan untuk pengujian otomatis: --es nav "home" / "profile" / "settings" ... (opsional "_s800" = gulir). */
    private fun handleNav(i: Intent?) {
        if (!BuildConfig.DEBUG_NAV) return
        val raw0 = i?.getStringExtra("nav") ?: return
        when (i.getStringExtra("theme")) {   // uji tema: --es theme light|nogl|lightnogl|dark
            "light" -> Dm.dark = false
            "nogl" -> Dm.glass = false
            "lightnogl" -> { Dm.dark = false; Dm.glass = false }
            "dark" -> { Dm.dark = true; Dm.glass = true }
        }
        i.getStringExtra("warm")?.toIntOrNull()?.let { Np.warmMode = it }
        i.getStringExtra("fx")?.toIntOrNull()?.let { Np.fx = it }
        Island.noMoveAnim = i?.getBooleanExtra("nomove", true) ?: true
        Island.splitWin = Island.noMoveAnim
        Island.forceSplit = i?.getBooleanExtra("forcesplit", false) ?: false
        val hm = Regex("_h(\\d+)$").find(raw0)            // "_h560" = gulir sheet 560 dp
        val raw = if (hm != null) raw0.removeSuffix(hm.value) else raw0
        val parts = raw.split("_s")
        val nav = parts[0]
        if (nav == "login") { logout(); Dm.splash = false; return }
        if (Dm.sess.isEmpty()) { Dm.setSession("tester"); onSessionStart() }
        Dm.splash = false
        Ov.close(); Ov.lb = -1
        Dm.testScroll = parts.getOrNull(1)?.toIntOrNull() ?: 0
        Dm.testSheetScroll = if (hm != null) (hm.groupValues[1].toInt() * resources.displayMetrics.density).toInt() else if (nav.endsWith("end")) 100000 else 0
        when (nav) {
            "home", "profile", "gallery", "playlist", "more" -> Dm.page = nav
            "settings", "settingsend" -> { Dm.page = "home"; openSettings() }
            "imgs" -> { Dm.page = "home"; openImageManager() }
            "lightbox" -> { Dm.page = "home"; Ov.lb = 0 }
            "perfst" -> {
                // uji kinerja: halaman + keadaan pemutar (none/paused/playing/np) agar jumlah frame bisa dibandingkan
                Dm.page = i?.getStringExtra("pg") ?: "home"; Lib.view = "all"
                val st = i?.getStringExtra("st") ?: "none"
                if (st != "none") { val sec = Lib.all().getOrNull(1) ?: 1L; Player.play(sec, Lib.all()); if (st == "paused" || st == "npp") Player.pause() }
                if (st == "np" || st == "npp") openNowPlaying()
                if (i?.getBooleanExtra("mh", false) == true) Mh.open("all")
            }
            "play" -> { Dm.page = "playlist"; Lib.view = "all"; Player.play(1L, Lib.all()) }
            "amb", "ambland", "amblyr", "amblyrland", "ambplay", "night", "nightland", "nightopen", "nightlandopen", "ambkg", "nightkg", "ambcover", "ambcoverland", "nightcover", "ambcoverlyr" -> {
                // layar ambient / layar malam (ambkg & nightkg = skenario layar kunci di ci/emu.sh)
                Dm.page = "playlist"; Lib.view = "all"
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all())
                if (nav != "ambplay" && nav != "ambcoverlyr") Player.pause()
                if (nav.contains("cover")) Lib.tr(sec)?.let { t ->
                    val bm = android.graphics.Bitmap.createBitmap(480, 480, android.graphics.Bitmap.Config.ARGB_8888)
                    val cv = android.graphics.Canvas(bm)
                    val ps = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    ps.shader = android.graphics.LinearGradient(0f, 0f, 480f, 480f, 0xFFA3A83A.toInt(), 0xFFD93A3A.toInt(), android.graphics.Shader.TileMode.CLAMP)
                    cv.drawRect(0f, 0f, 480f, 480f, ps)
                    ps.shader = null; ps.color = 0xFF4A1020.toInt(); cv.drawCircle(330f, 330f, 110f, ps)
                    Covers.set("dbgcov", bm); t.cv = "dbgcov"; Covers.ver++
                }
                if (nav.startsWith("amblyr") || nav == "ambkg" || nav == "ambcoverlyr") Lib.tr(sec)?.let { Lyr.set(it, Lyr.parse("[00:00.00]Halo dunia kecil\n[00:05.00]Aku berjalan di bawah langit\n[00:09.00]Menunggu bintang pertama\n[00:14.00]Nyanyikan lagu ini bersamaku")) }
                Amb.dbgOrient = if (nav.endsWith("land") || nav == "nightlandopen") android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                Amb.dbgOpen = nav.endsWith("open")
                val m = if (nav.startsWith("night")) 1 else 0
                lifecycleScope.launch { delay(800); Amb.launch(m) }
            }
            "ambrotnav" -> {
                Dm.page = "playlist"; Lib.view = "all"
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all()); Player.pause()
                Amb.dbgOrient = -1; Amb.dbgOpen = false
                lifecycleScope.launch { delay(800); Amb.launch(0) }
            }
            "ambempty" -> {
                // tanpa lagu sama sekali
                Dm.page = "home"; Player.reset()
                Amb.dbgOrient = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; Amb.dbgOpen = false
                lifecycleScope.launch { delay(800); Amb.launch(0) }
            }
            "sleepfade" -> {
                // uji timer tidur "Meredup": volume turun di 15 dtk terakhir lalu berhenti; hasil ke logcat (DMTEST)
                Dm.page = "playlist"; Lib.view = "all"
                Player.play(Lib.all().getOrNull(1) ?: 1L, Lib.all())
                AmbCfg.fade = 0
                lifecycleScope.launch {
                    delay(2500)
                    Player.setSleep(1); Player.sleepEnd = android.os.SystemClock.elapsedRealtime() + 24000
                    for (k in 1..16) { delay(2000); Log.i("DMTEST", "sleepfade t=${k * 2}s playing=${Player.playing} vol=${Player.e.volume} left=${Player.sleepLeftMs()} fired=${Player.sleepFired}") }
                    Player.setSleep(1); Player.sleepEnd = android.os.SystemClock.elapsedRealtime() + 20000; AmbCfg.fade = 1; Player.resume()
                    for (k in 1..14) { delay(2000); Log.i("DMTEST", "sleepnow t=${k * 2}s playing=${Player.playing} vol=${Player.e.volume} left=${Player.sleepLeftMs()} fired=${Player.sleepFired}") }
                }
            }
            "npout" -> {
                Dm.page = "playlist"; Lib.view = "all"
                Player.play(Lib.all().getOrNull(1) ?: 1L, Lib.all()); Player.pause()
                openNowPlaying(); outputSheet()
            }
            "npeq", "npmenuend", "nppost" -> {
                Dm.page = "playlist"; Lib.view = "all"
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all()); Player.pause()
                if (nav == "nppost") Lib.tr(sec)?.let { t ->
                    val bm = android.graphics.Bitmap.createBitmap(480, 480, android.graphics.Bitmap.Config.ARGB_8888)
                    val cv = android.graphics.Canvas(bm)
                    val ps = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    ps.shader = android.graphics.LinearGradient(0f, 0f, 480f, 480f, 0xFF3A7BD9.toInt(), 0xFFD93AA8.toInt(), android.graphics.Shader.TileMode.CLAMP)
                    cv.drawRect(0f, 0f, 480f, 480f, ps)
                    ps.shader = null; ps.color = 0xFF10204A.toInt(); cv.drawCircle(330f, 330f, 110f, ps)
                    Covers.set("dbgcov2", bm); t.cv = "dbgcov2"; Covers.ver++
                }
                openNowPlaying()
                lifecycleScope.launch {
                    delay(700)
                    val t = Lib.tr(Player.cur) ?: return@launch
                    when (nav) { "npeq" -> eqSheet(); "nppost" -> Pst.start(t); else -> trackMenuSheet(t) }
                }
            }
            in PstDbg.NAVS -> {
                Dm.page = "playlist"; Lib.view = "all"
                lifecycleScope.launch { delay(700); PstDbg.run(nav) }
            }
            "hdcover" -> {
                // uji cover HD: ukuran gambar asli dari tiap sumber online (hasil ke logcat: DMTEST)
                Dm.page = "playlist"; Lib.view = "all"
                AppScope.launch {
                    suspend fun probe(nm: String, url: String) {
                        if (url.isEmpty()) { Log.i("DMTEST", "hd $nm: tanpa url"); return }
                        val t0 = System.currentTimeMillis()
                        val bytes = kotlinx.coroutines.withContext(Covers.io) { Covers.netBytes(url) }
                        val o = android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true
                        if (bytes != null) android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                        val t1 = System.currentTimeMillis()
                        val bm = kotlinx.coroutines.withContext(Covers.io) { Covers.load("n:$url", 1600) }
                        val t2 = System.currentTimeMillis()
                        val bm2 = kotlinx.coroutines.withContext(Covers.io) { Covers.netBytes(url) }
                        val t3 = System.currentTimeMillis()
                        Log.i("DMTEST", "hd $nm: sumber=${o.outWidth}x${o.outHeight} bytes=${bytes?.size} unduh=${t1 - t0}ms decode1600=${bm?.width}x${bm?.height} (${t2 - t1}ms) ulang-dari-cache=${t3 - t2}ms ok=${bm2 != null} url=$url")
                    }
                    probe("yt-hq", knImg("dQw4w9WgXcQ"))
                    probe("yt-gagal", knImg("AAAAAAAAAAA"))
                    for ((s, q) in listOf("it" to "yoasobi", "dz" to "yoasobi", "au" to "lofi", "mb" to "yoasobi", "ia" to "piano", "yt" to "yoasobi idol")) {
                        try {
                            val o = OnlineApi.soft(30000) { OnlineApi.runSafe(s, q, "song") }
                            val x = o.r?.items?.firstOrNull { it.img.isNotEmpty() }
                            Log.i("DMTEST", "hd cari $s n=${o.r?.items?.size} err=${o.err?.message}")
                            if (x != null) probe(s, x.img)
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "hd $s GAGAL ${e.message}") }
                    }
                    Log.i("DMTEST", "hdcover selesai")
                }
            }
            "eqtest" -> {
                // uji Atur suara: dukungan equalizer, preset, pita, bass (hasil ke logcat: DMTEST)
                Dm.page = "playlist"; Lib.view = "all"
                Player.play(Lib.all().getOrNull(1) ?: 1L, Lib.all())
                lifecycleScope.launch {
                    delay(2500)
                    Log.i("DMTEST", "eq supported=${Eq.supported} bands=${Eq.levels.size} freqs=${Eq.freqs} presets=${Eq.presets} range=${Eq.minL}..${Eq.maxL} on=${Eq.on} active=${Eq.active}")
                    if (Eq.supported && Eq.presets.isNotEmpty()) {
                        Eq.usePreset(minOf(2, Eq.presets.size - 1))
                        Log.i("DMTEST", "eq setelah preset ${Eq.preset}: levels=${Eq.levels.toList()} on=${Eq.on} active=${Eq.active}")
                        Eq.setLevel(0, 600); Eq.bass = 500; Eq.apply(); Eq.save()
                        Log.i("DMTEST", "eq setelah ubah: levels=${Eq.levels.toList()} bass=${Eq.bass} preset=${Eq.preset} tersimpan=${Dm.str("kn_eq")}")
                        Eq.reset()
                        Log.i("DMTEST", "eq setelah reset: levels=${Eq.levels.toList()} bass=${Eq.bass} active=${Eq.active}")
                    }
                    Log.i("DMTEST", "eqtest selesai")
                }
            }
            "dltest" -> {
                // uji Unduh: cari lagu Internet Archive, unduh, putar berkas lokal (hasil ke logcat: DMTEST)
                Dm.page = "playlist"; Lib.view = "all"
                AppScope.launch {
                    try {
                        var o = OnlineApi.soft(30000) { OnlineApi.runSafe("wc", "piano", "song") }
                        if (o.r?.items.isNullOrEmpty()) o = OnlineApi.soft(30000) { OnlineApi.runSafe("ia", "piano", "song") }
                        val x = o.r?.items?.firstOrNull { it.dur in 5..300 } ?: o.r?.items?.firstOrNull()
                        Log.i("DMTEST", "dl cari wc/ia n=${o.r?.items?.size} err=${o.err?.message} pilih=${x?.t} dur=${x?.dur}")
                        if (x == null) return@launch
                        val t = Online.track(x)
                        Log.i("DMTEST", "dl supported=${Dl.supported(t)} sub=${Dl.sub(t)}")
                        val n0 = Lib.tracks.size
                        Dl.start(t)
                        var k = 0
                        while (Lib.tracks.size == n0 && k < 90) { delay(1000); k++ }
                        val nt = Lib.tracks.lastOrNull()
                        val f = nt?.let { java.io.File(it.path) }
                        Log.i("DMTEST", "dl selesai detik=$k tracks=${Lib.tracks.size} (sebelum $n0) judul=${nt?.t} artis=${nt?.a} kind=${nt?.kind} ada=${f?.exists()} ukuran=${f?.length()} cover=${nt?.cv}")
                        if (nt != null && nt.kind == K_FILE) {
                            Player.play(nt.id, Lib.all())
                            for (i in 1..4) { delay(2000); Log.i("DMTEST", "dl putar t=${i * 2}s playing=${Player.playing} pos=${Player.pos} dur=${Player.dur} err=${nt.err}") }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "dl GAGAL ${e.message}") }
                    Log.i("DMTEST", "dltest selesai")
                }
                // lagu lokal & sumber non-bebas: pesan penolakan
                lifecycleScope.launch { delay(500); Lib.tr(Lib.all().getOrNull(1) ?: 1L)?.let { Log.i("DMTEST", "dl lokal supported=${Dl.supported(it)} sub=${Dl.sub(it)}") } }
            }
            "np", "npq", "npsleep", "npmenu", "nply" -> {
                Dm.page = "playlist"; Lib.view = "all"
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all()); Player.pause()
                Np.ly = nav == "nply"
                openNowPlaying()
                when (nav) { "npq" -> queueSheet(); "npsleep" -> sleepSheet(); "npmenu" -> Lib.tr(Player.cur)?.let { trackMenuSheet(it) } }
            }
            "search" -> { Dm.page = "home"; openSearch("") }
            "searchq" -> { Dm.page = "home"; Sq.kind = "all"; openSearch("tulus") }
            "searchs" -> { Dm.page = "home"; Sq.kind = "song"; openSearch("tulus") }
            "lb" -> { Dm.page = "home"; DevSeed.lb(); Sq.noFocus = true; Sq.loadHist(); closeNowPlaying(); Sq.open = true; Sq.mode = "lbm"; Sq.lbFrom = true; Sq.det.clear() }
            "searchhist", "searchempty", "searchres", "searchsong", "searchalb", "searchload", "searcherr", "searchsug", "searchdet" -> { Dm.page = "home"; DevSeed.search(nav) }
            "shsrc", "shmenu", "shmenu2", "shshare", "shpl", "shcountry" -> {
                Dm.page = "home"
                DevSeed.search(if (nav == "shsrc" || nav == "shcountry") "searchempty" else "searchsong")
                when (nav) {
                    "shsrc" -> sourceSheet()
                    "shcountry" -> countrySheet()
                    "shmenu" -> itemMenu(DevSeed.song(2))
                    "shmenu2" -> itemMenu(DevSeed.song(0))
                    "shshare" -> shareSheet(Online.track(DevSeed.song(0)))
                    else -> playlistSheet(Online.track(DevSeed.song(0)))
                }
            }
            "shsleep", "shsleepon" -> {
                Dm.page = "home"; closeNowPlaying(); Ov.close()
                if (nav == "shsleepon") Player.setSleepEot()
                sleepSheet()
            }
            "lbsheet" -> { Dm.page = "home"; openLeaderboard(true); countrySheet() }
            "onset" -> { Dm.page = "home"; Sq.noFocus = true; openSearch(""); onlineSettingsSheet() }
            "nply0", "nplyl", "nplyp" -> {
                Dm.page = "playlist"; Lib.view = "all"; OnSet.lyAuto = false
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all()); Player.pause()
                Lib.tr(sec)?.let { t ->
                    if (nav == "nplyl") Lyr.set(t, Lyr.parse("[00:01.00]Halo dunia kecil\n[00:05.00]Aku berjalan di bawah langit\n[00:09.00]Menunggu bintang pertama\n[00:14.00]Nyanyikan lagu ini bersamaku\n[00:19.00]Sampai pagi menjemput kita\n[00:24.00]Kawaii kaiwai kawaii kaiwai"))
                    if (nav == "nplyp") Lyr.set(t, Lyr.parse("Halo dunia kecil\nAku berjalan di bawah langit\n\nMenunggu bintang pertama\nNyanyikan lagu ini bersamaku\nSampai pagi menjemput kita"))
                }
                Np.ly = true; openNowPlaying()
            }
            "npk0ly", "npk0plain", "npk1", "npk1ly", "npk1plain", "npk2", "npk2f", "npk2plain", "npview", "npview0", "npviewb", "npviewp", "npviews", "npdepth", "npdepths" -> {
                // tampilan pemutar: layout (Tegak/Klasik/Kartu Kaca), latar, kata di sampul, foto sendiri (sintetis) + kemiringan tetap
                Dm.page = "playlist"; Lib.view = "all"; OnSet.lyAuto = false
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all()); Player.pause()
                // "npk2" (Kartu Kaca, Sampul) memakai lirik berjeda agar ruas jeda di garis durasi ikut teruji
                val lrc = if (nav == "npk2") "[00:00.00]Halo dunia kecil\n[00:02.00]\n[00:13.00]Menunggu bintang pertama\n[00:16.00]Sampai pagi menjemput kita"
                    else "[00:00.00]Halo dunia kecil\n[00:05.00]Aku berjalan di bawah langit\n[00:09.00]Menunggu bintang pertama\n[00:14.00]Nyanyikan lagu ini bersamaku\n[00:19.00]Sampai pagi menjemput kita"
                Lib.tr(sec)?.let { Lyr.set(it, Lyr.parse(lrc)) }
                Dm.npLayout = when (nav) { "npk1", "npk1ly", "npk1plain" -> 1; "npk2", "npk2f", "npk2plain", "npview", "npviewb", "npviewp", "npviews", "npdepth", "npdepths" -> 2; "npview0" -> 0; else -> 0 }
                Dm.npBg = if (nav.endsWith("plain")) 1 else 0
                Dm.npLyCover = if (nav.endsWith("ly")) 2 else 0
                if (nav == "npdepth" || nav == "npdepths") { NpPhoto.dbgDepth(); Dm.npCardBg = 1; Dm.npDepth = true; Dm.np3d = true }
                if (nav == "npk2") Dm.npCardBg = 0
                if (nav == "npk2f" || nav.startsWith("npview") && nav != "npview0") { NpPhoto.dbgFake(); Dm.npCardBg = if (nav == "npviews") 0 else 1; Dm.npDepth = true; Dm.np3d = true }
                i?.getStringExtra("tilt")?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 2 }?.let { NpTilt.fixed = it.toFloatArray() }
                NpTilt.forceAccel = i?.getBooleanExtra("accel", false) == true
                Np.ly = false
                openNowPlaying()
                if (nav == "npdepths") lifecycleScope.launch { delay(2500); npViewSheet() }
                if (nav.startsWith("npview")) lifecycleScope.launch {
                    delay(2500)
                    if (nav == "npviewp") NpPhoto.prog = 42
                    npViewSheet()
                    if (nav == "npviewb" || nav == "npviewp") { delay(1500); KnSh.ss?.scrollTo(100000) }
                }
            }
            "searchmini" -> {
                Dm.page = "home"
                DevSeed.search("searchsong")
                Player.play(Lib.all().getOrNull(1) ?: 1L, Lib.all()); Player.pause()
            }
            "mini" -> { Dm.page = "home"; Lib.view = "all"; Player.play(Lib.all().getOrNull(1) ?: 1L, Lib.all()); Player.pause() }
            "share" -> { Dm.page = "playlist"; Lib.view = "all"; Player.play(1L, Lib.all()); Player.pause(); Lib.tr(1L)?.let { shareSheet(it) } }
            "searchplay", "lbplay" -> {
                Dm.page = "home"
                if (nav == "lbplay") openLeaderboard(true) else { Sq.kind = "song"; openSearch("tulus") }
                AppScope.launch {
                    delay(6000)
                    val l = if (nav == "lbplay") Lb.r(Lb.cc).items else (Sq.res["song"]?.items ?: emptyList())
                    Log.i("DMTEST", "hasil=${l.size} via=${Sq.res["song"]?.via} err=${Sq.res["song"]?.err}")
                    if (l.isNotEmpty()) playItems(l, 0, "Uji")
                    for (k in 1..8) {
                        delay(4000)
                        val t = Lib.tr(Player.cur)
                        Log.i("DMTEST", "t=${k * 4}s lagu=${t?.t} playing=${Player.playing} pos=${Player.pos} dur=${Player.dur} busy=${Player.busy} err=${t?.err} qi=${t?.qi} via=${t?.rs?.via} ly=${Lyr.tag(t ?: return@launch)}")
                    }
                    Np.ly = true; openNowPlaying()
                }
            }
            "srctest" -> {
                // uji sumber lagu: pencarian, detail, resolusi stream, pemutaran (hasil ke logcat: DMTEST)
                Dm.page = "home"
                AppScope.launch {
                    suspend fun tst(s: String, k: String, q: String): List<OItem> {
                        val o = try { OnlineApi.soft(25000) { OnlineApi.runSafe(s, q, k) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { OnlineApi.Out(s, err = e) }
                        Log.i("DMTEST", "src=$s kind=$k q=$q n=${o.r?.items?.size} via=${o.r?.via} err=${o.err?.message} first=${o.r?.items?.firstOrNull()?.let { x -> x.t + x.name + " / " + x.a + x.artist + " / " + x.dur + "s / " + x.img.take(60) }}")
                        return o.r?.items ?: emptyList()
                    }
                    val songs = HashMap<String, List<OItem>>(); val albs = HashMap<String, List<OItem>>(); val arts = HashMap<String, List<OItem>>()
                    for (s in listOf("it", "dz", "au", "mb", "ia", "wc", "yt")) {
                        val q = if (s == "ia" || s == "wc") "piano" else "yoasobi"
                        songs[s] = tst(s, "song", q); albs[s] = tst(s, "album", q); arts[s] = tst(s, "artist", "yoasobi")
                    }
                    try { val outs = OnlineApi.all("beethoven", "song"); Log.i("DMTEST", "semua(beethoven): " + outs.joinToString(" | ") { o -> o.s + "=" + (o.r?.items?.size?.toString() ?: ("ERR " + o.err?.message)) }) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "semua GAGAL ${e.message}") }
                    try { val r = OnlineApi.soft(30000) { Wc.search("beethoven", "song") }; val x = r.items.firstOrNull(); Log.i("DMTEST", "wc beethoven n=${r.items.size} first=${x?.t} / ${x?.a} / ${x?.dur}")
                        if (x != null) { val rs = OnlineApi.soft(30000) { OnlineApi.resolve(Online.track(x)) }; Log.i("DMTEST", "resolve src=wc ok via=${rs.via} url=${rs.cands[0].url.take(120)}") } }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "wc GAGAL ${e.message}") }
                    for (s in listOf("mb", "ia", "it")) {
                        val a = albs[s]?.firstOrNull() ?: continue
                        try { val d = OnlineApi.soft(30000) { OnlineApi.albumTracks(a) }; Log.i("DMTEST", "album src=$s ok n=${d.items.size} nama=${d.name} lagu1=${d.items.firstOrNull()?.let { x -> x.t + " / " + x.dur }} note=${d.note}") }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "album src=$s GAGAL ${e.message}") }
                    }
                    arts["mb"]?.firstOrNull()?.let { a ->
                        try { val d = OnlineApi.soft(30000) { OnlineApi.artistTracks(a) }; Log.i("DMTEST", "artist src=mb ok n=${d.items.size} lagu1=${d.items.firstOrNull()?.t}") }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "artist src=mb GAGAL ${e.message}") }
                    }
                    for (s in listOf("ia", "wc", "au", "mb", "it")) {
                        val x = songs[s]?.firstOrNull() ?: continue
                        val t = Online.track(x)
                        try { val r = OnlineApi.soft(40000) { OnlineApi.resolve(t) }; Log.i("DMTEST", "resolve src=$s ok via=${r.via} cands=${r.cands.size} url=${r.cands[0].url.take(110)}") }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "resolve src=$s GAGAL ${e.message}") }
                    }
                    for (s in listOf("it", "wc")) {
                        val l = songs[s] ?: continue
                        if (l.isEmpty()) continue
                        playItems(l, 0, "Uji")
                        for (k in 1..5) {
                            delay(3000)
                            val t = Lib.tr(Player.cur)
                            Log.i("DMTEST", "main src=$s t=${k * 3}s lagu=${t?.t} playing=${Player.playing} pos=${Player.pos} dur=${Player.dur} busy=${Player.busy} err=${t?.err} qi=${t?.qi} via=${t?.rs?.via}")
                        }
                    }
                    Log.i("DMTEST", "srctest selesai")
                }
            }
            "searchdetnet" -> {
                Dm.page = "home"; Sq.kind = "album"; openSearch("tulus")
                AppScope.launch { delay(6000); Sq.res["album"]?.items?.firstOrNull()?.let { Sq.openDetail(it) } }
            }
            "searchmenu" -> {
                Dm.page = "home"; Sq.kind = "song"; openSearch("tulus")
                AppScope.launch { delay(6000); Sq.res["song"]?.items?.firstOrNull()?.let { itemMenu(it) } }
            }
            "netdiag" -> {
                Dm.page = "home"
                AppScope.launch {
                    val vid = "dQw4w9WgXcQ"
                    try { Inst.discover() } catch (e: Throwable) { Log.i("DMTEST", "discover gagal ${e.message}") }
                    val pips = Inst.bases("pip").take(12); val invs = Inst.bases("inv").take(8)
                    Log.i("DMTEST", "pip=${pips.size} inv=${invs.size}")
                    kotlinx.coroutines.coroutineScope {
                        val jobs = pips.map { b -> async {
                            try {
                                val j = Net.obj("$b/streams/$vid", 14000)
                                val n = j.a("audioStreams")?.length() ?: 0
                                var pb = ""
                                if (n > 0) {
                                    val u = j.a("audioStreams")!!.optJSONObject(0)?.s("url") ?: ""
                                    pb = try {
                                        val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                                        c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Range", "bytes=0-1023"); c.setRequestProperty("User-Agent", Net.UA)
                                        val code = c.responseCode; c.disconnect(); "fetch=$code"
                                    } catch (e: Throwable) { "fetchERR=" + e.message?.take(50) }
                                }
                                Log.i("DMTEST", "PIP $b audio=$n err=${j.s("error")} ${j.s("message").take(70)} $pb")
                            } catch (e: Throwable) { Log.i("DMTEST", "PIP $b ERR ${e.message?.take(100)}") }
                        } }
                        val jobs2 = invs.map { b -> async {
                            try {
                                val j = Net.obj("$b/api/v1/videos/$vid?local=true", 14000)
                                Log.i("DMTEST", "INV $b fmts=${j.a("adaptiveFormats")?.length()} err=${j.s("error").take(80)}")
                            } catch (e: Throwable) { Log.i("DMTEST", "INV $b ERR ${e.message?.take(100)}") }
                        } }
                        (jobs + jobs2).forEach { it.await() }
                    }
                    Log.i("DMTEST", "diag selesai")
                }
            }
            "txtcal" -> { Dm.splash = false; Dm.cal = true }
            "txtcal2" -> { Dm.splash = false; Dm.calMode = 1; Dm.cal = true }
            "pgrec" -> {
                // uji animasi: ganti halaman berurutan (direkam video oleh ci/emu.sh)
                Dm.splash = true; Dm.page = "home"
                val hd = android.os.Handler(android.os.Looper.getMainLooper())
                hd.postDelayed({ Dm.splash = false; Dm.pageKick++ }, 1300)
                hd.postDelayed({ Dm.page = "profile" }, 3500)
                hd.postDelayed({ Dm.page = "playlist" }, 6000)
                hd.postDelayed({ Dm.page = "more" }, 8500)
                hd.postDelayed({ Dm.page = "gallery" }, 11000)
            }
            "bgimg" -> {
                // uji warna bar sistem: gambar latar langit (biru) -> status/nav bar harus ikut warna tepi gambar
                Dm.page = "home"
                val bm = android.graphics.Bitmap.createBitmap(600, 1200, android.graphics.Bitmap.Config.ARGB_8888)
                val cv = android.graphics.Canvas(bm)
                val pt = android.graphics.Paint()
                pt.shader = android.graphics.LinearGradient(0f, 0f, 0f, 1200f, intArrayOf(0xFF66C7F2.toInt(), 0xFF8AD9FF.toInt(), 0xFF4A98E0.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
                cv.drawRect(0f, 0f, 600f, 1200f, pt)
                Imgs.saveJpeg(bm, java.io.File(Dm.globalDir, "bg.jpg"), 90)
                Dm.dark = false
                Dm.hasBg = true
                Dm.loadBg()
            }
            "isl", "islnotch", "islgreet", "islgreetn", "isllyr" -> {
                Dm.page = "home"
                val nn = nav == "islnotch" || nav == "isllyr" || nav == "islgreetn"
                IslCfg.on = true; IslCfg.shape = if (nn) 1 else 0; IslCfg.style = if (nn) 3 else 0
                IslCfg.sb = true; IslCfg.hid = false; IslCfg.gr = nav.startsWith("islgreet"); IslCfg.y = 0
                Island.refreshPerm()
                Player.play(1L, Lib.all())
                if (nav == "isllyr") Lib.tr(1L)?.let { t -> Lyr.set(t, Lyr.parse("[00:01.00]Baris pertama lagu uji\n[00:08.00]Baris kedua yang agak panjang untuk menguji gulir karaoke\n[00:15.00]Baris ketiga\n[00:22.00]Baris keempat\n[00:29.00]Baris kelima\n[00:36.00]Baris keenam")) }
                if (nav.startsWith("islgreet")) Island.greeting = true
                else lifecycleScope.launch { delay(1800); moveTaskToBack(true) }
            }
            "islc0", "islc1", "islc0n", "islc1n" -> {
                // pembanding web: mode gelap, dengan/tanpa lirik (suffix n = tanpa lirik)
                Dm.page = "home"
                IslCfg.on = true; IslCfg.shape = if (nav.startsWith("islc1")) 1 else 0; IslCfg.style = 1
                IslCfg.sb = true; IslCfg.hid = false; IslCfg.gr = false; IslCfg.y = 0
                Island.refreshPerm()
                Player.play(1L, Lib.all())
                Lib.tr(1L)?.let { t ->
                    if (nav.endsWith("n")) Lyr.set(t, emptyList())
                    else Lyr.set(t, Lyr.parse("[00:01.00]Baris pertama lagu uji\n[00:08.00]Baris kedua yang agak panjang untuk menguji gulir karaoke\n[00:15.00]Baris ketiga\n[00:22.00]Baris keempat\n[00:29.00]Baris kelima\n[00:36.00]Baris keenam"))
                }
                lifecycleScope.launch { delay(1800); moveTaskToBack(true) }
            }
            "ai", "aimsg", "aiset", "aichars", "aihist", "aisearch", "aiedit", "aikey" -> {
                Dm.page = "home"
                Ai.openChat()
                if (nav != "ai") {
                    Ai.key = if (nav == "aikey") "" else "AIzaTESTKEY123456"
                    val gm = AiMsg("m", Ai.gr()).also { it.g = true }
                    val ms = arrayListOf(
                        gm,
                        AiMsg("u", "Halo Mochi, apa kabar hari ini?"),
                        AiMsg("m", "Halo juga! Aku **baik-baik** saja, *terima kasih* sudah bertanya \u2661\nKamu sendiri gimana? Cerita dong, aku siap mendengarkan.").also { it.vs = mutableListOf("Hai! Kabarku baik.", "Halo juga! Aku **baik-baik** saja, *terima kasih* sudah bertanya \u2661\nKamu sendiri gimana? Cerita dong, aku siap mendengarkan."); it.vi = 1 }
                    )
                    Ai.msgs = ms
                    Ai.arch = arrayListOf(AiArch(System.currentTimeMillis() - 86_400_000L, "Mochi", arrayListOf(gm, AiMsg("u", "Chat lama kemarin"), AiMsg("m", "Iya, aku ingat kok!"))))
                    Ai.chars = arrayListOf(AiChar("zz1", "Sakura", AIP[2].p, AIP[2].g, "", false, ArrayList(), arrayListOf(AiMsg("m", "Hmph, baka! Jangan salah paham ya."))))
                    Ai.bump(); Ai.toBottom()
                }
                when (nav) {
                    "aiset" -> aiSetSheet(false)
                    "aichars" -> aiCharsSheet()
                    "aihist" -> aiHistSheet()
                    "aisearch" -> { Ai.tab = "search"; Ai.q = "baik" }
                    "aiedit" -> aiEditSheet(1)
                }
            }
            "guard", "guardbug", "guardhist", "guardupd", "guardprompt", "guardai", "guardrep", "guardhealth" -> {
                Dm.page = "home"
                Guard.promptOk = true
                when (nav) {
                    "guardupd" -> { Guard.upd = GuardUpd(BuildConfig.VERSION_CODE + 1, "app-x", "Dreaming Music build uji", "Perbaikan crash saat membuka lembar pengaturan AI.\nLensa kaca pada bilah tab.", "https://example.invalid/x.apk", 61_000_000L); Guard.updState = "ada"; Guard.fakeUpd = true }
                    "guardhealth" -> AppScope.launch { Guard.runHealth(false) }
                }
                if (nav == "guardrep" || nav == "guardhist" || nav == "guardai") {
                    AppScope.launch {
                        Guard.draft = "Layar jadi hitam setelah membuka Tampilan pemutar"
                        Guard.composeBug(Guard.draft, true)
                    }
                }
                lifecycleScope.launch {
                    delay(if (nav == "guardrep" || nav == "guardhist" || nav == "guardai") 1500 else 300)
                    when (nav) {
                        "guardbug" -> guardReportSheet()
                        "guardhist" -> guardHistorySheet()
                        "guardrep" -> Guard.reports().firstOrNull()?.let { guardRepSheet(it) }
                        "guardai" -> guardAiSheet("Uji", "Analisis Penjaga AI")
                        "guardprompt" -> {
                            val ts = System.currentTimeMillis() - 90_000L
                            Guard.testReport("crash", "IllegalStateException: Uji sheet crash tertunda", ts)
                            Guard.pending()?.let { guardCrashSheet(it) }
                        }
                        else -> guardSheet()
                    }
                }
            }
            "guardcrash" -> { Dm.page = "home"; Guard.testCrash() }
            "guardreal" -> { Dm.page = "home"; Guard.promptOk = true }
            "albums" -> { Dm.page = "playlist"; Lib.view = "alb" }
            "albumd" -> { Dm.page = "playlist"; Lib.view = "a:dreaming music" }
            "newpl" -> { Dm.page = "playlist"; newPlaylistSheet() }
            "askq" -> { Dm.page = "playlist"; Ov.ask("Hapus \"moshi moshi\" dari aplikasi?") { } }
            "edittrack" -> { Dm.page = "playlist"; Lib.tr(1L)?.let { editTrackSheet(it) } }
            "devset" -> { Dm.page = "playlist"; devSetSheet() }
            "newal" -> { Dm.page = "playlist"; newAlbumSheet() }
            "lyedit0", "lyeditl" -> {
                Dm.page = "playlist"; Lib.view = "all"
                Lib.tr(1L)?.let { t ->
                    if (nav == "lyeditl") Lyr.set(t, Lyr.parse("[00:01.00]Halo dunia kecil\n[00:05.00]Aku berjalan di bawah langit\n[00:09.00]Menunggu bintang pertama\n[00:14.00]Nyanyikan lagu ini bersamaku\n[00:19.00]Sampai pagi menjemput kita\n[00:24.00]Kawaii kaiwai kawaii kaiwai"))
                    lyricsEditor(t, if (nav == "lyeditl") "time" else "txt")
                }
            }
            "cari", "carimood", "carinew", "cariheard", "carihist", "carilens", "carilens2", "carilensA", "carilensB", "carilensC", "carilensD" -> {
                // halaman Cari ala video (judul besar, Jelajahi, Tanya, Pencarian kamu) dan halaman turunannya
                Dm.page = "home"
                Sq.noFocus = true
                Stats.dbgFixture("none", null, nav == "cariheard", markCeleb = true)
                Sq.loadHist()
                if (nav == "carihist" || nav == "cari") { Sq.addHist("Hindia"); Sq.addHist("lagu galau indonesia"); Sq.addHist("Tulus") }
                openSearch("")
                when (nav) { "carimood", "carilens", "carilens2", "carilensA", "carilensB", "carilensC", "carilensD" -> Sq.mode = "mood"; "carinew" -> Sq.mode = "new"; "cariheard" -> Sq.mode = "heard" }
                if (nav.startsWith("carilens")) {
                    LensDbg.pAmp = -1f; LensDbg.pBev = -1f; LensDbg.pZoom = -1f; LensDbg.pRim = -1f; LensDbg.pShine = -1f; LensDbg.pDisp = -1f; LensDbg.pPow = -1f
                    LensDbg.lift = 1f; LensDbg.at = .375f; LensDbg.vel = if (nav == "carilens2") 1200f else 0f
                    when (nav) {
                        "carilensA" -> { LensDbg.pAmp = .95f; LensDbg.pBev = .62f; LensDbg.pZoom = .20f; LensDbg.pRim = .6f; LensDbg.pPow = 1.6f }
                        "carilensB" -> { LensDbg.pAmp = 1.1f; LensDbg.pBev = .70f; LensDbg.pZoom = .20f; LensDbg.pRim = .5f; LensDbg.pDisp = .45f; LensDbg.pPow = 1.8f }
                        "carilensC" -> { LensDbg.pAmp = .85f; LensDbg.pBev = .55f; LensDbg.pZoom = .18f; LensDbg.pRim = .7f; LensDbg.pDisp = .30f; LensDbg.pPow = 1.4f }
                        "carilensD" -> { LensDbg.pAmp = 1.0f; LensDbg.pBev = .66f; LensDbg.pZoom = .22f; LensDbg.pRim = .5f; LensDbg.pDisp = .5f; LensDbg.pShine = .08f; LensDbg.pPow = 2.2f }
                    }
                }
            }
            "ask", "askdemo" -> {
                // asisten "Tanya Dreaming": ask = halaman kosong; askdemo = rangkaian perintah otomatis (suka, timer, lirik, reff, lagu apa, streak, lagu teratas)
                Dm.page = "playlist"; Lib.view = "all"
                Sq.noFocus = true
                Stats.dbgFixture("none", null, true, markCeleb = true)
                val sec = Lib.all().getOrNull(1) ?: 1L
                Player.play(sec, Lib.all())
                Lib.tr(sec)?.let { t ->
                    Lyr.set(t, Lyr.parse("[00:00.00]Halo dunia kecil\n[00:02.00]Aku berjalan di bawah langit\n[00:04.00]Menunggu bintang pertama\n[00:06.00]Nyanyikan lagu ini bersamaku\n[00:08.00]Dan kita menari sampai pagi\n[00:10.00]Cerita lain menunggu kita\n[00:12.00]Nyanyikan lagu ini bersamaku\n[00:14.00]Dan kita menari sampai pagi"))
                }
                Ask.clear(); Ask.input = ""; Ask.show()
                if (nav == "askdemo") lifecycleScope.launch {
                    delay(1500)
                    for (c in listOf("Suka lagu ini", "Timer tidur 30 menit", "Lirik terlalu cepat", "Ke reff", "Lagu apa ini?", "Streak aku berapa?", "Lagu teratas bulan ini?", "Cari Hindia pelan")) {
                        Ask.send(c); delay(2300)
                    }
                }
            }
            "mhome", "mhstreak", "mhmem", "mhcelebrate", "mhcelebauto", "remtest", "mhlens0", "mhlens", "mhlens2", "mhlensd" -> {
                // Beranda musik / Streak / Kenang-kenangan: --es fix <pola> --es today yyyy-MM-dd --ez data true
                Dm.page = "home"
                Sq.noFocus = true
                Stats.dbgFixture(i?.getStringExtra("fix") ?: "none", i?.getStringExtra("today"), i?.getBooleanExtra("data", false) ?: false, markCeleb = nav != "mhcelebauto")
                when (nav) {
                    "mhome" -> Mh.open("all")
                    "mhlens0", "mhlens", "mhlens2", "mhlensd" -> {
                        // lensa kaca bilah tab dipaksa: 0 = diam di Beranda, 1 = terangkat di tab 1, 2 = di antara Cari & Pustaka, d = diseret cepat (meregang)
                        Mh.open("all")
                        LensDbg.lift = if (nav == "mhlens0") 0f else 1f
                        LensDbg.at = when (nav) { "mhlens2" -> .5f; "mhlensd" -> .64f; "mhlens" -> .375f; else -> .125f }
                        LensDbg.vel = if (nav == "mhlensd") 2600f else 0f
                    }
                    "mhstreak" -> Mh.open("streak")
                    "mhmem" -> Mh.open("mem")
                    "mhcelebrate" -> Mh.celeb = true
                    "remtest" -> lifecycleScope.launch { delay(500); val ok = Reminder.fire(this@MainActivity, true); Log.i("DMTEST", "remtest fire=$ok") }
                }
            }
            "heroout0", "heroout1", "heroout3" -> {
                // outline putih teks hero: 0 = sembunyi, 1 = tipis, 3 = tebal
                Dm.page = "home"
                Dm.heroOutline = nav != "heroout0"
                Dm.heroOutW = if (nav == "heroout3") 2 else if (nav == "heroout1") 0 else 1
            }
            "hpanel", "hpmusic", "hpmusic1", "hpmusic2", "hpfriends" -> {
                // panel tambahan halaman utama (karakter disembunyikan) + panel besar mode musik (slide 0/1/2)
                Dm.page = "home"; Dm.hideChar = true; Dm.homePanels = true
                Dm.heroMode = if (nav == "hpanel") 0 else 1
                Stats.dbgFixture(i?.getStringExtra("fix") ?: "s45", i?.getStringExtra("today"), i?.getBooleanExtra("data", true) ?: true)
                hpSlide = when (nav) { "hpmusic1" -> 1; "hpmusic2" -> 2; else -> 0 }
                if (nav == "hpfriends") {
                    Friends.dbgFake = true
                    Friends.list = listOf(
                        FP("u1", "Aiko", "aiko", "", "", true, true, true, "Sakura Breeze", "waguri", 5L),
                        FP("u2", "Rin", "rin", "", "", true, true, false, "", "", 20L),
                        FP("u3", "Mochi", "mochi", "", "", false, false, false, "", "", 4000L),
                        FP("u4", "Hana", "hana", "", "", true, false, false, "", "", 9000L)
                    )
                }
            }
            "remalarm" -> {
                // alarm pengingat 2 menit lagi (uji alarm sungguhan)
                Dm.page = "home"
                Stats.dbgFixture(i?.getStringExtra("fix") ?: "none", i?.getStringExtra("today"), false)
                val c = java.util.Calendar.getInstance(); c.add(java.util.Calendar.MINUTE, 2)
                Stats.setReminder(true, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
                Log.i("DMTEST", "remalarm diatur ${c.get(java.util.Calendar.HOUR_OF_DAY)}:${c.get(java.util.Calendar.MINUTE)} sekarang=${java.util.Calendar.getInstance().time}")
            }
            "cloudflow" -> { Dm.page = "home"; CloudTest.run() }
            "friendsflow" -> { Dm.page = "home"; FriendsTest.run() }
            "friendsui" -> { Dm.page = "home"; FriendsTest.setupUi() }
            "friends" -> Dm.page = "friends"
            "fsearch" -> Dm.page = "fsearch"
            "dbgsess" -> Log.i("DMTEST", "sess=${Dm.sess} cloud=${Cloud.enabled}/${Cloud.signedIn} stats=${Stats.loaded}")
            "light" -> { Dm.dark = false; Dm.page = "home" }
            "nogl" -> { Dm.glass = false; Dm.page = "home" }
            else -> Dm.page = "home"
        }
    }
}
