package com.dreaming.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Layar uji (hanya lewat nav=txtcal): menggambar "HHH" dengan berbagai ukuran/tinggi baris agar posisi baseline bisa diukur dari piksel. */
@Composable
private fun LetterRow(txt: String, ls: Float?, layer: Boolean) {
    androidx.compose.foundation.layout.Row {
        for (ch in txt) {
            val m = if (layer) Modifier.graphicsLayer { alpha = 1f; scaleX = 1f } else Modifier
            if (ch == ' ') androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
            else Box(m) { T(ch.toString(), 13f, color = Color.Black, weight = 700, ls = ls, softWrap = false) }
        }
    }
}

@Composable
fun CalScreen() {
    if (Dm.calMode == 1) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            val rows: List<@Composable () -> Unit> = listOf(
                { T("Selamat pagi!", 13f, color = Color.Black, weight = 700, softWrap = false) },
                { LetterRow("Selamat pagi!", .065f, true) },
                { LetterRow("Selamat pagi!", null, true) },
                { LetterRow("Selamat pagi!", .065f, false) },
                { CompositionLocalProvider(LocalFnt provides PopFnt) { LetterRow("Selamat pagi!", .065f, true) } },
                { CompositionLocalProvider(LocalFnt provides IslFnt) { T("Selamat pagi!", 13f, color = Color.Black, weight = 700, ls = .065f, softWrap = false) } }
            )
            rows.forEachIndexed { i, r -> Box(Modifier.offset(20.dp, (40 + i * 46).dp)) { CompositionLocalProvider(LocalFnt provides IslFnt) { r() } } }
        }
        return
    }
    val combos = listOf(
        16f to 20f, 16f to 20.8f, 12f to null, 10.5f to null, 13f to 28f, 15f to 28f, 14f to 18.2f, 13f to null,
        14f to 17.5f, 11.5f to 15.525f, 11f to null, 16f to null, 14f to null, 13f to 19.5f, 12f to 15f, 40f to null
    )
    Box(Modifier.fillMaxSize().background(Color.White)) {
        // kolom kiri: model bawaan (non-exact); kolom kanan: model Chrome (exact)
        combos.forEachIndexed { i, (s, lh) ->
            val y = 40 + i * 46
            CompositionLocalProvider(LocalFnt provides PopFnt) {
                Box(Modifier.offset(20.dp, y.dp).width(120.dp).height(44.dp)) { T("HHH", s, color = Color.Black, weight = 700, lh = lh, maxLines = 1, softWrap = false) }
            }
            CompositionLocalProvider(LocalFnt provides IslFnt) {
                Box(Modifier.offset(200.dp, y.dp).width(120.dp).height(44.dp)) { T("HHH", s, color = Color.Black, weight = 700, lh = lh, maxLines = 1, softWrap = false) }
            }
        }
    }
}
