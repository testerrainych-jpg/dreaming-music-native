package com.dreaming.music

import androidx.compose.animation.core.Easing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Mesin status island = terjemahan langsung island.html: kelas CSS (open / appearing / reveal / leaving / hid / greet),
 * timer (setTimeout) dan transisi CSS (kurva & durasi yang sama). Semua nilai yang beranimasi adalah [Cv].
 */
internal class IslCtl(private val scope: CoroutineScope) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val all = ArrayList<Cv>()
    private fun cv(init: Float): Cv { val c = Cv(init) { wake.trySend(Unit) }; all.add(c); return c }

    suspend fun run() {
        while (true) {
            wake.receive()
            while (true) {
                var any = false
                androidx.compose.runtime.withFrameNanos { val n = nowMs(); for (c in all) if (c.step(n)) any = true }
                if (!any) break
            }
        }
    }

    // ---- konfigurasi dari UI ----
    var scrW = 360f
    var notch by mutableStateOf(false)
    var idle by mutableStateOf(false)
    var tick: () -> Unit = {}
    var lyView: () -> String = { "info" }
    var centerReq by mutableLongStateOf(0L)   // dinaikkan agar daftar lirik menengahkan baris aktif (lompat)

    // ---- kelas html ----
    var hid by mutableStateOf(false)
    var greet by mutableStateOf(false)
    var st by mutableStateOf("pill")
    var view by mutableStateOf("line")
    var openC by mutableStateOf(false)
    var appearing by mutableStateOf(false)
    var reveal by mutableStateOf(false)
    var leaving by mutableStateOf(false)
    var gone by mutableStateOf(false)
    var greetT0 by mutableLongStateOf(0L)
    var swapKey by mutableLongStateOf(0L)
    var bumpOk = true

    // ---- nilai bertransisi ----
    val wrapW = cv(196f); val wrapH = cv(36f); val wrapO = cv(1f)
    val rad = cv(18f); val openP = cv(0f); val hidP = cv(0f); val hidSh = cv(0f)
    val artS = cv(1f); val artO = cv(1f); val artSh = cv(0f); val flt = cv(1f)
    val eqS = cv(1f); val eqO = cv(1f)
    val nttS = cv(1f); val nttO = cv(1f); val nttY = cv(0f)
    val cardO = cv(0f); val chh = cv(212f)
    val klO = cv(1f); val lyO = cv(0f); val infoO = cv(0f)
    val pressS = cv(1f)
    val nudX = cv(0f); val nudS = cv(1f)
    val bumpS = cv(1f); val bumpR = cv(0f)
    val mp = cv(1f)   // notch: 0 = bentuk waterdrop, 1 = pil penuh (tumbuh dari / menyusut ke waterdrop seperti video referensi)

    private var wMs = 520
    private var wE: Easing = IE.smooth
    private var shrinkJ: Job? = null; private var openJ: Job? = null; private var idleJ: Job? = null
    private var apJ: Job? = null; private var rvJ: Job? = null; private var lvJ: Job? = null
    private var grJ: Job? = null; private var hidJ: Job? = null; private var nudJ: Job? = null; private var bumpJ: Job? = null
    private fun later(ms: Long, f: () -> Unit): Job = scope.launch { delay(ms); f() }

    // ---- ukuran ----
    fun pillW() = if (notch) max(212f, min(268f, (scrW * .6f).roundToInt().toFloat())) else 196f
    fun pillH() = if (notch) 34f else 36f
    fun padX() = if (notch) 13f else 14f
    fun padB() = if (notch) 10f else 18f
    fun nt() = if (notch) 10f else 0f
    fun cardW() = max(280f, min(scrW - (if (notch) 30f else 24f), 372f))
    fun cardH() = if (view == "line") 212f else 352f
    fun hb() = cardH() + nt()
    private fun win(w: Float, h: Float) = Island.setWin(ceil(w), ceil(h))
    fun winRest() { if (hid) win(96f, 22f) else win(pillW() + 2 * padX(), pillH() + padB()) }
    private fun sc() = scrW / 360f
    // notch: ukuran awal = waterdrop (lebar luar waterdrop - 18 dp lengkung samping)
    private fun startW() = if (notch) max(1f, dropOuterW(sc()) - 18f) else (pillW() * .5f).roundToInt().toFloat()
    private fun startH() = if (notch) dropH(sc()) else (pillH() * .62f).roundToInt().toFloat()

    fun applySize(snap: Boolean = false) {
        val w: Float; val h: Float
        if (hid) { w = 44f; h = 5f } else if (st == "card") { w = cardW(); h = hb() } else { w = pillW(); h = pillH() }
        if (snap) { wrapW.snap(w); wrapH.snap(h); chh.snap(cardH()) }
        else {
            wrapW.to(w, wMs, wE); wrapH.to(h, wMs, wE)
            chh.to(cardH(), 520, if (openC) IE.spring else IE.smooth)
        }
    }

    /** Menerapkan transisi sesuai kombinasi kelas html saat ini (seperti penghitungan ulang gaya CSS). */
    fun restyle() {
        val open = openC
        rad.to(if (hid) 3f else if (open) 30f else 18f, 520, IE.smooth)
        openP.to(if (open) 1f else 0f, 520, IE.smooth)
        hidP.to(if (hid) 1f else 0f, 300, CssEase)
        hidSh.to(if (hid) 1f else 0f, 400, CssEase)
        artSh.to(if (open) 1f else 0f, 400, CssEase)
        if (appearing) {
            if (notch) {   // isi notch hanya memudar (tanpa skala) setelah bentuk hampir selesai
                artS.snap(1f); artO.snap(0f); eqS.snap(1f); eqO.snap(0f)
                nttO.snap(0f); nttS.snap(1f); nttY.snap(0f)
            } else {
                artS.snap(.18f); artO.snap(0f); eqS.snap(.18f); eqO.snap(0f)
                nttO.snap(0f); nttS.snap(.92f); nttY.snap(5f)
            }
        } else if (leaving) {
            if (notch) {
                artO.to(0f, 120, IE.fOut); eqO.to(0f, 120, IE.fOut); nttO.to(0f, 120, IE.fOut)
            } else {
                artS.to(.18f, 240, IE.lcurP); artO.to(0f, 200, IE.easeIn)
                eqS.to(.18f, 240, IE.lcurP); eqO.to(0f, 200, IE.easeIn)
                nttO.to(0f, 180, IE.easeIn); nttY.to(-4f, 220, IE.easeIn); nttS.to(.94f, 220, IE.easeIn)
            }
        } else if (notch && reveal) {
            val vis = if (hid) 0f else 1f
            artO.to(vis, 150, IE.ease); eqO.to(vis, 150, IE.ease); nttO.to(vis, 150, IE.ease)
            artS.to(1f, 550, IE.pop); eqS.to(if (open) 1.25f else 1f, 550, IE.pop); nttS.to(1f, 500, IE.pop); nttY.to(0f, 500, IE.pop)
        } else {
            val e0 = if (reveal) 100 else 0
            val n0 = if (reveal) 60 else 0
            val vis = if (hid) 0f else 1f
            artS.to(1f, 550, IE.pop); artO.to(vis, 300, IE.ease)
            eqS.to(if (open) 1.25f else 1f, 550, IE.pop, e0); eqO.to(vis, 300, IE.ease, e0)
            nttS.to(1f, 500, IE.pop, n0); nttY.to(0f, 500, IE.pop, n0); nttO.to(vis, 300, IE.ease, n0)
        }
        if (hid) cardO.to(0f, 220, IE.ease)
        else if (leaving) cardO.to(0f, if (notch) 120 else 200, if (notch) IE.fOut else IE.easeIn)
        else if (open) cardO.to(1f, 300, IE.ease, 140) else cardO.to(0f, 220, IE.ease)
        klO.to(if (view == "line") 1f else 0f, 250, CssEase)
        lyO.to(if (view == "full") 1f else 0f, 250, CssEase)
        infoO.to(if (view == "info") 1f else 0f, 250, CssEase)
    }

    // ---- buka / tutup kartu ----
    fun openCard() {
        if (st == "card" || hid || greet) return
        if (idle) { tick(); Island.openApp(); return }
        st = "card"; shrinkJ?.cancel(); openJ?.cancel()
        if (notch && wE === IE.nApp) { wMs = 520; wE = IE.smooth }
        if (notch && mp.v < 1f) mp.to(1f, 300, IE.smooth)
        win(cardW() + 2 * padX(), hb() + padB())
        openJ = later(70) { openC = true; restyle(); applySize(); resetIdle() }
        tick()
    }

    fun closeCard(instant: Boolean = false) {
        if (st == "pill" && !instant) return
        st = "pill"; openJ?.cancel(); idleJ?.cancel()
        setView("line", true)
        openC = false; restyle()
        if (instant) {
            appearEnd(); applySize(true); rad.snap(if (hid) 3f else 18f); winRest(); return
        }
        applySize()
        shrinkJ?.cancel(); shrinkJ = later(560) { if (st == "pill") winRest() }
    }

    fun setView(v: String, silent: Boolean = false) {
        view = v
        restyle()
        if (st == "card" && !silent) {
            win(cardW() + 2 * padX(), hb() + padB())
            later(30) { applySize() }
            if (v == "full") later(220) { centerReq = nowMs() }
        } else if (silent) applySize()
    }

    fun toggleLy() {
        tick()
        if (view == "line") setView(lyView()) else setView("line")
        resetIdle()
    }

    fun resetIdle() {
        idleJ?.cancel()
        if (st != "card") return
        idleJ = later(if (view == "line") 8000L else 16000L) { closeCard() }
    }

    fun applyIdle(b: Boolean) { idle = b; if (b && st == "card") closeCard() }

    // ---- muncul / pergi ----
    fun appearEnd() {
        apJ?.cancel(); rvJ?.cancel()
        appearing = false; reveal = false
        wMs = 520; wE = IE.smooth
    }

    fun appear() {
        if (hid) return
        if (st == "card") closeCard(true)
        appearEnd(); lvJ?.cancel()
        gone = false; leaving = false; appearing = true
        wrapO.snap(1f)
        bumpJ?.cancel(); bumpS.snap(1f); bumpR.snap(0f)
        wrapW.snap(startW()); wrapH.snap(startH())
        if (notch) { wMs = IE.N_APP_MS; wE = IE.nApp; mp.snap(0f) } else mp.snap(1f)
        applySize()
        if (notch) mp.to(1f, IE.N_APP_MS, IE.nApp)
        restyle()
        apJ = later(if (notch) 700L else 140L) {
            appearing = false; greetT0 = nowMs(); reveal = true; restyle()
            rvJ = later(if (notch) 1000L else 760L) { reveal = false; wMs = 520; wE = IE.smooth; restyle() }
        }
    }

    fun leave(cb: (() -> Unit)?) {
        lvJ?.cancel(); appearEnd()
        if (st == "card") {
            // kartu terbuka: kartu menutup (isinya memudar cepat) sambil badan menyusut ke waterdrop; tidak ada teks pil yang berkedip
            st = "pill"; openJ?.cancel(); idleJ?.cancel(); shrinkJ?.cancel(); openC = false
            view = "line"
            nttO.snap(0f); nttS.snap(1f); nttY.snap(0f)
            if (notch) mp.snap(1f)
        }
        leaving = true; restyle()
        lvJ = scope.launch {
            if (notch) {
                // isi memudar (120 ms) -> pil menyusut kembali ke waterdrop (700 ms) -> waterdrop bertahan -> hilang
                wrapW.to(startW(), IE.N_LEAVE_MS, IE.nLeave); wrapH.to(startH(), IE.N_LEAVE_MS, IE.nLeave)
                mp.to(0f, IE.N_LEAVE_MS, IE.nLeave)
                delay(960)
                wrapO.to(0f, 50, androidx.compose.animation.core.LinearEasing); gone = true
                delay(70)
                cb?.invoke()
            } else {
                delay(190)
                wrapW.to(startW(), 460, IE.lcurP); wrapH.to(startH(), 460, IE.lcurP)
                wrapO.to(0f, 200, IE.easeIn, 300); gone = true
                delay(540)
                cb?.invoke()
            }
        }
    }

    // ---- sapaan ----
    fun startGreet() {
        if (hid) return
        grJ?.cancel(); lvJ?.cancel()
        if (st == "card") closeCard(true)
        greet = true
        appear()
        grJ = later(if (notch) 3400L + 400L else 3400L) { endGreet() }
    }

    fun stopGreet() {
        grJ?.cancel(); lvJ?.cancel(); appearEnd()
        greet = false; leaving = false; restyle()
    }

    fun endGreet() {
        if (!greet) return
        grJ?.cancel()
        leave { stopGreet(); Island.endGreet() }
    }

    // ---- sembunyi (garis pegangan) ----
    fun setHidden(v: Boolean, instant: Boolean = false) {
        if (v == hid) return
        hidJ?.cancel(); shrinkJ?.cancel(); openJ?.cancel(); appearEnd()
        gone = false; wrapO.snap(1f)
        if (greet) stopGreet()
        if (v) {
            hid = true
            if (st == "card") { st = "pill"; idleJ?.cancel(); setView("line", true); openC = false }
            restyle(); applySize(instant)
            if (instant) winRest() else hidJ = later(560) { winRest() }
        } else {
            hid = false; restyle(); winRest()
            if (instant) applySize(true) else hidJ = later(40) { appear() }
        }
    }

    // ---- efek sentuh ----
    fun press(on: Boolean) {
        if (on) pressS.to(if (notch) .97f else .965f, 150, CssEase)
        else if (notch) pressS.to(1f, 300, IE.spring) else pressS.snap(1f)
    }

    /** dir: -1 = nudgeL (lagu berikutnya), 1 = nudgeR */
    fun nudge(dir: Int) {
        nudJ?.cancel()
        nudJ = scope.launch {
            nudX.snap(0f); nudS.snap(1f)
            nudX.to(14f * dir, 147, IE.spring); nudS.to(.94f, 147, IE.spring)
            delay(147)
            nudX.to(0f, 273, IE.spring); nudS.to(1f, 273, IE.spring)
        }
    }

    fun bump() {
        if (greet || appearing) return
        bumpJ?.cancel()
        bumpJ = scope.launch {
            bumpS.snap(1f); bumpR.snap(0f)
            bumpS.to(.82f, 200, IE.spring); bumpR.to(-6f, 200, IE.spring)
            delay(200)
            bumpS.to(1f, 300, IE.spring); bumpR.to(0f, 300, IE.spring)
        }
    }

    /** Pengaturan awal / perubahan bentuk (island <-> notch): seperti Island.cfg() pada versi web. */
    fun reshape(n: Boolean) {
        if (n == notch) return
        notch = n
        mp.snap(1f)
        closeCard(true); applySize(true); winRest()
    }

    /** Keadaan awal sebelum frame pertama (agar tidak ada kedipan). */
    fun init(n: Boolean, h: Boolean, i: Boolean, appearNow: Boolean) {
        notch = n; hid = h; idle = i
        rad.snap(if (h) 3f else 18f)
        if (h) { hidP.snap(1f); hidSh.snap(1f); artO.snap(0f); eqO.snap(0f); nttO.snap(0f) }
        applySize(true)
        if (appearNow && !h) { appearing = true; wrapW.snap(startW()); wrapH.snap(startH()); mp.snap(if (n) 0f else 1f) }
        restyle()
    }

    fun init0() { applySize(true); restyle(); rad.snap(if (hid) 3f else 18f); winRest() }

    fun dp(v: Float) = v.dp
}
