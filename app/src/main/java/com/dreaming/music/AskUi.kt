package com.dreaming.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// ============ halaman asisten "Tanya Dreaming" ============

private val ASK_DOT = Color(0xFF3B82F6)
private val ASK_RED = Color(0xFFFF4D5E)

@Composable
fun AskHost() {
    val prog = remember { Animatable(0f) }
    LaunchedEffect(Ask.open) {
        if (Ask.open) {
            androidx.compose.runtime.withFrameNanos { }
            prog.animateTo(1f, tween(380, easing = Motion.EmphasizedDecel))
        } else prog.animateTo(0f, tween(220, easing = Motion.StandardAccel))
    }
    val gone by remember { derivedStateOf { !Ask.open && prog.value <= .002f } }
    if (gone) return
    val pal = LocalPal.current
    val kb = LocalSoftwareKeyboardController.current
    val fman = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    BackHandler(enabled = Ask.open) { if (focused) { kb?.hide(); fman.clearFocus() } else Ask.hide() }
    val sheetOn = KnSh.content != null || Ov.sheet != null
    LaunchedEffect(sheetOn) { if (sheetOn) { fman.clearFocus(); kb?.hide() } }
    LaunchedEffect(Ask.open) { if (!Ask.open) { fman.clearFocus(); kb?.hide() } }
    val bd = rememberBackdrop()
    val bgb = Dm.bgBmp
    val st = rememberLazyListState()
    val hasMini = Lib.tr(Player.cur) != null
    val miniA by animateFloatAsState(if (hasMini && !focused) 1f else 0f, spring(dampingRatio = .9f, stiffness = 420f), label = "askMini")
    val empty = Ask.msgs.isEmpty()
    LaunchedEffect(Ask.scrollTick) {
        if (Ask.msgs.isNotEmpty()) { delay(40); try { st.animateScrollToItem(Ask.msgs.lastIndex) } catch (e: Throwable) { } }
    }
    Box(
        Modifier.fillMaxSize().plainClick { }.graphicsLayer {
            val v = prog.value.coerceIn(0f, 1f)
            alpha = v
            translationY = (1f - v) * 28f * density
        }
    ) {
        Box(
            Modifier.fillMaxSize().backdropSource(bd).background(pal.bg).drawBehind {
                if (Dm.glass && !Dm.hasBg) {
                    val h = pal.h
                    glowBlob(.12f, .06f, .62f, .36f, hsl(h, 88f, 64f, .30f), .72f)
                    glowBlob(.96f, .38f, .58f, .34f, hsl(h + 38f, 82f, 62f, .22f), .74f)
                    glowBlob(.24f, .96f, .70f, .40f, hsl(h - 32f, 82f, 60f, .20f), .76f)
                }
            }
        ) {
            if (Dm.hasBg && bgb != null) Canvas(Modifier.fillMaxSize()) {
                drawCover(bgb, 0f, 0f, size.width, size.height)
                drawRect(if (pal.dk) Color(9 / 255f, 13 / 255f, 22 / 255f, .76f) else Color(1f, 1f, 1f, .74f))
            }
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().align(Alignment.TopCenter)) {
                if (empty) {
                    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 112.dp)) {
                        T(Mh.greeting(), 34f, weight = 700, lh = 40f)
                        T("Ada yang bisa aku bantu?", 34f, weight = 700, lh = 40f, alpha = .42f)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(), st,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 66.dp, bottom = 168.dp)
                    ) {
                        items(Ask.msgs, key = { System.identityHashCode(it) }) { m -> AskBubble(m) }
                    }
                }
            }
        }
        // ----- bilah atas -----
        Box(
            Modifier.fillMaxWidth().height(84.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(pal.bg.copy(alpha = .99f), pal.bg.copy(alpha = .97f), Color.Transparent)))
        )
        Box(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().align(Alignment.TopCenter).padding(start = 12.dp, end = 12.dp, top = 8.dp).height(44.dp)
        ) {
            AskCircle("back", Modifier.align(Alignment.CenterStart), bd) { kb?.hide(); fman.clearFocus(); Ask.hide() }
            T("Tanya $ASK_NAME", 17f, weight = 700, align = TextAlign.Center, maxLines = 1, modifier = Modifier.align(Alignment.Center))
            if (empty) AskCircle(null, Modifier.align(Alignment.CenterEnd), bd, glyph = "?") { Ask.say(AskBrain.help()) }
            else AskCircle("trash", Modifier.align(Alignment.CenterEnd), bd) { Ask.clear() }
        }
        // ----- saran bergulir + kolom ketik -----
        val bp = (12f + 70f * miniA).dp
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = bp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (empty) {
                AskMarquee(ASK_SUGGEST_A, 26f, false) { Ask.send(it) }
                AskMarquee(ASK_SUGGEST_B, 20f, true) { Ask.send(it) }
            }
            AskInput(bd, kb, fman) { focused = it }
        }
        if (miniA > .01f) KnMini(
            Modifier.widthIn(max = 520.dp).align(Alignment.BottomCenter).padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
                .graphicsLayer { alpha = miniA; translationY = (1f - miniA) * 40f * density }
                .then(if (miniA < .5f) Modifier.blockTouches() else Modifier),
            bd
        )
    }
}

