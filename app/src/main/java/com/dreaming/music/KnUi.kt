package com.dreaming.music

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

// ============ komponen bersama overlay "kn" web (Pencarian, Leaderboard, pemutar mini) ============

/** `.kn-ib`: tombol ikon bulat. Ikon 14px karena `.kn-ov button{font:inherit}` mengalahkan font-size .kn-ib. */
@Composable
fun KnIb(
    icon: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    box: Float = 44f, ic: Float = 14f, sw: Float = 2f, alpha: Float = 1f, tint: Color? = null, spin: Boolean = false, iconAlpha: Float = 1f, fill: Boolean = false
) {
    val pal = LocalPal.current
    var held by remember { mutableStateOf(false) }
    val col = tint ?: pal.tx
    Box(
        modifier.size(box.dp).graphicsLayer { this.alpha = alpha }
            .tap(onHold = { held = it }, onClick = onClick)
            .clip(CircleShape).background(if (held) hsl(pal.h, 30f, 50f, .18f) else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        if (spin) KnSpin(ic, col) else Box(Modifier.graphicsLayer { this.alpha = iconAlpha }) { KIc(icon, ic, col, sw = sw, fill = fill) }
    }
}

/** `.kn-btn` (+ `.g` = ghost). Teks mengikuti ukuran font induk (14px, di `.kn-em` 15px). */
@Composable
fun KnBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, ghost: Boolean = false, icon: String? = null, fs: Float = 14f) {
    val pal = LocalPal.current
    val fg = if (ghost) pal.pd else Color.White
    Row(
        modifier.height(42.dp).tap(onClick = onClick).clip(RoundedCornerShape(21.dp)).background(if (ghost) pal.ch else pal.p).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) KIc(icon, fs, fg)
        T(text, fs, color = fg, maxLines = 1, softWrap = false)
    }
}

/** `.kn-r`: baris daftar (padding 7 4 7 2, gap 12, radius 14, `.on` = sedang diputar, :active = sorot sentuh). */
@Composable
fun KnRowBox(on: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val pal = LocalPal.current
    var held by remember { mutableStateOf(false) }
    val bg = if (on) hsl(pal.h, 60f, 60f, .16f) else if (held) hsl(pal.h, 30f, 50f, .12f) else Color.Transparent
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg)
            .pointerInput(onClick) { detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }, onTap = { onClick() }) }
            .padding(start = 2.dp, top = 7.dp, end = 4.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content
    )
}

/** `.kn-tx small i`: lencana sumber. */
@Composable
fun KnBadge(s: String) {
    val pal = LocalPal.current
    Box(Modifier.padding(end = 5.dp).clip(RoundedCornerShape(5.dp)).background(pal.ch).padding(horizontal = 5.dp)) {
        T(s, 10f, color = pal.pd, weight = 700, maxLines = 1, softWrap = false)
    }
}

/** `.kn-tx`: `<b>` judul + `<small>` (opacity .7, margin-top 2) dengan lencana opsional. */
@Composable
fun RowScope.KnTx(title: String, sub: String, badge: String = "", tsz: Float = 15f, ssz: Float = 12.5f, subMt: Float = 2f) {
    Column(Modifier.weight(1f)) {
        T(title, tsz, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().padding(top = subMt.dp).graphicsLayer { alpha = .7f }, verticalAlignment = Alignment.Top) {
            if (badge.isNotEmpty()) KnBadge(badge)
            T(sub, ssz, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
        }
    }
}

/** `.kn-th`. */
@Composable
fun KnThumb(url: String, size: Float, round: Boolean = false, rad: Float = 10f, icon: String = "music", px: Int = 128) {
    NetCover(url, px, Modifier.size(size.dp).clip(if (round) CircleShape else RoundedCornerShape(rad.dp)), icon)
}

/** `.kn-h`. */
@Composable
fun KnH(text: String) {
    T(text, 19f, weight = 700, modifier = Modifier.padding(start = 2.dp, top = 14.dp, bottom = 8.dp))
}

/** `.kn-em`: keadaan kosong / galat (opacity .75, padding 40 18, teks 15px/1.5). [actions] = baris tombol (margin-top 14). */
@Composable
fun KnEm(title: String, msg: String, actions: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = .75f }.padding(horizontal = 18.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        T(title, 17f, weight = 700, lh = 25.5f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
        T(msg, 15f, lh = 22.5f, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (actions != null) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(3.9.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** `.kn-load`. */
@Composable
fun KnLoad(msg: String = "Mencari…") {
    val pal = LocalPal.current
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = .8f }.padding(26.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically
    ) { KnSpin(20f, pal.tx); T(msg, 14f) }
}

/** `.kn-note` (12px, opacity .7, lh 1.45, padding 6 4). */
@Composable
fun KnBodyNote(text: String, rich: AnnotatedString? = null) {
    T(text, 12f, alpha = .7f, lh = 17.4f, rich = rich, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp))
}

/** `.kn-err`. */
@Composable
fun KnErrBox(text: String) {
    val pal = LocalPal.current
    val bg = if (pal.dk) hsl(0f, 30f, 20f) else hsl(0f, 80f, 95f)
    val fg = if (pal.dk) Color(0xFFFFB4AB) else Color(0xFF8A1C14)
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 14.dp, vertical = 12.dp)) {
        T(text, 13f, color = fg, lh = 18.2f)
    }
}

/** Teks tebal sebagian (<b>) sebagai AnnotatedString. */
fun knRich(vararg parts: Pair<String, Boolean>): AnnotatedString = buildAnnotatedString {
    for ((s, b) in parts) if (b) withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(s) } else append(s)
}

