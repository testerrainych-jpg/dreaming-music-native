package com.dreaming.music

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Sheet bawah, toast, dan lightbox (md(), toast(), lb() pada web). */
object Ov {
    var sheet by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
    var toastText by mutableStateOf("")
    var toastOn by mutableStateOf(false)
    var lb by mutableIntStateOf(-1)
    private var seq = 0
    private val h = Handler(Looper.getMainLooper())

    fun toast(m: String) {
        toastText = m
        toastOn = true
        val s = ++seq
        h.postDelayed({ if (s == seq) toastOn = false }, 2300)
    }

    fun show(c: @Composable ColumnScope.() -> Unit) { sheet = c }
    fun close() { sheet = null }

    fun ask(msg: String, yes: () -> Unit) {
        show {
            val f = Flow()
            SheetTitle(msg, f.m(0f, 12f))
            SheetRow(f.m(14f, 0f)) {
                Btn("Batal", ghost = true, k = BtnK.Sheet) { close() }
                Btn("Ya", k = BtnK.Sheet) { close(); yes() }
            }
        }
    }

    fun info(title: String, body: String) {
        show {
            val f = Flow()
            SheetTitle(title, f.m(0f, 12f))
            T(body, 14f, modifier = f.m(0f, 0f))
            SheetRow(f.m(14f, 0f)) { Btn("OK", k = BtnK.Sheet) { close() } }
        }
    }
}

/** Pemilih gambar / file dari Activity. */
object Pick {
    var multi: ActivityResultLauncher<String>? = null
    var single: ActivityResultLauncher<String>? = null
    var cb: ((List<Uri>) -> Unit)? = null

    fun audio(onPicked: (List<Uri>) -> Unit) {
        cb = onPicked
        try { multi?.launch("audio/*") } catch (e: Throwable) { Ov.toast("Tidak bisa membuka pemilih file") }
    }

    fun file(onPicked: (List<Uri>) -> Unit) {
        cb = onPicked
        try { single?.launch("*/*") } catch (e: Throwable) { Ov.toast("Tidak bisa membuka pemilih file") }
    }

    fun video(onPicked: (List<Uri>) -> Unit) {
        cb = onPicked
        try { single?.launch("video/*") } catch (e: Throwable) { Ov.toast("Tidak bisa membuka pemilih video") }
    }

    fun image(multiple: Boolean = false, onPicked: (List<Uri>) -> Unit) {
        cb = onPicked
        try {
            if (multiple) multi?.launch("image/*") else single?.launch("image/*")
        } catch (e: Throwable) {
            Ov.toast("Tidak bisa membuka pemilih gambar")
        }
    }
}

// ---------- komponen sheet (ukuran dp normal, seperti .sh) ----------
@Composable
fun SheetTitle(t: String, modifier: Modifier = Modifier.padding(bottom = 12.dp)) {
    T(t, 19f, color = LocalPal.current.pd, weight = 700, modifier = modifier)
}

@Composable
fun SheetLabel(t: String, modifier: Modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
    T(t, 13f, alpha = .7f, modifier = modifier)
}

@Composable
fun SheetRow(modifier: Modifier = Modifier.padding(top = 14.dp), content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/**
 * Margin CSS antar saudara blok: jarak = max(margin-bawah sebelumnya, margin-atas berikutnya); margin negatif menjumlah.
 * m(mt, mb) WAJIB dipanggil berurutan di badan composable pemanggil (bukan di dalam komponen anak yang bisa dilewati recomposition).
 */
class Flow {
    private var prev = 0f
    fun m(mt: Float, mb: Float): Modifier {
        val extra = if (mt < 0f) mt else (mt - prev).coerceAtLeast(0f)
        prev = mb
        val top = if (extra < 0f) Modifier.negTop(extra) else Modifier.padding(top = extra.dp)
        return top.padding(bottom = mb.dp)
    }

    /** elemen sebaris (button inline-flex, input range...): margin tidak runtuh dengan tetangga; margin sendiri ikut tinggi baris. */
    fun fi(mt: Float, mb: Float): Modifier {
        prev = 0f
        return Modifier.padding(top = mt.dp, bottom = mb.dp)
    }
}

fun Modifier.negTop(dp: Float): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    val o = (dp * density).toInt()
    layout(p.width, (p.height + o).coerceAtLeast(0)) { p.place(0, o) }
}

