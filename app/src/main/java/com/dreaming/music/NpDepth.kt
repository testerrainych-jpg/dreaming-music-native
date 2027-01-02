package com.dreaming.music

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Hasil pemisahan: orang (PNG transparan), latar yang sudah ditambal di bawah orang, dan kotak orang (pecahan x0 y0 x1 y1). */
class NpDepthRes(val fg: Bitmap, val fill: Bitmap, val box: FloatArray, val alpha: FloatArray? = null)

/**
 * Pemisah orang dari latar, jalan sepenuhnya di perangkat (ONNX Runtime + model ISNet untuk ilustrasi/anime).
 * Alur (sama dengan skrip uji CI/seg_test.py yang mengukur akurasinya): topeng model 1024x1024 -> diperbesar ke ukuran foto ->
 * regangan kontras -> hanya sosok utama yang dipertahankan (komponen terhubung) -> area orang ditambal dengan warna sekitar
 * (piramida dorong-tarik) sehingga tidak ada bayangan ganda saat lapisan bergeser -> warna tepi orang dibersihkan dari warna latar lama.
 */
object NpDepth {
    private val lock = Mutex()

    // Model tidak lagi dibawa di dalam APK (44 MB): diunduh sekali saat efek kedalaman pertama dipakai, lalu jalan offline.
    // 768 = setara/lebih akurat dari 1024 dengan memori ±620 MB (dulu ±900 MB) dan 2x lebih cepat; 640 untuk HP bermemori kecil.
    private const val BASE = "https://github.com/testerrainych-jpg/dreaming-music-native/releases/download/models-v1/"
    private const val BYTES = 44172434L
    private fun shaOf(s: Int) = if (s == 768) "ef7662508d9f5424e8ec2b541a3032d8b18cb665516710aac750b2399b13691f"
        else "a7238ddb1792a511e5ddd06b81a184b54dcf4763413d5cdabecee382e5b3c853"

    /** gagal mengunduh model (tidak ada internet / berkas rusak) */
    class NeedNet(msg: String, cause: Throwable? = null) : java.io.IOException(msg, cause)

    private fun lowMem(): Boolean = try {
        val am = Dm.app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        am.isLowRamDevice || mi.totalMem < 3_600_000_000L
    } catch (e: Throwable) { false }

    private suspend fun modelFile(size: Int, onStage: (String) -> Unit, onProg: (Int) -> Unit): File {
        File(Dm.app.filesDir, "seg.onnx").delete()          // salinan model lama (1024) tidak dipakai lagi
        val dir = File(Dm.app.filesDir, "model").apply { mkdirs() }
        val f = File(dir, "seg$size.onnx")
        if (f.length() == BYTES) return f
        onStage("Mengunduh model (sekali saja)"); onProg(0)
        val tmp = File(dir, "seg$size.tmp")
        try {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 16)
            var have = if (tmp.length() in 1 until BYTES) tmp.length() else 0L
            val c = java.net.URL(BASE + f.name).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")        // lanjutkan unduhan yang terputus
            try {
                val code = c.responseCode
                if (code == 206 && have > 0) tmp.inputStream().use { i -> while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
                else if (code == 200) have = 0L
                else throw NeedNet("HTTP $code")
                c.inputStream.use { i ->
                    java.io.FileOutputStream(tmp, have > 0).use { o ->
                        var got = have; var shown = -1
                        while (true) {
                            chk()
                            val n = i.read(buf); if (n < 0) break
                            o.write(buf, 0, n); md.update(buf, 0, n); got += n
                            val p = (got * 100 / BYTES).toInt(); if (p != shown) { shown = p; onProg(p) }
                        }
                    }
                }
            } finally { c.disconnect() }
            if (tmp.length() < BYTES) throw NeedNet("unduhan terputus")
            if (md.digest().joinToString("") { "%02x".format(it) } != shaOf(size)) { tmp.delete(); throw NeedNet("berkas model rusak") }
            if (!tmp.renameTo(f)) throw NeedNet("gagal menyimpan model")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: NeedNet) { throw e }
        catch (e: Throwable) { throw NeedNet(e.message ?: "jaringan", e) }
        return f
    }

