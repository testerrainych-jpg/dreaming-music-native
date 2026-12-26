package com.dreaming.music

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

// ---------------- format teks: **tebal**, *miring*, penanda pencarian ----------------
private val AI_BOLD = Regex("\\*\\*([^*\\n]+?)\\*\\*")
private val AI_ITAL = Regex("(^|[^*\\w])\\*([^*\\n]+?)\\*(?![*\\w])")

fun aiFmt(s: String, q: String, markBg: Color, markFg: Color): AnnotatedString {
    val b = AnnotatedString.Builder()
    fun app(t: String, bold: Boolean, ital: Boolean) {
        if (t.isEmpty()) return
        if (!bold && !ital) { b.append(t); return }
        b.withStyle(SpanStyle(fontWeight = if (bold) FontWeight.Bold else null, fontStyle = if (ital) FontStyle.Italic else null)) { append(t) }
    }
    fun seg(t: String, bold: Boolean) {
        var last = 0
        for (m in AI_ITAL.findAll(t)) {
            app(t.substring(last, m.range.first) + m.groupValues[1], bold, false)
            app(m.groupValues[2], bold, true)
            last = m.range.last + 1
        }
        app(t.substring(last), bold, false)
    }
    var last = 0
    for (m in AI_BOLD.findAll(s)) {
        seg(s.substring(last, m.range.first), false)
        seg(m.groupValues[1], true)
        last = m.range.last + 1
    }
    seg(s.substring(last), false)
    if (q.isNotEmpty()) {
        val plainZ = b.toAnnotatedString().text
        val idx = ArrayList<Int>(plainZ.length)
        val sb = StringBuilder()
        for (k in plainZ.indices) if (plainZ[k] != '\u200B') { sb.append(plainZ[k]); idx.add(k) }
        val plain = sb.toString()
        var from = 0
        while (true) {
            val i = plain.indexOf(q, from, ignoreCase = true)
            if (i < 0) break
            b.addStyle(SpanStyle(background = markBg, color = markFg), idx[i], idx[i + q.length - 1] + 1)
            from = i + q.length
        }
    }
    return b.toAnnotatedString()
}

// ---------------- komponen kecil ----------------
@Composable
fun PathCover(desc: String, px: Int, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    val bmp = rememberCover(desc, px)
    Box(modifier.background(pal.ch)) {
        if (bmp != null) Canvas(Modifier.fillMaxSize()) { drawCover(bmp, 0f, 0f, size.width, size.height) }
    }
}

@Composable
fun AiAv(av: String, name: String, d: Int, modifier: Modifier = Modifier, bg: Color? = null, border: Color = Color(0x88FFFFFF)) {
    val pal = LocalPal.current
    val bmp = rememberCover(if (av.isNotEmpty()) Ai.imgPath(av) else "", 128)
    Box(
        modifier.size(d.dp).clip(CircleShape).background(bg ?: Color(0x33FFFFFF)).border(BorderStroke(2.dp, border), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) Canvas(Modifier.fillMaxSize()) { drawCover(bmp, 0f, 0f, size.width, size.height) }
        else T((name.trim().firstOrNull()?.toString() ?: "✦").uppercase(), when (d) { 46 -> 20f; 40 -> 17f; 64 -> 26f; else -> d * .43f }, color = Color.White, weight = 700)
    }
}

private class AiRow(val kind: Int, val i: Int)   // 0 pesan, 1 coba ulang, 2 titik, 3 error

@Composable
fun AiHost() {
    if (!Ai.open) return
    CompositionLocalProvider(LocalFnt provides QsFnt) { AiHostInner() }
}

