package com.dreaming.music

import org.json.JSONArray
import org.json.JSONObject

/** Pustaka & pemutaran lagu online (disambung ke sumber online di tahap berikutnya). */
object Online {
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

    fun delete(t: Track) {
        t.sv = false; t.f = false
        if (t.cv.isNotEmpty()) { Covers.delUser(t.cv); t.cv = "" }
        for (p in Lib.playlists) p.ids.remove(t.id)
        if (Player.cur != t.id && !Player.q.contains(t.id)) Lib.online.remove(t.id)
        Lib.save()
    }

    fun split(t: Track): Pair<String, String> = Pair(t.t, t.a)
    fun anyLink(t: Track): String = ""
    fun copy(text: String) {
        try {
            val cm = Dm.app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text))
            Ov.toast("Link disalin \u2713")
        } catch (e: Throwable) { Ov.toast("Gagal menyalin link") }
    }

    fun play(t: Track) { Ov.toast("Lagu online segera hadir") }
    fun radio(): Boolean = false
}
