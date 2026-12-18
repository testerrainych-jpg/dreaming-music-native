package com.dreaming.music

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

private fun probeH(c: Constraints): Int = if (c.maxHeight == Constraints.Infinity) 100000 else c.maxHeight

/**
 * `display:flex; gap` dengan item `flex:g` (basis 0). Lebar minimum tiap item = lebar alaminya (min-content tombol),
 * sisanya dibagi menurut faktor grow (algoritma flexbox: item yang kurang dari minimum dibekukan dulu).
 */
@Composable
fun FlexGrow(grows: List<Float>, modifier: Modifier = Modifier, gap: Dp = 10.dp, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { ms, cs ->
        val n = ms.size
        val g = gap.roundToPx()
        val wTot = cs.maxWidth
        val h0 = probeH(cs)
        val mn = IntArray(n) { ms[it].maxIntrinsicWidth(h0) }
        val w = IntArray(n)
        val frozen = BooleanArray(n)
        val free = wTot - g * (n - 1)
        var guard = 0
        while (guard++ <= n) {
            var fz = 0
            var gs = 0f
            for (i in 0 until n) { if (frozen[i]) fz += w[i] else gs += grows[i] }
            if (gs <= 0f) break
            var hit = -1
            for (i in 0 until n) {
                if (!frozen[i]) {
                    val sh = ((free - fz) * grows[i] / gs).roundToInt()
                    if (sh < mn[i]) { hit = i; break }
                }
            }
            if (hit >= 0) { w[hit] = mn[hit]; frozen[hit] = true }
            else {
                for (i in 0 until n) { if (!frozen[i]) w[i] = ((free - fz) * grows[i] / gs).roundToInt() }
                break
            }
        }
        val ps = ms.mapIndexed { i, m -> m.measure(Constraints(w[i], w[i], 0, cs.maxHeight)) }
        var hh = 0
        for (p in ps) if (p.height > hh) hh = p.height
        layout(wTot, hh) {
            var x = 0
            ps.forEachIndexed { i, p -> p.place(x, (hh - p.height) / 2); x += w[i] + g }
        }
    }
}

/**
 * `display:flex; justify-content:flex-end; gap` dengan flex-shrink:1 — hanya item yang teksnya boleh turun baris
 * (min-content lebih kecil dari lebar alami) yang menyusut; item lain tetap selebar alaminya.
 */
@Composable
fun FlexEnd(modifier: Modifier = Modifier, gap: Dp = 10.dp, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { ms, cs ->
        val n = ms.size
        val g = gap.roundToPx()
        val wTot = cs.maxWidth
        val h0 = probeH(cs)
        val nat = IntArray(n) { ms[it].maxIntrinsicWidth(h0) }
        val mn = IntArray(n) { min(nat[it], ms[it].minIntrinsicWidth(h0)) }
        val w = nat.copyOf()
        val frozen = BooleanArray(n)
        var guard = 0
        while (guard++ <= n) {
            var sum = g * (n - 1)
            var tot = 0
            for (i in 0 until n) { sum += w[i]; if (!frozen[i]) tot += nat[i] }
            val over = sum - wTot
            if (over <= 0 || tot <= 0) break
            var hit = -1
            for (i in 0 until n) {
                if (!frozen[i]) {
                    val t = (w[i] - over * nat[i].toFloat() / tot).roundToInt()
                    if (t < mn[i]) { hit = i; break }
                }
            }
            if (hit >= 0) { w[hit] = mn[hit]; frozen[hit] = true }
            else {
                for (i in 0 until n) { if (!frozen[i]) w[i] = (w[i] - over * nat[i].toFloat() / tot).roundToInt() }
                break
            }
        }
        val ps = ms.mapIndexed { i, m -> m.measure(Constraints(w[i], w[i], 0, cs.maxHeight)) }
        var hh = 0
        for (p in ps) if (p.height > hh) hh = p.height
        var used = g * (n - 1)
        for (i in 0 until n) used += w[i]
        layout(wTot, hh) {
            var x = maxOf(0, wTot - used)
            ps.forEachIndexed { i, p -> p.place(x, (hh - p.height) / 2); x += w[i] + g }
        }
    }
}
