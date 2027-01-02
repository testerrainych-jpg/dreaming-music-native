package com.dreaming.music

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

private var lastWinBg = 0

@Composable
fun App() {
    val pal = remember(Dm.hue, Dm.dark) { Pal(Dm.hue.toFloat(), Dm.dark) }
    val dens0 = LocalDensity.current
    val dens = remember(dens0.density, dens0.fontScale) { Density(dens0.density, dens0.fontScale) }   // WebView Android menskalakan semua teks dengan skala font sistem; native ikut sama
    CompositionLocalProvider(LocalPal provides pal, LocalDensity provides dens, LocalFnt provides IslFnt) {
        val view = LocalView.current
        // web: bars() memakai warna rata-rata tepi atas+bawah gambar latar (uiEdge) bila ada gambar latar, bila tidak warna --bg
        val bgb = Dm.bgBmp
        val cfg = androidx.compose.ui.platform.LocalConfiguration.current
        val edge = remember(bgb, Dm.hasBg, Dm.bgDim, Dm.dark, cfg.screenWidthDp, cfg.screenHeightDp) {
            if (Dm.hasBg && bgb != null) bgEdge(bgb, cfg.screenWidthDp.toFloat(), cfg.screenHeightDp.toFloat(), Dm.bgDim / 100f, Dm.dark) else null
        }
        // bilah sistem: warna halaman, bercampur halus ke warna pemutar mengikuti kemajuan morph (dan kembali saat ditarik turun)
        val baseBar = if (Pst.screen != 0) androidx.compose.ui.graphics.Color(0xFF0A0A0B) else (edge?.first ?: pal.bg)
        val lightBase = if (Pst.screen != 0) false else if (edge != null) !edge.second else !pal.dk
        val baseS = androidx.compose.runtime.rememberUpdatedState(baseBar)
        val lightS = androidx.compose.runtime.rememberUpdatedState(lightBase)
        val applyBars = remember(view) {
            {
                val w = (view.context as? Activity)?.window
                if (w != null) {
                    val k = minOf(Np.g.value, 1f - (Np.dragPx / (.3f * Dm.rootH.coerceAtLeast(1f))).coerceIn(0f, 1f))
                    val c = (if (k <= .002f) baseS.value else mixC(baseS.value, Np.barTone, k)).toArgb()
                    if (w.statusBarColor != c) w.statusBarColor = c
                    if (w.navigationBarColor != c) w.navigationBarColor = c
                    // bilah sistem disembunyikan: pita di sekitar lubang kamera memakai warna yang sama dengan halaman
                    if (lastWinBg != c) { lastWinBg = c; w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(c)) }
                    val light = if (k > .5f) false else lightS.value
                    val ctl = WindowCompat.getInsetsController(w, view)
                    if (ctl.isAppearanceLightStatusBars != light) ctl.isAppearanceLightStatusBars = light
                    if (ctl.isAppearanceLightNavigationBars != light) ctl.isAppearanceLightNavigationBars = light
                }
            }
        }
        SideEffect { applyBars() }
        // Bilah sistem disembunyikan (mode penuh), jadi warnanya cukup ditulis saat keadaan berubah, bukan tiap frame animasi:
        // menulis latar jendela tiap frame memaksa seluruh jendela digambar ulang dan membuat morph tersendat.
        LaunchedEffect(applyBars) {
            androidx.compose.runtime.snapshotFlow { val g = Np.g.value; Triple(if (g <= .002f) 0 else if (g >= .98f) 2 else 1, Np.dragPx > 0f, Np.barTone) }
                .collect { if (Np.fx and 1 == 0) applyBars() }
        }
        LaunchedEffect(Unit) { delay(1300); Dm.splash = false; if (Dm.sess.isNotEmpty()) Dm.pageKick++ }
        // Penjaga: catat proses yang mati karena crash native/ANR, tampilkan crash tertunda, cek pembaruan (sekali per sesi masuk)
        val loggedIn = Dm.sess.isNotEmpty()
        LaunchedEffect(loggedIn) { if (loggedIn) { delay(3200); try { Guard.onLaunch() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Guard.err("onLaunch", e) } } }
        BackHandler(enabled = Dm.page != "home") { Dm.page = if (Dm.page == "fsearch") "friends" else "home" }
        Box(
            Modifier.fillMaxSize()
                .onSizeChanged { Dm.rootW = it.width.toFloat(); Dm.rootH = it.height.toFloat() }
                .trackTaps()
                .background(pal.bg)
        ) {
            // blur sungguhan untuk lembar kaca: konten di belakang direkam hanya selama lembar terbuka (tutup + sisa animasi)
            val bdApp = rememberBackdrop()
            var bdOn by remember { mutableStateOf(false) }
            val sheetUp = KnSh.content != null || Ov.sheet != null
            LaunchedEffect(sheetUp, Dm.glass) { if (sheetUp && Dm.glass) bdOn = true else { delay(520); bdOn = false } }
            CompositionLocalProvider(LocalAppBd provides (if (bdOn) bdApp else null)) {
                Box(Modifier.fillMaxSize().then(if (bdOn) Modifier.backdropSource(bdApp) else Modifier)) {
                    // di dalam sumber backdrop TIDAK boleh ada yang menggambar backdrop yang sama:
                    // node yang menggambar dirinya sendiri = rekursi tak hingga di libhwui (SIGSEGV)
                    CompositionLocalProvider(LocalAppBd provides null) {
                        AppBackdrop()
                        // halaman utama bergeser sedikit ke kiri saat halaman musik masuk (paralaks push iOS)
                        Box(Modifier.fillMaxSize().graphicsLayer { if (Sq.push) translationX = -.28f * size.width * Sq.prog.value }) { MainContent() }
                        LightboxHost()
                        AiHost()
                        SearchHost()
                        AskHost()
                        NowPlayingHost()
                        PosterHost()
                    }
                }
                KnSheetHost()
                SheetHost()
                AiCropHost()
                KenangHost()
                if (Dm.sess.isEmpty()) LoginScreen()
                ToastHost()
                SplashHost()
                if (Dm.cal) CalScreen()
            }
        }
    }
}

