package com.dreaming.music

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.graphics.Path as CPath

// =====================================================================================================
//  Buat poster — alur Pilih lagu → editor (kanvas + 9 tab) → simpan/bagikan
// =====================================================================================================

private val PsBg = Color(0xFF0A0A0B)
private val PsDim = Color(0xFFA6A6AE)
private val PsCh = Color(0xFF1F1F23)
private val PsCh2 = Color(0xFF2B2B30)
private val PsSel = Color(0xFF47474D)
private val PsBlue = Color(0xFF3D8BFF)
private val PsTabs = listOf("Foto", "Kartu", "Gaya kartu", "Gaya latar", "Efek", "Teks", "Stiker", "Lagu", "Ekspor")

object Pst {
    /** 0 tertutup, 1 Pilih lagu, 2 editor */
    var screen by mutableIntStateOf(0)
    val pick = mutableStateListOf<Long>()
    var st by mutableStateOf<PState?>(null)
    var tab by mutableIntStateOf(0)
    var fmtOpen by mutableStateOf(false)
    var dlgOn by mutableStateOf(false)
    var dlgNew by mutableStateOf(true)
    var dlgTarget by mutableStateOf<PText?>(null)
    var dlgText by mutableStateOf("")
    var cutJob: Job? = null
    var extra: Long = 0L

    fun start(t: Track) {
        pick.clear(); pick.add(t.id); extra = t.id
        st = null; tab = 0; fmtOpen = false; dlgOn = false
        screen = 1
    }

    fun next() {
        if (pick.isEmpty()) return
        st = PState(pick.toList()); tab = 0; fmtOpen = false; dlgOn = false
        screen = 2
    }

    fun close() { cutJob?.cancel(); cutJob = null; dlgOn = false; fmtOpen = false; screen = 0 }

    fun back() {
        when {
            dlgOn -> dlgOn = false
            fmtOpen -> fmtOpen = false
            screen == 2 -> {
                val s = st
                if (s != null && s.changed) Ov.ask("Kembali dan buang perubahan poster ini?") { cutJob?.cancel(); screen = 1 }
                else { cutJob?.cancel(); screen = 1 }
            }
            else -> close()
        }
    }

    fun openText(target: PText?) {
        dlgNew = target == null; dlgTarget = target; dlgText = target?.text ?: ""; dlgOn = true
    }
}

// ---------------------------------------------------------------------------------- bahan & aksi
private fun psSongs(st: PState): List<PSong> = st.songs.mapNotNull { id ->
    val t = Lib.tr(id)
    if (t == null) null else PSong(id, t.t, t.a, st.covers[id])
}

private fun psSnap(st: PState, preview: Boolean): PSnap =
    PSnap(st.d, psSongs(st), if (preview) st.photoP else st.photo, if (preview) st.cutP else st.cut)

private fun psList(): List<Long> {
    val l = Lib.all().toMutableList()
    if (Pst.extra != 0L && Pst.extra !in l && Lib.tr(Pst.extra) != null) l.add(0, Pst.extra)
    return l
}

private fun psDecode(uri: Uri, maxDim: Int): Bitmap? {
    val ctx = Dm.app
    val b = Imgs.decodeUri(ctx, uri, maxDim) ?: return null
    val ori = try {
        ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } ?: 1
    } catch (e: Throwable) { 1 }
    val m = Matrix()
    when (ori) {
        2 -> m.postScale(-1f, 1f)
        3 -> m.postRotate(180f)
        4 -> m.postScale(1f, -1f)
        5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        6 -> m.postRotate(90f)
        7 -> { m.postRotate(-90f); m.postScale(-1f, 1f) }
        8 -> m.postRotate(-90f)
        else -> return b
    }
    return try { Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true) } catch (e: Throwable) { b }
}

private fun psFrame(uri: Uri): Bitmap? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(Dm.app, uri)
        val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        val f = r.getFrameAtTime(dur / 2, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0)
        f?.let { Imgs.scaleMax(it, 2400) }
    } catch (e: Throwable) { null } finally { try { r.release() } catch (e: Throwable) { } }
}

