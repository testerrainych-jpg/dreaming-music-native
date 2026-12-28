package com.dreaming.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember

/**
 * Kinerja: animasi dekoratif yang berjalan terus (kilau, karakter melayang, denyut api) dihentikan selama halaman
 * utama tertutup penuh oleh halaman musik / pemutar. Tanpa ini Beranda di bawah tetap menggambar 60 frame per detik
 * di balik layar penuh sehingga halaman musik terasa berat.
 */
object Perf {
    /** halaman utama tidak terlihat sama sekali (tertutup halaman musik atau pemutar penuh) */
    val covered: State<Boolean> = derivedStateOf { (Sq.open && Sq.prog.value > .98f) || (Np.open && Np.g.value > .98f) }
}

/** Nilai 0..1 bolak-balik (seperti infiniteRepeatable + Reverse) yang berhenti selama [active] bernilai false. */
@Composable
fun rememberPingPong(durationMs: Int, easing: Easing, active: Boolean): State<Float> {
    val a = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            while (true) {
                a.animateTo(1f, tween(durationMs, easing = easing))
                a.animateTo(0f, tween(durationMs, easing = easing))
            }
        }
    }
    return a.asState()
}
