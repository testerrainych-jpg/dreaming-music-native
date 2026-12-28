package com.dreaming.music

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout

/**
 * Bahasa gerak aplikasi (satu sumber untuk semua transisi):
 *  - masuk = melambat halus (emphasized decelerate), keluar = menyingkat lebih cepat (accelerate)
 *  - perpindahan besar (kapsul ↔ pemutar, lingkaran Cari, sheet) memakai pegas yang tidak memantul:
 *    dibatalkan/dibalik di tengah jalan pun kecepatannya tetap menyambung, tanpa patah.
 */
object Motion {
    val EmphasizedDecel = CubicBezierEasing(.05f, .7f, .1f, 1f)
    val EmphasizedAccel = CubicBezierEasing(.3f, 0f, .8f, .15f)
    val Standard = CubicBezierEasing(.2f, 0f, 0f, 1f)
    val StandardAccel = CubicBezierEasing(.3f, 0f, 1f, 1f)

    private const val EPS = .0004f

    /** pemutar membuka (≈ .45 dtk), tanpa pantulan */
    fun open(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 230f, visibilityThreshold = EPS)
    /** pemutar menutup: sedikit lebih cepat dari membuka */
    fun close(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = EPS)
    /** kembali ke posisi penuh setelah tarikan jari dilepas */
    fun settle(): FiniteAnimationSpec<Float> = spring(dampingRatio = .92f, stiffness = 420f, visibilityThreshold = EPS)
    /** lingkaran Cari membuka / menutup */
    fun reveal(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 190f, visibilityThreshold = EPS)
    fun unreveal(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = EPS)
    /** halaman masuk geser dari kanan (push iOS), pegas tanpa pantulan; menutup sedikit lebih cepat */
    fun pushIn(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 210f, visibilityThreshold = EPS)
    fun pushOut(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 270f, visibilityThreshold = EPS)
    /** sheet naik */
    fun sheetIn(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = EPS)
    fun sheetOut(): FiniteAnimationSpec<Float> = tween(230, easing = EmphasizedAccel)
    /** efek tekan tombol: masuk cepat, kembali dengan pegas yang tidak memantul */
    fun pressIn(): FiniteAnimationSpec<Float> = tween(90, easing = Standard)
    fun pressOut(): FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 620f, visibilityThreshold = .002f)
}

/** Peta x dari [a, b] ke 0..1 dengan kurva halus (S) — jendela waktu untuk gerak berurutan. */
fun win(x: Float, a: Float, b: Float): Float = smooth01((x - a) / (b - a))

fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Muncul bertahap saat kemajuan [g] melewati jendela [a, b]: memudar masuk + naik [rise] dp ke posisi akhir.
 * Hanya mengubah lapisan gambar (tidak menyentuh tata letak) dan memodulasi alpha per elemen tanpa lapisan luar layar.
 */
fun Modifier.stage(g: () -> Float, a: Float, b: Float, rise: Float = 0f): Modifier = this.graphicsLayer {
    if (Np.fx and 32 != 0) return@graphicsLayer
    val v = win(g(), a, b)
    alpha = v
    if (rise != 0f) translationY = (1f - v) * rise * density
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/**
 * Dilaporkan berukuran 0×0 selama [hidden] bernilai true (anak tetap diukur & ditata penuh) — lapisan yang disembunyikan
 * tidak menahan sentuhan. [hidden] dibaca di fase tata letak, jadi perubahannya tidak memicu recomposition.
 */
fun Modifier.zeroWhen(hidden: () -> Boolean): Modifier = this.layout { m, c ->
    val p = m.measure(c)
    if (hidden()) layout(0, 0) { p.place(0, 0) } else layout(p.width, p.height) { p.place(0, 0) }
}

/** Campur warna di ruang sRGB (sama dengan gradien Android; `lerp` Compose memakai Oklab sehingga sedikit berbeda). */
fun mixC(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color, t: Float): androidx.compose.ui.graphics.Color =
    androidx.compose.ui.graphics.Color(
        a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t
    )

/** Menelan semua sentuhan (dipakai di atas sheet yang sedang menutup supaya baris di dalamnya tidak terpicu dua kali). */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/**
 * Menyempitkan komponen dari kiri sebesar [px] * kemajuan (dibaca saat tata letak, bukan saat komposisi): komponen bergeser ke kanan
 * dan lebarnya berkurang sebanyak itu. Dipakai pemutar mini yang memberi tempat tombol rumah ketika bilah bawah memadat.
 */
fun Modifier.compactShift(k: () -> Float, px: Float): Modifier = this.layout { m, c ->
    val s = (k() * px).toInt()
    val p = m.measure(c.copy(minWidth = (c.minWidth - s).coerceAtLeast(0), maxWidth = (c.maxWidth - s).coerceAtLeast(0)))
    layout(p.width + s, p.height) { p.place(s, 0) }
}