fun psStartCut(st: PState) {
    val src = st.photo ?: return
    Pst.cutJob?.cancel()
    st.cutting = true; st.cutPct = 0
    Pst.cutJob = AppScope.launch {
        try {
            val r = Cutter.cut(src) { p -> st.cutPct = p }
            if (st.photo === src) {
                if (r == null) { Ov.toast("Tidak menemukan orang di foto"); Log.i("DMTEST", "poster potong: tidak ada orang") }
                else { st.putCut(r); st.upd { copy(useCut = true) }; Log.i("DMTEST", "poster potong: selesai ${r.width}x${r.height}") }
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            Ov.toast("Gagal memotong latar"); Log.i("DMTEST", "poster potong GAGAL $e")
        } finally { st.cutting = false }
    }
}

fun psResetPhoto(st: PState) = st.upd { copy(pScale = 100f, pX = 0f, pY = 0f, pRot = 0, pFlip = false, pFit = false, useCut = true) }

private fun psPickPhoto(st: PState) {
    Pick.image(false) { uris ->
        val u = uris.firstOrNull() ?: return@image
        AppScope.launch {
            val b = withContext(Dispatchers.IO) { psDecode(u, 2400) }
            if (b == null) { Ov.toast("Tidak bisa membuka foto itu"); return@launch }
            Pst.cutJob?.cancel()
            st.putPhoto(b); psResetPhoto(st)
            psStartCut(st)
        }
    }
}

private fun psPickVideo(st: PState) {
    Pick.video { uris ->
        val u = uris.firstOrNull() ?: return@video
        AppScope.launch {
            val b = withContext(Dispatchers.IO) { psFrame(u) }
            if (b == null) { Ov.toast("Tidak bisa membuka video itu"); return@launch }
            Pst.cutJob?.cancel()
            st.putPhoto(b); psResetPhoto(st)
            Ov.toast("Poster memakai satu gambar dari video")
            psStartCut(st)
        }
    }
}

private fun psAddSticker(st: PState, kind: Int, bmp: Bitmap?) {
    if (st.items.count { it is PSticker } >= 30) { Ov.toast("Maksimal 30 stiker"); return }
    val n = st.items.size
    val s = PSticker(kind, bmp, .5f + ((n % 4) - 1.5f) * .04f, .5f + ((n % 3) - 1f) * .05f, 100f, 0f)
    st.items.add(s); st.sel = s
}

private fun psPickSticker(st: PState) {
    if (st.items.count { it is PSticker } >= 30) { Ov.toast("Maksimal 30 stiker"); return }
    Pick.image(false) { uris ->
        val u = uris.firstOrNull() ?: return@image
        AppScope.launch {
            val b = withContext(Dispatchers.IO) { psDecode(u, 1024) }
            if (b == null) { Ov.toast("Tidak bisa membuka foto itu"); return@launch }
            st.userStk.add(b)
            psAddSticker(st, 3, b)
        }
    }
}

private fun psDup(st: PState, o: POv) {
    val n: POv = when (o) {
        is PText -> PText(o.text, o.font, o.color, (o.x + .04f).coerceAtMost(.95f), (o.y + .03f).coerceAtMost(.95f), o.sc, o.rt)
        is PSticker -> {
            if (st.items.count { it is PSticker } >= 30) { Ov.toast("Maksimal 30 stiker"); return }
            PSticker(o.kind, o.bmp, (o.x + .04f).coerceAtMost(.95f), (o.y + .03f).coerceAtMost(.95f), o.sc, o.rt).also { it.flip = o.flip }
        }
        else -> return
    }
    st.items.add(n); st.sel = n
}

private fun psShuffle(st: PState) {
    val r = java.util.Random()
    fun f(a: Float, b: Float) = a + r.nextFloat() * (b - a)
    val hasPhotoBg = st.photo != null && st.cut == null
    st.upd {
        copy(
            seed = 1 + r.nextInt(9999), glass = r.nextInt(4), persp = f(30f, 85f), thick = f(15f, 75f), frost = f(30f, 85f), haze = f(55f, 95f),
            corner = f(25f, 80f), refl = f(25f, 80f), shDir = f(40f, 170f), shCol = r.nextInt(3), shStr = f(35f, 75f),
            glow = f(15f, 60f), glowCol = r.nextInt(6) - 1, bg = if (hasPhotoBg) bg else r.nextInt(4), vign = f(30f, 75f),
            layout = if (r.nextInt(4) == 0) r.nextInt(3) else 0
        )
    }
}

fun psExport(st: PState, share: Boolean) {
    if (st.saving) return
    if (st.songs.isEmpty()) return
    st.saving = true
    val snap = psSnap(st, false)
    val ovs = st.items.map { it.snap() }
    val png = st.d.out == 0
    AppScope.launch {
        try {
            val t0 = System.currentTimeMillis()
            val bm = withContext(Dispatchers.Default) { PRender.full(snap, ovs) }
            if (bm == null) { Ov.toast("Gagal membuat poster"); return@launch }
            Log.i("DMTEST", "poster ekspor ${bm.width}x${bm.height} ${if (png) "png" else "jpeg"} render=${System.currentTimeMillis() - t0}ms")
            val ok = withContext(Dispatchers.IO) {
                if (share || Build.VERSION.SDK_INT < 29) psShareFile(bm, png, share) else psSaveGallery(bm, png)
            }
            if (!ok) Ov.toast("Gagal menyimpan poster")
            else if (!share) {
                if (Build.VERSION.SDK_INT >= 29) Ov.toast("Poster disimpan di Galeri ✓") else Ov.toast("Pilih tempat menyimpan poster")
            }
            Log.i("DMTEST", "poster ekspor selesai ok=$ok share=$share")
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            Log.i("DMTEST", "poster ekspor GAGAL $e"); Ov.toast("Gagal menyimpan poster")
        } finally { st.saving = false }
    }
}

private fun psSaveGallery(bm: Bitmap, png: Boolean): Boolean {
    return try {
        val cv = ContentValues()
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "Poster Dreaming Music " + System.currentTimeMillis() + if (png) ".png" else ".jpg")
        cv.put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
        cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dreaming Music")
        val u = Dm.app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
        val fmt = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        Dm.app.contentResolver.openOutputStream(u)?.use { bm.compress(fmt, 96, it) } ?: return false
        true
    } catch (e: Throwable) { Log.i("DMTEST", "poster simpan galeri GAGAL $e"); false }
}

private fun psShareFile(bm: Bitmap, png: Boolean, share: Boolean): Boolean {
    return try {
        val dir = File(Dm.app.cacheDir, "posters"); dir.mkdirs()
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000L) it.delete() }
        val f = File(dir, "poster_" + System.currentTimeMillis() + if (png) ".png" else ".jpg")
        f.outputStream().use { bm.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 96, it) }
        val uri = FileProvider.getUriForFile(Dm.app, Dm.app.packageName + ".fileprovider", f)
        val i = Intent(Intent.ACTION_SEND).setType(if (png) "image/png" else "image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Dm.app.startActivity(Intent.createChooser(i, if (share) "Bagikan poster" else "Simpan poster").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Throwable) { Log.i("DMTEST", "poster bagikan GAGAL $e"); false }
}

// ---------------------------------------------------------------------------------- host
@Composable
fun PosterHost() {
    val vis = Pst.screen != 0
    val p = remember { Animatable(1f) }
    var mounted by remember { mutableStateOf(false) }
    val last = remember { intArrayOf(1) }
    if (Pst.screen != 0) last[0] = Pst.screen
    LaunchedEffect(vis) {
        if (vis) { mounted = true; p.animateTo(0f, tween(380, easing = CubicBezierEasing(.2f, .9f, .3f, 1f))) }
        else if (mounted) { p.animateTo(1f, tween(260)); mounted = false }
    }
    if (!mounted && !vis) return
    BackHandler(enabled = vis) { Pst.back() }
    Box(
        Modifier.fillMaxSize().graphicsLayer { translationY = p.value * size.height }.background(PsBg)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val s = Pst.st
        if (last[0] == 1 || s == null) PsPickScreen() else PsEditor(s)
        PsTextDialog()
    }
}