    private suspend fun chk() = kotlin.coroutines.coroutineContext.ensureActive()

    /** [small] = pakai ukuran 640 (HP bermemori kecil, atau percobaan sebelumnya membuat aplikasi tertutup). */
    suspend fun run(src: Bitmap, small: Boolean = false, onStage: (String) -> Unit = {}, onProg: (Int) -> Unit): NpDepthRes =
        lock.withLock { withContext(Dispatchers.Default) { runInner(src, if (small || lowMem()) 640 else 768, onStage, onProg) } }

    private suspend fun runInner(src0: Bitmap, size: Int, onStage: (String) -> Unit, onProg: (Int) -> Unit): NpDepthRes {
        val src = if (src0.config == Bitmap.Config.ARGB_8888) src0 else src0.copy(Bitmap.Config.ARGB_8888, false)
        val w = src.width; val h = src.height
        val mf = modelFile(size, onStage, onProg)
        chk(); onStage("Memisahkan orang"); onProg(7)
        val mask = infer(src, mf, size, onProg)           // size*size, 0..1
        chk(); onProg(86)
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val a = upsample(mask, size, w, h)
        for (i in a.indices) a[i] = ((a[i] - .04f) / .92f).coerceIn(0f, 1f)
        keepMain(a, w, h)
        chk(); onProg(90)
        val img = FloatArray(w * h * 3)
        for (i in 0 until w * h) { val c = px[i]; img[i * 3] = ((c shr 16) and 255) / 255f; img[i * 3 + 1] = ((c shr 8) and 255) / 255f; img[i * 3 + 2] = (c and 255) / 255f }
        // kotak orang
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) { val r = y * w; for (x in 0 until w) if (a[r + x] > .5f) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y } }
        val box = if (x1 >= 0) floatArrayOf(x0.toFloat() / w, y0.toFloat() / h, (x1 + 1).toFloat() / w, (y1 + 1).toFloat() / h) else floatArrayOf(0f, 0f, 1f, 1f)
        // siluet orang (dibesarkan sedikit) -> area yang ditambal
        val d = max(2, (3f * max(w, h) / 1600f).roundToInt())
        val sil = dilate(BooleanArray(w * h) { a[it] > .01f }, w, h, d)
        val valid = FloatArray(w * h) { if (sil[it]) 0f else 1f }
        chk(); onProg(93)
        val fill = pushPull(img, valid, w, h)
        chk(); onProg(97)
        // pinggir lembut siluet agar sambungan tidak terlihat
        val soft = FloatArray(w * h) { if (sil[it]) 1f else 0f }
        boxBlur(soft, w, h, 1); boxBlur(soft, w, h, 1)
        val fg = IntArray(w * h); val bg = IntArray(w * h)
        for (i in 0 until w * h) {
            val al = a[i]; val s = soft[i]
            var fr = 0f; var fgc = 0f; var fb = 0f
            val ir = img[i * 3]; val ig = img[i * 3 + 1]; val ib = img[i * 3 + 2]
            val br = fill[i * 3]; val bgc = fill[i * 3 + 1]; val bb = fill[i * 3 + 2]
            if (al > .97f) { fr = ir; fgc = ig; fb = ib }
            else if (al > .04f) {
                fr = ((ir - (1f - al) * br) / al).coerceIn(0f, 1f); fgc = ((ig - (1f - al) * bgc) / al).coerceIn(0f, 1f); fb = ((ib - (1f - al) * bb) / al).coerceIn(0f, 1f)
            } else { fr = br; fgc = bgc; fb = bb }
            fg[i] = (((al * 255f + .5f).toInt().coerceIn(0, 255)) shl 24) or (((fr * 255f + .5f).toInt().coerceIn(0, 255)) shl 16) or (((fgc * 255f + .5f).toInt().coerceIn(0, 255)) shl 8) or ((fb * 255f + .5f).toInt().coerceIn(0, 255))
            val mr = s * br + (1f - s) * ir; val mg = s * bgc + (1f - s) * ig; val mb = s * bb + (1f - s) * ib
            bg[i] = (255 shl 24) or ((mr * 255f + .5f).toInt().coerceIn(0, 255) shl 16) or ((mg * 255f + .5f).toInt().coerceIn(0, 255) shl 8) or (mb * 255f + .5f).toInt().coerceIn(0, 255)
        }
        val fgB = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); fgB.setPixels(fg, 0, w, 0, 0, w, h)
        val bgB = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); bgB.setPixels(bg, 0, w, 0, 0, w, h)
        return NpDepthRes(fgB, bgB, box, a)
    }

    // ---------- model ----------
    private suspend fun infer(src: Bitmap, mf: File, S: Int, onProg: (Int) -> Unit): FloatArray = coroutineScopeX {
        val env = OrtEnvironment.getEnvironment()
        val so = OrtSession.SessionOptions()
        // sisakan inti untuk antarmuka agar layar tetap lancar selama memisahkan
        so.setIntraOpNumThreads(max(2, min(3, Runtime.getRuntime().availableProcessors() - 2)))
        so.setMemoryPatternOptimization(false)
        so.setCPUArenaAllocator(false)
        so.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        val sess = env.createSession(mf.path, so)
        try {
            onProg(14)
            val sm = Bitmap.createScaledBitmap(src, S, S, true)
            val p = IntArray(S * S); sm.getPixels(p, 0, S, 0, 0, S, S)
            if (sm !== src) sm.recycle()
            var mx = 1
            for (c in p) { mx = max(mx, max((c shr 16) and 255, max((c shr 8) and 255, c and 255))) }
            val inv = 1f / mx
            val buf = FloatBuffer.allocate(3 * S * S)
            val mean = floatArrayOf(.485f, .456f, .406f)
            for (ch in 0 until 3) {
                val sh = 16 - 8 * ch
                for (i in 0 until S * S) buf.put(ch * S * S + i, ((p[i] shr sh) and 255) * inv - mean[ch])
            }
            buf.rewind()
            ensureActive(); onProg(20)
            val est = (Dm.str("segsec", "6").toFloatOrNull() ?: 6f).coerceIn(1f, 60f)
            val t0 = System.nanoTime()
            val tick = launch {
                while (isActive) {
                    val el = (System.nanoTime() - t0) / 1e9f
                    onProg(20 + ((1f - exp(-el / (est * .45f))) * 62f).toInt())
                    delay(120)
                }
            }
            val tensor = OnnxTensor.createTensor(env, buf, longArrayOf(1, 3, S.toLong(), S.toLong()))
            try {
                val res = sess.run(mapOf(sess.inputNames.first() to tensor))
                try {
                    tick.cancel()
                    Dm.putStr("segsec", ((System.nanoTime() - t0) / 1e9f).toString())
                    val out = (res[0] as OnnxTensor).floatBuffer
                    val m = FloatArray(S * S); out.rewind(); out.get(m)
                    var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
                    for (v in m) { if (v < lo) lo = v; if (v > hi) hi = v }
                    val rg = max(hi - lo, 1e-6f)
                    for (i in m.indices) m[i] = (m[i] - lo) / rg
                    m
                } finally { res.close() }
            } finally { tick.cancel(); tensor.close() }
        } finally { sess.close(); so.close() }
    }

    private suspend fun <T> coroutineScopeX(block: suspend kotlinx.coroutines.CoroutineScope.() -> T): T = kotlinx.coroutines.coroutineScope(block)

    // ---------- pascaproses ----------
    /** perbesar topeng S*S ke w*h secara bilinear (pusat piksel sejajar) */
    private fun upsample(m: FloatArray, S: Int, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        val x0 = IntArray(w); val x1 = IntArray(w); val fx = FloatArray(w)
        for (x in 0 until w) {
            val sx = ((x + .5f) * S / w - .5f).coerceIn(0f, S - 1f)
            x0[x] = sx.toInt(); x1[x] = min(S - 1, x0[x] + 1); fx[x] = sx - x0[x]
        }
        for (y in 0 until h) {
            val sy = ((y + .5f) * S / h - .5f).coerceIn(0f, S - 1f)
            val y0 = sy.toInt(); val y1 = min(S - 1, y0 + 1); val fy = sy - y0
            val r0 = y0 * S; val r1 = y1 * S; val o = y * w
            for (x in 0 until w) {
                val a = m[r0 + x0[x]] * (1 - fx[x]) + m[r0 + x1[x]] * fx[x]
                val b = m[r1 + x0[x]] * (1 - fx[x]) + m[r1 + x1[x]] * fx[x]
                out[o + x] = a * (1 - fy) + b * fy
            }
        }
        return out
    }

    /** biarkan sosok utama: komponen terhubung (alpha > .5) berukuran >= 10% dari yang terbesar, ditambah pinggir lembutnya */
    private fun keepMain(a: FloatArray, w: Int, h: Int) {
        val n = w * h
        val lab = IntArray(n)
        var parent = IntArray(1024); var cnt = 0
        fun find(x0: Int): Int { var x = x0; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        fun union(p: Int, q: Int) { val rp = find(p); val rq = find(q); if (rp != rq) { if (rp < rq) parent[rq] = rp else parent[rp] = rq } }
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                if (a[i] <= .5f) continue
                var l = 0
                var v: Int
                if (x > 0) { v = lab[i - 1]; if (v != 0) l = v }
                if (y > 0) {
                    v = lab[i - w]; if (v != 0) { if (l == 0) l = v else union(l, v) }
                    if (x > 0) { v = lab[i - w - 1]; if (v != 0) { if (l == 0) l = v else union(l, v) } }
                    if (x < w - 1) { v = lab[i - w + 1]; if (v != 0) { if (l == 0) l = v else union(l, v) } }
                }
                if (l == 0) {
                    cnt++
                    if (cnt >= parent.size) parent = parent.copyOf(parent.size * 2)
                    parent[cnt] = cnt; l = cnt
                }
                lab[i] = l
            }
        }
        if (cnt == 0) return
        val area = IntArray(cnt + 1)
        for (i in 0 until n) { val l = lab[i]; if (l != 0) area[find(l)]++ }
        var big = 0
        for (l in 1..cnt) if (area[l] > big) big = area[l]
        val thr = (big * .10f).toInt()
        val keep = BooleanArray(n)
        for (i in 0 until n) { val l = lab[i]; if (l != 0 && area[find(l)] >= thr) keep[i] = true }
        val grow = max(2, (12f * max(w, h) / 1600f).roundToInt())
        val kd = dilate(keep, w, h, grow)
        for (i in 0 until n) if (!kd[i]) a[i] = 0f
    }

    /** pelebaran persegi (jari-jari r) lewat citra integral */
    private fun dilate(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val W1 = w + 1
        val integ = IntArray(W1 * (h + 1))
        for (y in 0 until h) {
            var row = 0
            for (x in 0 until w) { if (m[y * w + x]) row++; integ[(y + 1) * W1 + x + 1] = integ[y * W1 + x + 1] + row }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val ya = max(0, y - r); val yb = min(h, y + r + 1)
            for (x in 0 until w) {
                val xa = max(0, x - r); val xb = min(w, x + r + 1)
                out[y * w + x] = integ[yb * W1 + xb] - integ[ya * W1 + xb] - integ[yb * W1 + xa] + integ[ya * W1 + xa] > 0
            }
        }
        return out
    }

    private fun boxBlur(a: FloatArray, w: Int, h: Int, r: Int) {
        val t = FloatArray(a.size)
        val k = 1f / (2 * r + 1)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            for (dx in -r..r) s += a[y * w + (x + dx).coerceIn(0, w - 1)]
            t[y * w + x] = s * k
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            for (dy in -r..r) s += t[(y + dy).coerceIn(0, h - 1) * w + x]
            a[y * w + x] = s * k
        }
    }

    /** isi area tak-valid (valid = 0) dengan warna sekitar: piramida dorong-tarik. img: w*h*3 (0..1). */
    private fun pushPull(img: FloatArray, valid: FloatArray, w: Int, h: Int): FloatArray {
        val Is = ArrayList<FloatArray>(); val Ws = ArrayList<FloatArray>(); val dim = ArrayList<IntArray>()
        var cw = w; var ch = h
        var I = FloatArray(w * h * 3)
        for (i in 0 until w * h) { val v = valid[i]; I[i * 3] = img[i * 3] * v; I[i * 3 + 1] = img[i * 3 + 1] * v; I[i * 3 + 2] = img[i * 3 + 2] * v }
        var Wt = valid.copyOf()
        while (true) {
            Is.add(I); Ws.add(Wt); dim.add(intArrayOf(cw, ch))
            if (max(cw, ch) <= 1) break
            val nw = max(1, cw / 2); val nh = max(1, ch / 2)
            val nI = FloatArray(nw * nh * 3); val nW = FloatArray(nw * nh)
            for (y in 0 until nh) {
                val ya = (y * ch) / nh; val yb = max(ya + 1, ((y + 1) * ch + nh - 1) / nh).coerceAtMost(ch)
                for (x in 0 until nw) {
                    val xa = (x * cw) / nw; val xb = max(xa + 1, ((x + 1) * cw + nw - 1) / nw).coerceAtMost(cw)
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f; var c = 0
                    for (yy in ya until yb) for (xx in xa until xb) {
                        val j = yy * cw + xx
                        sr += I[j * 3]; sg += I[j * 3 + 1]; sb += I[j * 3 + 2]; sw += Wt[j]; c++
                    }
                    val o = y * nw + x; val k = 1f / c
                    nI[o * 3] = sr * k; nI[o * 3 + 1] = sg * k; nI[o * 3 + 2] = sb * k; nW[o] = sw * k
                }
            }
            I = nI; Wt = nW; cw = nw; ch = nh
        }
        var lw = Ws.last()[0]
        var F = FloatArray(3).also { val li = Is.last(); val k = 1f / max(lw, 1e-6f); it[0] = li[0] * k; it[1] = li[1] * k; it[2] = li[2] * k }
        var fw = 1; var fh = 1
        for (lv in Is.size - 2 downTo 0) {
            val (lw2, lh2) = dim[lv].let { it[0] to it[1] }
            val li = Is[lv]; val lwt = Ws[lv]
            val nf = FloatArray(lw2 * lh2 * 3)
            for (y in 0 until lh2) {
                val sy = ((y + .5f) * fh / lh2 - .5f).coerceIn(0f, fh - 1f); val y0 = sy.toInt(); val y1 = min(fh - 1, y0 + 1); val ty = sy - y0
                for (x in 0 until lw2) {
                    val sx = ((x + .5f) * fw / lw2 - .5f).coerceIn(0f, fw - 1f); val x0 = sx.toInt(); val x1 = min(fw - 1, x0 + 1); val tx = sx - x0
                    val o = y * lw2 + x
                    val wv = lwt[o]; val c = (wv * 2f).coerceIn(0f, 1f); val kk = 1f / max(wv, 1e-6f)
                    for (ch2 in 0 until 3) {
                        val up = (F[(y0 * fw + x0) * 3 + ch2] * (1 - tx) + F[(y0 * fw + x1) * 3 + ch2] * tx) * (1 - ty) +
                                 (F[(y1 * fw + x0) * 3 + ch2] * (1 - tx) + F[(y1 * fw + x1) * 3 + ch2] * tx) * ty
                        val col = li[o * 3 + ch2] * kk
                        nf[o * 3 + ch2] = c * col + (1 - c) * up
                    }
                }
            }
            F = nf; fw = lw2; fh = lh2
        }
        return F
    }
}
