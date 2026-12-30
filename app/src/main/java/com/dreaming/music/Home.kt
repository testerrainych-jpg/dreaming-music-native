package com.dreaming.music

import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

private val TW_EASE = CubicBezierEasing(.42f, 0f, .58f, 1f)

/** Teks vertikal (writing-mode: vertical-rl): putar 90 derajat searah jarum jam. */
fun Modifier.vertical(): Modifier = this.layout { m, c ->
    val p = m.measure(androidx.compose.ui.unit.Constraints())
    layout(p.height, p.width) {
        p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = 90f }
    }
}

/** Avatar bulat dari gambar karakter (.av pada web). */
@Composable
fun CharAvatar(modifier: Modifier) {
    val pal = LocalPal.current
    val custom = Dm.charBmp
    val def = Dm.defChar
    val photo = Prof.photo   // foto profil kustom (per akun) menggantikan gambar karakter di semua avatar
    Canvas(modifier.clip(CircleShape).background(pal.ch)) {
        if (photo != null) {
            drawCover(photo, 0f, 0f, size.width, size.height, .5f, .5f)
        } else if (custom != null) {
            drawCover(custom, 0f, 0f, size.width, size.height, .5f, 0f)
        } else {
            val w = size.width * 1.7f
            val h = w * def.height / def.width
            val ox = (size.width - w) * .02f
            drawImage(
                def,
                srcOffset = IntOffset.Zero, srcSize = IntSize(def.width, def.height),
                dstOffset = IntOffset(ox.toInt(), 0), dstSize = IntSize(w.toInt(), h.toInt()),
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

@Composable
fun Sparkle(x: Float, y: Float, size: Float, tw: State<Float>) {
    val pal = LocalPal.current
    T(
        "+", size, color = pal.p, weight = 700, lh = size,
        modifier = Modifier.at(x, y).graphicsLayer {
            val v = tw.value
            val s = 1f - .45f * v
            scaleX = s; scaleY = s; rotationZ = 25f * v; alpha = 1f - .5f * v
        }
    )
}

@Composable
fun DiamondSpark(x: Float, y: Float, size: Float, tw: State<Float>, inv: Boolean = false) {
    val pal = LocalPal.current
    val path = remember { Path().apply {
        moveTo(12f, 0f); cubicTo(12f, 7f, 17f, 12f, 24f, 12f); cubicTo(17f, 12f, 12f, 17f, 12f, 24f)
        cubicTo(12f, 17f, 7f, 12f, 0f, 12f); cubicTo(7f, 12f, 12f, 7f, 12f, 0f); close()
    } }
    Canvas(
        Modifier.at(x, y).size(size.dp).graphicsLayer {
            val v = if (inv) 1f - tw.value else tw.value
            val s = 1f - .45f * v
            scaleX = s; scaleY = s; rotationZ = 25f * v; alpha = 1f - .5f * v
        }
    ) {
        val k = this.size.width / 24f
        scale(k, k, pivot = Offset.Zero) { drawPath(path, pal.p) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomePage() {
    val pal = LocalPal.current
    val run = !Perf.covered.value
    // nilai animasi & jam sengaja TIDAK dibaca di komposisi (hanya lewat State di fase gambar / teks kecil):
    // kalau tidak, seluruh Beranda dirakit ulang 60x per detik dan halaman terasa macet
    val tw = rememberPingPong(1200, TW_EASE, run)
    val fl = rememberPingPong(3000, TW_EASE, run)
    val nowS = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { nowS.longValue = System.currentTimeMillis(); delay(1000) } }
    val slots = Player.homeSlots()

    Box(Modifier.size(735.dp, 1600.dp)) {
        // ----- karakter -----
        if (!Dm.hideChar) {
            val custom = Dm.charBmp
            if (custom == null) {
                Box(
                    Modifier.at(350, 276).sz(385, 480)
                        .graphicsLayer { translationY = -7f * density * fl.value; compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(0f to Color.Transparent, .1f to Color.Black, .88f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) { drawContain(Dm.defChar, 0f, 0f, size.width, size.height, .5f, 1f) }
                }
            } else {
                Box(
                    Modifier.at(385, 165).sz(350, 585)
                        .graphicsLayer { translationY = -7f * density * fl.value; compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.horizontalGradient(0f to Color.Transparent, .22f to Color.Black, 1f to Color.Black),
                                blendMode = BlendMode.DstIn
                            )
                            drawRect(
                                Brush.verticalGradient(0f to Color.Black, .9f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) { drawCover(custom, 0f, 0f, size.width, size.height, .5f, 0f) }
                }
            }
        }
        // ----- titik & kilau -----
        DotGrid(283f, 166f, 34f, 28f)
        DotGrid(684f, 686f, 34f, 28f)
        Sparkle(376f, 200f, 44f, tw); Sparkle(272f, 256f, 28f, tw); Sparkle(453f, 140f, 28f, tw)
        Sparkle(285f, 372f, 24f, tw); Sparkle(683f, 412f, 30f, tw)

        // ----- kartu ulang tahun -----
        BirthdayCard()

        // ----- tab vertikal "My Profile" -----
        Column(
            Modifier.at(675, 130).sz(45, 120).pop(1)
                .clip(RoundedCornerShape(24.dp))
                .background(if (Dm.glass) pal.glBg(Dm.glassAlphaF()) else if (pal.dk) pal.nb else Color(1f, 1f, 1f, .85f))
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            T("01.", 11f, modifier = Modifier.vertical())
            T("My Profile", 10f, modifier = Modifier.vertical())
            Ic("heart", 12f, pal.p)
        }

        // ----- kartu pemutar 1 -----
        MiniPlayerCard(slots.getOrNull(0), 0)

        // ----- teks besar + tombol -----
        HeroText()

        // ----- kartu nama -----
        Pane(Modifier.at(30, 577).sz(340, 143).pop(5), 32f, pal.cw, 2f, pal.bd) {
            T("✦", 18f, color = pal.p, weight = 700, lh = 18f, modifier = Modifier.at(21, 25).graphicsLayer { val v = tw.value; val s = 1f - .45f * v; scaleX = s; scaleY = s; rotationZ = 25f * v; alpha = 1f - .5f * v })
            T(Dm.name, 30f, color = pal.p, weight = 700, lh = 36f, softWrap = false, modifier = Modifier.at(45, 17))
            T("✦", 18f, color = pal.p, weight = 700, lh = 18f, modifier = Modifier.at(266, 24).graphicsLayer { val v = tw.value; val s = 1f - .45f * v; scaleX = s; scaleY = s; rotationZ = 25f * v; alpha = 1f - .5f * v })
            Row(Modifier.at(46, 54).width(270.dp)) {
                T("♡ " + Dm.pfBio, 14f, lh = 14f * 1.45f, rich = androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = pal.p)) { append("♡") }
                    append(" " + Dm.pfBio)
                })
            }
            Box(
                Modifier.at(44, 103).sz(96, 26).tap { Dm.page = "profile" }.clip(RoundedCornerShape(13.dp)).background(pal.p),
                contentAlignment = Alignment.Center
            ) { T("View Profile", 12f, color = Color.White) }
            T("•••", 20f, color = pal.p, ls = 2f, modifier = Modifier.at(292, 104).plainClick { openSettings() })
        }

        // ----- tombol kanan -----
        RightBtn(467f, "userplus", 6) { Dm.page = "friends" }
        Box(Modifier.at(657, 530).sz(43, 45).pop(7)) {
            Box(
                Modifier.fillMaxSize().tap { openAiChat() }.clip(RoundedCornerShape(16.dp)).background(pal.rb),
                contentAlignment = Alignment.Center
            ) { Ic("chat", 22f, Color.White) }
            Box(
                Modifier.align(Alignment.TopEnd).offset(5.dp, (-7).dp)
                    .softShadow(9.dp, pal.pd.copy(alpha = .35f), 6.dp, 2.dp)
                    .clip(RoundedCornerShape(9.dp)).background(pal.wh)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) { T("AI", 10f, color = pal.pd, weight = 700, lh = 13.5f) }
        }

        // ----- panel tambahan (hanya saat karakter disembunyikan: mengisi ruang kosong di kanan) -----
        HomeExtraPanels()

        // ----- sidebar -----
        SideBar()

        // ----- About me -----
        Pane(Modifier.at(79, 750).sz(176, 172).pop(9), 32f, pal.cw, 2f, pal.bd) {
            T("About Me", 15f, weight = 700, modifier = Modifier.at(20, 16))
            T(Dm.pfAb, 12f, lh = 12f * 1.4f, alpha = .8f, modifier = Modifier.at(20, 46).width(140.dp))
            val hs = Dm.pfHb.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(6)
            FlowRow(
                Modifier.at(20, 105).width(150.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (h in hs) Chip(h) { Ov.toast("$h ✨") }
            }
        }

        // ----- Media -----
        Pane(Modifier.at(266, 750).sz(251, 172).pop(10), 32f, pal.cw, 2f, pal.bd) {
            T("Media", 15f, weight = 700, modifier = Modifier.at(18, 16))
            Row(
                Modifier.at(178, 16).tap { Dm.page = "gallery" },
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                T("See All", 12f)
                Box(Modifier.size(16.dp).clip(CircleShape).background(pal.p), contentAlignment = Alignment.Center) { Ic("arrow", 9f, Color.White) }
            }
            val md = Dm.media
            val xs = listOf(12, 90, 169)
            for (i in 0 until 3) {
                val img = md[i]
                Canvas(
                    Modifier.at(xs[i], 47).sz(69, 96).tap(scale = .95f) { Ov.lb = i }.clip(RoundedCornerShape(14.dp))
                ) { drawCover(img, 0f, 0f, size.width, size.height) }
            }
        }

        // ----- Lagu Populer (panel leaderboard) -----
        LeaderboardPanel()

        // ----- bar bawah -----
        BottomBar(nowS)

        // ----- panel besar (carousel) -----
        Carousel()

        // ----- kartu tanggal -----
        DateCard(nowS, tw)
    }
}


@Composable
fun DotGrid(x: Float, y: Float, w: Float, h: Float) {
    val c = LocalPal.current.ch
    Canvas(Modifier.at(x, y).sz(w, h).clipToBounds()) {
        val u = 1.dp.toPx()
        var j = 0
        while (j * 10 < h) {
            var i = 0
            while (i * 10 < w) {
                drawCircle(c, 2.25f * u, Offset((5 + 10 * i) * u, (5 + 10 * j) * u))
                i++
            }
            j++
        }
    }
}

@Composable
fun Chip(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val pal = LocalPal.current
    Box(
        modifier
            .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
            .clip(RoundedCornerShape(12.dp)).background(pal.ch).padding(horizontal = 10.dp, vertical = 3.dp)
    ) { T(text, 12f, color = pal.pd, softWrap = false) }
}

private fun calMs(y: Int, mo: Int, d: Int): Long {
    val c = Calendar.getInstance()
    c.clear()
    c.set(y, mo, d)
    return c.timeInMillis
}

fun bdPercent(m: Int, d: Int): Int {
    val n = Calendar.getInstance()
    val ny = n.get(Calendar.YEAR)
    val t0 = calMs(ny, n.get(Calendar.MONTH), n.get(Calendar.DAY_OF_MONTH))
    var nx = calMs(ny, m - 1, d)
    if (nx < t0) nx = calMs(ny + 1, m - 1, d)
    val c2 = Calendar.getInstance()
    c2.timeInMillis = nx
    val lt = calMs(c2.get(Calendar.YEAR) - 1, m - 1, d)
    if (nx == lt) return 0
    return Math.round((t0 - lt).toFloat() / (nx - lt).toFloat() * 100f).coerceIn(0, 100)
}

@Composable
fun BirthdayCard() {
    val pal = LocalPal.current
    val parts = Dm.pfBd.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: 2011
    val m = (parts.getOrNull(1)?.toIntOrNull() ?: 6).coerceIn(1, 12)
    val d = (parts.getOrNull(2)?.toIntOrNull() ?: 29).coerceIn(1, 31)
    val pct = remember(Dm.pfBd) { bdPercent(m, d) }
    Pane(Modifier.at(30, 120).sz(220, 175).pop(0), 32f, pal.cw, 2f, pal.bd) {
        T("Birthday", 12f, alpha = .8f, modifier = Modifier.at(29, 26))
        T(d.toString(), 40f, color = pal.p, weight = 700, lh = 40f, modifier = Modifier.at(28, 44))
        T(MONTHS[m - 1], 12f, alpha = .8f, modifier = Modifier.at(29, 94))
        T(y.toString(), 12f, alpha = .8f, modifier = Modifier.at(29, 110))
        Chip("Personality", Modifier.at(116, 24))
        T(Dm.pfPer, 11f, lh = 11f * 1.35f, alpha = .8f, modifier = Modifier.at(116, 52).width(98.dp))
        Chip("Role", Modifier.at(116, 92))
        T(Dm.pfRole, 11f, lh = 11f * 1.35f, alpha = .8f, modifier = Modifier.at(116, 120))
        Box(Modifier.at(29, 148).sz(131, 5).clip(RoundedCornerShape(3.dp)).background(pal.ch)) {
            Box(Modifier.fillMaxSize().padding(end = (131f * (100 - pct) / 100f).dp).background(pal.p))
        }
        RoundBtn(Modifier.at(176, 136).sz(30, 30), "arrow", 15f, pal.p, Color.White) { Dm.page = "profile" }
    }
}

@Composable
fun MiniPlayerCard(t: Track?, idx: Int) {
    val pal = LocalPal.current
    val on = t != null && Player.cur == t.id
    val playing = on && Player.playing
    Pane(Modifier.at(30, 311).sz(148, 254).pop(2), 32f, pal.cw, 2f, pal.bd) {
        val img = Dm.media[0]
        Canvas(Modifier.at(28, 26).sz(93, 93).clip(RoundedCornerShape(18.dp))) { drawCover(img, 0f, 0f, size.width, size.height) }
        T(t?.t ?: "\u2014", 14f, weight = 600, softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.at(28, 128).width(92.dp))
        Box(Modifier.at(122, 127).sz(14, 14).tap { if (t != null) { t.f = !t.f; Lib.save() } }) { Ic("heart", 14f, pal.p, fill = t?.f == true) }
        T("by " + (t?.a ?: "\u2014"), 12f, alpha = .8f, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.at(28, 148).width(100.dp))
        Box(Modifier.at(26, 178).sz(24, 24).tap { Player.prev() }, contentAlignment = Alignment.Center) { Ic("prev", 15f, pal.tx) }
        RoundBtn(Modifier.at(56, 172).sz(36, 36), if (playing) "pause" else "play", 16f, pal.p, Color.White) { Player.slot(0) }
        Box(Modifier.at(106, 178).sz(24, 24).tap { Player.next() }, contentAlignment = Alignment.Center) { Ic("next", 15f, pal.tx) }
        // lapisan sendiri + dibaca saat menggambar: halaman (dan efek kacanya) tidak direkam ulang tiap posisi berubah
        Box(Modifier.at(22, 226).sz(106, 5).clip(RoundedCornerShape(3.dp)).background(pal.ch).graphicsLayer { }.drawBehind {
            val f = if (on) Player.progress.coerceIn(0f, 1f) else 0f
            drawRect(pal.p, size = androidx.compose.ui.geometry.Size(size.width * f, size.height))
        })
    }
}

@Composable
fun RightBtn(y: Float, icon: String, pop: Int, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.at(657, y).sz(43, 45).pop(pop).tap(onClick = onClick).clip(RoundedCornerShape(16.dp)).background(pal.rb),
        contentAlignment = Alignment.Center
    ) { Ic(icon, 22f, Color.White) }
}

@Composable
fun SideBar() {
    val pal = LocalPal.current
    Box(Modifier.at(26, 750).sz(42, 172).pop(8).clip(RoundedCornerShape(24.dp)).background(pal.rb)) {
        val items = listOf(
            Triple("home", 0, Dm.page == "home"),
            Triple("heart", 43, Dm.page == "playlist" && Lib.view == "fav"),
            Triple("chart", 86, Dm.page == "more"),
            Triple("gear", 129, false)
        )
        for ((ic, top, on) in items) {
            Box(
                Modifier.at(0, top).sz(42, 43).tap {
                    when (ic) {
                        "home" -> Dm.page = "home"
                        "heart" -> { Lib.view = "fav"; Dm.page = "playlist" }
                        "chart" -> Dm.page = "more"
                        else -> openSettings()
                    }
                }.clip(RoundedCornerShape(21.dp)).background(if (on) pal.pd else Color.Transparent),
                contentAlignment = Alignment.Center
            ) { Ic(ic, 19f, Color.White) }
        }
    }
}

/** Jam "Online · HH:MM:SS": hanya teks kecil ini yang dirakit ulang tiap detik. */
@Composable
private fun OnlineClock(nowS: State<Long>) {
    val cal = Calendar.getInstance().also { it.timeInMillis = nowS.value }
    fun p2(x: Int) = if (x < 10) "0$x" else "$x"
    T("Online \u00b7 ${p2(cal.get(Calendar.HOUR_OF_DAY))}:${p2(cal.get(Calendar.MINUTE))}:${p2(cal.get(Calendar.SECOND))}", 11f,
        alpha = .8f, softWrap = false, modifier = Modifier.at(73, 42))
}

@Composable
fun BottomBar(nowS: State<Long>) {
    val pal = LocalPal.current
    val year = remember { Calendar.getInstance().get(Calendar.YEAR) }
    var q by remember { mutableStateOf("") }
    Pane(Modifier.at(26, 938).sz(684, 84).pop(12), 26f, pal.nb, 0f, shadow = pal.shadow) {
        Box(
            Modifier.at(28, 22).sz(40, 40).softShadow(20.dp, pal.pd.copy(alpha = .2f), 10.dp, 2.dp)
                .clip(CircleShape).background(if (pal.dk) pal.ch else Color.White)
        ) { Box(Modifier.at(14, 14).sz(12, 12).clip(CircleShape).background(pal.p)) }
        T("Active", 12f, weight = 700, modifier = Modifier.at(73, 24))
        OnlineClock(nowS)
        Box(Modifier.at(166, 17).sz(1, 50).background(pal.bd))
        T("Years Active", 12f, alpha = .8f, align = TextAlign.Center, modifier = Modifier.at(190, 20).width(128.dp))
        T(year.toString(), 24f, weight = 700, align = TextAlign.Center, modifier = Modifier.at(190, 32).width(128.dp))
        T("- Present", 10f, alpha = .8f, align = TextAlign.Center, modifier = Modifier.at(190, 62).width(128.dp))
        Box(Modifier.at(324, 17).sz(1, 50).background(pal.bd))
        Box(Modifier.at(374, 24).sz(165, 36).clip(RoundedCornerShape(18.dp)).background(pal.ch).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            if (q.isEmpty()) T("find your favorite", 12f, alpha = .45f, softWrap = false)
            BasicTextField(
                q, { q = it }, Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = pal.tx, fontFamily = DmFont, fontSize = 12.sp, fontWeight = FontWeight.Medium).fine(),
                cursorBrush = SolidColor(pal.p), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { val v = q.trim(); q = ""; openSearch(v, Sq.btnX, Sq.btnY) })
            )
        }
        RoundBtn(
            Modifier.at(536, 24).sz(36, 36).onGloballyPositioned { Sq.btnX = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)).x; Sq.btnY = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)).y },
            "search", 16f, pal.p, Color.White
        ) { val v = q.trim(); q = ""; openSearch(v, Sq.btnX, Sq.btnY) }
        RoundBtn(Modifier.at(610, 16).sz(52, 52), "mail", 22f, pal.p, Color.White) { openMessage() }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Carousel() {
    val pal = LocalPal.current
    val L = Dm.banners
    val music = Dm.heroMode == 1
    val n = if (music) 3 else L.size
    val big = 100000
    val st = androidx.compose.foundation.pager.rememberPagerState(initialPage = big / 2 - (big / 2) % n, pageCount = { big })
    LaunchedEffect(n, music) {
        while (true) {
            delay(if (music) 6000 else 4500)
            if (Dm.page == "home" && Ov.sheet == null) st.animateScrollToPage(st.currentPage + 1, animationSpec = tween(800, easing = CubicBezierEasing(.4f, 0f, .2f, 1f)))
        }
    }
    if (BuildConfig.DEBUG_NAV) LaunchedEffect(music) { if (music && hpSlide > 0) st.scrollToPage(st.currentPage + hpSlide) }
    val cur = st.currentPage % n
    Pane(Modifier.at(46, 1049).sz(644, 281).pop(13), 40f, pal.wh, 6f, pal.p, glassable = false, shadow = hsl(pal.h, 80f, 70f, .2f), clip = true) {
        androidx.compose.foundation.pager.HorizontalPager(st, Modifier.fillMaxSize().clip(RoundedCornerShape(34.dp))) { pg ->
            if (music) MusicHeroSlide(pg % n)
            else {
                val img = L[pg % n]
                Canvas(Modifier.fillMaxSize()) { drawCover(img, 0f, 0f, size.width, size.height) }
            }
        }
        if (!music) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp).sz(36, 36)
                .softShadow(18.dp, Color(0x33000000), 8.dp, 2.dp)
                .tap { openImageManager() }.clip(CircleShape)
                .background(if (pal.dk) hsl(pal.h, 16f, 13.5f, .85f) else Color(1f, 1f, 1f, .9f)),
            contentAlignment = Alignment.Center
        ) { Ic("edit", 17f, pal.pd) }
    }
    if (n > 1) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Row(Modifier.at(0, 1342).width(735.dp).pop(14), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)) {
            for (i in 0 until n) {
                val on = i == cur
                Box(
                    Modifier.size(18.dp)
                        .graphicsLayer { val s = if (on) 1.18f else 1f; scaleX = s; scaleY = s }
                        .clip(CircleShape).background(if (on) pal.pd else pal.dot)
                        .plainClick {
                            val delta = ((i - cur) % n + n) % n
                            scope.launch { st.animateScrollToPage(st.currentPage + (if (delta == 0) 0 else delta)) }
                        }
                )
            }
        }
    }
}