// ---------------------------------------------------------------------------------- komponen kecil
@Composable
private fun PsIc(kind: String, size: Float, tint: Color = Color.White) {
    Canvas(Modifier.size(size.dp)) {
        val s = this.size.width / 24f
        val st = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
        when (kind) {
            "hist" -> {
                drawArc(tint, 150f, 290f, false, Offset(5f * s, 4f * s), Size(16f * s, 16f * s), style = st)
                line(3f, 4f, 3f, 9.5f); line(3f, 9.5f, 8.5f, 9.5f)
                line(13f, 8f, 13f, 12.5f); line(13f, 12.5f, 16f, 14.5f)
            }
            "copy" -> {
                drawRoundRect(tint, Offset(8.5f * s, 8.5f * s), Size(11.5f * s, 11.5f * s), CornerRadius(2.5f * s), style = st)
                line(4f, 15.5f, 4f, 6.5f); line(4f, 6.5f, 6.5f, 4f); line(6.5f, 4f, 15.5f, 4f)
            }
            "mirror" -> {
                val a = CPath().apply { moveTo(9f * s, 7f * s); lineTo(3f * s, 18f * s); lineTo(9f * s, 18f * s); close() }
                val b = CPath().apply { moveTo(15f * s, 7f * s); lineTo(21f * s, 18f * s); lineTo(15f * s, 18f * s); close() }
                drawPath(a, tint, style = st); drawPath(b, tint, style = st)
                drawLine(tint, Offset(12f * s, 3f * s), Offset(12f * s, 21f * s), strokeWidth = 1.6f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * s, 2.5f * s)))
            }
            "film" -> {
                drawRoundRect(tint, Offset(3f * s, 5f * s), Size(18f * s, 14f * s), CornerRadius(3f * s), style = st)
                val t = CPath().apply { moveTo(10f * s, 9f * s); lineTo(10f * s, 15f * s); lineTo(15f * s, 12f * s); close() }
                drawPath(t, tint, style = Fill)
            }
            "spark" -> {
                val t = CPath().apply {
                    moveTo(12f * s, 3f * s); lineTo(14.2f * s, 9.8f * s); lineTo(21f * s, 12f * s); lineTo(14.2f * s, 14.2f * s)
                    lineTo(12f * s, 21f * s); lineTo(9.8f * s, 14.2f * s); lineTo(3f * s, 12f * s); lineTo(9.8f * s, 9.8f * s); close()
                }
                drawPath(t, tint, style = st)
            }
            "chevs" -> {
                line(8f, 10f, 12f, 6.5f); line(12f, 6.5f, 16f, 10f)
                line(8f, 14f, 12f, 17.5f); line(12f, 17.5f, 16f, 14f)
            }
        }
    }
}

@Composable
private fun PsIb(onClick: () -> Unit, modifier: Modifier = Modifier, alpha: Float = 1f, enabled: Boolean = true, content: @Composable () -> Unit) {
    Box(
        modifier.size(44.dp).alpha(alpha).clip(CircleShape).tap(enabled = enabled, scale = .88f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun PsBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: (@Composable () -> Unit)? = null) {
    Row(
        modifier.height(44.dp).alpha(if (enabled) 1f else .4f).clip(RoundedCornerShape(22.dp)).background(PsCh2)
            .tap(enabled = enabled, scale = .94f, onClick = onClick).padding(horizontal = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) icon()
        T(text, 13.5f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun PsLabel(text: String, modifier: Modifier = Modifier) {
    T(text, 15f, color = Color.White, weight = 600, modifier = modifier.padding(top = 6.dp))
}

@Composable
private fun PsHint(text: String) {
    T(text, 13f, color = PsDim, lh = 19f)
}

@Composable
private fun PsSeg(labels: List<String>, sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PsCh).padding(3.dp)) {
        for ((i, l) in labels.withIndex()) {
            Box(
                Modifier.weight((l.length.coerceAtLeast(4) + 3).toFloat()).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (i == sel) PsSel else Color.Transparent)
                    .tap(scale = .96f) { onSel(i) },
                contentAlignment = Alignment.Center
            ) { T(l, 13.5f, color = Color.White, weight = 600, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun PsSlider(v: Float, lo: Float, hi: Float, onC: (Float) -> Unit) {
    val cb = rememberUpdatedState(onC)
    var w by remember { mutableFloatStateOf(1f) }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val th = with(dens) { 22.dp.toPx() }
    fun setFrom(x: Float) {
        val f = ((x - th / 2f) / (w - th).coerceAtLeast(1f)).coerceIn(0f, 1f)
        cb.value(lo + (hi - lo) * f)
    }
    Box(
        Modifier.fillMaxWidth().height(32.dp).onSizeChanged { w = it.width.toFloat() }
            .pointerInput(lo, hi) { detectTapGestures { setFrom(it.x) } }
            .pointerInput(lo, hi) { detectHorizontalDragGestures(onDragStart = { setFrom(it.x) }) { ch, _ -> ch.consume(); setFrom(ch.position.x) } }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val f = ((v - lo) / (hi - lo)).coerceIn(0f, 1f)
            val x = th / 2f + (size.width - th) * f
            val cy = size.height / 2f
            val tr = 4.dp.toPx()
            drawRoundRect(Color(0x40FFFFFF), Offset(0f, cy - tr / 2), Size(size.width, tr), CornerRadius(tr))
            drawRoundRect(Color(0xFFEDEDF0), Offset(0f, cy - tr / 2), Size(x, tr), CornerRadius(tr))
            drawCircle(Color(0x55000000), th / 2f + 1.5.dp.toPx(), Offset(x, cy + 1.dp.toPx()))
            drawCircle(Color(0xFFF4F4F6), th / 2f, Offset(x, cy))
        }
    }
}

@Composable
private fun PsSl(label: String, v: Float, lo: Float, hi: Float, suffix: String = "%", onC: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(label, 14f, color = Color.White, weight = 500, modifier = Modifier.weight(1f))
            T("${v.roundToInt()}$suffix", 13f, color = PsDim)
        }
        PsSlider(v, lo, hi, onC)
    }
}

@Composable
private fun PsSw(label: String, on: Boolean, onC: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().tap(scale = .98f) { onC(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, 14f, color = Color.White, weight = 500, modifier = Modifier.weight(1f))
        Box(Modifier.width(48.dp).height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFFEDEDF0) else PsSel).padding(3.dp)) {
            Box(Modifier.padding(start = if (on) 20.dp else 0.dp).size(22.dp).clip(CircleShape).background(if (on) Color(0xFF151518) else Color(0xFFBDBDC4)))
        }
    }
}

@Composable
private fun PsSwatch(c: Color, sel: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).tap(scale = .9f, onClick = onClick), contentAlignment = Alignment.Center) {
        if (sel) Box(Modifier.size(38.dp).border(2.dp, Color.White, CircleShape))
        Box(Modifier.size(28.dp).clip(CircleShape).background(c).border(1.dp, Color(0x33FFFFFF), CircleShape))
    }
}

