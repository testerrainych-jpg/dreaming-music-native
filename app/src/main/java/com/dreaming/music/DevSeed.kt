package com.dreaming.music

/** Data uji deterministik untuk pencarian & leaderboard (hanya dipakai pintasan --es nav di build uji; sama dengan kseed.py versi web). */
object DevSeed {
    private val S = listOf(
        listOf("yt", "aaa1", "Hati-Hati di Jalan", "Tulus", "Manusia", "246"), listOf("yt", "aaa2", "Pamit", "Tulus", "Gajah", "261"),
        listOf("dz", "11", "Monokrom", "Tulus", "Monokrom", "207"), listOf("yt", "aaa4", "Sewindu", "Tulus", "Sewindu", "286"),
        listOf("dz", "15", "Diri", "Tulus", "Diri", "231"), listOf("yt", "aaa6", "Interaksi", "Tulus", "Manusia", "224"),
        listOf("yt", "aaa7", "Langit Abu-Abu", "Tulus", "Monokrom", "248"), listOf("dz", "18", "Teman Hidup", "Tulus", "Gajah", "252")
    )

    private fun songs(): List<OItem> = S.map { OItem("song", key = it[0] + ":" + it[1], src = it[0], vid = if (it[0] == "yt") it[1] else "", xid = if (it[0] != "yt") it[1] else "", t = it[2], a = it[3], al = it[4], dur = it[5].toInt()) }
    private fun albums(): List<OItem> = listOf(listOf("a1", "Manusia", "2022", 12), listOf("a2", "Monokrom", "2016", 10), listOf("a3", "Gajah", "2014", 9))
        .map { OItem("album", key = "al:" + it[0], src = "dz", id = it[0] as String, name = it[1] as String, artist = "Tulus", year = it[2] as String, n = it[3] as Int) }
    private fun artists(): List<OItem> = listOf(Triple("r1", "Tulus", 1200000L), Triple("r2", "Tulus Rotella", 3400L), Triple("r3", "Tulus Band", 120L))
        .map { OItem("artist", key = "ar:" + it.first, src = "dz", id = it.first, name = it.second, sub = it.third) }

    fun song(i: Int): OItem = songs()[i]

    private fun kres(items: List<OItem>, next: Next? = null) = KRes().apply { this.items = items; this.next = next; via = "Deezer"; done = true }

    fun lb() {
        val titles = listOf(
            Triple("Cinderella (Instrumental)", "skyemane & nimphia", ""), Triple("About You", "The 1975", "Being Funny in a Foreign Language"),
            Triple("Love is Blind", "CODE KUNST & Jung Kook", ""), Triple("What's The Move", "Gabe Lustman", ""),
            Triple("The End Of The World Is Near", "SIENNA SPIRO", ""), Triple("Stuck", "LANY", "Soft"),
            Triple("Patient Zero", "Taylor Swift", "The Life of a Showgirl"), Triple("Lagu Delapan", "endu & Ari Lesmana", ""),
            Triple("Lagu Sembilan", "Artis A", ""), Triple("Lagu Sepuluh", "Artis B", "")
        )
        Lb.cc = "id"
        val r = Lb.r("id")
        r.items = titles.mapIndexed { i, t -> OItem("song", key = "it:${i + 1}", src = "it", xid = "${i + 1}", t = t.first, a = t.second, al = t.third) }
        r.via = "iTunes"; r.ts = System.currentTimeMillis(); r.busy = false; r.err = ""
    }

    /** nav: searchhist, searchempty, searchres, searchsong, searchalb, searchload, searcherr, searchsug, searchdet */
    fun search(nav: String) {
        Sq.loadHist(); closeNowPlaying(); Ov.close()
        Sq.noFocus = true
        Sq.open = true; Sq.det.clear(); Sq.res.clear(); Sq.sugs = emptyList(); Sq.kind = "all"; Sq.q = ""; Sq.mode = "home"
        val sl = songs(); val al = albums(); val ar = artists()
        fun full(kind: String, next: Next? = null) {
            Sq.q = "tulus"; Sq.mode = "res"; Sq.kind = kind
            Sq.res["song"] = kres(sl, next); Sq.res["album"] = kres(al); Sq.res["artist"] = kres(ar)
        }
        when (nav) {
            "searchhist" -> Sq.hist = listOf("tulus", "hindia", "nadin amizah", "juicy luicy")
            "searchempty" -> Sq.hist = emptyList()
            "searchres" -> full("all")
            "searchsong" -> full("song", Next("dz", "tulus", "song"))
            "searchalb" -> full("album")
            "searchload" -> { Sq.q = "tulus"; Sq.mode = "res"; Sq.res["song"] = KRes().apply { busy = true } }
            "searcherr" -> {
                Sq.q = "tulus"; Sq.mode = "res"
                for (k in listOf("song", "album", "artist")) Sq.res[k] = KRes().apply { err = "Server YouTube sedang tidak bisa dihubungi"; done = true }
            }
            "searchsug" -> { Sq.q = "tul"; Sq.mode = "sug"; Sq.sugs = listOf("tulus", "tulus hati-hati di jalan", "tulus pamit", "tulus sewindu") }
            "searchdet" -> {
                full("album")
                val d = DetailSt(al[0]); d.busy = false; d.d = Detail("Manusia", "Tulus", "", sl); Sq.det.add(d)
            }
        }
    }
}
