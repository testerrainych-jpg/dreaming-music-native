package com.dreaming.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val pathCache = HashMap<String, Path>()

fun iconPath(n: String): Path? {
    pathCache[n]?.let { return it }
    val d = IcPaths.map[n] ?: return null
    val p = PathParser().parsePathString(d).toPath()
    pathCache[n] = p
    return p
}

private val FILLED = setOf("play", "pause", "prev", "next")

/** Ikon vektor 24x24 yang sama dengan versi web. [sz] = ukuran (1em pada web). */
@Composable
fun Ic(name: String, sz: Float, tint: Color, modifier: Modifier = Modifier, fill: Boolean = false) {
    val path = iconPath(name) ?: return
    val f = fill || name in FILLED
    val sw = if (name == "grid") 3.4f else 2f
    Canvas(modifier.size(sz.dp)) {
        val sc = this.size.width / 24f
        scale(sc, sc, pivot = Offset.Zero) {
            if (f) drawPath(path, tint)
            drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
