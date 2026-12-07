package com.dreaming.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

/** Util gambar: decode, crop (sama seperti crop() di web), simpan. */
object Imgs {
    fun decodeRes(ctx: Context, id: Int): ImageBitmap {
        val o = BitmapFactory.Options()
        o.inScaled = false
        return BitmapFactory.decodeResource(ctx.resources, id, o).asImageBitmap()
    }

    fun decodeFile(f: File, maxDim: Int = 2000): ImageBitmap? {
        if (!f.exists()) return null
        return try {
            val b = BitmapFactory.Options()
            b.inJustDecodeBounds = true
            BitmapFactory.decodeFile(f.path, b)
            val o = BitmapFactory.Options()
            o.inSampleSize = sample(b.outWidth, b.outHeight, maxDim)
            BitmapFactory.decodeFile(f.path, o)?.asImageBitmap()
        } catch (e: Throwable) {
            null
        }
    }

    fun sample(w: Int, h: Int, maxDim: Int): Int {
        var s = 1
        var m = maxOf(w, h)
        while (m / 2 >= maxDim) {
            m /= 2
            s *= 2
        }
        return s
    }

    fun decodeUri(ctx: Context, u: Uri, maxDim: Int = 2400): Bitmap? {
        return try {
            val b = BitmapFactory.Options()
            b.inJustDecodeBounds = true
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, b) }
            if (b.outWidth <= 0) return null
            val o = BitmapFactory.Options()
            o.inSampleSize = sample(b.outWidth, b.outHeight, maxDim)
            ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        } catch (e: Throwable) {
            null
        }
    }

    /** Crop ke rasio rw:rh (fokus vertikal [foc] 0..1), lebar maksimal W, latar putih. */
    fun crop(src: Bitmap, rw: Float, rh: Float, maxW: Int, foc: Float): Bitmap {
        val iw = src.width
        val ih = src.height
        val ra = rw / rh
        var sw = iw.toFloat()
        var sh = ih.toFloat()
        if (iw.toFloat() / ih > ra) sw = ih * ra else sh = iw / ra
        val w = maxOf(1, minOf(maxW, Math.round(sw)))
        val h = maxOf(1, Math.round(w / ra))
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(AColor.WHITE)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val sx = ((iw - sw) / 2f).toInt()
        val sy = ((ih - sh) * foc).toInt()
        c.drawBitmap(src, Rect(sx, sy, sx + sw.toInt(), sy + sh.toInt()), Rect(0, 0, w, h), p)
        return out
    }

    fun scaleMax(src: Bitmap, maxDim: Int): Bitmap {
        val k = minOf(1f, maxDim.toFloat() / maxOf(src.width, src.height))
        if (k >= 1f) return src
        return Bitmap.createScaledBitmap(src, maxOf(1, Math.round(src.width * k)), maxOf(1, Math.round(src.height * k)), true)
    }

    fun saveJpeg(b: Bitmap, f: File, q: Int = 90) {
        f.parentFile?.mkdirs()
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, q, it) }
    }

    fun savePng(b: Bitmap, f: File) {
        f.parentFile?.mkdirs()
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Blur cepat (stack blur) pada salinan kecil, dipakai untuk kaca blur di atas background. */
    fun blurred(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val b = src.copy(Bitmap.Config.ARGB_8888, true)
        val r = radius.coerceIn(1, 60)
        val pix = IntArray(w * h)
        b.getPixels(pix, 0, w, 0, 0, w, h)
        stack(pix, w, h, r)
        b.setPixels(pix, 0, w, 0, 0, w, h)
        return b
    }

    private fun stack(pix: IntArray, w: Int, h: Int, r: Int) {
        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = r + r + 1
        val rr = IntArray(wh)
        val gg = IntArray(wh)
        val bb = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(maxOf(w, h))
        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) {
            dv[i] = i / divsum
            i++
        }
        yw = 0
        yi = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        val r1 = r + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int
        y = 0
        while (y < h) {
            bsum = 0; gsum = 0; rsum = 0; boutsum = 0; goutsum = 0; routsum = 0; binsum = 0; ginsum = 0; rinsum = 0
            i = -r
            while (i <= r) {
                p = pix[yi + minOf(wm, maxOf(i, 0))]
                sir = stack[i + r]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - Math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                i++
            }
            stackpointer = r
            x = 0
            while (x < w) {
                rr[yi] = dv[rsum]; gg[yi] = dv[gsum]; bb[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - r + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = minOf(x + r + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++
                x++
            }
            yw += w
            y++
        }
        x = 0
        while (x < w) {
            bsum = 0; gsum = 0; rsum = 0; boutsum = 0; goutsum = 0; routsum = 0; binsum = 0; ginsum = 0; rinsum = 0
            yp = -r * w
            i = -r
            while (i <= r) {
                yi = maxOf(0, yp) + x
                sir = stack[i + r]
                sir[0] = rr[yi]; sir[1] = gg[yi]; sir[2] = bb[yi]
                rbs = r1 - Math.abs(i)
                rsum += rr[yi] * rbs
                gsum += gg[yi] * rbs
                bsum += bb[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                if (i < hm) yp += w
                i++
            }
            yi = x
            stackpointer = r
            y = 0
            while (y < h) {
                pix[yi] = (0xff000000.toInt() and pix[yi]) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - r + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = minOf(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = rr[p]; sir[1] = gg[p]; sir[2] = bb[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w
                y++
            }
            x++
        }
    }
}