@Composable
private fun AiHostInner() {
    val pal = LocalPal.current
    val v = Ai.ver
    val kb = LocalSoftwareKeyboardController.current
    val fman = LocalFocusManager.current
    BackHandler { kb?.hide(); fman.clearFocus(); Ai.close() }
    val search = Ai.tab == "search"
    Box(Modifier.fillMaxSize().background(if (Dm.glass) pal.bg else pal.wh).plainClick { }.drawBehind {
        val c = if (pal.dk) hsl(pal.h, 40f, 30f, .55f) else hsl(pal.h, 90f, 88f, .85f)
        drawRect(Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(0f, size.height), radius = size.width * 0.95f))
        if (Dm.glass) {
            // mode kaca: cahaya warna tema di belakang panel kaca (sama seperti Beranda)
            val h = pal.h
            glowBlob(.12f, .06f, .62f, .36f, hsl(h, 88f, 64f, .30f), .72f)
            glowBlob(.96f, .38f, .58f, .34f, hsl(h + 38f, 82f, 62f, .22f), .74f)
        }
    }) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize().align(Alignment.TopCenter)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(34.dp, Alignment.CenterHorizontally)) {
                for ((id, lab) in listOf("home" to "Home", "search" to "Search", "msg" to "Message")) {
                    val on = (id == "search" && search) || (id == "msg" && !search)
                    Column(Modifier.width(IntrinsicSize.Max).tap(scale = .92f) {
                        when (id) {
                            "home" -> { kb?.hide(); Ai.close(); Dm.page = "home" }
                            "search" -> { Ai.tab = "search"; Ai.toBottom() }
                            else -> { Ai.tab = "msg"; Ai.toBottom() }
                        }
                    }.padding(horizontal = 4.dp, vertical = 6.dp)) {
                        T(lab, 16f, weight = 600, alpha = if (on) 1f else .8f, softWrap = false, modifier = Modifier.padding(bottom = 2.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) pal.tx else Color.Transparent))
                    }
                }
            }
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 18.dp)
                    .panel(24f, pal.wh, shadow = hsl(pal.h, 50f, 50f, .18f), shBlur = 40f, shDy = 14f, clip = true, backdrop = LocalAppBd.current)
            ) {
                // header
                Row(
                    Modifier.fillMaxWidth().drawBehind {
                        // linear-gradient(120deg, ...) CSS: garis gradien sepanjang |w sin| + |h cos| melewati pusat
                        val a = Math.toRadians(120.0); val dx = Math.sin(a).toFloat(); val dy = (-Math.cos(a)).toFloat()
                        val len = Math.abs(size.width * dx) + Math.abs(size.height * dy)
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawRect(Brush.linearGradient(listOf(hsl(pal.h, 80f, 73f), hsl(pal.h, 72f, 63f)), Offset(c.x - dx * len / 2f, c.y - dy * len / 2f), Offset(c.x + dx * len / 2f, c.y + dy * len / 2f)))
                    }.padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    AiAv(Ai.av, Ai.name, 46, Modifier.tap(scale = .94f) { aiSetSheet(false) })
                    Column(Modifier.weight(1f).tap(scale = .98f) { aiSetSheet(false) }) {
                        T(Ai.name, 18f, color = Color.White, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        T(
                            if (Ai.busy) "sedang mengetik…" else if (Ai.key.isNotEmpty()) Ai.model + (if (Ai.adult) " · 18+" else "") else "belum terhubung ke Gemini",
                            12f, color = Color.White, alpha = .9f, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    for ((ic, act) in listOf<Pair<String, () -> Unit>>("users" to { aiCharsSheet() }, "gear" to { aiSetSheet(false) })) {
                        Box(Modifier.size(38.dp).tap(onClick = act).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { KIc(ic, 19f, Color.White) }
                    }
                }
                if (search) Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp)) {
                    Field(Ai.q, { Ai.q = it; Ai.bump() }, placeholder = "Cari di percakapan…", h = 40f, rd = 20f, padX = 16f, fill = Color.Transparent)
                }
                AiList(Modifier.weight(1f), v)
                if (!search) {
                    if (Ai.key.isEmpty()) AiKeyBox()
                    val p = Ai.pend
                    if (p != null) Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp)) {
                        Box(Modifier.size(72.dp)) {
                            PathCover(Ai.imgPath(p.id), 256, Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).border(BorderStroke(2.dp, pal.bd), RoundedCornerShape(14.dp)))
                            Box(Modifier.align(Alignment.TopEnd).padding(top = 0.dp).size(24.dp).tap { Ai.dropPend() }.clip(CircleShape).background(pal.au), contentAlignment = Alignment.Center) { KIc("x", 13f, Color.White) }
                        }
                    }
                    AiInput()
                }
            }
        }
    }
}

@Composable
private fun AiInput() {
    val pal = LocalPal.current
    var txt by remember { mutableStateOf("") }
    val kb = LocalSoftwareKeyboardController.current
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(pal.bd, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }.padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom
    ) {
        Box(Modifier.size(44.dp).tap { Ai.attach() }.clip(CircleShape).background(pal.ch), contentAlignment = Alignment.Center) { KIc("image", 21f, pal.pd) }
        Field(txt, { if (it.length <= 2000) txt = it }, Modifier.weight(1f), placeholder = "Type a message…", h = 44f, fs = 16f, rd = 22f, padX = 16f, multiline = true, minLines = 1, maxLines = 5, fill = Color.Transparent, padY = 8f, lh = 23.2f)
        Box(
            Modifier.height(44.dp).alpha(if (Ai.busy) .55f else 1f).tap { if (Ai.send(txt)) { txt = "" } }
                .softShadow(22.dp, hsl(pal.h, 70f, 60f, .35f), 18.dp, 8.dp)
                .clip(RoundedCornerShape(22.dp)).background(pal.au).padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) { T("Send", 15f, color = Color.White, weight = 700) }
    }
}

@Composable
private fun AiKeyBox() {
    val pal = LocalPal.current
    var kv by remember { mutableStateOf("") }
    val dash = hsl(pal.h, 80f, 78f)
    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp).drawBehind {
            drawRoundRect(dash, cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
        }.padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        T("Hubungkan Gemini ✦", 14f, color = pal.pd, weight = 700, lh = 21f, modifier = Modifier.padding(bottom = 2.dp))
        val pre = "Tempel API key Gemini agar ${Ai.name} bisa membalas. Buat key di "
        val link = "Google AI Studio"
        val rich = androidx.compose.ui.text.buildAnnotatedString {
            append(pre)
            withStyle(SpanStyle(color = pal.pd, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) { append(link) }
            append(".")
        }
        var lay by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
        T("", 13f, lh = 19.5f, rich = rich, onLayout = { lay = it }, modifier = Modifier.pointerInput(Unit) {
            detectTapGestures { pos ->
                val l = lay ?: return@detectTapGestures
                val o = l.getOffsetForPosition(pos)
                if (o >= pre.length && o <= pre.length + link.length) Online.open("https://aistudio.google.com/apikey")
            }
        })
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(kv, { kv = it }, Modifier.weight(1f), placeholder = "Tempel API key…", h = 40f, rd = 20f, fs = 16f, password = true, fill = Color.Transparent)
            Box(Modifier.height(40.dp).tap {
                val v = kv.replace(Regex("\\s+"), "").trim('"', '\'')
                if (v.length < 10) Ov.toast("API key tidak valid") else { Ai.key = v; kv = ""; Ai.save(); Ai.bump(); Ai.toBottom(); Ov.toast("API key tersimpan ✓") }
            }.clip(RoundedCornerShape(20.dp)).background(pal.au).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { T("Simpan", 14f, color = Color.White, weight = 700) }
        }
    }
}

