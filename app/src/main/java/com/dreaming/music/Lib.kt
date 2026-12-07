package com.dreaming.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Satu lagu di pustaka (setara objek track pada versi web). */
class Track(val id: Long, t: String, a: String, al: String = "") {
    var t by mutableStateOf(t)
    var a by mutableStateOf(a)
    var al by mutableStateOf(al)
    var f by mutableStateOf(false)
    var uri: String = ""
}

object Lib {
    val tracks = mutableStateListOf<Track>()
    var view by mutableStateOf("all")

    fun init() {
        if (tracks.isNotEmpty()) return
        tracks.add(Track(1, "moshi moshi", "sasane", "Dreaming Music"))
        tracks.add(Track(2, "kawaii kaiwai", "piki", "Dreaming Music"))
        tracks.add(Track(3, "sakura breeze", "waguri", "Dreaming Music"))
    }
}

object Player {
    var cur by mutableStateOf(-1L)
    var playing by mutableStateOf(false)
    var progress by mutableStateOf(0f)

    fun slot(i: Int) { Ov.toast("Pemutar belum aktif di build ini") }
    fun prev() {}
    fun next() {}

    /** [track utama, track berikutnya] untuk dua kartu pemutar di Home (hm() pada web). */
    fun homeSlots(): List<Track?> {
        val l = Lib.tracks
        val c = l.firstOrNull { it.id == cur }
        if (c == null) return listOf(l.getOrNull(0), l.getOrNull(1))
        val k = l.indexOf(c)
        return listOf(c, l.getOrNull((k + 1) % l.size) ?: c)
    }
}