@Composable
fun DateCard(nowS: State<Long>, tw: State<Float>) {
    val pal = LocalPal.current
    val minute by remember { androidx.compose.runtime.derivedStateOf { nowS.value / 60000L } }
    val cal = remember(minute) { Calendar.getInstance().also { it.timeInMillis = minute * 60000L } }
    val title = (Dm.ttl.ifEmpty { Dm.name.trim().split(Regex("\\s+")).firstOrNull() ?: "" }).uppercase()
    val dd = cal.get(Calendar.DAY_OF_MONTH).toString() + " " + MONTHS[cal.get(Calendar.MONTH)].uppercase()
    Pane(Modifier.at(46, 1376).sz(644, 172).pop(15), 42f, pal.wh, 5f, pal.p, glassBorder = false, shadow = hsl(pal.h, 80f, 70f, .15f), clip = true) {
        Box(Modifier.at(134, 97).sz(137, 137).border(4.dp, pal.p, CircleShape))
        T(title, 52f, color = pal.p, weight = 700, lh = 60f, ls = -1f, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false,
            modifier = Modifier.at(36, 14).widthIn(max = 370.dp))
        T(dd, 27f, color = pal.p, weight = 700, lh = 30f, softWrap = false, modifier = Modifier.at(37, 70))
        Box(Modifier.at(37, 103).height(32.dp).clip(RoundedCornerShape(16.dp)).background(pal.p).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            T(cal.get(Calendar.YEAR).toString(), 24f, color = Color.White, weight = 700, lh = 32f)
        }
        DiamondSpark(418f, 36f, 44f, tw)
        DiamondSpark(456f, 14f, 26f, tw, inv = true)
        val av = Dm.avatar
        Canvas(
            Modifier.at(497, 26).sz(110, 110).softShadow(24.dp, pal.shadowStrong, 18.dp, 6.dp)
                .tap(scale = .92f) { openImageManager() }.clip(RoundedCornerShape(24.dp)).background(pal.ch)
        ) { drawCover(av, 0f, 0f, size.width, size.height) }
    }
}

