package com.dreaming.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Kinerja: animasi dekoratif yang berjalan terus (kilau, karakter melayang, denyut api) dihentikan selama halaman
 * utama tertutup penuh oleh halaman musik / pemutar. Tanpa ini Beranda di bawah tetap menggambar 60 frame per detik
 * di balik layar penuh sehingga halaman musik terasa berat.
 */
object Perf {
    /** halaman utama tidak terlihat sama sekali (tertutup halaman musik atau pemutar penuh) */
    val covered: State<Boolean> = derivedStateOf { (Sq.open && Sq.prog.value > .98f) || (Np.open && Np.g.value > .98f) }
    /** animasi dekoratif dihentikan: halaman tertutup penuh, atau transisi pemutar/halaman musik sedang bergerak */
    fun quiet(): Boolean = covered.value || Np.g.isRunning || Np.dragging || Sq.prog.isRunning
}

/**
 * Nilai 0..1 bolak-balik (seperti infiniteRepeatable + Reverse) yang diam selama [Perf.quiet] bernilai true.
 * Status diam dibaca di dalam coroutine (snapshotFlow), jadi perubahannya tidak merakit ulang halaman pemanggil.
 * Setelah diam, gerak dilanjutkan dari posisi terakhir (tanpa lompatan).
 */
@Composable
fun rememberPingPong(durationMs: Int, easing: Easing): State<Float> {
    val a = remember { Animatable(0f) }
    val up = remember { booleanArrayOf(true) }
    LaunchedEffect(durationMs) {
        snapshotFlow { Perf.quiet() }.collectLatest { quiet ->
            if (quiet) return@collectLatest
            while (true) {
                val to = if (up[0]) 1f else 0f
                val d = (durationMs * kotlin.math.abs(to - a.value)).toInt().coerceAtLeast(1)
                a.animateTo(to, tween(d, easing = easing))
                up[0] = !up[0]
            }
        }
    }
    return a.asState()
}
