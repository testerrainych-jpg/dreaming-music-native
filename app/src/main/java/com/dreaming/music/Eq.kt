package com.dreaming.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Pemerataan suara (equalizer) + penguat bass, dipasang pada sesi audio pemutar. */
object Eq {
    var supported by mutableStateOf(true)
    var on by mutableStateOf(false)
    var bass by mutableIntStateOf(0)       // 0..1000
    var preset by mutableIntStateOf(-1)    // -1 = atur sendiri
    val levels = mutableStateListOf<Int>() // milibel per pita
    var freqs: List<Int> = emptyList()     // Hz
    var presets: List<String> = emptyList()
    var minL = -1500
    var maxL = 1500
    private var eq: Equalizer? = null
    private var bb: BassBoost? = null
    private var sid = 0
    private var loaded = false

    /** "Diubah" bila ada pengaturan yang mengubah suara. */
    val active: Boolean get() = on && (bass > 0 || levels.any { it != 0 })

    fun load() {
        if (loaded) return
        loaded = true
        try {
            val p = Dm.str("kn_eq", "")
            if (p.isNotEmpty()) {
                val a = p.split("|")
                on = a.getOrNull(0) == "1"
                bass = a.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 1000) ?: 0
                preset = a.getOrNull(2)?.toIntOrNull() ?: -1
                val lv = a.getOrNull(3)?.split(",")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
                levels.clear(); levels.addAll(lv)
            }
        } catch (e: Throwable) { }
    }

    fun save() {
        try { Dm.putStr("kn_eq", (if (on) "1" else "0") + "|" + bass + "|" + preset + "|" + levels.joinToString(",")) } catch (e: Throwable) { }
    }

    /** Dipanggil saat sesi audio pemutar dibuat / berganti. */
    fun attach(session: Int) {
        if (session <= 0) return
        load()
        if (session == sid && eq != null) return
        release()
        sid = session
        try {
            val e = Equalizer(0, session)
            val n = e.numberOfBands.toInt()
            val r = e.bandLevelRange
            minL = r[0].toInt(); maxL = r[1].toInt()
            freqs = (0 until n).map { e.getCenterFreq(it.toShort()) / 1000 }
            presets = (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
            eq = e
            if (levels.size != n) { levels.clear(); for (i in 0 until n) levels.add(0) }
            supported = true
        } catch (t: Throwable) { eq = null; supported = false }
        try { bb = BassBoost(0, session) } catch (t: Throwable) { bb = null }
        apply()
    }

    fun apply() {
        try {
            val e = eq
            if (e != null) {
                val n = e.numberOfBands.toInt()
                for (i in 0 until minOf(levels.size, n)) e.setBandLevel(i.toShort(), levels[i].coerceIn(minL, maxL).toShort())
                e.enabled = on
            }
        } catch (t: Throwable) { }
        try {
            val b = bb
            if (b != null) {
                if (b.strengthSupported) b.setStrength(bass.coerceIn(0, 1000).toShort())
                b.enabled = on && bass > 0
            }
        } catch (t: Throwable) { }
    }

    fun release() {
        try { eq?.release() } catch (t: Throwable) { }
        try { bb?.release() } catch (t: Throwable) { }
        eq = null; bb = null; sid = 0
    }

    fun usePreset(i: Int) {
        val e = eq ?: return
        try {
            e.usePreset(i.toShort())
            for (b in levels.indices) levels[b] = e.getBandLevel(b.toShort()).toInt()
            preset = i; on = true
            apply(); save()
        } catch (t: Throwable) { }
    }

    fun setLevel(b: Int, v: Int) {
        if (b !in levels.indices) return
        levels[b] = v.coerceIn(minL, maxL); preset = -1
        apply()
    }

    fun reset() {
        for (i in levels.indices) levels[i] = 0
        bass = 0; preset = -1
        apply(); save()
    }
}