@Composable
fun HeroText() {
    if (homePanelsOn()) return   // mode panel tambahan: teks "let's be friends" & pil disembunyikan
    val pal = LocalPal.current
    val nc = Dm.hideChar
    val lines = remember(Dm.heroText) {
        val l = Dm.heroText.replace("\r", "").split("\n").map { it.trim() }.toMutableList()
        while (l.isNotEmpty() && l[0].isEmpty()) l.removeAt(0)
        while (l.isNotEmpty() && l.last().isEmpty()) l.removeAt(l.size - 1)
        l.toList()
    }
    val pill = Dm.heroPill.trim()
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val shadow = if (Dm.hasBg) androidx.compose.ui.graphics.Shadow(Color(0x6B000000), Offset(0f, 2f), 16f) else null
    if (lines.isNotEmpty()) {
        val maxW = if (nc) 440f else 158f
        val txt = lines.joinToString("\n")
        val dn = dens.density
        // ---- fitHero() web, ditiru persis: mulai 45 px, turun 1 px sampai tidak "bad" (scrollHeight > 149 atau kata lebih lebar dari kotak) ----
        class Fit(val fs: Int, val lh: Float, val wrapped: List<String>?)
        val fit = remember(txt, maxW, dn, dens.fontScale) {
            fun lhOf(v: Int) = Math.round(v * 49f / 45f * 10f) / 10f   // toFixed(1)
            fun style(v: Int) = TextStyle(fontFamily = DmFont, fontSize = v.sp, fontWeight = FontWeight.Bold).fine()
            fun wOf(str: String, v: Int): Float {
                val r = measurer.measure(androidx.compose.ui.text.AnnotatedString(str), style(v), softWrap = false, maxLines = 1)
                return (r.getLineRight(0) - r.getLineLeft(0)) / dn
            }
            fun wrap(v: Int): List<String> {
                val out = ArrayList<String>()
                for (src in lines) {
                    var cur = ""
                    for (w in src.split(Regex("\\s+"))) {
                        if (w.isEmpty()) continue
                        val cand = if (cur.isEmpty()) w else "$cur $w"
                        if (cur.isEmpty() || wOf(cand, v) <= maxW + .02f) cur = cand else { out.add(cur); cur = w }
                    }
                    out.add(cur)
                }
                return out
            }
            fun bad(v: Int): Boolean {
                val ls = wrap(v)
                val lh = lhOf(v)
                val widest = ls.maxOf { wOf(it, v) }
                if (Math.round(widest) > maxW + 1f && widest > maxW) return true
                // tinggi scroll Chrome: kotak garis + area glyph baris terakhir (ascent/descent dibulatkan)
                // zoom teks WebView (skala font sistem): ukuran font & tinggi baris ikut dikalikan zt
                val zt = dens.fontScale
                val vz = v * zt; val lz = lh * zt
                fun rd(x: Float) = Math.floor((x + .5f).toDouble()).toFloat()
                var a = rd(1.05f * vz); var d = rd(.35f * vz)
                if (d < .35f * vz && a >= 1f) { d += 1f; a -= 1f }
                val base = a + Math.floor(((lz - a - d) / 2f).toDouble()).toFloat()
                val n = ls.size
                val sh = Math.round(Math.max(n * lz, (n - 1) * lz + base + d))
                return sh > 149
            }
            var f = 45; var g = 0
            while (f > 16 && g++ < 40 && bad(f)) f--
            if (bad(f)) Fit(f, lhOf(f), null) else Fit(f, lhOf(f), wrap(f))
        }
        val body = fit.wrapped?.joinToString("\n") ?: txt
        val outline = Color.White
        val showOut = Dm.heroOutline
        Box(Modifier.at(216, 308).then(if (fit.wrapped == null) Modifier.widthIn(max = maxW.dp) else Modifier).pop(3)) {
            if (showOut) {
                // outline putih: salinan teks putih digeser melingkar (radius 2 px desain = "Sedang"), lalu teks berwarna di atasnya
                val R = when (Dm.heroOutW) { 0 -> 1f; 2 -> 3.5f; else -> 2f }
                for (i in 0 until 16) {
                    val ang = i * Math.PI * 2 / 16
                    T(body, fit.fs.toFloat(), color = outline, weight = 700, lh = fit.lh, softWrap = fit.wrapped == null, shadow = if (i == 0) shadow else null,
                        modifier = Modifier.offset((R * Math.cos(ang)).toFloat().dp, (R * Math.sin(ang)).toFloat().dp))
                }
                T(body, fit.fs.toFloat(), color = pal.p, weight = 700, lh = fit.lh, softWrap = fit.wrapped == null)
            } else {
                // tanpa outline: hanya teks berwarna (bayangan tetap ikut agar terbaca di atas gambar latar)
                T(body, fit.fs.toFloat(), color = pal.p, weight = 700, lh = fit.lh, softWrap = fit.wrapped == null, shadow = shadow)
            }
        }
    }
    if (pill.isNotEmpty()) {
        val maxP = if (nc) 400f else 236f
        val fsP = remember(pill, maxP, dens.density) {
            var f = 33
            var g = 0
            while (f > 13 && g++ < 30) {
                val w = measurer.measure(pill, TextStyle(fontFamily = DmFont, fontSize = f.sp, fontWeight = FontWeight.SemiBold).fine(), softWrap = false, maxLines = 1).size.width
                if (w <= with(dens) { (maxP - 44f).dp.toPx() } + 1f) break
                f--
            }
            f
        }
        Box(
            Modifier.at(203, 463).height(46.dp).widthIn(min = 184.dp, max = maxP.dp).pop(4)
                .tap { Ov.toast((Dm.heroPill.trim().ifEmpty { "onii-chan" }) + "~ \u2661") }
                .clip(RoundedCornerShape(23.dp)).background(pal.p).padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center
        ) { T(pill, fsP.toFloat(), color = Color.White, weight = 600, softWrap = false, maxLines = 1) }
    }
}