@Composable
fun AppBackdrop() {
    val bgb = Dm.bgBmp
    if (Dm.hasBg && bgb != null) {
        Canvas(Modifier.fillMaxSize()) {
            drawCover(bgb, 0f, 0f, size.width, size.height)
            val dim = Dm.bgDim / 100f
            drawRect(if (Dm.dark) Color.Black.copy(alpha = dim) else Color.White.copy(alpha = dim))
        }
    }
}

internal fun DrawScope.glowBlob(cx: Float, cy: Float, rx: Float, ry: Float, color: Color, stop: Float) {
    val c = Offset(size.width * cx, size.height * cy)
    val rxp = size.width * rx
    val ryp = size.height * ry
    withTransform({ scale(1f, ryp / rxp, pivot = c) }) {
        drawRect(
            Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = c, radius = rxp * stop),
            topLeft = Offset(-size.width, -size.height * 6f),
            size = Size(size.width * 3f, size.height * 14f)
        )
    }
}

@Composable
fun MainContent() {
    val pal = LocalPal.current
    // tiap halaman punya posisi gulir sendiri yang mulai dari atas pada frame yang sama (tidak lagi "meluncur" dari posisi halaman sebelumnya)
    val scroll = remember(Dm.page) { androidx.compose.foundation.ScrollState(0) }
    LaunchedEffect(Dm.pageKick) { scroll.animateScrollTo(0) }
    // pindah halaman = larut silang ala iOS: halaman lama tetap tampil sampai yang baru siap lalu memudar keluar (tidak ada layar kosong sesaat).
    // Tiap halaman memegang "kick" miliknya sendiri supaya animasi masuk (pop) halaman yang sedang keluar tidak ikut diulang dari nol.
    val held = remember { HashMap<String, Int>() }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val w = if (maxWidth > 1000.dp) 480.dp else maxWidth
        val base = LocalDensity.current
        val k = w.value / 735f
        LaunchedEffect(Dm.testScroll) {
            if (Dm.testScroll > 0) scroll.scrollTo((Dm.testScroll * base.density * k).toInt())
        }
        // seperti web: #app berukuran 735 px lalu transform:scale(w/735) -> tata letak dalam satuan desain, tepi/teks diskalakan pecahan
        Column(Modifier.width(w).fillMaxHeight().verticalScroll(scroll)) {
            ScaledCanvas(k) {
                Box(
                    Modifier.width(735.dp).drawBehind {
                        if (Dm.glass && !Dm.hasBg) {
                            val h = pal.h
                            glowBlob(.12f, .06f, .62f, .36f, hsl(h, 88f, 64f, .30f), .72f)
                            glowBlob(.96f, .38f, .58f, .34f, hsl(h + 38f, 82f, 62f, .22f), .74f)
                            glowBlob(.24f, .96f, .70f, .40f, hsl(h - 32f, 82f, 60f, .20f), .76f)
                        }
                    }
                ) {
                    androidx.compose.animation.Crossfade(Dm.page, animationSpec = tween(260, easing = Motion.Standard), label = "pgx") { pg ->
                        if (pg == Dm.page) held[pg] = Dm.pageKick
                        val kick = held[pg] ?: Dm.pageKick
                        androidx.compose.runtime.CompositionLocalProvider(LocalPageKick provides kick) {
                            when (pg) {
                                "profile" -> ProfilePage()
                                "gallery" -> GalleryPage()
                                "playlist" -> PlaylistPage()
                                "more" -> MorePage()
                                "friends" -> FriendsPage()
                                "fsearch" -> FriendSearchPage()
                                else -> HomePage()
                            }
                        }
                    }
                    NavBar()
                }
            }
        }
    }
}

/** Mengukur isi tanpa batas lalu menampilkannya dengan skala [k] (asal kiri-atas), ukuran terlapor = ukuran setelah skala. */
@Composable
fun ScaledCanvas(k: Float, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalCanvasK provides k) {
        androidx.compose.ui.layout.Layout(content = content) { ms, _ ->
            val pls = ms.map { it.measure(androidx.compose.ui.unit.Constraints()) }
            val w = Math.round((pls.maxOfOrNull { it.width } ?: 0) * k)
            val h = Math.round((pls.maxOfOrNull { it.height } ?: 0) * k)
            layout(w, h) {
                pls.forEach {
                    it.placeWithLayer(0, 0) {
                        scaleX = k; scaleY = k
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    }
                }
            }
        }
    }
}

