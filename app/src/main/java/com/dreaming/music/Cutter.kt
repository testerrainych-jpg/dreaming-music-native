package com.dreaming.music

import android.graphics.Bitmap
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Memotong ORANG dari foto (segmentasi ML Kit, offline). Hasil: bitmap dengan alpha, latarnya transparan. */
object Cutter {
    /** [onPct] 0..100. Mengembalikan null bila tidak ada orang di foto. */
    suspend fun cut(src0: Bitmap, onPct: (Int) -> Unit): Bitmap? = withContext(Dispatchers.Default) {
        onPct(2)
        var src = Imgs.scaleMax(src0, 2048)
        if (src.config != Bitmap.Config.ARGB_8888) src = src.copy(Bitmap.Config.ARGB_8888, false)
        val opts = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
        val seg = Segmentation.getClient(opts)
        try {
            val task = seg.process(InputImage.fromBitmap(src, 0))
            val t0 = SystemClock.uptimeMillis()
            while (!task.isComplete) {
                delay(90)
                ensureActive()
                onPct((4 + (SystemClock.uptimeMillis() - t0) / 45).toInt().coerceAtMost(55))
            }
            if (!task.isSuccessful) throw (task.exception ?: Exception("segmentasi gagal"))
            val m = task.result
            val mw = m.width; val mh = m.height
            val bb = m.buffer
            bb.rewind()
            val mask = FloatArray(mw * mh)
            for (i in mask.indices) mask[i] = bb.float
            onPct(58)
            val w = src.width; val h = src.height
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            val sx = if (w > 1) (mw - 1f) / (w - 1f) else 0f
            val sy = if (h > 1) (mh - 1f) / (h - 1f) else 0f
            var cov = 0L
            for (y in 0 until h) {
                val fy = y * sy; val y0 = fy.toInt(); val y1 = min(y0 + 1, mh - 1); val ty = fy - y0
                val r0 = y0 * mw; val r1 = y1 * mw
                var i = y * w
                for (x in 0 until w) {
                    val fx = x * sx; val x0 = fx.toInt(); val x1 = min(x0 + 1, mw - 1); val tx = fx - x0
                    val a = mask[r0 + x0] * (1f - tx) + mask[r0 + x1] * tx
                    val b = mask[r1 + x0] * (1f - tx) + mask[r1 + x1] * tx
                    val v = a * (1f - ty) + b * ty
                    var t = (v - 0.35f) / 0.37f
                    if (t < 0f) t = 0f else if (t > 1f) t = 1f
                    val al = ((t * t * (3f - 2f * t)) * 255f + .5f).toInt()
                    cov += al
                    px[i] = (al shl 24) or (px[i] and 0xFFFFFF)
                    i++
                }
                if (y % 48 == 0) { ensureActive(); onPct(58 + y * 40 / h) }
            }
            // kurang dari 2% area = tidak ada orang
            if (cov < (0.02 * 255.0 * w * h).toLong()) return@withContext null
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(px, 0, w, 0, 0, w, h)
            onPct(100)
            out
        } finally {
            try { seg.close() } catch (e: Throwable) { }
        }
    }
}