// ---------------------------------------------------------------------------------- layar Pilih lagu
@Composable
private fun PsPickScreen() {
    val ids = remember { psList() }
    val sel = Pst.pick
    Column(Modifier.fillMaxSize().background(PsBg)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PsIb({ Pst.close() }) { KIc("back", 22f, Color.White) }
            T("Pilih lagu", 20f, color = Color.White, weight = 600)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${sel.size} dari 5", 14f, color = PsDim, modifier = Modifier.weight(1f))
            T("Pilih 5 pertama", 14f, color = Color.White, weight = 600, modifier = Modifier.tap(scale = .94f) {
                sel.clear(); sel.addAll(ids.take(5))
            }.padding(vertical = 6.dp))
        }
        if (ids.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { T("Belum ada lagu di pustaka.", 14f, color = PsDim) }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(ids, key = { it }) { id ->
                    val on = id in sel
                    PsSongRow(id, on, !on && sel.size >= 5) {
                        if (on) sel.remove(id) else if (sel.size < 5) sel.add(id)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Box(
                Modifier.fillMaxWidth().height(52.dp).alpha(if (sel.isEmpty()) .4f else 1f).clip(RoundedCornerShape(26.dp)).background(Color(0xFFF1F1F4))
                    .tap(enabled = sel.isNotEmpty(), scale = .96f) { Pst.next() },
                contentAlignment = Alignment.Center
            ) { T("Lanjut", 16f, color = Color(0xFF151518), weight = 700) }
        }
    }
}

@Composable
private fun PsSongRow(id: Long, on: Boolean, dim: Boolean, onClick: () -> Unit) {
    val t = Lib.tr(id) ?: return
    Row(
        Modifier.fillMaxWidth().alpha(if (dim) .38f else 1f)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(PsCh), contentAlignment = Alignment.Center) {
            KIc("music", 22f, PsDim)
            TrackCover(t, 52, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            T(t.t, 15f, color = Color.White, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
            T(t.a.ifEmpty { "Artis tidak diketahui" }, 13f, color = PsDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(if (on) Color.White else Color.Transparent)
                .border(2.dp, if (on) Color.White else Color(0xFF6A6A72), CircleShape),
            contentAlignment = Alignment.Center
        ) { if (on) KIc("check", 14f, Color(0xFF111111), sw = 3f) }
    }
}

// ---------------------------------------------------------------------------------- editor
@Composable
private fun PsEditor(st: PState) {
    val cfg = LocalConfiguration.current
    val panelH = (cfg.screenHeightDp * 0.33f).dp
    val fmt = PFMTS[st.d.fmt.coerceIn(0, PFMTS.lastIndex)]
    var base by remember { mutableStateOf<Bitmap?>(null) }
    val pw = if (fmt.w >= fmt.h) 1080 else (1080f * fmt.w / fmt.h).toInt()
    val ph = if (fmt.w >= fmt.h) (1080f * fmt.h / fmt.w).toInt() else 1080

    // cover lagu (resolusi tinggi) untuk kartu
    val ids = st.songs.toList()
    LaunchedEffect(ids) {
        for (id in ids) {
            if (st.covers.containsKey(id)) continue
            val t = Lib.tr(id)
            val bmp = withContext(Covers.io) {
                try {
                    val ib = Covers.load(Covers.desc(t), 1024)
                    var b = ib?.asAndroidBitmap()
                    if (b != null && b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
                    b
                } catch (e: Throwable) { null }
            }
            st.covers[id] = bmp
        }
    }

    // gambar ulang bagian dasar (latar + kartu + orang) bila desain berubah; yang terbaru menang
    LaunchedEffect(st.d, ids, st.photoP, st.cutP, st.covers.size) {
        delay(40)
        val snap = psSnap(st, true)
        val job = currentCoroutineContext()[Job]
        val t0 = System.currentTimeMillis()
        val b = withContext(Dispatchers.Default) {
            try { PRender.base(snap, pw, ph) { job?.isActive != false } } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.i("DMTEST", "poster gambar GAGAL $e"); null }
        }
        if (b != null) { base = b; Log.i("DMTEST", "poster pratinjau ${pw}x$ph ${System.currentTimeMillis() - t0}ms") }
    }

    Column(Modifier.fillMaxSize().background(PsBg)) {
        PsTopBar(st)
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            PsCanvas(st, base, fmt)
            if (st.cutting) PsCutBar(st, Modifier.align(Alignment.TopCenter))
        }
        PsChipRow(st, fmt)
        PsTabRow()
        Box(Modifier.fillMaxWidth().height(panelH)) { PsPanel(st) }
    }
}

@Composable
private fun PsTopBar(st: PState) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        PsIb({ Pst.back() }, Modifier.size(40.dp)) { KIc("back", 22f, Color.White) }
        T("Poster lagu", 18f, color = Color.White, weight = 600, modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 1, softWrap = false)
        PsIb({ if (st.changed) { Pst.cutJob?.cancel(); st.cutting = false; st.reset() } }, Modifier.size(40.dp), alpha = if (st.changed) 1f else .35f, enabled = st.changed) { PsIc("hist", 24f) }
        PsIb({ psExport(st, true) }, Modifier.size(40.dp)) { KIc("share", 22f, Color.White) }
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFFE3E3E8))
                .tap(enabled = !st.saving, scale = .94f) { psExport(st, false) }.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) { T(if (st.saving) "Menyimpan…" else "Simpan", 15f, color = Color(0xFF1A1A1C), weight = 600, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun PsCutBar(st: PState, modifier: Modifier) {
    Row(
        modifier.padding(top = 2.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xCC1F1F23)).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        T("Memotong latar… ${st.cutPct}%", 13f, color = Color.White, weight = 500, maxLines = 1, softWrap = false)
        Box(
            Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).tap(scale = .94f) { Pst.cutJob?.cancel() }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) { T("Batal", 13f, color = Color(0xFF8FB8FF), weight = 600) }
    }
}

@Composable
private fun PsKb(on: Boolean): Float {
    if (!on) return 0f
    val tr = rememberInfiniteTransition(label = "kb")
    val v by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Reverse), label = "kbv")
    return v
}

private fun psHandle(o: POv, W: Int, H: Int, pad: Float): Offset {
    val sz = PRender.ovSize(o.snap(), W, H)
    val cx = o.x * W; val cy = o.y * H
    val lx = sz[0] / 2f + pad; val ly = sz[1] / 2f + pad
    val a = o.rt * PI.toFloat() / 180f
    return Offset(cx + lx * cos(a) - ly * sin(a), cy + lx * sin(a) + ly * cos(a))
}

private fun psHit(o: POv, p: Offset, W: Int, H: Int, pad: Float): Boolean {
    val sz = PRender.ovSize(o.snap(), W, H)
    val a = -o.rt * PI.toFloat() / 180f
    val dx = p.x - o.x * W; val dy = p.y - o.y * H
    val lx = dx * cos(a) - dy * sin(a); val ly = dx * sin(a) + dy * cos(a)
    return abs(lx) <= sz[0] / 2f + pad && abs(ly) <= sz[1] / 2f + pad
}