@Composable
private fun AiList(modifier: Modifier, v: Int) {
    val pal = LocalPal.current
    val search = Ai.tab == "search"
    val q = if (search) Ai.q.trim() else ""
    val ri = if (search) -1 else Ai.ri()
    val rows = ArrayList<AiRow>()
    val msgs = Ai.msgs
    for (i in msgs.indices) {
        val m = msgs[i]
        if (q.isNotEmpty() && (m.r == "s" || !m.t.lowercase().contains(q.lowercase()))) continue
        if (q.isEmpty() && search) continue
        if (Ai.rg && Ai.busy && ri >= 0 && i == ri) continue
        rows.add(AiRow(0, i))
        if (i == ri && !Ai.busy) rows.add(AiRow(1, i))
    }
    if (!search) {
        if (Ai.busy) rows.add(AiRow(2, 0))
        if (Ai.err.isNotEmpty()) rows.add(AiRow(3, 0))
    }
    val st = rememberLazyListState()
    LaunchedEffect(Ai.scroll, Ai.tab) {
        try { if (!search && rows.isNotEmpty()) { st.scrollToItem(rows.size - 1); st.scrollBy(1_000_000f) } else st.scrollToItem(0) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
    }
    val w = LocalConfiguration.current.screenWidthDp
    val maxB = ((minOf(w, 480) - 36 - 28) * 0.8f).dp
    LazyColumn(modifier.fillMaxWidth(), st, contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (search && rows.isEmpty()) item("none") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                T(if (q.isNotEmpty()) "Tidak ada pesan yang cocok" else "Ketik untuk mencari di percakapan", 12f, weight = 600, alpha = .65f, align = TextAlign.Center)
            }
        }
        items(rows.size, key = { k -> val r = rows[k]; "${r.kind}_${r.i}" }) { k ->
            val r = rows[k]
            when (r.kind) {
                0 -> AiBubble(r.i, q, maxB, v)
                1 -> AiRegenRow(r.i, v)
                2 -> Row(Modifier.fillMaxWidth()) {
                    Box(Modifier.clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 7.dp)).background(pal.ab).padding(horizontal = 15.dp, vertical = 14.dp)) { AiDots() }
                }
                else -> Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.widthIn(max = maxB).clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 7.dp)).background(if (pal.dk) hsl(0f, 35f, 20f) else hsl(0f, 85f, 95f)).padding(horizontal = 15.dp, vertical = 10.dp)) {
                        val ec = if (pal.dk) Color(0xFFFFB4AB) else Color(0xFFB3261E)
                        T(Ai.err, 14.5f, color = ec, lh = 21f)
                        Box(Modifier.padding(top = 8.dp).tap(scale = .94f) { if (Ai.ri() >= 0) Ai.regen() else Ai.send("", true) }.clip(RoundedCornerShape(14.dp)).background(if (pal.dk) hsl(0f, 30f, 28f) else Color.White).padding(horizontal = 14.dp, vertical = 6.dp)) {
                            T("Coba lagi", 13f, color = ec, weight = 700)
                        }
                    }
                }
            }
        }
    }
}

private val EaseCss = androidx.compose.animation.core.CubicBezierEasing(.25f, .1f, .25f, 1f)

/** .dots i: @keyframes dj 1s infinite (0%,60%,100% y0 α.5 · 30% y-5 α1), jeda 0/.15/.3 dtk, tiap segmen pakai `ease`. */
@Composable
private fun AiDots() {
    val pal = LocalPal.current
    val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "dots")
    val t by tr.animateFloat(
        0f, 1000f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "dt"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(21.dp)) {
        for (k in 0 until 3) {
            val ph = (((t - 150f * k) % 1000f) + 1000f) % 1000f
            val u = if (ph < 300f) EaseCss.transform(ph / 300f) else if (ph < 600f) 1f - EaseCss.transform((ph - 300f) / 300f) else 0f
            Box(Modifier.size(7.dp).graphicsLayer { translationY = -5.dp.toPx() * u; alpha = .5f + .5f * u }.clip(CircleShape).background(pal.p))
        }
    }
}

