package com.dreaming.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Pustaka & pemutaran lagu online (disambung ke sumber online di tahap berikutnya). */
object Online {
    val byKey = HashMap<String, Track>()
    private var tok = 0

    fun reset() { byKey.clear(); tok++ }

    fun loadSaved(a: JSONArray) {
        for (i in 0 until a.length()) {
            val x = a.optJSONObject(i) ?: continue
            val key = x.optString("key")
            val id = x.optLong("id", 0)
            if (key.isEmpty() || id == 0L) continue
            val t = Track(id)
            t.kind = K_ONLINE; t.key = key; t.src = x.optString("src", "yt").ifEmpty { "yt" }
            t.vid = x.optString("vid"); t.sp = x.optString("sp"); t.xid = x.optString("xid"); t.pv = x.optString("pv")
            t.t = x.optString("t"); t.a = x.optString("a"); t.al = x.optString("al")
            t.durS = x.optDouble("dur", 0.0).toFloat(); t.img = x.optString("img")
            t.f = x.optInt("f", 0) != 0; t.cv = x.optString("cv"); t.sv = true
            Lib.online[id] = t
            byKey[key] = t
            Lib.idSeq = maxOf(Lib.idSeq, id + 1)
        }
    }

    fun snapshot(): JSONArray {
        val a = JSONArray()
        for (t in Lib.online.values) {
            if (!t.sv) continue
            a.put(JSONObject().put("id", t.id).put("key", t.key).put("src", t.src).put("vid", t.vid).put("sp", t.sp).put("xid", t.xid)
                .put("pv", t.pv).put("t", t.t).put("a", t.a).put("al", t.al).put("dur", t.durS.toDouble()).put("img", t.img)
                .put("f", if (t.f) 1 else 0).put("cv", t.cv))
        }
        return a
    }

    fun saved(): Int = Lib.online.values.count { it.sv }

    fun known(it: OItem): Track? = byKey[it.key]

    /** Dapatkan (atau buat) Track untuk hasil pencarian. */
    fun track(x: OItem): Track {
        byKey[x.key]?.let { if (x.pv.isNotEmpty()) it.pv = x.pv; return it }
        val t = Track(synchronized(Lib) { Lib.idSeq++ })
        t.kind = K_ONLINE; t.key = x.key; t.src = x.src; t.vid = x.vid; t.sp = x.sp; t.xid = x.xid; t.pv = x.pv
        t.t = x.t; t.a = x.a; t.al = x.al; t.durS = x.dur.toFloat(); t.img = x.img
        Lib.online[t.id] = t; byKey[t.key] = t
        return t
    }

    fun save(t: Track, on: Boolean) {
        if (!t.on) return
        if (on) { t.sv = true; Lib.onlineVer++; Lib.save(); Ov.toast("Disimpan ke Pustaka \u203a Online \u2713") } else delete(t)
    }

    fun delete(t: Track) {
        Lyr.drop(t)
        t.sv = false; t.f = false
        if (t.cv.isNotEmpty()) { Covers.delUser(t.cv); t.cv = "" }
        for (p in Lib.playlists) p.ids.remove(t.id)
        if (Player.cur != t.id && !Player.q.contains(t.id)) { Lib.online.remove(t.id); byKey.remove(t.key) }
        Lib.onlineVer++
        Lib.save()
    }

    // ---------- tautan ----------
    fun link(t: Track, kind: String): String = when (kind) {
        "sp" -> if (t.sp.isNotEmpty()) "https://open.spotify.com/track/" + t.sp else ""
        "dz" -> if (t.src == "dz" && t.xid.isNotEmpty()) "https://www.deezer.com/track/" + t.xid else ""
        "yt" -> if (t.vid.isNotEmpty()) "https://youtu.be/" + t.vid else ""
        "ytm" -> if (t.vid.isNotEmpty()) "https://music.youtube.com/watch?v=" + t.vid else ""
        "ia" -> if (t.src == "ia" && t.xid.isNotEmpty()) "https://archive.org/details/" + t.xid.substringBefore('/') else ""
        "mb" -> if (t.src == "mb" && t.xid.isNotEmpty()) "https://musicbrainz.org/recording/" + t.xid else ""
        "wc" -> if (t.src == "wc" && t.xid.isNotEmpty()) "https://commons.wikimedia.org/?curid=" + t.xid else ""
        else -> ""
    }
    fun anyLink(t: Track): String = if (t.vid.isNotEmpty()) link(t, "yt") else if (t.sp.isNotEmpty()) link(t, "sp") else link(t, "dz").ifEmpty { link(t, "ia") }.ifEmpty { link(t, "wc") }.ifEmpty { link(t, "mb") }