@Composable
private fun AskCircle(icon: String?, modifier: Modifier, bd: Backdrop, glyph: String = "", onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        modifier.size(44.dp)
            .panel(22f, pal.nb, borderW = if (Dm.glass) 1f else 0f, borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .18f), shBlur = 16f, shDy = 4f, backdrop = bd)
            .tap(scale = .92f) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) KIc(icon, 20f, pal.tx, sw = 2.2f) else T(glyph, 19f, weight = 700, align = TextAlign.Center)
    }
}

@Composable
private fun AskInput(bd: Backdrop, kb: androidx.compose.ui.platform.SoftwareKeyboardController?, fman: androidx.compose.ui.focus.FocusManager, onFocus: (Boolean) -> Unit) {
    val pal = LocalPal.current
    val can = Ask.input.isNotBlank()
    val sa by animateFloatAsState(if (can) 1f else 0f, spring(dampingRatio = .72f, stiffness = 520f), label = "askSend")
    val go = { if (Ask.input.isNotBlank()) { Ask.send(Ask.input) } }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(54.dp)
            .panel(27f, pal.nb, borderW = if (Dm.glass) 1f else 0f, borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, backdrop = bd)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            if (Ask.input.isEmpty()) T("Tanya atau suruh sesuatu", 16f, alpha = .55f, maxLines = 1, softWrap = false)
            BasicTextField(
                Ask.input, { Ask.input = it },
                Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) },
                textStyle = TextStyle(color = pal.tx, fontFamily = DmFont, fontSize = 16.sp, fontWeight = FontWeight.Medium).fine(),
                cursorBrush = SolidColor(pal.tx), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { go() })
            )
        }
        Box(
            Modifier.size(40.dp).graphicsLayer { alpha = sa; scaleX = .6f + .4f * sa; scaleY = .6f + .4f * sa }
                .then(if (can) Modifier.tap(scale = .9f) { go() } else Modifier.blockTouches())
                .clip(CircleShape).background(pal.p),
            contentAlignment = Alignment.Center
        ) { KIc("send", 19f, Color.White, sw = 2.4f) }
    }
}