@Composable
private fun AiRegenRow(i: Int, v: Int) {
    val pal = LocalPal.current
    val m = Ai.msgs.getOrNull(i) ?: return
    val n = m.vs?.size ?: 1
    val cur = if (m.vi < 0) n - 1 else m.vi
    Row(Modifier.padding(start = 6.dp, top = 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (n > 1) {
            Box(Modifier.size(28.dp).alpha(if (cur < 1) .35f else 1f).tap(enabled = cur >= 1) { Ai.ver(-1) }.clip(CircleShape).background(pal.ch), contentAlignment = Alignment.Center) { T("‹", 16f, color = pal.pd, weight = 700) }
            T("${cur + 1}/$n", 12f, weight = 700, alpha = .65f, align = TextAlign.Center, modifier = Modifier.width(32.dp))
            Box(Modifier.size(28.dp).alpha(if (cur >= n - 1) .35f else 1f).tap(enabled = cur < n - 1) { Ai.ver(1) }.clip(CircleShape).background(pal.ch), contentAlignment = Alignment.Center) { T("›", 16f, color = pal.pd, weight = 700) }
        }
        Row(Modifier.height(28.dp).tap(scale = .94f) { Ai.regen() }.clip(RoundedCornerShape(14.dp)).background(pal.ch).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            KIc("retry", 14f, pal.pd)
            T("Coba ulang", 12f, color = pal.pd, weight = 700, softWrap = false)
        }
    }
}

@Composable
private fun AiBubble(i: Int, q: String, maxB: androidx.compose.ui.unit.Dp, v: Int) {
    val pal = LocalPal.current
    val m = Ai.msgs.getOrNull(i) ?: return
    if (m.r == "s") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { T(m.t, 12f, weight = 600, alpha = .65f, align = TextAlign.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)) }
        return
    }
    val user = m.r == "u"
    val shape = if (user) RoundedCornerShape(18.dp, 18.dp, 7.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 7.dp)
    val fg = if (user) Color.White else pal.tx
    val edit: @Composable () -> Unit = {
        Box(Modifier.size(28.dp).tap(scale = .9f) { aiEditSheet(i) }.clip(CircleShape), contentAlignment = Alignment.Center) { KIc("edit", 14f, pal.tx.copy(alpha = .32f)) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
        if (user) edit()
        val hasIm = m.im.isNotEmpty()
        Column(
            Modifier.then(if (hasIm) Modifier.width(238.dp) else Modifier.widthIn(max = maxB)).clip(shape).background(if (user) pal.au else pal.ab)
                .padding(if (hasIm && m.t.isEmpty()) PaddingValues(4.dp) else PaddingValues(horizontal = 15.dp, vertical = 10.dp))
        ) {
            if (hasIm) {
                val ar = if (m.iw > 0 && m.ih > 0) m.iw.toFloat() / m.ih else 4f / 3f
                PathCover(Ai.imgPath(m.im), 512, Modifier.fillMaxWidth().aspectRatio(ar).clip(RoundedCornerShape(14.dp)).tap(scale = .98f) { aiZoomSheet(m.im) })
            }
            if (m.t.isNotEmpty()) {
                val txt = aiFmt(if (m.t.indexOf('-') > 0) m.t.replace(Regex("(?<=\\p{L})-(?=\\p{L})"), "-\u200B") else m.t, q, if (user) Color.White else hsl(pal.h, 90f, 82f), if (user) pal.au else pal.tx)
                T("", 14.5f, Modifier.padding(top = if (hasIm) 6.dp else 0.dp), color = fg, lh = 21.025f, rich = txt)
            }
            if (m.ed) T("diedit", 10.5f, color = fg, alpha = .6f, align = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }
        if (!user) edit()
    }
}

// ---------------- sheet: edit pesan, zoom foto ----------------
fun aiZoomSheet(id: String) {
    Ov.show {
        val bmp = rememberCover(Ai.imgPath(id), 800)
        if (bmp == null) T("Foto tidak tersedia", 14f)
        else Canvas(Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height).clip(RoundedCornerShape(16.dp))) { drawCover(bmp, 0f, 0f, size.width, size.height) }
        SheetRow { Btn("Tutup", k = BtnK.Sheet) { Ov.close() } }
    }
}

fun aiEditSheet(i: Int) {
    val m = Ai.msgs.getOrNull(i) ?: return
    if (m.r == "s") return
    if (Ai.busy) { Ov.toast("Tunggu balasan selesai dulu"); return }
    Ov.show {
        var tx by remember { mutableStateOf(m.t) }
        val f = Flow()
        SheetTitle("Edit pesan " + (if (m.r == "u") "kamu" else Ai.name), f.m(0f, 12f))
        if (m.im.isNotEmpty()) T("Pesan ini berisi foto.", 12f, alpha = .65f, modifier = f.m(0f, 6f))
        Field(tx, { tx = it }, f.m(0f, 14f), placeholder = "Tulis pesan…", multiline = true, minLines = 3, maxLines = 60, h = 104f, lh = 22.4f, fixedH = true, focusEnd = true)
        SheetRow(f.m(14f, 0f)) {
            Btn("Hapus", ghost = true, k = BtnK.Sheet) {
                Ov.ask("Hapus pesan ini?") {
                    val k = Ai.msgs.indexOf(m)
                    if (k >= 0) Ai.msgs.removeAt(k)
                    if (m.im.isNotEmpty()) Ai.delImgs(listOf(m.im))
                    if (Ai.msgs.isEmpty()) Ai.msgs.add(AiMsg("m", Ai.gr()).also { it.g = true })
                    Ai.save(); Ai.bump(); Ov.toast("Pesan dihapus")
                }
            }
            Spacer(Modifier.weight(1f))
            Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn("Simpan", k = BtnK.Sheet) {
                val t = tx.trim()
                if (t.isEmpty() && m.im.isEmpty()) { Ov.toast("Pesan tidak boleh kosong") } else {
                    if (t != m.t) { m.t = t; m.ed = true; m.vs = null; m.vi = -1 }
                    Ai.save(); Ov.close(); Ai.bump(); Ov.toast("Pesan diperbarui ✓")
                }
            }
        }
    }
}