    fun split(t: Track): Pair<String, String> = Lyr.split(t).let { Pair(it.first, it.second) }

    fun copy(text: String): Boolean {
        return try {
            val cm = Dm.app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text))
            true
        } catch (e: Throwable) { false }
    }

    fun open(url: String) {
        try {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            Dm.app.startActivity(i)
        } catch (e: Throwable) { Ov.toast("Tidak bisa membuka tautan") }
    }

    fun systemShare(text: String, url: String) {
        try {
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "$text\n$url")
            val ch = android.content.Intent.createChooser(i, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            Dm.app.startActivity(ch)
        } catch (e: Throwable) { Ov.toast("Tidak bisa membuka menu bagikan") }
    }

    // ---------- pemutaran ----------
    private fun qual(t: Track) {
        val c = t.rs?.cands?.getOrNull(t.ci)
        t.qi = if (c == null) "" else listOf(c.codec.ifEmpty { "Audio" }, if (c.kbps > 0) "${c.kbps} kbps" else "").filter { it.isNotEmpty() }.joinToString(" \u00b7 ")
    }

    private fun apply(t: Track, r: Res) {
        t.rs = r; t.ci = 0; t.u = r.cands[0].url; t.ut = System.currentTimeMillis()
        if (t.durS <= 0f && r.dur > 0) t.durS = r.dur.toFloat()
        t.subs = r.subs
        qual(t)
    }

    fun play(t: Track) {
        val my = ++tok
        Player.beginOnline(t)
        if (t.err) Inst.clear()
        t.err = false
        val rs = t.rs
        if (t.u.isNotEmpty() && rs != null && System.currentTimeMillis() - t.ut < 1_800_000) {
            Player.startUrl(t, t.u); return
        }
        AppScope.launch {
            try {
                val r = OnlineApi.resolve(t)
                if (my != tok) return@launch
                apply(t, r)
                Player.startUrl(t, t.u)
            } catch (e: CancellationException) { throw e }
            catch (e: Throwable) {
                if (my != tok) return@launch
                Player.clearBusy(); t.err = true
                val m = e.message ?: "Gagal"
                Ov.toast(if (m.length > 110) "Tidak bisa memutar lagu ini. Ketuk \u25b6 untuk coba lagi" else m)
            }
        }
    }

    /** Dipanggil saat ExoPlayer gagal memutar lagu online: coba kandidat berikutnya / resolusi ulang. */
    fun onError(t: Track) {
        if (!t.on || Player.busy == t.id || Player.cur != t.id) return
        val rs = t.rs
        val my = tok
        val pos = Player.pos
        if (rs != null && t.ci + 1 < rs.cands.size) {
            t.ci++; t.u = rs.cands[t.ci].url; qual(t)
            Player.startUrl(t, t.u, if (pos > 2000) pos else 0); return
        }
        t.fails++
        if (t.fails <= 2) {
            Player.markBusy(t.id)
            AppScope.launch {
                try {
                    val r = OnlineApi.resolve(t, rs?.inst)
                    if (my != tok || Player.cur != t.id) return@launch
                    apply(t, r)
                    Player.startUrl(t, t.u, if (pos > 2000) pos else 0)
                } catch (e: CancellationException) { throw e }
                catch (e: Throwable) {
                    if (my != tok) return@launch
                    Player.clearBusy(); t.err = true; t.u = ""
                    Ov.toast("Gagal memuat audio. Coba lagi nanti atau ganti instance di Pengaturan online")
                }
            }
            return
        }
        t.err = true; t.u = ""; t.fails = 0
        Ov.toast("Audio tidak bisa dimuat dari server saat ini. Coba lagi atau ganti instance di Pengaturan online")
    }

    /** Radio otomatis: lanjut ke lagu terkait saat antrean habis. */
    fun radio(): Boolean {
        val t = Lib.tr(Player.cur) ?: return false
        if (!OnSet.radio || !t.on) return false
        val rel = t.rs?.rel ?: return false
        val seen = Player.q.mapNotNull { Lib.tr(it)?.key }.toSet()
        val nx = rel.filter { it.key !in seen }.take(12)
        if (nx.isEmpty()) return false
        val ids = nx.map { track(it).id }
        Player.q = ArrayList(Player.q + ids)
        Player.fromNext = "Radio " + t.t
        Player.play(ids[0])
        return true
    }
}