/** Navigasi bawah overlay (`.kn-nav`): kaca di mode glass. */
@Composable
fun KnNav(modifier: Modifier, searchOn: Boolean, lbOn: Boolean, homeOn: Boolean = false, backdrop: Backdrop? = null, onPick: (String) -> Unit) {
    val pal = LocalPal.current
    val gl = Dm.glass
    val bw = if (gl) 1 else 0
    Row(
        modifier.fillMaxWidth().height(64.dp)
            .panel(32f, pal.nb, borderW = bw.toFloat(), borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, backdrop = backdrop)
            .padding(horizontal = (8 + bw).dp, vertical = bw.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for ((id, ic, lab) in listOf(Triple("home", "home", "Beranda"), Triple("search", "search", "Cari"), Triple("lib", "music", "Pustaka"), Triple("lb", "trophy", "Leaderboard"))) {
            val sel = if (id == "lb") lbOn else if (id == "search") searchOn else if (id == "home") homeOn else false
            val lbl = id == "lb"
            Column(
                Modifier.weight(1f).height(52.dp).tap { onPick(id) }.clip(RoundedCornerShape(26.dp)).background(if (sel) pal.ch else Color.Transparent),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                val col = if (sel) pal.pd else pal.tx.copy(alpha = .75f)
                KIc(ic, 22f, col)
                T(lab, if (lbl) 10f else 11f, color = col, weight = 600, ls = if (lbl) -.1f else null, softWrap = false, maxLines = 1)
            }
        }
    }
}

/** Pemutar mini overlay (`.kn-mini`). */
@Composable
fun KnMini(modifier: Modifier, backdrop: Backdrop? = null) {
    val t = Lib.tr(Player.cur) ?: return
    val pal = LocalPal.current
    val busy = Player.busy == t.id
    val gl = Dm.glass
    val bw = if (gl) 1 else 0
    Box(
        modifier.fillMaxWidth().height(58.dp)
            // saat pemutar penuh tumbuh dari kapsul ini, kapsul larut bersamaan dengan wadah yang menggantikannya
            .graphicsLayer { val gg = Np.g.value; alpha = if (gg <= .001f) 1f else 1f - win(gg, 0f, .3f) }
            .panel(29f, pal.nb, borderW = bw.toFloat(), borderColor = Color.Transparent, shadow = hsl(pal.h, 60f, 30f, .22f), shBlur = 22f, shDy = 6f, clip = true, backdrop = backdrop)
            .capturePos()
            .plainClick { openNowPlaying(Np.cap) }
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = (6 + bw).dp, end = (8 + bw).dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(46.dp).onGloballyPositioned { Np.capThumb = it.boundsInRoot() }.clip(CircleShape).background(pal.ch), contentAlignment = Alignment.Center) {
                KIc("music", 22f, pal.pd)
                TrackCover(t, 96, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                T(t.t, 14f, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.padding(top = 2.dp).graphicsLayer { alpha = .7f }) { T(t.a, 12f, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            KnIb(if (Player.playing && !busy) "pause" else "play", { if (!busy) Player.tg() }, tint = pal.pd, spin = busy)
            KnIb("next", { Player.nx() }, tint = pal.pd)
        }
        val fr = if (Player.dur > 0) (Player.pos.toFloat() / Player.dur).coerceIn(0f, 1f) else 0f
        Box(Modifier.align(Alignment.BottomStart).padding(start = (22 + bw).dp, end = (22 + bw).dp, bottom = bw.dp).fillMaxWidth().height(3.dp)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fr).clip(RoundedCornerShape(2.dp)).background(pal.p))
        }
    }
}

// ============ komponen sheet `#kn-sl` ============

/** `.kn-sh label` (12px, op .7, margin 8 4 2). Margin vertikal dipasang lewat Flow pemanggil. */
@Composable
fun KnLabel(text: String, modifier: Modifier = Modifier) {
    T(text, 12f, alpha = .7f, modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp))
}