@Composable
private fun PsCanvas(st: PState, base: Bitmap?, fmt: PFmt) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val ar = fmt.w.toFloat() / fmt.h
        val w = min(maxWidth.value, maxHeight.value * ar)
        val h = w / ar
        val moving = st.photo != null && st.d.pMove == 0
        val kb = PsKb(moving)
        val pnt = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
        Canvas(
            Modifier.size(w.dp, h.dp).clip(RoundedCornerShape(3.dp))
                .pointerInput(st) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val W = size.width; val H = size.height
                        val hr = 24.dp.toPx(); val padPx = 8.dp.toPx(); val tol = 10.dp.toPx()
                        var mode = 0
                        var target: POv? = null
                        val cur = st.sel
                        if (cur != null && cur in st.items && (psHandle(cur, W, H, padPx) - down.position).getDistance() < hr) { mode = 2; target = cur }
                        if (mode == 0) {
                            for (i in st.items.indices.reversed()) {
                                val o = st.items[i]
                                if (psHit(o, down.position, W, H, tol)) { mode = 1; target = o; break }
                            }
                        }
                        val t = target
                        if (mode == 0 || t == null) {
                            val up = waitForUpOrCancellation()
                            if (up != null) st.sel = null
                            return@awaitEachGesture
                        }
                        val wasSel = st.sel === t
                        st.sel = t
                        var moved = false
                        val sc0 = t.sc; val rt0 = t.rt
                        val cx = t.x * W; val cy = t.y * H
                        val a0 = atan2(down.position.y - cy, down.position.x - cx)
                        val d0 = hypot(down.position.x - cx, down.position.y - cy).coerceAtLeast(1f)
                        var last = down.position
                        val slop = viewConfiguration.touchSlop
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (ch.changedToUp()) {
                                if (!moved && wasSel && mode == 1 && t is PText) Pst.openText(t)
                                break
                            }
                            if (!ch.pressed) break
                            val pos = ch.position
                            if (!moved && (pos - down.position).getDistance() > slop) moved = true
                            if (moved) {
                                ch.consume()
                                if (mode == 1) {
                                    t.x = (t.x + (pos.x - last.x) / W).coerceIn(0f, 1f)
                                    t.y = (t.y + (pos.y - last.y) / H).coerceIn(0f, 1f)
                                } else {
                                    val d = hypot(pos.x - cx, pos.y - cy)
                                    val a = atan2(pos.y - cy, pos.x - cx)
                                    t.sc = (sc0 * d / d0).coerceIn(if (t is PText) 30f else 20f, if (t is PText) 600f else 500f)
                                    var r = rt0 + (a - a0) * 180f / PI.toFloat()
                                    while (r > 180f) r -= 360f
                                    while (r < -180f) r += 360f
                                    t.rt = r
                                }
                            }
                            last = pos
                        }
                    }
                }
        ) {
            val W = size.width.toInt(); val H = size.height.toInt()
            drawIntoCanvas { cv ->
                val nc = cv.nativeCanvas
                if (base != null) {
                    nc.save()
                    if (moving) {
                        val sc = 1f + .03f * kb
                        nc.scale(sc, sc, size.width / 2f, size.height / 2f)
                        nc.translate(-size.width * .012f * kb, size.height * .006f * kb)
                    }
                    nc.drawBitmap(base, null, RectF(0f, 0f, size.width, size.height), pnt)
                    nc.restore()
                } else {
                    nc.drawColor(0xFF1A1214.toInt())
                }
                PRender.overlay(nc, st.items.map { it.snap() }, W, H)
            }
            val s = st.sel
            if (s != null && s in st.items) {
                val sz = PRender.ovSize(s.snap(), W, H)
                val cx = s.x * W; val cy = s.y * H
                val pad = 8.dp.toPx()
                rotate(s.rt, Offset(cx, cy)) {
                    drawRect(
                        Color.White, Offset(cx - sz[0] / 2f - pad, cy - sz[1] / 2f - pad), Size(sz[0] + 2 * pad, sz[1] + 2 * pad),
                        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx())))
                    )
                    val hp = Offset(cx + sz[0] / 2f + pad, cy + sz[1] / 2f + pad)
                    drawCircle(PsBlue, 9.dp.toPx(), hp)
                    drawCircle(Color.White, 9.dp.toPx(), hp, style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun PsChipRow(st: PState, fmt: PFmt) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(PsCh).tap(scale = .95f) { Pst.fmtOpen = !Pst.fmtOpen }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KIc("phone", 16f, Color.White)
                T(fmt.label, 14f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
                PsIc("chevs", 16f, PsDim)
            }
            if (Pst.fmtOpen) {
                val dy = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.roundToPx() }
                Popup(alignment = Alignment.TopStart, offset = IntOffset(0, dy), onDismissRequest = { Pst.fmtOpen = false }, properties = PopupProperties(focusable = true)) {
                    Column(Modifier.width(240.dp).clip(RoundedCornerShape(18.dp)).background(PsCh2).padding(vertical = 6.dp)) {
                        for ((i, f) in PFMTS.withIndex()) {
                            Row(
                                Modifier.fillMaxWidth().tap(scale = .98f) { st.upd { copy(fmt = i) }; Pst.fmtOpen = false }.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                T(f.label, 14.5f, color = Color.White, weight = if (i == st.d.fmt) 700 else 500, modifier = Modifier.weight(1f))
                                if (i == st.d.fmt) KIc("check", 16f, Color.White, sw = 2.6f)
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(PsCh).tap(scale = .95f) { psShuffle(st) }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            KIc("shuffle", 16f, Color.White)
            T("Acak desain", 14f, color = Color.White, weight = 600, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun PsTabRow() {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((i, n) in PsTabs.withIndex()) {
            val on = i == Pst.tab
            Box(
                Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Color(0xFFF1F1F4) else Color(0x14FFFFFF))
                    .tap(scale = .94f) { Pst.tab = i }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) { T(n, 14f, color = if (on) Color(0xFF151518) else Color.White, weight = 600, maxLines = 1, softWrap = false) }
        }
    }
}

// ---------------------------------------------------------------------------------- panel tab
@Composable
private fun PsPanel(st: PState) {
    val tab = Pst.tab
    if (tab == 7) { PsTabLagu(st); return }
    val sc = androidx.compose.runtime.key(tab) { rememberScrollState() }
    Column(
        Modifier.fillMaxSize().verticalScroll(sc).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (tab) {
            0 -> PsTabFoto(st)
            1 -> PsTabKartu(st)
            2 -> PsTabGaya(st)
            3 -> PsTabLatar(st)
            4 -> PsTabEfek(st)
            5 -> PsTabTeks(st)
            6 -> PsTabStiker(st)
            else -> PsTabEkspor(st)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PsFlow(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun PsRowScroll(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun PsGlowRow(st: PState) {
    val d = st.d
    PsLabel("Warna cahaya")
    PsRowScroll {
        Box(
            Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(if (d.glowCol < 0) PsSel else Color.Transparent).tap(scale = .94f) { st.upd { copy(glowCol = -1) } }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) { T("Otomatis", 13.5f, color = if (d.glowCol < 0) Color.White else PsDim, weight = 600, maxLines = 1, softWrap = false) }
        for ((i, c) in GLOW_COLS.withIndex()) PsSwatch(Color(c), d.glowCol == i) { st.upd { copy(glowCol = i) } }
    }
}

@Composable
private fun PsBgSection(st: PState) {
    val d = st.d
    PsLabel("Latar")
    PsSl("Redup", d.dim, 0f, 100f) { v -> st.upd { copy(dim = v) } }
    PsSl("Buram", d.blur, 0f, 100f) { v -> st.upd { copy(blur = v) } }
    PsSl("Cahaya kartu", d.glow, 0f, 100f) { v -> st.upd { copy(glow = v) } }
    PsGlowRow(st)
}

@Composable
private fun PsTabFoto(st: PState) {
    val d = st.d
    if (st.photo == null) {
        PsFlow {
            PsBtn("Pilih foto", { psPickPhoto(st) }, icon = { KIc("image", 18f, Color.White) })
            PsBtn("Pilih video", { psPickVideo(st) }, icon = { PsIc("film", 18f) })
        }
    } else {
        PsFlow {
            PsBtn("Ganti foto", { psPickPhoto(st) })
            PsBtn("Pilih video", { psPickVideo(st) })
            PsBtn("Hapus foto", { Pst.cutJob?.cancel(); st.cutting = false; st.putPhoto(null) })
        }
        if (st.cut != null) {
            PsFlow { PsBtn(if (d.useCut) "Kembalikan latar" else "Potong latar lagi", { st.upd { copy(useCut = !useCut) } }) }
        } else if (!st.cutting) {
            PsFlow { PsBtn("Potong latar", { psStartCut(st) }) }
        }
        PsLabel("Tingkatkan kualitas")
        PsSeg(listOf("Mati", "Tajam", "HD"), d.pq) { v -> st.upd { copy(pq = v) } }
        PsSl("Ukuran", d.pScale, 20f, 300f) { v -> st.upd { copy(pScale = v) } }
        PsSl("Geser kiri-kanan", d.pX, -100f, 100f) { v -> st.upd { copy(pX = v) } }
        PsSl("Geser atas-bawah", d.pY, -100f, 100f) { v -> st.upd { copy(pY = v) } }
        PsFlow {
            PsBtn("Isi layar", { st.upd { copy(pFit = false, pScale = 100f, pX = 0f, pY = 0f) } })
            PsBtn("Tampilkan utuh", { st.upd { copy(pFit = true, pScale = 100f, pX = 0f, pY = 0f) } })
            PsBtn("Putar", { st.upd { copy(pRot = (pRot + 1) % 4) } }, icon = { KIc("retry", 16f, Color.White) })
            PsBtn("Cermin", { st.upd { copy(pFlip = !pFlip) } }, icon = { PsIc("mirror", 18f) })
        }
        PsLabel("Gerakan foto")
        PsSeg(listOf("Bergerak", "Diam"), d.pMove) { v -> st.upd { copy(pMove = v) } }
        PsHint("Gerakan hanya terlihat di pratinjau; poster yang disimpan berupa gambar diam.")
    }
    PsBgSection(st)
}

@Composable
private fun PsTabKartu(st: PState) {
    val d = st.d
    PsLabel("Tata letak")
    PsSeg(listOf("Tersebar", "Rapi", "Tumpuk"), d.layout) { v -> st.upd { copy(layout = v) } }
    PsSl("Ukuran kartu", d.cardSize, 60f, 140f) { v -> st.upd { copy(cardSize = v) } }
    PsSl("Kemiringan", d.tilt, 0f, 200f) { v -> st.upd { copy(tilt = v) } }
    PsLabel("Isi kartu")
    PsSw("Judul dan artis", d.showTxt) { v -> st.upd { copy(showTxt = v) } }
    PsSw("Bar progres", d.showProg) { v -> st.upd { copy(showProg = v) } }
    PsSw("Tombol putar", d.showCtl) { v -> st.upd { copy(showCtl = v) } }
    PsSw("Kilau di pojok", d.sparkle) { v -> st.upd { copy(sparkle = v) } }
}

@Composable
private fun PsTabGaya(st: PState) {
    val d = st.d
    PsLabel("Kaca")
    PsSeg(GLASS_NAMES, d.glass) { v -> st.upd { copy(glass = v) } }
    PsSl("Perspektif", d.persp, 0f, 100f) { v -> st.upd { copy(persp = v) } }
    PsSl("Ketebalan", d.thick, 0f, 100f) { v -> st.upd { copy(thick = v) } }
    PsSl("Kaca buram", d.frost, 0f, 100f) { v -> st.upd { copy(frost = v) } }
    PsSl("Kekeruhan", d.haze, 0f, 100f) { v -> st.upd { copy(haze = v) } }
    PsSl("Sudut", d.corner, 0f, 100f) { v -> st.upd { copy(corner = v) } }
    PsSl("Pantulan", d.refl, 0f, 100f) { v -> st.upd { copy(refl = v) } }
    PsSl("Kedalaman fokus", d.dof, 0f, 100f) { v -> st.upd { copy(dof = v) } }
    PsLabel("Bayangan")
    PsSl("Kekuatan", d.shStr, 0f, 100f) { v -> st.upd { copy(shStr = v) } }
    PsSl("Jarak", d.shDist, 0f, 100f) { v -> st.upd { copy(shDist = v) } }
    PsSl("Arah", d.shDir, 0f, 360f, "°") { v -> st.upd { copy(shDir = v) } }
    PsSeg(listOf("Netral", "Hangat", "Warna sampul"), d.shCol) { v -> st.upd { copy(shCol = v) } }
    Box(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).tap(scale = .96f) { st.upd { resetCards() } },
        contentAlignment = Alignment.Center
    ) { T("Atur ulang gaya kartu", 14f, color = Color(0xFF8FB8FF), weight = 600) }
}

@Composable
private fun PsTabLatar(st: PState) {
    val d = st.d
    PsSeg(listOf("Asli", "Sampul buram", "Gradasi", "Polos"), d.bg) { v -> st.upd { copy(bg = v) } }
    if (st.cut != null && d.useCut) PsHint(if (d.bg == 0) "Latar asli dari fotomu tampil di belakang kartu; orang yang dipotong tetap di depan kartu." else "Latar foto diganti; orang yang dipotong tetap di depan kartu.")
    else if (st.photo != null) PsHint("Foto dipakai sebagai latar poster, jadi pilihan latar tidak terlihat.")
    PsSl("Vinyet", d.vign, 0f, 100f) { v -> st.upd { copy(vign = v) } }
}

@Composable
private fun PsTabEfek(st: PState) {
    val d = st.d
    PsSl("Butiran film", d.grain, 0f, 100f) { v -> st.upd { copy(grain = v) } }
    PsSl("Pendar", d.bloom, 0f, 100f) { v -> st.upd { copy(bloom = v) } }
    PsLabel("Filter warna")
    PsSeg(listOf("Asli", "Hangat", "Dingin", "Pudar"), d.filt) { v -> st.upd { copy(filt = v) } }
}

@Composable
private fun PsTabTeks(st: PState) {
    PsBtn("Tambah teks", { Pst.openText(null) }, icon = { KIc("plus", 18f, Color.White) })
    val s = st.sel as? PText
    if (s != null && s in st.items) {
        PsFlow {
            PsBtn("Ubah teks", { Pst.openText(s) }, icon = { KIc("edit", 16f, Color.White) })
            PsBtn("Gandakan", { psDup(st, s) }, icon = { PsIc("copy", 18f) })
            PsBtn("Hapus", { st.items.remove(s); st.sel = null }, icon = { KIc("trash", 16f, Color.White) })
        }
        PsSeg(FONT_NAMES, s.font) { v -> s.font = v }
        PsLabel("Warna")
        PsRowScroll { for (c in TXT_COLS) PsSwatch(Color(c), s.color == c) { s.color = c } }
        PsSl("Ukuran", s.sc, 30f, 600f) { v -> s.sc = v }
        PsSl("Putar", s.rt, -180f, 180f, "°") { v -> s.rt = v }
    } else if (st.items.any { it is PText }) {
        PsHint("Ketuk teks untuk mengubahnya")
    }
}

@Composable
private fun PsTabStiker(st: PState) {
    val n = st.items.count { it is PSticker }
    PsHint("$n dari 30")
    PsFlow {
        PsBtn("Burung", { psAddSticker(st, 1, null) })
        PsBtn("Kilau", { psAddSticker(st, 2, null) }, icon = { PsIc("spark", 18f) })
        PsBtn("Tambah stiker", { psPickSticker(st) }, icon = { KIc("plus", 18f, Color.White) })
    }
    val s = st.sel as? PSticker
    if (s != null && s in st.items) {
        PsFlow {
            PsBtn("Cermin", { s.flip = !s.flip }, icon = { PsIc("mirror", 18f) })
            PsBtn("Gandakan", { psDup(st, s) }, icon = { PsIc("copy", 18f) })
            PsBtn("Hapus", { st.items.remove(s); st.sel = null }, icon = { KIc("trash", 16f, Color.White) })
        }
        PsSl("Ukuran", s.sc, 20f, 500f) { v -> s.sc = v }
        PsSl("Putar", s.rt, -180f, 180f, "°") { v -> s.rt = v }
    }
    PsLabel("Stiker kamu")
    if (st.userStk.isEmpty()) PsHint("Belum ada stiker. Tambahkan dari foto kamu.")
    else PsRowScroll {
        for (b in st.userStk.toList()) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(PsCh).tap(scale = .92f) { psAddSticker(st, 3, b) }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(56.dp)) {
                    drawIntoCanvas { cv ->
                        val k = min(size.width / b.width, size.height / b.height)
                        val dw = b.width * k; val dh = b.height * k
                        cv.nativeCanvas.drawBitmap(b, null, RectF((size.width - dw) / 2f, (size.height - dh) / 2f, (size.width + dw) / 2f, (size.height + dh) / 2f), null)
                    }
                }
            }
        }
    }
}

@Composable
private fun PsTabLagu(st: PState) {
    val ids = remember { psList() }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { T("${st.songs.size} dari 5", 14f, color = PsDim) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(ids, key = { it }) { id ->
                val on = id in st.songs
                PsSongRow(id, on, !on && st.songs.size >= 5) {
                    if (on) { if (st.songs.size <= 1) Ov.toast("Minimal 1 lagu") else st.songs.remove(id) }
                    else if (st.songs.size < 5) st.songs.add(id)
                }
            }
        }
    }
}

@Composable
private fun PsTabEkspor(st: PState) {
    val f = PFMTS[st.d.fmt.coerceIn(0, PFMTS.lastIndex)]
    PsLabel("Format")
    PsSeg(listOf("PNG", "JPEG"), st.d.out) { v -> st.upd { copy(out = v) } }
    T("Ukuran ${f.w} × ${f.h} px (${f.name})", 13.5f, color = PsDim)
}

// ---------------------------------------------------------------------------------- dialog teks
@Composable
private fun PsTextDialog() {
    if (!Pst.dlgOn) return
    val fr = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    var tv by remember { mutableStateOf(Pst.dlgText) }
    LaunchedEffect(Unit) { delay(150); try { fr.requestFocus(); kb?.show() } catch (e: Throwable) { } }
    fun done() {
        val s = tv.trim()
        if (s.isEmpty()) { Ov.toast("Tulis sesuatu dulu"); return }
        val st = Pst.st ?: return
        val tg = Pst.dlgTarget
        if (Pst.dlgNew || tg == null) {
            val n = PText(s, 0, 0xFFFFFFFF.toInt(), .5f, .5f, 100f, 0f)
            st.items.add(n); st.sel = n
        } else tg.text = s
        Pst.dlgOn = false
    }
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectTapGestures { Pst.dlgOn = false } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(24.dp).widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(PsCh2)
                .pointerInput(Unit) { detectTapGestures { } }.padding(24.dp)
        ) {
            T(if (Pst.dlgNew) "Tambah teks" else "Ubah teks", 21f, color = Color.White, weight = 600)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1B1B1F)).padding(horizontal = 14.dp, vertical = 14.dp)) {
                if (tv.isEmpty()) T("Tulis sesuatu", 16f, color = PsDim)
                BasicTextField(
                    tv, { if (it.length <= 120) tv = it }, Modifier.fillMaxWidth().focusRequester(fr),
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White)
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                Box(Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).tap(scale = .94f) { Pst.dlgOn = false }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    T("Batal", 15f, color = Color(0xFF8FB8FF), weight = 600)
                }
                Box(Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).tap(scale = .94f) { done() }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    T("Selesai", 15f, color = Color(0xFF8FB8FF), weight = 600)
                }
            }
        }
    }
}