// ---------------- sheet: karakter, riwayat ----------------
/** .hi: baris daftar (padding 10, garis bawah 1) */
private fun Modifier.hiRow(c: Color): Modifier = this.fillMaxWidth().drawBehind {
    val w = 1.dp.toPx()
    drawLine(c, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
}.padding(top = 10.dp, bottom = 11.dp)

private fun oneLine(t: String) = t.replace(Regex("\\s+"), " ").trim()

fun aiCharsSheet() {
    Ov.show {
        val pal = LocalPal.current
        val cur = Ai.pack()
        val l = listOf(cur to true) + Ai.chars.map { it to false }
        val f = Flow()
        SheetTitle("Karakter saya (${l.size})", f.m(0f, 12f))
        T("Ketuk karakter untuk pindah chat. Karakter sebelumnya dan chatnya tetap tersimpan.", 12f, alpha = .65f, modifier = f.m(0f, 6f))
        for ((c, isCur) in l) {
            val last = c.msgs.lastOrNull { it.r != "s" }
            val sn = if (last == null) "Belum ada chat" else oneLine(last.t).ifEmpty { "📷 Foto" }
            Row(
                f.m(0f, 0f).hiRow(pal.bd),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                AiAv(c.av, c.name, 40, bg = pal.p, border = pal.ch)
                Column(Modifier.weight(1f).plainClick { if (!isCur) { Ov.close(); Ai.switchTo(c.id) } else Ov.close() }) {
                    val nm = androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(c.name) }
                        if (isCur) withStyle(SpanStyle(color = pal.p, fontWeight = FontWeight.SemiBold)) { append(" \u00b7aktif") }
                    }
                    T("", 14f, maxLines = 1, overflow = TextOverflow.Ellipsis, rich = nm)
                    T(sn, 12f, alpha = .65f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!isCur) Box(Modifier.height(34.dp).tap(scale = .94f) {
                    Ov.ask("Hapus karakter ${c.name} beserta semua chatnya?") {
                        Ai.delImgs(Ai.idsOf(c.msgs, c.arch) + listOf(c.av))
                        Ai.chars.removeAll { it.id == c.id }
                        Ai.save(); aiCharsSheet(); Ov.toast("Karakter dihapus")
                    }
                }.clip(RoundedCornerShape(17.dp)).background(pal.ch).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { T("Hapus", 13f, color = pal.pd, weight = 700) }
            }
        }
        Btn("＋ Buat karakter baru", k = BtnK.Sheet, modifier = f.fi(8f, 0f).fillMaxWidth()) {
            if (Ai.busy) Ov.toast("Tunggu balasan selesai dulu")
            else if (Ai.chars.size >= 11) Ov.toast("Maksimal 12 karakter. Hapus salah satu dulu.")
            else aiSetSheet(true)
        }
        SheetRow(f.m(14f, 0f)) { Btn("Tutup", ghost = true, k = BtnK.Sheet) { Ov.close() } }
    }
}

fun aiHistSheet() {
    Ov.show {
        val pal = LocalPal.current
        val f = Flow()
        SheetTitle("Riwayat chat", f.m(0f, 12f))
        if (Ai.arch.isEmpty()) T("Belum ada chat tersimpan. Chat lama otomatis masuk ke sini saat kamu mulai chat baru.", 12f, weight = 600, alpha = .65f, align = TextAlign.Center, modifier = f.m(0f, 0f).fillMaxWidth().padding(vertical = 18.dp))
        for ((i, c) in Ai.arch.withIndex()) {
            val last = c.msgs.lastOrNull { it.r != "s" }
            Row(
                f.m(0f, 0f).hiRow(pal.bd),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).plainClick {
                    if (Ai.busy) Ov.toast("Tunggu balasan selesai dulu") else {
                        val k = Ai.arch.indexOf(c)
                        if (k >= 0) {
                            Ai.arch.removeAt(k); Ai.archive()
                            Ai.msgs = ArrayList(c.msgs); Ai.err = ""
                            Ai.save(); Ai.bump(); Ai.toBottom(); Ov.close(); Ov.toast("Chat lama dibuka ♡")
                        }
                    }
                }) {
                    T(c.n + " · " + Ai.fd(c.t), 14f, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    T("${c.msgs.count { it.r == "u" }} pesanmu · ${oneLine(last?.t ?: "")}", 12f, alpha = .65f, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.height(34.dp).tap(scale = .94f) {
                    Ov.ask("Hapus chat tersimpan ini?") {
                        val k = Ai.arch.indexOf(c)
                        if (k >= 0) { Ai.delImgs(Ai.idsOf(emptyList(), listOf(Ai.arch.removeAt(k)))); Ai.save() }
                        aiHistSheet()
                    }
                }.clip(RoundedCornerShape(17.dp)).background(pal.ch).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { T("Hapus", 13f, color = pal.pd, weight = 700) }
                Unit
            }
        }
        SheetRow(f.m(14f, 0f)) { Btn("Kembali", ghost = true, k = BtnK.Sheet) { aiSetSheet(false) } }
    }
}

/** small.hn dengan tautan sebaris (opacity .65 untuk seluruh kelompok; tautan tebal + garis bawah). */
@Composable
private fun LinkHint(pre: String, link: String, post: String, url: String, modifier: Modifier) {
    val pal = LocalPal.current
    val rich = androidx.compose.ui.text.buildAnnotatedString {
        append(pre)
        withStyle(SpanStyle(color = pal.pd, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)) { append(link) }
        append(post)
    }
    var lay by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    T("", 12f, rich = rich, onLayout = { lay = it }, modifier = modifier.graphicsLayer { alpha = .65f }.pointerInput(Unit) {
        detectTapGestures { pos ->
            val l = lay ?: return@detectTapGestures
            val o = l.getOffsetForPosition(pos)
            if (o >= pre.length && o <= pre.length + link.length) Online.open(url)
        }
    })
}

// ---------------- sheet: pengaturan AI / karakter baru ----------------
@OptIn(ExperimentalLayoutApi::class)
fun aiSetSheet(nw: Boolean) {
    Ov.show {
        val pal = LocalPal.current
        var tav by remember { mutableStateOf(if (nw) "" else Ai.av) }
        var nm by remember { mutableStateOf(if (nw) "" else Ai.name) }
        var us by remember { mutableStateOf(Ai.user) }
        var pe by remember { mutableStateOf(if (nw) "" else Ai.persona) }
        var gr by remember { mutableStateOf(if (nw) "" else Ai.g) }
        var ad by remember { mutableStateOf(if (nw) false else Ai.adult) }
        var ky by remember { mutableStateOf(Ai.key) }
        var mo by remember { mutableStateOf(Ai.model) }
        var tr by remember { mutableStateOf("") }
        var trOk by remember { mutableStateOf(false) }
        var testing by remember { mutableStateOf(false) }

        fun togglePersona(p: AiP) {
            val v = pe.trim()
            pe = if (v.contains(p.p)) v.replace(p.p, "").replace(Regex("\\n{2,}"), "\n").trim() else (if (v.isNotEmpty()) "$v\n" else "") + p.p
            val gv = gr.trim()
            if (gv.isEmpty() || AIP.any { it.g == gv }) { val s = AIP.firstOrNull { pe.contains(it.p) }; gr = s?.g ?: AIP[0].g }
            if (p.a && pe.contains(p.p) && !ad) Ov.toast("Personality ini paling pas dengan mode 18+ aktif. Centang sendiri di bawah ya.")
        }
        val rdN = { nm.trim().take(24).ifEmpty { "Mochi" } }
        val rdU = { us.trim().take(24) }
        val rdP = { pe.trim().ifEmpty { "Ramah, hangat, dan menyenangkan diajak ngobrol." } }
        val rdG = { gr.trim().ifEmpty { "Halo! Aku {n}." } }
        val rdK = { ky.replace(Regex("\\s+"), "") }
        val rdM = { mo.trim().replace(Regex("^models/"), "").ifEmpty { "gemini-3.6-flash" } }

        val f = Flow()
        SheetTitle(if (nw) "Karakter baru" else "Pengaturan AI", f.m(0f, 12f))
        Row(f.m(0f, 6f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AiAv(tav, nm.ifBlank { "✦" }, 64, bg = pal.p, border = pal.ch)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Ganti foto", ghost = true, k = BtnK.Sm) {
                    Pick.image(false) { uris ->
                        val u = uris.firstOrNull() ?: return@image
                        AiCrop.start(u) { id -> tav = id }
                    }
                }
                Btn("Reset foto", ghost = true, k = BtnK.Sm) { tav = "" }
            }
        }
        SheetLabel("Nama karakter", f.m(10f, 4f))
        Field(nm, { if (it.length <= 24) nm = it }, f.m(0f, 14f), placeholder = if (nw) "Contoh: Sakura" else "")
        if (!nw) {
            SheetLabel("Namamu (cara AI memanggilmu)", f.m(10f, 4f))
            Field(us, { if (it.length <= 24) us = it }, f.m(0f, 14f), placeholder = Dm.sess)
        }
        SheetLabel("Kepribadian — pilih satu atau lebih, atau tulis sendiri", f.m(10f, 4f))
        FlowRow(f.m(0f, 10f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in AIP) {
                val on = pe.contains(p.p)
                Box(Modifier.tap(scale = .94f) { togglePersona(p) }.clip(RoundedCornerShape(16.dp)).background(if (on) pal.p else pal.ch).padding(horizontal = 12.dp, vertical = 7.dp)) {
                    T(p.l, 13f, color = if (on) Color.White else pal.pd, weight = 600, softWrap = false)
                }
            }
        }
        Field(pe, { if (it.length <= 3000) pe = it }, f.m(0f, 14f), placeholder = "Contoh: Gadis pendiam yang suka hujan, bicara pelan dan puitis...", multiline = true, minLines = 3, maxLines = 60, h = 104f, lh = 22.4f, fixedH = true)
        SheetLabel("Pesan pembuka (untuk chat baru)", f.m(10f, 4f))
        Field(gr, { if (it.length <= 1000) gr = it }, f.m(0f, 14f), placeholder = if (nw) "Kosongkan untuk pesan pembuka bawaan" else "", multiline = true, minLines = 3, maxLines = 60, h = 91.17f, lh = 22.4f, fixedH = true)
        Hint("{n} = nama karakter · {u} = namamu", emptyList(), f.m(-8f, 6f))
        CheckRow(ad, "Aktifkan mode 18+ (percakapan romantis & dewasa). Dengan mencentang, aku menyatakan berusia 18 tahun ke atas.", f.m(12f, 4f)) { ad = !ad }
        if (!nw) {
            SheetLabel("Gemini API key", f.m(10f, 4f))
            Field(ky, { ky = it }, f.m(0f, 14f), placeholder = "AIza...", password = true)
            LinkHint("Disimpan hanya di perangkat ini dan hanya dikirim ke Google. Buat key di ", "Google AI Studio", ".", "https://aistudio.google.com/apikey", f.m(-8f, 6f))
            SheetLabel("Model", f.m(10f, 4f))
            Field(mo, { mo = it }, f.m(0f, 14f), placeholder = "gemini-3.6-flash")
            Btn(if (testing) "Menguji…" else "Tes koneksi", ghost = true, k = BtnK.Sheet, modifier = f.fi(8f, 0f).fillMaxWidth()) {
                if (testing) return@Btn
                val k = rdK()
                if (k.isEmpty()) { trOk = false; tr = "Isi API key dulu." } else {
                    testing = true; tr = ""
                    AppScope.launch {
                        try { Ai.test(k, mo.trim()); trOk = true; tr = "Terhubung ke Gemini ✓" }
                        catch (e: CancellationException) { throw e }
                        catch (e: Throwable) { trOk = false; tr = e.message ?: "Gagal" }
                        testing = false
                    }
                }
            }
            // .asx: 13px, tinggi baris 1.4, min-tinggi 18, margin-atas 8
            T(tr, 13f, lh = 18.2f, color = if (tr.isEmpty()) pal.tx else if (trOk) Color(0xFF2E8B57) else Color(0xFFD33), modifier = f.m(8f, 0f).fillMaxWidth().heightIn(min = 18.dp))
            Btn("Karakter saya (${Ai.chars.size + 1})", ghost = true, k = BtnK.Sheet, modifier = f.fi(8f, 0f).fillMaxWidth()) { aiCharsSheet() }
            Btn("Riwayat chat (${Ai.arch.size})", ghost = true, k = BtnK.Sheet, modifier = f.fi(8f, 0f).fillMaxWidth()) { aiHistSheet() }
            Btn("Mulai chat baru", ghost = true, k = BtnK.Sheet, modifier = f.fi(8f, 0f).fillMaxWidth()) {
                if (Ai.busy) Ov.toast("Tunggu balasan selesai dulu") else {
                    val n = rdN()
                    Ov.ask("Mulai chat baru dengan $n? Chat lama disimpan di Riwayat chat.") {
                        Ai.archive()
                        applyAi(rdN(), rdU(), rdP(), rdG(), rdK(), rdM(), tav, ad)
                        Ai.msgs = arrayListOf(AiMsg("m", Ai.gr()).also { it.g = true })
                        Ai.err = ""; Ai.save(); Ai.bump(); Ai.toBottom(); Ov.toast("Chat baru dimulai ♡")
                    }
                }
            }
        }
        SheetRow(f.m(14f, 0f)) {
            if (nw) Btn("Kembali", ghost = true, k = BtnK.Sheet) { aiCharsSheet() } else Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
            Btn(if (nw) "Buat karakter" else "Simpan", k = BtnK.Sheet) {
                if (nw) {
                    if (Ai.busy) { Ov.toast("Tunggu balasan selesai dulu"); return@Btn }
                    if (Ai.chars.size >= 11) { Ov.toast("Maksimal 12 karakter. Hapus salah satu dulu."); return@Btn }
                    if (nm.trim().isEmpty()) { Ov.toast("Isi nama karakter dulu"); return@Btn }
                    val n = rdN()
                    Ai.newChar(n, rdP(), rdG(), tav, ad)
                    Ov.close(); Ov.toast("$n dibuat · karakter sebelumnya tersimpan ♡")
                } else {
                    val n = rdN(); val p = rdP()
                    val ch = ArrayList<String>()
                    if (n != Ai.name) ch.add("nama jadi $n")
                    if (p != Ai.persona) ch.add("kepribadian diganti")
                    if (ad != Ai.adult) ch.add("mode 18+ " + (if (ad) "aktif" else "nonaktif"))
                    applyAi(n, rdU(), p, rdG(), rdK(), rdM(), tav, ad)
                    val hu = Ai.msgs.any { it.r == "u" }
                    if (!hu) Ai.msgs = arrayListOf(AiMsg("m", Ai.gr()).also { it.g = true })
                    else if (ch.isNotEmpty()) Ai.msgs.add(AiMsg("s", "✦ Karakter diperbarui: " + ch.joinToString(", ")))
                    Ai.save(); Ov.close(); Ai.bump(); Ai.toBottom(); Ov.toast("Pengaturan AI disimpan ✓")
                }
            }
        }
    }
}

private fun applyAi(n: String, u: String, p: String, g: String, k: String, m: String, av: String, ad: Boolean) {
    if (av != Ai.av && Ai.av.isNotEmpty() && Ai.chars.none { it.av == Ai.av }) Ai.delImgs(listOf(Ai.av))
    Ai.name = n; Ai.user = u; Ai.persona = p; Ai.g = g; Ai.key = k; Ai.model = m; Ai.av = av; Ai.adult = ad
}

// ---------------- atur foto AI: geser + zoom ----------------
object AiCrop {
    var bmp by mutableStateOf<Bitmap?>(null)
    var cb: ((String) -> Unit)? = null
    /** bila terisi: hasil pangkas (320x320) diserahkan sebagai Bitmap (mis. foto profil), bukan disimpan sebagai foto AI */
    var bmpCb: ((Bitmap) -> Unit)? = null
    var title = "Atur foto AI"
    fun start(u: Uri, done: (String) -> Unit) {
        AppScope.launch {
            val b = try { withContext(Dispatchers.IO) { Imgs.decodeUri(Dm.app, u, 1600) } } catch (e: Throwable) { null }
            if (b == null) Ov.toast("Gambar tidak bisa dibaca") else { cb = done; bmpCb = null; title = "Atur foto AI"; bmp = b }
        }
    }
    fun startBitmap(u: Uri, ttl: String, done: (Bitmap) -> Unit) {
        AppScope.launch {
            val b = try { withContext(Dispatchers.IO) { Imgs.decodeUri(Dm.app, u, 1600) } } catch (e: Throwable) { null }
            if (b == null) Ov.toast("Gambar tidak bisa dibaca") else { cb = null; bmpCb = done; title = ttl; bmp = b }
        }
    }
}

@Composable
fun AiCropHost() {
    if (AiCrop.bmp == null) return
    CompositionLocalProvider(LocalFnt provides (if (AiCrop.bmpCb != null) LocalFnt.current else QsFnt)) { AiCropInner() }
}

@Composable
private fun AiCropInner() {
    val b = AiCrop.bmp ?: return
    val pal = LocalPal.current
    BackHandler { AiCrop.bmp = null }
    val S = 280f
    val iw = b.width; val ih = b.height
    val base = max(S / iw, S / ih)
    var z by remember(b) { mutableFloatStateOf(1f) }
    var cx by remember(b) { mutableFloatStateOf(0f) }
    var cy by remember(b) { mutableFloatStateOf(0f) }
    fun clamp() {
        val s = base * z; val w = iw * s; val h = ih * s
        cx = cx.coerceIn(-(w - S) / 2, (w - S) / 2); cy = cy.coerceIn(-(h - S) / 2, (h - S) / 2)
    }
    val img = remember(b) { b.asImageBitmap() }
    Box(Modifier.fillMaxSize().background(Color(0xBB000000)).plainClick { }.padding(16.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().panel(24f, pal.wh, clip = true).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T(AiCrop.title, 18f, color = pal.pd, weight = 700)
            T("Geser untuk memindah · cubit / slider untuk zoom", 12f, alpha = .65f, modifier = Modifier.padding(top = 2.dp))
            Canvas(
                Modifier.padding(vertical = 12.dp).size(280.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)
                    .pointerInput(b) { detectTransformGestures { _, pan, zoom, _ -> z = (z * zoom).coerceIn(1f, 4f); cx += pan.x / density; cy += pan.y / density; clamp() } }
            ) {
                val k = size.width / S
                val s = base * z
                drawImage(
                    img, IntOffset.Zero, IntSize(iw, ih),
                    IntOffset(((S / 2 + cx - iw * s / 2) * k).roundToInt(), ((S / 2 + cy - ih * s / 2) * k).roundToInt()),
                    IntSize((iw * s * k).roundToInt(), (ih * s * k).roundToInt()), filterQuality = FilterQuality.High
                )
                val r = size.width / 2 - 3 * k
                val circle = Path().apply { addOval(Rect(Offset(size.width / 2, size.height / 2), r)) }
                clipPath(circle, ClipOp.Difference) { drawRect(Color(0x8C000000)) }
                drawCircle(Color.White, r, style = Stroke(2 * k))
            }
            DmSlider(z, 1f, 4f, { z = it; clamp() }, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                Btn("Batal", ghost = true, k = BtnK.Sheet) { AiCrop.bmp = null }
                Btn("Pakai foto", k = BtnK.Sheet) {
                    val out = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
                    val c = AndroidCanvas(out); c.drawColor(android.graphics.Color.WHITE)
                    val k = 320f / S; val s = base * z * k
                    val m = Matrix(); m.postScale(s, s); m.postTranslate(160f + cx * k - iw * s / 2, 160f + cy * k - ih * s / 2)
                    c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                    val bcb = AiCrop.bmpCb
                    if (bcb != null) {
                        try { bcb(out) } catch (e: Throwable) { Ov.toast("Foto tidak bisa disimpan") }
                        AiCrop.bmpCb = null
                    } else {
                        val id = "av" + Ai.newId()
                        try { Ai.saveImg(id, out); AiCrop.cb?.invoke(id) } catch (e: Throwable) { Ov.toast("Foto tidak bisa disimpan") }
                    }
                    AiCrop.bmp = null
                }
            }
        }
    }
}