@Composable
fun SheetHost() {
    val target = Ov.sheet
    val pal = LocalPal.current
    // isi dipertahankan selama animasi menutup (Ov.close() langsung mengosongkan sheet)
    var shown by remember { mutableStateOf(target) }
    val prog = remember { androidx.compose.animation.core.Animatable(0f) }
    val swap = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(target) {
        if (target != null) {
            val wasOpen = shown != null && prog.value > .9f
            shown = target
            if (wasOpen) { swap.snapTo(0f); swap.animateTo(1f, tween(200, easing = Motion.Standard)) }
            else prog.animateTo(1f, Motion.sheetIn())
        } else if (shown != null) {
            prog.animateTo(0f, Motion.sheetOut())
            shown = null
        }
    }
    val sh = shown ?: return
    BackHandler(enabled = target != null) { Ov.close() }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.9f).dp
    val sstate = rememberScrollState()
    val bd = LocalAppBd.current
    LaunchedEffect(sh) { if (Dm.testSheetScroll > 0) { kotlinx.coroutines.delay(700); sstate.scrollTo(Dm.testSheetScroll) } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = (if (Dm.glass) .2f else .27f) * prog.value) }.plainClick { Ov.close() })
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .heightIn(max = maxH)
                .graphicsLayer { translationY = size.height * (1f - prog.value) }
                .glassSheet(28f, pal.wh, bd) { prog.value }
                .plainClick { }
                .verticalScroll(sstate)
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 24.dp)
                .graphicsLayer { alpha = swap.value }
        ) { sh() }
        if (target == null) Box(Modifier.fillMaxSize().blockTouches())
    }
}

@Composable
fun ToastHost() {
    val pal = LocalPal.current
    val a by animateFloatAsState(
        if (Ov.toastOn) 1f else 0f,
        if (Ov.toastOn) androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 420f) else tween(240, easing = Motion.StandardAccel),
        label = "toast"
    )
    if (a > 0.01f) {
        Box(Modifier.fillMaxSize().padding(bottom = 26.dp), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .graphicsLayer { val v = a.coerceIn(0f, 1f); alpha = v; translationY = (1f - v) * 22f * density; val sc = .94f + .06f * v; scaleX = sc; scaleY = sc }
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(pal.toastBg)
                    .padding(horizontal = 20.dp, vertical = 11.dp)
            ) { T(Ov.toastText, 14f, color = pal.toastTx, align = TextAlign.Center) }
        }
    }
}

@Composable
fun LightboxHost() {
    val i = Ov.lb
    if (i < 0) return
    val media = Dm.media
    BackHandler { Ov.lb = -1 }
    Box(Modifier.fillMaxSize().background(Color(0xDD000000)).plainClick { Ov.lb = -1 }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val img = media[i.coerceIn(0, media.size - 1)]
            val cfg = LocalConfiguration.current
            val maxW = cfg.screenWidthDp * 0.92f
            val maxHh = cfg.screenHeightDp * 0.76f
            val k = minOf(maxW / img.width, maxHh / img.height)
            Canvas(Modifier.size((img.width * k).dp, (img.height * k).dp).pop(0, Unit, 400, CssEase).clip(RoundedCornerShape(20.dp)).plainClick { }) {
                drawContain(img, 0f, 0f, size.width, size.height)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                LbBtn("‹") { Ov.lb = (i - 1 + media.size) % media.size }
                T("${i + 1} / ${media.size}", 14f, color = Color.White)
                LbBtn("›") { Ov.lb = (i + 1) % media.size }
                LbBtn("✕") { Ov.lb = -1 }
            }
        }
    }
}

@Composable
private fun LbBtn(s: String, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).tap(onClick = onClick).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)),
        contentAlignment = Alignment.Center
    ) { T(s, 22f, color = Color.White) }
}