// ---------------------------------------------------------------------------------- skenario uji (hanya dipakai lewat --es nav di build debug)
object PstDbg {
    val NAVS = listOf(
        "postpick", "post0", "post1", "post2", "post3", "post4", "post5", "post6", "post7", "post8",
        "posttext", "poststk", "postphoto", "postexport", "postf2", "postf4", "postdlg", "postshuf", "postfmtmenu", "postexportjpg", "postlight",
        "postphotohd", "postphotofit", "postphotobg", "postcutbg1", "postcutbg2", "postcutbg3", "postcutseam"
    )

    private fun art(i: Int): Bitmap {
        val cols = arrayOf(
            intArrayOf(0xFFE8452A.toInt(), 0xFF7A1A12.toInt()), intArrayOf(0xFF1FA6A0.toInt(), 0xFF10464A.toInt()),
            intArrayOf(0xFF63B83A.toInt(), 0xFF1F5A1A.toInt()), intArrayOf(0xFFD8D8DC.toInt(), 0xFF6A6A72.toInt()),
            intArrayOf(0xFF3CC8F0.toInt(), 0xFF1A4F9A.toInt()), intArrayOf(0xFFEF5DA8.toInt(), 0xFF4A1040.toInt())
        )
        val c = cols[i % cols.size]
        val bm = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bm)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 640f, 640f, c[0], c[1], android.graphics.Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, 640f, 640f, p)
        p.shader = null; p.color = 0x55000000; cv.drawCircle(430f, 420f, 170f, p)
        p.color = 0xCCFFFFFF.toInt(); p.textSize = 120f; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        cv.drawText(arrayOf("POPS", "Jazz", "Lofi", "Rain", "Neo", "Aya")[i % 6], 50f, 150f, p)
        return bm
    }

    fun run(nav: String) {
        val ids = Lib.all()
        if (ids.isEmpty()) { Log.i("DMTEST", "poster dbg: pustaka kosong"); return }
        for ((i, id) in ids.take(6).withIndex()) Lib.tr(id)?.let { Covers.set("dbgp$i", art(i)); it.cv = "dbgp$i" }
        Covers.ver++
        val first = Lib.tr(ids.getOrNull(1) ?: ids[0]) ?: return
        Pst.start(first)
        if (nav == "postpick") return
        Pst.pick.clear(); Pst.pick.addAll(ids.take(if (nav == "postlight") 5 else 5)); Pst.next()
        val st = Pst.st ?: return
        Pst.tab = nav.removePrefix("post").toIntOrNull() ?: 0
        when (nav) {
            "posttext" -> {
                Pst.tab = 5
                val a = PText("Rainy", 4, 0xFFFFFFFF.toInt(), .42f, .52f, 195f, -14f); st.items.add(a)
                val b = PText("Dreaming Music", 3, 0xFFF1B81F.toInt(), .5f, .88f, 90f, 0f); st.items.add(b)
                st.sel = a
            }
            "poststk" -> {
                Pst.tab = 6
                psAddSticker(st, 1, null); st.items.last().let { it.sc = 244f; it.rt = -8f; it.x = .45f; it.y = .55f }
                psAddSticker(st, 2, null); st.items.last().let { it.x = .75f; it.y = .2f; it.sc = 160f }
            }
            "postdlg" -> { Pst.tab = 5; Pst.openText(null) }
            "postshuf" -> { Pst.tab = 2; psShuffle(st) }
            "postf2" -> { Pst.tab = 8; st.upd { copy(fmt = 2) } }
            "postf4" -> { Pst.tab = 8; st.upd { copy(fmt = 4) } }
            "postfmtmenu" -> { Pst.fmtOpen = true }
            "postlight" -> { Pst.tab = 2; st.upd { copy(glass = 1, haze = 30f, frost = 80f) } }
            "postexport", "postexportjpg" -> {
                Pst.tab = 8
                if (nav == "postexportjpg") st.upd { copy(out = 1) }
                val a = PText("Rainy", 4, 0xFFFFFFFF.toInt(), .42f, .52f, 195f, -14f); st.items.add(a)
                psAddSticker(st, 1, null); st.items.last().let { it.sc = 200f; it.x = .5f; it.y = .6f }
                AppScope.launch { delay(2500); psExport(st, false) }
            }
            "postphoto", "postphotohd", "postphotofit", "postphotobg", "postcutbg1", "postcutbg2", "postcutbg3", "postcutseam" -> {
                Pst.tab = 0
                AppScope.launch {
                    val b = withContext(Dispatchers.IO) {
                        try {
                            val c = java.net.URL("https://commons.wikimedia.org/wiki/Special:FilePath/Albert_Einstein_Head.jpg?width=800").openConnection() as java.net.HttpURLConnection
                            c.setRequestProperty("User-Agent", Net.APP_UA); c.connectTimeout = 15000; c.readTimeout = 20000
                            c.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                        } catch (e: Throwable) { Log.i("DMTEST", "poster foto uji GAGAL $e"); null }
                    }
                    if (b != null) {
                        Log.i("DMTEST", "poster foto uji ${b.width}x${b.height}")
                        st.putPhoto(b); psResetPhoto(st); psStartCut(st)
                        var n = 0
                        while ((st.cutting || (st.cut == null && n < 4)) && n < 150) { delay(200); n++ }
                        when (nav) {
                            "postphotohd" -> st.upd { copy(pq = 2) }
                            "postphotofit" -> st.upd { copy(pFit = true, pScale = 70f, pRot = 1, pFlip = true) }
                            "postphotobg" -> st.upd { copy(useCut = false) }
                            "postcutbg1" -> { Pst.tab = 3; st.upd { copy(bg = 1) } }
                            "postcutbg2" -> { Pst.tab = 3; st.upd { copy(bg = 2) } }
                            "postcutbg3" -> { Pst.tab = 3; st.upd { copy(bg = 3) } }
                            "postcutseam" -> {
                                // uji sambungan: potongan = separuh kiri foto (tepi lurus), kartu dikecilkan -> garis sambung tidak boleh terlihat
                                Pst.tab = 3
                                val ph = st.photo
                                if (ph != null) {
                                    val half = android.graphics.Bitmap.createBitmap(ph.width, ph.height, android.graphics.Bitmap.Config.ARGB_8888)
                                    val cc = android.graphics.Canvas(half)
                                    cc.save(); cc.clipRect(0f, 0f, ph.width * .5f, ph.height.toFloat()); cc.drawBitmap(ph, 0f, 0f, null); cc.restore()
                                    st.putCut(half)
                                }
                                st.upd { copy(cardSize = 1f, dim = 40f, vign = 80f) }
                            }
                        }
                    }
                }
            }
        }
    }
}