@Composable
fun NavBar() {
    val pal = LocalPal.current
    Pane(Modifier.at(12, 36).sz(710, 68).pop(0), 26f, pal.nb, 0f, shadow = hsl(pal.h, 80f, 70f, .12f)) {
        Box(
            Modifier.at(16, 18).sz(32, 32).tap { Dm.page = "home" }.clip(RoundedCornerShape(10.dp)).background(pal.ch),
            contentAlignment = Alignment.Center
        ) { Ic("grid", 20f, pal.p) }
        Row(Modifier.at(66, 14)) {
            for ((lab, id) in listOf("Home" to "home", "Profile" to "profile", "Gallery" to "gallery", "Playlist" to "playlist", "More" to "more")) {
                val on = Dm.page == id
                // pil tab aktif memudar masuk/keluar (bukan berganti seketika); diam = persis seperti semula
                val v = androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, tween(260, easing = Motion.Standard), label = "nbt")
                Box(
                    Modifier.height(40.dp).tap { Dm.page = id }
                        .drawBehind { if (v.value > .002f) drawRoundRect(pal.ch, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()), alpha = v.value) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) { T(lab, 15f, color = if (v.value <= .002f) pal.tx else if (v.value >= .998f) pal.pd else mixC(pal.tx, pal.pd, v.value), softWrap = false) }
            }
        }
        CharAvatar(Modifier.at(445, 8).sz(52, 52).tap { Dm.page = "profile" }.border(3.dp, pal.ch, CircleShape))
        Box(Modifier.at(527, 22).sz(24, 24).tap { openMessage() }) { Ic("mail", 24f, pal.tx) }
        Box(Modifier.at(567, 22).sz(24, 24).tap {
            Ov.toast("🔔 ${Lib.tracks.size} lagu · ${Dm.todos.count { !it.d }} tugas belum selesai")
        }) { Ic("bell", 24f, pal.tx) }
        RoundBtn(Modifier.at(608, 18).sz(32, 32), "plus", 18f, pal.p, Color.White) { Pick.audio { Lib.addAudio(it) } }
        Box(Modifier.at(664, 22).sz(24, 24).tap { openSettings() }) { Ic("menu", 24f, pal.tx) }
    }
}

@Composable
fun SplashHost() {
    val pal = LocalPal.current
    val a by animateFloatAsState(if (Dm.splash) 1f else 0f, tween(600), label = "splash")
    if (a > 0.01f) {
        val inf = rememberInfiniteTransition(label = "hb")
        val s by inf.animateFloat(1f, 1.15f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "hbs")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }.background(pal.bg).plainClick { }, contentAlignment = Alignment.Center) {
            T("HELLO!", 34f, color = pal.p, weight = 700, modifier = Modifier.graphicsLayer { scaleX = s; scaleY = s })
        }
    }
}


/** Terjemahan uiEdge() web: gambar latar digambar "cover" ke kanvas 40 px lebar dengan rasio layar, rata-rata 6% baris atas + 6% baris bawah,
 *  lalu dicampur dengan redaman (gelap: dikalikan 1-dim; terang: dicampur putih). Mengembalikan (warna, apakah gelap). */
fun bgEdge(img: androidx.compose.ui.graphics.ImageBitmap, vw: Float, vh: Float, dv: Float, dk: Boolean): Pair<Color, Boolean>? {
    return try {
        val src = img.asAndroidBitmap()
        val W = 40
        val H = Math.max(40, Math.round(W * Math.max(1f, vh) / Math.max(1f, vw)))
        val bm = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bm)
        val iw = src.width.toFloat(); val ih = src.height.toFloat()
        val k = Math.max(W / iw, H / ih)
        val dw = iw * k; val dh = ih * k
        val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        cv.drawBitmap(src, null, android.graphics.RectF((W - dw) / 2f, (H - dh) / 2f, (W - dw) / 2f + dw, (H - dh) / 2f + dh), p)
        val bh = Math.max(2, Math.round(H * .06f))
        val px = IntArray(W * bh)
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0
        for (y0 in intArrayOf(0, H - bh)) {
            bm.getPixels(px, 0, W, 0, y0, W, bh)
            for (c in px) { r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++ }
        }
        r /= n; g /= n; b /= n
        if (dk) { r *= 1 - dv; g *= 1 - dv; b *= 1 - dv } else { r = r * (1 - dv) + 255 * dv; g = g * (1 - dv) + 255 * dv; b = b * (1 - dv) + 255 * dv }
        fun q(v: Double) = Math.max(0, Math.min(255, Math.round(v).toInt()))
        val rr = q(r); val gg = q(g); val bb = q(b)
        bm.recycle()
        Pair(Color(rr, gg, bb), (.299 * rr + .587 * gg + .114 * bb) < 140)
    } catch (e: Throwable) { null }
}