/** Baris saran yang bergulir sendiri (isi diulang dua kali, loncat setengah panjang supaya tanpa putus). */
@Composable
private fun AskMarquee(items: List<String>, speedDp: Float, reverse: Boolean, onPick: (String) -> Unit) {
    val pal = LocalPal.current
    val sc = rememberScrollState()
    val dn = LocalDensity.current.density
    var vw by remember { mutableIntStateOf(0) }
    LaunchedEffect(items, reverse, vw) {
        if (vw <= 0) return@LaunchedEffect
        while (sc.maxValue <= 0 || sc.maxValue == Int.MAX_VALUE) androidx.compose.runtime.withFrameNanos { }
        val period = (sc.maxValue + vw) / 2f
        if (period <= 1f) return@LaunchedEffect
        var pos = if (reverse) period * .5f else 0f
        var last = 0L
        while (true) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            if (last != 0L) {
                val dt = ((now - last) / 1e9f).coerceAtMost(.1f)
                pos += (if (reverse) -1f else 1f) * speedDp * dn * dt
                if (pos >= period) pos -= period
                if (pos < 0f) pos += period
                sc.scrollTo(pos.roundToInt())
            }
            last = now
        }
    }
    Box(
        Modifier.fillMaxWidth().height(40.dp).onSizeChanged { vw = it.width }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, .07f to Color.Black, .93f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        Row(
            Modifier.horizontalScroll(sc, enabled = false).padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            for (k in 0 until 2) for (s in items) {
                Box(
                    Modifier.height(40.dp).tap(scale = .94f) { onPick(s) }.panel(20f, pal.ch, noShadow = true).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) { T(s, 14.5f, softWrap = false, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun AskBubble(m: AskMsg) {
    val ap = remember { Animatable(if (m.shown) 1f else 0f) }
    LaunchedEffect(Unit) { if (!m.shown) { m.shown = true; ap.animateTo(1f, tween(320, easing = Motion.EmphasizedDecel)) } }
    Box(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer {
            alpha = ap.value
            translationY = (1f - ap.value) * 14f * density
            val s = .97f + .03f * ap.value
            scaleX = s; scaleY = s
        }
    ) { if (m.mine) AskMine(m) else AskTheirs(m) }
}

@Composable
private fun AskMine(m: AskMsg) {
    val pal = LocalPal.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Box(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)).background(pal.p).padding(horizontal = 16.dp, vertical = 11.dp)
        ) { T(m.text, 15.5f, color = Color.White, lh = 21f) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskTheirs(m: AskMsg) {
    val pal = LocalPal.current
    Column(Modifier.fillMaxWidth().panel(22f, pal.ch, noShadow = true).padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ASK_DOT))
            T(if (m.typing) "Berpikir" else "Selesai", 12.5f, alpha = .72f, weight = 600)
        }
        if (m.typing) AskDots()
        else {
            if (m.text.isNotEmpty()) T(m.text, 15.5f, lh = 22f, modifier = Modifier.padding(top = 9.dp))
            val c = m.card
            if (c != null) AskTrackCard(c)
            val chips = m.chips
            val u = m.undo
            val np = c != null && c.id > 0 && c.id == Player.cur
            if (chips.isNotEmpty() || np || (u != null && !m.undone)) {
                FlowRow(Modifier.fillMaxWidth().padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (np) AskChipView("Buka pemutar", false) { openNowPlaying() }
                    for (ch in chips) AskChipView(ch.label, false) { ch.act() }
                    if (u != null && !m.undone) AskChipView("Urungkan", true) {
                        m.undone = true
                        try { u() } catch (e: Throwable) { Guard.err("askUndo", e) }
                        Ask.say(AskReply("Sudah diurungkan."))
                    }
                }
            }
        }
    }
}

@Composable
private fun AskChipView(label: String, strong: Boolean, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(
        Modifier.height(36.dp).tap(scale = .94f) { onClick() }
            .clip(RoundedCornerShape(18.dp))
            .background(if (strong) pal.p.copy(alpha = .20f) else pal.tx.copy(alpha = .10f))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) { T(label, 13.5f, color = if (strong) pal.pd else pal.tx, weight = 600, softWrap = false, maxLines = 1) }
}

@Composable
private fun AskDots() {
    val pal = LocalPal.current
    val inf = rememberInfiniteTransition(label = "askdots")
    Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until 3) {
            val a by inf.animateFloat(
                .25f, 1f,
                infiniteRepeatable(tween(520, delayMillis = i * 150, easing = Motion.Standard), RepeatMode.Reverse), label = "askdot$i"
            )
            Box(Modifier.size(8.dp).graphicsLayer { alpha = a; val s = .8f + .3f * a; scaleX = s; scaleY = s }.clip(CircleShape).background(pal.tx.copy(alpha = .8f)))
        }
    }
}

@Composable
private fun AskTrackCard(c: AskCard) {
    val pal = LocalPal.current
    val t = if (c.id > 0) Lib.tr(c.id) else null
    val liked = t?.f == true
    Row(
        Modifier.fillMaxWidth().padding(top = 11.dp).clip(RoundedCornerShape(16.dp)).background(pal.bg.copy(alpha = if (pal.dk) .42f else .55f)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (t != null) TrackCover(t, 128, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)), fallbackDefault = true)
        else if (c.stat != null) StatCover(c.stat, 52f, 10f)
        else Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(pal.ch), contentAlignment = Alignment.Center) { KIc("music", 22f, pal.pd) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(c.title, 15f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T(c.artist, 13f, alpha = .7f, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.dur.isNotEmpty()) T(c.dur, 12f, alpha = .55f, maxLines = 1)
        }
        if (t != null) {
            KnIb("heart", { toggleFav(t) }, box = 40f, ic = 20f, tint = if (liked) ASK_RED else null, fill = liked, alpha = if (liked) 1f else .85f)
        }
    }
}