/** `.kn-in`: input 46px, border 2, radius 14, bg hsla(h,20%,60%,.12), 15px, placeholder #757575 (bawaan Chrome). */
@Composable
fun KnIn(
    value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "",
    keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    password: Boolean = false
) {
    val pal = LocalPal.current
    Field(value, onValue, modifier, placeholder, h = 46f, fs = 15f, rd = 14f, padX = 14f, password = password, keyboard = keyboard, fill = hsl(pal.h, 20f, 60f, .12f), phColor = Color(0xFF757575))
}

/** `.kn-rw`: baris tombol (padding 8 4 0, gap 10); anak memakai Modifier.weight(1f). */
@Composable
fun KnRw(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** `.lb-fl`: bendera 21px, lebar 26 (glif Noto), tinggi 21. */
@Composable
fun KnFlag(f: String) {
    Box(Modifier.size(26.dp, 21.dp)) { T(f, 21f, lh = 21f, maxLines = 1, softWrap = false) }
}

/**
 * `.kn-it`: baris sheet. min-height 52, padding 8 10, gap 14, radius 14; ikon 21px op .8; b 15/600, small 12 (mt 1, op .65).
 * [ck] != null memasang slot centang (web selalu menaruh span.ck: lebar 0 bila tidak terpilih, tetapi gap 14 tetap ada).
 */
@Composable
fun KnIt(
    label: String, sub: String = "", icon: String? = null, lead: (@Composable () -> Unit)? = null, ck: Boolean? = null,
    dim: Boolean = false, tint: Color? = null, modifier: Modifier = Modifier, subSpin: Boolean = false, onClick: () -> Unit
) {
    val pal = LocalPal.current
    var held by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).graphicsLayer { alpha = if (dim) .45f else 1f }
            .tap(onHold = { held = it }, onClick = onClick)
            .clip(RoundedCornerShape(14.dp)).background(if (held) hsl(pal.h, 30f, 50f, .14f) else Color.Transparent)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (lead != null) lead()
        else if (icon != null) KIc(icon, 21f, (tint ?: pal.tx).copy(alpha = .8f))
        Column(Modifier.weight(1f)) {
            T(label, 15f, weight = 600)
            if (subSpin) Row(Modifier.padding(top = 1.dp)) {
                // web: `<span class="kn-spin" style="font-size:12px"></span> Mencari…` (inline-block 12px bertumpu pada baseline)
                Box(Modifier.padding(top = 1.2.dp)) { KnSpin(12f, pal.tx.copy(alpha = .65f)) }
                T("\u0020" + sub, 12f, alpha = .65f, lh = 18f)
            }
            else if (sub.isNotEmpty()) T(sub, 12f, alpha = .65f, modifier = Modifier.padding(top = 1.dp))
        }
        if (ck != null) {
            if (ck) Box(Modifier.size(21.dp, 27.dp)) { KIc("check", 21f, pal.p.copy(alpha = .8f), sw = 2.6f) } else Box(Modifier.size(0.dp))
        }
    }
}

/** `.kn-lk`: kotak tautan (12.5px, padding 10 12, radius 12, gap 8, bg hsla(h,20%,60%,.12)); [busy] = spinner + "Mencari link video…". */
@Composable
fun KnLk(text: String, busy: Boolean, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    Row(
        modifier.padding(horizontal = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(hsl(pal.h, 20f, 60f, .12f)).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) { KnSpin(12.5f, pal.tx); T("\u00a0Mencari link video…", 12.5f) }
        // word-break:break-all -> boleh putus di huruf mana pun (U+200B = peluang putus tanpa lebar)
        else T(text.toCharArray().joinToString("\u200B"), 12.5f)
    }
}

/** Mencatat batas kapsul lagu supaya pemutar utama bisa tumbuh/menciut tepat dari/ke kapsul itu. */
@Composable
private fun Modifier.capturePos(): Modifier {
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Np.cap = null; Np.capThumb = null } }
    return this.onGloballyPositioned { Np.cap = it.boundsInRoot() }
}
