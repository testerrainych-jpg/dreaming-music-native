package com.dreaming.music

import android.os.SystemClock
import android.util.Base64
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

class LyLine(var t: Long, var s: String)
class PRes(val st: String, val lines: List<LyLine> = emptyList(), val err: String = "", val inst: Boolean = false, val nov: Boolean = false)
class LySt {
    val res = mutableStateMapOf<String, PRes>()
    var tried = false
    var busy by mutableStateOf(false)
}
class LyNone(val inst: Boolean = false) : Exception("none")
class LyProv(val id: String, val name: String, val vid: Boolean, val f: suspend (Track, Boolean) -> List<LyLine>)

object Lyr {
    private val map = HashMap<String, List<LyLine>>()
    var ver by mutableIntStateOf(0)
    private val lys = HashMap<String, String>()
    private val lym = HashMap<String, String>()
    private val lq = HashMap<String, Pair<String, String?>>()
    private val st = HashMap<String, LySt>()
    private var applying = false

    fun key(t: Track): String = if (t.dev) "d" + t.mid else if (t.on) "o" + t.key else "t" + t.id
    fun state(t: Track): LySt = st.getOrPut(key(t)) { LySt() }
    fun get(t: Track): List<LyLine> { ver; return map[key(t)] ?: emptyList() }
    fun kind(t: Track): String { val a = get(t); return if (a.isEmpty()) "none" else if (a.any { it.t >= 0 }) "sync" else "plain" }
    fun tag(t: Track): String = when (kind(t)) { "sync" -> " \u00b7 \u266b lirik"; "plain" -> " \u00b7 \u2261 lirik"; else -> "" }
    fun src(t: Track): String { if (get(t).isEmpty()) return ""; return lys[key(t)] ?: "Anda" }

    fun fmt(ms: Long): String {
        val cs = maxOf(0L, Math.round(ms / 10.0)); val m = cs / 6000; val x = (cs % 6000) / 100.0
        return String.format(Locale.US, "%02d:", m) + (if (x < 10) "0" else "") + String.format(Locale.US, "%.2f", x)
    }
    fun ser(l: List<LyLine>): String = l.joinToString("\n") { (if (it.t >= 0) "[" + fmt(it.t) + "]" else "") + it.s }

    // ---------- parser ----------
    private val metaRe = Regex("^\\s*\\[(?:ti|ar|al|by|offset|length|re|ve|au|la|tool):[^\\]]*\\]\\s*$", RegexOption.IGNORE_CASE)
    private val timeRe = Regex("^\\s*((?:\\[\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?\\]\\s*)+)(.*)$")
    private val inlineRe = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")
    private val tagRe = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]")

    fun parse(txt: String): List<LyLine> {
        val rows = ArrayList<LyLine>()
        for (raw in txt.replace("\r", "").split("\n")) {
            val line = raw.removePrefix("\uFEFF")
            if (metaRe.containsMatchIn(line)) continue
            val m = timeRe.find(line)
            if (m != null) {
                val tx = m.groupValues[2].replace(inlineRe, "").trim()
                for (g in tagRe.findAll(m.groupValues[1])) {
                    val mi = g.groupValues[1].toLong(); val se = g.groupValues[2].toLong(); val fr = g.groupValues[3]
                    rows.add(LyLine(mi * 60000 + se * 1000 + (if (fr.isNotEmpty()) Math.round(("0.$fr").toDouble() * 1000) else 0L), tx))
                }
            } else rows.add(LyLine(-1, line.trim()))
        }
        val out = ArrayList<LyLine>()
        for (r in rows) {
            if (r.t < 0 && r.s.isEmpty()) { val l = out.lastOrNull(); if (l != null && (l.t >= 0 || l.s.isNotEmpty())) out.add(r); continue }
            out.add(r)
        }
        while (out.isNotEmpty() && out.last().t < 0 && out.last().s.isEmpty()) out.removeAt(out.size - 1)
        if (out.any { it.t >= 0 } && out.all { it.t >= 0 || it.s.isEmpty() }) return out.filter { it.t >= 0 }.sortedBy { it.t }
        return out
    }

    private fun unent(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"").replace("&nbsp;", " ")

    fun parseVtt(txt: String): List<LyLine> {
        val out = ArrayList<LyLine>()
        val re = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})\\s*-->")
        for (b in txt.replace("\r", "").split(Regex("\n\n+"))) {
            val ls = b.split("\n")
            val i = ls.indexOfFirst { it.contains("-->") }
            if (i < 0) continue
            val m = re.find(ls[i]) ?: continue
            val h = m.groupValues[1].ifEmpty { "0" }.toLong()
            val ms = (h * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()) * 1000 + Math.round(("0." + m.groupValues[4]).toDouble() * 1000)
            val tx = unent(ls.drop(i + 1).joinToString(" ").replace(Regex("<[^>]+>"), "")).replace(Regex("\\s+"), " ").trim()
            if (tx.isNotEmpty()) out.add(LyLine(ms, tx))
        }
        val o2 = ArrayList<LyLine>()
        for (r in out) { val l = o2.lastOrNull(); if (l != null && l.s == r.s) continue; o2.add(r) }
        return o2
    }

    fun parseTtml(txt: String): List<LyLine> {
        fun tm(s0: String?): Long {
            val s = (s0 ?: "").trim()
            if (s.isEmpty()) return -1
            Regex("^(?:(\\d+):)?(\\d+):(\\d+(?:\\.\\d+)?)$").find(s)?.let { m -> return Math.round(((m.groupValues[1].ifEmpty { "0" }.toDouble()) * 3600 + m.groupValues[2].toDouble() * 60 + m.groupValues[3].toDouble()) * 1000) }
            Regex("^(\\d+(?:\\.\\d+)?)s$").find(s)?.let { m -> return Math.round(m.groupValues[1].toDouble() * 1000) }
            Regex("^(\\d+(?:\\.\\d+)?)ms$").find(s)?.let { m -> return Math.round(m.groupValues[1].toDouble()) }
            Regex("^(\\d+(?:\\.\\d+)?)$").find(s)?.let { m -> return Math.round(m.groupValues[1].toDouble() * 1000) }
            return -1
        }
        val out = ArrayList<LyLine>()
        for (m in Regex("<p\\b([^>]*)>(.*?)</p>", RegexOption.DOT_MATCHES_ALL).findAll(txt)) {
            val b = tm(Regex("\\bbegin\\s*=\\s*\"([^\"]*)\"").find(m.groupValues[1])?.groupValues?.get(1))
            val tx = unent(m.groupValues[2].replace(Regex("<br\\s*/?>"), " ").replace(Regex("<[^>]+>"), "")).replace(Regex("\\s+"), " ").trim()
            if (tx.isNotEmpty()) out.add(LyLine(b, tx))
        }
        if (out.any { it.t >= 0 }) return out.filter { it.t >= 0 }.sortedBy { it.t }
        return out
    }

    // ---------- judul/artis untuk pencarian ----------
    private fun cl(s: String): String = s
        .replace(Regex("\\s*[\\(\\[][^\\)\\]]*(official|video|audio|lyric|lyrics|\\bmv\\b|m/v|\\bhd\\b|\\bhq\\b|4k|visuali[sz]er|remaster|karaoke|subtitle|terjemahan|lirik|clip)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s*\\|.*$"), "")
        .replace(Regex("\\s*(feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+"), " ").trim()
    private fun a1(a: String): String = a.split(Regex("\\s*(?:,|&|;|\\sx\\s|\\sfeat\\.?\\s|\\sft\\.?\\s|\\sand\\s)\\s*", RegexOption.IGNORE_CASE))[0].trim()
    private fun junkA(a: String?) = a.isNullOrBlank() || Regex("^(unknown|musikku|<unknown>)$", RegexOption.IGNORE_CASE).matches(a.trim())

    /** (judul, artis) yang dipakai untuk mencari lirik / mencocokkan video. */
    fun split(t: Track): Pair<String, String> {
        val o = lq[key(t)]
        if (o != null && (o.first.isNotEmpty() || o.second != null)) return Pair(o.first.ifEmpty { t.t }, o.second ?: a1(t.a))
        return splitRaw(t.t, t.a)
    }
    fun splitRaw(t0: String, a0: String): Pair<String, String> {
        var title = cl(t0); var artist = a1(a0)
        val m = Regex("^(.+?)\\s+[-\u2013\u2014]\\s+(.+)$").find(title)
        if (m != null) {
            val a = knNorm(artist); val l = knNorm(m.groupValues[1])
            if (junkA(artist)) { artist = a1(m.groupValues[1]); title = m.groupValues[2] }
            else if (l.isNotEmpty() && a.isNotEmpty() && (l.contains(a) || a.contains(l))) title = m.groupValues[2]
        }
        return Pair(cl(title).ifEmpty { t0.trim() }, if (junkA(artist)) "" else artist)
    }

    // ---------- penyimpanan ----------
    fun load(user: String) {
        map.clear(); st.clear(); ver++
        lys.clear(); lym.clear(); lq.clear()
        if (user.isEmpty()) return
        try {
            val f = File(Dm.userDir(), "ly.json")
            if (f.exists()) {
                val o = JSONObject(f.readText())
                for (k in o.keys()) {
                    val a = o.optJSONArray(k) ?: continue
                    val l = ArrayList<LyLine>()
                    for (i in 0 until a.length()) { val r = a.optJSONArray(i) ?: continue; l.add(LyLine(r.optLong(0, -1), r.optString(1))) }
                    map[k] = l
                }
            }
        } catch (e: Throwable) { }
        try {
            val a = JSONObject(Dm.str("kn_lys", "{}")); for (k in a.keys()) lys[k] = a.optString(k)
            val b = JSONObject(Dm.str("kn_lym", "{}")); for (k in b.keys()) lym[k] = b.optString(k)
            val c = JSONObject(Dm.str("kn_lq", "{}")); for (k in c.keys()) { val x = c.optJSONObject(k) ?: continue; lq[k] = Pair(x.optString("t"), if (x.has("a")) x.optString("a") else null) }
        } catch (e: Throwable) { }
    }

    private fun save() {
        try {
            val o = JSONObject()
            for ((k, l) in map) { val a = JSONArray(); for (r in l) a.put(JSONArray().put(r.t).put(r.s)); o.put(k, a) }
            File(Dm.userDir(), "ly.json").writeText(o.toString())
        } catch (e: Throwable) { Ov.toast("Lirik gagal disimpan permanen") }
    }

    private fun saveMeta() {
        fun <T> cap(m: HashMap<String, T>) { if (m.size > 500) { val ks = m.keys.toList(); ks.take(m.size - 500).forEach { m.remove(it) } } }
        cap(lys); cap(lym); cap(lq)
        val a = JSONObject(); for ((k, v) in lys) a.put(k, v)
        val b = JSONObject(); for ((k, v) in lym) b.put(k, v)
        val c = JSONObject(); for ((k, v) in lq) { val x = JSONObject().put("t", v.first); if (v.second != null) x.put("a", v.second); c.put(k, x) }
        Dm.putStr("kn_lys", a.toString()); Dm.putStr("kn_lym", b.toString()); Dm.putStr("kn_lq", c.toString())
    }

    fun set(t: Track, lines: List<LyLine>) {
        if (!applying) manual(t, lines)
        val k = key(t)
        if (lines.isNotEmpty()) map[k] = lines else map.remove(k)
        ver++
        save()
    }

    private fun manual(t: Track, lines: List<LyLine>) {
        val k = key(t)
        if (lys.containsKey(k) || lym.containsKey(k)) { lys.remove(k); lym.remove(k); saveMeta() }
        if (lines.isEmpty()) state(t).res.clear()
    }

    fun drop(t: Track) { val k = key(t); if (map.remove(k) != null) { ver++; save() } }

    // ---------- geseran waktu lirik per lagu (ms; negatif = lirik tampil lebih lambat, positif = lebih cepat) ----------
    private val offs = HashMap<String, Long>()
    private var offLoaded = false
    var offVer by mutableIntStateOf(0)
    private fun loadOffs() {
        if (offLoaded) return
        offLoaded = true
        try { val j = JSONObject(Dm.str("kn_lyoff", "{}")); for (k in j.keys()) offs[k] = j.optLong(k) } catch (e: Throwable) { }
    }
    fun off(t: Track): Long { val v = offVer; loadOffs(); return if (v < 0) 0L else (offs[key(t)] ?: 0L) }
    fun setOff(t: Track, ms: Long) {
        loadOffs()
        val v = ms.coerceIn(-10000L, 10000L)
        if (v == 0L) offs.remove(key(t)) else offs[key(t)] = v
        val o = JSONObject(); for ((k, x) in offs) o.put(k, x)
        Dm.putStr("kn_lyoff", o.toString())
        offVer++
    }

    fun setQuery(t: Track, title: String?, artist: String?) {
        val k = key(t)
        if (title == null) lq.remove(k) else lq[k] = Pair(title, artist)
        saveMeta()
    }

    fun mode(t: Track): String = lym[key(t)] ?: (if (get(t).isNotEmpty() && lys[key(t)] == null) "own" else "auto")
    fun hasLys(t: Track) = lys.containsKey(key(t))

    // ---------- penyedia ----------
    private suspend fun lrclib(t: Track, manual: Boolean): List<LyLine> {
        val (title, artist) = split(t)
        val dur = Math.round(t.durS).toInt()
        val B = "https://lrclib.net/api/"
        val cand = ArrayList<JSONObject>()
        if (artist.isNotEmpty() && dur > 0) {
            try {
                val j = Net.obj("${B}get?track_name=${enc(title)}&artist_name=${enc(artist)}&duration=$dur", 8000)
                if (j.s("syncedLyrics").isNotEmpty() || j.s("plainLyrics").isNotEmpty() || j.optBoolean("instrumental")) cand.add(j)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
        }
        if (cand.isEmpty() || cand[0].s("syncedLyrics").isEmpty()) {
            val urls = ArrayList<String>()
            if (artist.isNotEmpty()) urls.add("${B}search?track_name=${enc(title)}&artist_name=${enc(artist)}")
            urls.add("${B}search?q=${enc((if (artist.isNotEmpty()) "$artist " else "") + title)}")
            var arr = JSONArray()
            for (u in urls) { val j = Net.json(u, 8000); if (j is JSONArray && j.length() > 0) { arr = j; break } }
            arr.each { cand.add(it) }
        }
        if (cand.isEmpty()) throw LyNone()
        val nt = knNorm(title)
        fun sc(x: JSONObject): Double = (if (x.s("syncedLyrics").isNotEmpty()) 100 else if (x.s("plainLyrics").isNotEmpty()) 30 else 0) -
            (if (dur > 0 && x.n("duration") > 0) min(60.0, abs(x.n("duration") - dur)) * 2 else 0.0) + (if (knNorm(x.s("trackName")) == nt) 20 else 0)
        val x = cand.sortedByDescending { sc(it) }[0]
        if (x.optBoolean("instrumental") && x.s("syncedLyrics").isEmpty() && x.s("plainLyrics").isEmpty()) throw LyNone(true)
        val txt = x.s("syncedLyrics").ifEmpty { x.s("plainLyrics") }
        if (txt.isEmpty()) throw LyNone()
        if (dur > 0 && x.n("duration") > 0 && abs(x.n("duration") - dur) > 25 && knNorm(x.s("trackName")) != nt) throw LyNone()
        return parse(txt)
    }

    private suspend fun simp(t: Track, manual: Boolean): List<LyLine> {
        if (t.vid.isEmpty()) throw LyNone()
        val j = try { Net.json("https://api-lyrics.simpmusic.org/v1/${enc(t.vid)}", 8000) } catch (e: NetErr) { if (e.status == 404) throw LyNone(); throw e }
        val d = (j as? JSONObject)?.opt("data")
        val x = if (d is JSONArray) d.optJSONObject(0) else d as? JSONObject
        if (x == null) throw LyNone()
        val txt = x.s("syncedLyrics").ifEmpty { x.s("plainLyric").ifEmpty { x.s("plainLyrics") } }
        if (txt.isEmpty()) throw LyNone()
        return parse(txt)
    }

    private suspend fun better(t: Track, manual: Boolean): List<LyLine> {
        val (title, artist) = split(t)
        if (title.isEmpty()) throw LyNone()
        val u = "https://lyrics-api.boidu.dev/getLyrics?s=${enc(title)}&a=${enc(artist)}${if (t.durS > 0) "&d=" + Math.round(t.durS) else ""}"
        val txt = try { Net.text(u, 9000) } catch (e: NetErr) { if (e.status == 404) throw LyNone(); throw e }
        var tt = txt.trim()
        try { val j = JSONObject(tt); tt = j.s("ttml").ifEmpty { j.s("lyrics").ifEmpty { j.s("syncedLyrics") } } } catch (e: Throwable) { }
        tt = tt.trim()
        if (tt.isEmpty()) throw LyNone()
        val lines = if (tt.startsWith("<")) parseTtml(tt) else parse(tt)
        if (lines.isEmpty()) throw LyNone()
        return lines
    }

    private suspend fun kugou(t: Track, manual: Boolean): List<LyLine> {
        val (title, artist) = split(t)
        val kw = (if (artist.isNotEmpty()) "$artist - " else "") + title
        val dm = if (t.durS > 0) Math.round(t.durS * 1000) else 0
        val s = Net.obj("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc(kw)}&duration=$dm&hash=", 8000)
        val c = s.a("candidates")
        if (c == null || c.length() == 0) throw LyNone()
        val x = c.optJSONObject(0) ?: throw LyNone()
        val d = Net.obj("https://lyrics.kugou.com/download?ver=1&client=pc&id=${enc(x.s("id"))}&accesskey=${enc(x.s("accesskey"))}&fmt=lrc&charset=utf8", 8000)
        val content = d.s("content")
        if (content.isEmpty()) throw LyNone()
        val txt = try { String(Base64.decode(content.replace(Regex("\\s"), ""), Base64.DEFAULT), Charsets.UTF_8) } catch (e: Throwable) { throw NetErr("Format lirik KuGou tidak dikenal") }
        val lines = parse(txt.removePrefix("\uFEFF"))
        if (lines.isEmpty()) throw LyNone()
        return lines
    }

    private suspend fun sub(t: Track, manual: Boolean): List<LyLine> {
        if (t.vid.isEmpty()) throw LyNone()
        var subs = t.subs
        if (t.rs == null) { val r = OnlineApi.resolve(t); t.subs = r.subs; subs = r.subs }
        var list = subs.filter { !it.auto }
        if (list.isEmpty() && manual) list = subs
        if (list.isEmpty()) throw LyNone()
        val pref = list.firstOrNull { Regex("^(id|en)", RegexOption.IGNORE_CASE).containsMatchIn(it.code) } ?: list[0]
        val txt = Net.text(pref.url, 9000)
        val lines = if (Regex("<tt[\\s>]").containsMatchIn(txt) || Regex("^\\s*<\\?xml").containsMatchIn(txt)) parseTtml(txt) else parseVtt(txt)
        if (lines.isEmpty()) throw LyNone()
        return lines
    }

    val PROV = listOf(
        LyProv("lrclib", "LrcLib", false) { t, m -> lrclib(t, m) },
        LyProv("simp", "SimpMusic", true) { t, m -> simp(t, m) },
        LyProv("better", "BetterLyrics", false) { t, m -> better(t, m) },
        LyProv("kugou", "KuGou", false) { t, m -> kugou(t, m) },
        LyProv("ytsub", "Subtitel YouTube", true) { t, m -> sub(t, m) }
    )

    // ---------- status & aksi ----------
    private fun apply(t: Track, pid: String, lines: List<LyLine>, mode: String) {
        val k = key(t)
        lys[k] = PROV.firstOrNull { it.id == pid }?.name ?: pid
        lym[k] = if (mode == "auto") "auto" else pid
        saveMeta()
        applying = true
        try { set(t, lines) } finally { applying = false }
    }

    private suspend fun run(t: Track, pid: String, manual: Boolean): PRes {
        val S = state(t)
        val p = PROV.first { it.id == pid }
        S.res[pid] = PRes("load")
        val r = try {
            val lines = p.f(t, manual)
            if (lines.isEmpty()) throw LyNone()
            PRes(if (lines.any { it.t >= 0 }) "sync" else "plain", lines)
        } catch (e: CancellationException) { throw e }
        catch (e: LyNone) { PRes("none", inst = e.inst) }
        catch (e: Throwable) { PRes("err", err = e.message ?: "") }
        S.res[pid] = r
        return r
    }

    fun auto(t: Track, silent: Boolean) {
        val S = state(t)
        if (S.busy) return
        S.busy = true; S.tried = true
        AppScope.launch {
            var best: PRes? = null; var bp = ""; var errs = 0; var n = 0
            try {
                for (p in PROV) {
                    if (p.vid && t.vid.isEmpty()) { S.res[p.id] = PRes("none", nov = true); continue }
                    n++
                    val r = run(t, p.id, false)
                    if (r.st == "err") errs++
                    if (r.st == "sync") { best = r; bp = p.id; break }
                    if (r.st == "plain" && best == null) { best = r; bp = p.id }
                }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
            finally { S.busy = false }
            if (best != null) apply(t, bp, best.lines, "auto")
            else if (!silent) Ov.toast(if (errs > 0 && errs >= n) "Gagal mencari lirik. Periksa koneksi internet" else "Lirik tidak ditemukan. Coba sumber lain atau tambah sendiri")
        }
    }

    fun use(t: Track, pid: String) {
        val S = state(t)
        if (S.res[pid]?.st == "load") return
        val p = PROV.first { it.id == pid }
        AppScope.launch {
            if (p.vid && t.vid.isEmpty() && t.on && t.src != "yt") { try { OnlineApi.match(t) } catch (e: CancellationException) { throw e } catch (e: Throwable) { } }
            if (p.vid && t.vid.isEmpty()) { S.res[pid] = PRes("none", nov = true); Ov.toast("Sumber ini hanya untuk lagu YouTube"); return@launch }
            val r = run(t, pid, true)
            if (r.st == "sync" || r.st == "plain") { apply(t, pid, r.lines, pid); Ov.toast(if (r.st == "sync") "Lirik tersinkron dimuat \u2713" else "Lirik dimuat (tanpa sinkron)") }
            else Ov.toast(if (r.st == "none") (if (r.inst) "Lagu ini instrumental" else "Lirik tidak ditemukan di sumber ini") else "Gagal: " + r.err.ifEmpty { "tidak diketahui" })
        }
    }

    /** Dipanggil saat lagu mulai diputar / layar lirik dibuka. */
    fun track(t: Track?) {
        if (t == null || !OnSet.lyAuto) return
        val S = state(t)
        if (S.tried || S.busy) return
        S.tried = true
        if (kind(t) != "none") return
        auto(t, true)
    }
}

// ================= tampilan lirik di Now Playing =================
@Composable
fun LyricsPane(t: Track) {
    val L = Lyr.get(t)
    val S = Lyr.state(t)
    LaunchedEffect(t.id) { Lyr.track(t) }
    // @media (max-width:350px){.kn-lys .kn-ln{font-size:21px}}
    val compactW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp <= 350
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val lw = maxWidth
        Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
            // .kn-lyh button: tinggi 34, padding 0 14, radius 17, 13px/600, gap 6, max-width 80%
            Row(
                Modifier.height(34.dp).widthIn(max = lw * .8f).clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = .14f)).tap { lyricsSourceSheet() }.padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                T(if (S.busy) "Mencari lirik\u2026" else if (L.isNotEmpty()) "Lirik dari " + Lyr.src(t) else "Lirik", 13f, color = Color.White, weight = 600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                KIc("down", 13f, Color.White, sw = 2.4f)
            }
        }
        // .kn-lys: top 44, mask-image linear-gradient(transparent,#000 12%,#000 88%,transparent)
        Box(
            Modifier.fillMaxSize().padding(top = 44.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, .12f to Color.Black, .88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
        ) {
            if (L.isEmpty()) LyricsEmpty(t, S) else LyricsList(t, L, compactW)
        }
    }
}

/** `.kn-lm .kn-btn`: font diwarisi (15px/500, `.kn-ov button{font:inherit}`), padding 0 20, gap 8, latar putih .16 */
@Composable
private fun LyBtn(label: String, icon: String?, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(21.dp)).background(Color.White.copy(alpha = .16f)).tap(onClick = onClick).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) KIc(icon, 15f, Color.White)
        T(label, 15f, color = Color.White, weight = 500, maxLines = 1, softWrap = false)
    }
}

/**
 * `.kn-lys{padding:30% 22px 30%}` + `.kn-lm{height:100%;padding:30px 24px;display:flex;flex-direction:column;
 * align-items:center;justify-content:center;gap:12px}`. Tinggi 100% memakai kotak isi `.kn-lys` (setelah padding 30%),
 * jadi di layar pendek tombol (tinggi 42, flex-shrink 1) menciut sampai tinggi garis teks 22.5 dan kolomnya meluap
 * simetris di sekitar titik tengah.
 */
@Composable
private fun LyricsEmpty(t: Track, S: LySt) {
    val busy = S.busy
    val errs = S.res.values.count { it.st == "err" }
    val msg = if (S.res.isNotEmpty()) (if (errs == S.res.size) "Gagal mencari lirik.\nPeriksa koneksi internet." else "Lirik belum ditemukan untuk lagu ini.") else "Belum ada lirik."
    androidx.compose.ui.layout.Layout(
        content = {
            if (busy) {
                KnSpin(26f, Color.White)
                T("Mencari lirik online\u2026", 15f, color = Color.White, align = TextAlign.Center)
            } else {
                T(msg, 15f, color = Color.White, align = TextAlign.Center, lh = 22.5f)
                LyBtn("Cari lirik", "refresh") { if (!S.busy) Lyr.auto(t, false) }
                LyBtn("Pilih sumber", null) { lyricsSourceSheet() }
                LyBtn("Tulis sendiri", "edit") { lyricsEditor(t, "txt") }
            }
        },
        modifier = Modifier.fillMaxSize().alpha(.9f)
    ) { ms, c ->
        val W = c.maxWidth; val Hl = c.maxHeight
        val gap = 12.dp.roundToPx(); val padY = 30.dp.roundToPx(); val padX = 24.dp.roundToPx()
        val cw = (W - 2 * padX).coerceAtLeast(0)
        val topPad = (W * 0.3f).roundToInt()
        val cH = maxOf(0, Hl - (W * 0.6f).roundToInt() - 2 * padY)
        val ps = ArrayList<androidx.compose.ui.layout.Placeable>()
        if (busy) {
            ps.add(ms[0].measure(androidx.compose.ui.unit.Constraints()))
            ps.add(ms[1].measure(androidx.compose.ui.unit.Constraints(maxWidth = cw)))
        } else {
            val tx = ms[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = cw))
            val n = ms.size - 1
            val base = 42.dp.roundToPx(); val minH = 22.5f.dp.roundToPx()
            var bh = base
            if (tx.height + n * base + n * gap > cH) bh = maxOf(minH, (cH - tx.height - n * gap) / n)
            ps.add(tx)
            for (i in 1..n) ps.add(ms[i].measure(androidx.compose.ui.unit.Constraints(minHeight = bh, maxHeight = bh, maxWidth = cw)))
        }
        val total = ps.sumOf { it.height } + gap * (ps.size - 1)
        var y = (topPad + padY + cH / 2f - total / 2f).roundToInt()
        layout(W, Hl) { for (p in ps) { p.place((W - p.width) / 2, y); y += p.height + gap } }
    }
}

@Composable
private fun LyricsList(t: Track, L: List<LyLine>, compactW: Boolean) {
    val sync = L.any { it.t >= 0 }
    val ls = rememberLazyListState()
    var touchUntil by remember { mutableLongStateOf(0L) }
    // daftar hanya dirakit ulang saat baris yang dinyanyikan berganti (bukan tiap posisi lagu berubah)
    val lo by remember(L, t) {
        androidx.compose.runtime.derivedStateOf {
            val pos = Player.pos + 120 + Lyr.off(t)
            var k = -1
            if (L.any { it.t >= 0 }) for (i in L.indices) if (L[i].t >= 0 && L[i].t <= pos) k = i
            k
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.any { it.pressed }) touchUntil = SystemClock.elapsedRealtime() + 3500
                        if (e.changes.none { it.pressed }) break
                    }
                }
            }
    ) {
        val pad = maxWidth * 0.3f   // padding 30% = persen dari LEBAR
        val vpPx = with(LocalDensity.current) { maxHeight.toPx() }
        LaunchedEffect(t.id) { ls.scrollToItem(0) }
        LaunchedEffect(lo) {
            if (lo >= 0 && SystemClock.elapsedRealtime() > touchUntil) {
                val info = ls.layoutInfo.visibleItemsInfo.firstOrNull { it.index == lo + 1 }
                val sz = info?.size ?: 90
                try { ls.animateScrollToItem(lo + 1, -(vpPx / 2 - sz / 2f).toInt()) } catch (e: CancellationException) { throw e } catch (e: Throwable) { }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = ls, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp)) {
            item { Spacer(Modifier.height(pad)) }
            itemsIndexed(L) { i, r ->
                if (r.s.isEmpty()) { Spacer(Modifier.height(18.dp)) } else {
                    val cur = sync && i == lo
                    val past = sync && i < lo
                    val a by animateFloatAsState(if (!sync) .9f else if (cur) 1f else if (past) .5f else .38f, tween(300), label = "la")
                    val sc by animateFloatAsState(if (cur) 1.03f else 1f, tween(300), label = "ls")
                    T(
                        r.s, if (sync) (if (compactW) 21f else 24f) else 19f, color = Color.White, weight = if (sync) 700 else 600, lh = if (sync) (if (compactW) 27.3f else 31.2f) else 24.7f,
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = a; scaleX = sc; scaleY = sc; transformOrigin = TransformOrigin(0f, .5f) }
                            .then(if (sync && r.t >= 0) Modifier.plainClick { Player.seekMs(r.t); if (!Player.playing) Player.resume() } else Modifier)
                            .padding(vertical = 7.dp)
                    )
                }
            }
            item { Spacer(Modifier.height(pad)) }
        }
    }
}

// ================= sheet "Sumber lirik" =================
@Composable
fun KnItemCk(label: String, sub: String, checked: Boolean, icon: String? = null, spin: Boolean = false, onClick: () -> Unit) =
    // web: span.ck hanya dibuat bila terpilih (tanpa slot 0-lebar + gap 14 saat tidak terpilih)
    KnIt(label, sub, icon = icon, ck = if (checked) true else null, subSpin = spin, onClick = onClick)

fun lyricsSourceSheet() {
    val t0 = Lib.tr(Player.cur) ?: return
    KnSh.show("Sumber lirik", "lysrc") {
        val t = Lib.tr(Player.cur) ?: t0
        val S = Lyr.state(t)
        val L = Lyr.get(t)
        val sel = Lyr.mode(t)
        val sp = Lyr.split(t)
        KnItemCk("Otomatis", if (S.busy) "Mencari\u2026" else "Coba sumber satu per satu sampai ketemu" + (if (sel == "auto" && Lyr.hasLys(t)) " \u00b7 sekarang: " + Lyr.src(t) else ""), sel == "auto") { if (!S.busy) Lyr.auto(t, false) }
        for (p in Lyr.PROV) {
            val r = S.res[p.id]
            val stt = if (r == null) (if (p.vid && t.vid.isEmpty() && t.src != "sp") "Hanya untuk lagu YouTube" else "Ketuk untuk mencari")
            else when (r.st) {
"load" -> "\u0001Mencari\u2026"; "sync" -> "Sinkron"; "plain" -> "Tidak sinkron"
                "none" -> if (r.nov) "Hanya untuk lagu YouTube" else if (r.inst) "Instrumental" else "Tidak ditemukan"
                else -> "Gagal: " + r.err.take(50)
            }
            KnItemCk(p.name, stt.removePrefix("\u0001"), sel == p.id, spin = stt.startsWith("\u0001")) { Lyr.use(t, p.id) }
        }
        if (L.isNotEmpty() && !Lyr.hasLys(t)) KnItemCk("Lirik Anda", "Ditulis / diimpor sendiri", true) { }
        Spacer(Modifier.height(6.dp))
        KnItemCk("Ubah judul / artis pencarian", sp.first + (if (sp.second.isNotEmpty()) " \u00b7 " + sp.second else ""), false, "search") { lyricsQuerySheet(t) }
        KnItemCk(if (L.isNotEmpty()) "Edit lirik" else "Tulis / impor lirik sendiri", "", false, "edit") { KnSh.close(); lyricsEditor(t, if (Lyr.kind(t) == "plain") "time" else "txt") }
        if (L.isNotEmpty()) KnItemCk("Hapus lirik", "", false, "trash") { KnSh.close(); Ov.ask("Hapus lirik lagu ini?") { Lyr.set(t, emptyList()) } }
    }
}

fun lyricsQuerySheet(t: Track) {
    KnSh.show("Ubah pencarian lirik", "lyq") {
        val sp = Lyr.split(t)
        var a by remember { mutableStateOf(sp.first) }
        var b by remember { mutableStateOf(sp.second) }
        val fl = Flow()
        KnLabel("Judul lagu", fl.m(8f, 2f))
        KnIn(a, { a = it }, fl.m(4f, 8f))
        KnLabel("Artis (boleh kosong)", fl.m(8f, 2f))
        KnIn(b, { b = it }, fl.m(4f, 8f))
        KnNote("Berguna bila judul lagu berisi nama file atau tag yang tidak rapi.")
        KnRw {
            KnBtn("Reset", { Lyr.setQuery(t, null, null); Lyr.state(t).res.clear(); KnSh.close(); Lyr.auto(t, false) }, Modifier.weight(1f), ghost = true)
            KnBtn("Cari lirik", {
                val x = a.trim(); val y = b.trim()
                if (x.isEmpty()) Ov.toast("Isi judul lagu")
                else {
                    Lyr.setQuery(t, x, y)
                    val S = Lyr.state(t); S.res.clear(); S.tried = true
                    KnSh.close(); Lyr.auto(t, false)
                }
            }, Modifier.weight(1f))
        }
    }
}

// ================= chip & tombol di halaman lain =================
@Composable
fun LyChip(t: Track) {
    val pal = LocalPal.current
    val k = Lyr.kind(t)
    Row(
        Modifier.padding(top = 9.dp).height(34.dp).clip(RoundedCornerShape(17.dp)).background(pal.ch).tap { lyricsEditor(t, if (k == "plain") "time" else "txt") }.padding(horizontal = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Ic("lyr", 17f, pal.pd)
        T(if (k == "sync") "Lirik \u2713" else if (k == "plain") "Atur waktu lirik" else "+ Tambah lirik", 16f, color = pal.pd, weight = 700)
    }
}

@Composable
fun lyricsButton(t: Track, modifier: Modifier, changed: () -> Boolean, saveFirst: () -> Unit) {
    val k = Lyr.kind(t)
    Btn("Lirik & timing" + (if (k == "none") "" else if (k == "sync") " (tersinkron)" else " (belum ada waktu)"), ghost = true, k = BtnK.Sheet, icon = "lyr", modifier = modifier.fillMaxWidth()) {
        if (changed()) saveFirst()
        Ov.close()
        AppScope.launch { kotlinx.coroutines.delay(90); lyricsEditor(t, if (Lyr.kind(t) == "plain") "time" else "txt") }
    }
}

// ================= editor lirik =================
class LyRow(t: Long, s: String) {
    var t by mutableLongStateOf(t)
    var s by mutableStateOf(s)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun lyricsEditor(t: Track, step: String) {
    Ov.show {
        val pal = LocalPal.current
        val rows = remember { mutableStateListOf<LyRow>().also { l -> Lyr.get(t).forEach { l.add(LyRow(it.t, it.s)) } } }
        var vw by remember { mutableStateOf(if (step == "time" && rows.isNotEmpty()) "time" else "txt") }
        var text by remember { mutableStateOf(Lyr.ser(Lyr.get(t))) }
        var sel by remember { mutableIntStateOf(0) }
        val LAT = 100L

        fun fromText() { val p = Lyr.parse(text); rows.clear(); p.forEach { rows.add(LyRow(it.t, it.s)) } }
        fun current(): List<LyLine> {
            val l = ArrayList<LyLine>()
            if (vw == "txt") l.addAll(Lyr.parse(text)) else rows.forEach { l.add(LyLine(it.t, it.s)) }
            while (l.isNotEmpty() && l.last().t < 0 && l.last().s.isEmpty()) l.removeAt(l.size - 1)
            return l
        }
        fun save() {
            val l = current()
            Lyr.set(t, l)
            Ov.close()
            val nu = l.count { it.t < 0 && it.s.isNotEmpty() }
            Ov.toast(if (l.isEmpty()) "Lirik dihapus" else if (l.none { it.t >= 0 }) "Lirik tersimpan \u2014 beri waktu agar tampil mengikuti lagu" else if (nu > 0) "Tersimpan \u2713 $nu baris belum diberi waktu, tidak tampil di island" else "Lirik tersimpan \u2713 Dynamic Island akan menampilkannya")
        }
        fun firstOpen(): Int { val i = rows.indexOfFirst { it.t < 0 && it.s.isNotEmpty() }; return if (i < 0) 0 else i }

        val f = Flow()
        Row(f.m(0f, 12f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic("lyr", 19f, pal.pd)
            T("Lirik \u00b7 " + t.t, 19f, color = pal.pd, weight = 700, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
        }
        if (vw == "txt") {
            val ntA = "Tempel lirik biasa (satu baris per kalimat) atau format LRC seperti "
            val ntB = "[01:23.45] teks"
            val ntC = ". Baris tanpa waktu bisa kamu beri timing lewat \u201cAtur waktu\u201d."
            T(ntA + ntB + ntC, 12f, alpha = .65f, lh = 16.8f, rich = knRich(ntA to false, ntB to true, ntC to false), modifier = f.m(-2f, 8f))
            Field(text, { text = it }, f.m(0f, 6f), placeholder = "Tulis / tempel lirik di sini...", multiline = true, minLines = 1, maxLines = 400, fs = 14f, h = 230f, lh = 21.7f, fixedH = true)
            val p = remember(text) { Lyr.parse(text) }
            val n = p.count { it.s.isNotEmpty() || it.t >= 0 }; val d = p.count { it.t >= 0 }
            T(if (n > 0) "$n baris \u00b7 $d sudah diberi waktu" else "Belum ada lirik", 12f, alpha = .7f, modifier = f.m(2f, 4f))
            FlowRow(f.m(4f, 2f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Impor .lrc / .txt", ghost = true, k = BtnK.Sheet, icon = "upload") {
                    Pick.file { uris ->
                        val u = uris.firstOrNull() ?: return@file
                        bgWork({ try { Dm.app.contentResolver.openInputStream(u)?.bufferedReader()?.use { it.readText() } } catch (e: Throwable) { null } }) { s ->
                            if (s != null) { text = s.removePrefix("\uFEFF"); Ov.toast("File dimuat \u2713") } else Ov.toast("File tidak bisa dibaca")
                        }
                    }
                }
                Btn("Kosongkan", ghost = true, k = BtnK.Sheet, icon = "trash") { text = "" }
            }
            FlexEnd(f.m(14f, 0f)) {
                Btn("Batal", ghost = true, k = BtnK.Sheet) { Ov.close() }
                Btn("Atur waktu \u25b8", ghost = true, k = BtnK.Sheet, wrap = true) {
                    fromText()
                    if (rows.none { it.s.isNotEmpty() }) { Ov.toast("Tulis atau tempel liriknya dulu"); return@Btn }
                    vw = "time"; sel = firstOpen()
                }
                Btn("Simpan", k = BtnK.Sheet) { save() }
            }
        } else {
            val on = Player.cur == t.id
            val tm = if (on) Player.pos else 0L
            val playing = on && Player.playing
            Row(f.m(2f, 10f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("", ghost = true, k = BtnK.Lyp, icon = if (playing) "pause" else "play") { if (Player.cur == t.id) Player.tg() else Player.play(t.id) }
                Btn("\u22125s", ghost = true, k = BtnK.Lyp) { if (Player.cur == t.id) Player.seekMs(maxOf(0, Player.pos - 5000)) }
                Btn("+5s", ghost = true, k = BtnK.Lyp) { if (Player.cur == t.id) Player.seekMs(Player.pos + 5000) }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { T(Lyr.fmt(tm).dropLast(1), 15f, color = pal.pd, weight = 700, feat = "tnum") }
            }
            val pi = if (on) { var b = -1; var best = -1L; rows.forEachIndexed { i, r -> if (r.t >= 0 && r.t <= tm && r.t >= best) { best = r.t; b = i } }; b } else -1
            val ls = rememberLazyListState()
            LaunchedEffect(sel) { if (sel in rows.indices) try { ls.animateScrollToItem(maxOf(0, sel - 2)) } catch (e: Throwable) { } }
            val maxH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.34f).dp
            val bx = RoundedCornerShape(18.dp)
            // .lyl{max-height:34vh;border:2px;border-radius:18px;padding:6px;background:var(--bg)} ; .dk .lyl{background:hsla(h,18%,28%,.35)}
            Box(f.m(0f, 0f).fillMaxWidth().heightIn(max = maxH).clip(bx).background(if (pal.dk) hsl(pal.h, 18f, 28f, .35f) else pal.bg).border(2.dp, pal.bd, bx).padding(2.dp)) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxH - 4.dp), state = ls, contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp)) {
                    itemsIndexed(rows) { i, r ->
                        val gap = r.s.isEmpty() && r.t < 0
                        if (gap) Spacer(Modifier.height(8.dp)) else Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (i == sel) pal.ch else Color.Transparent)
                                .then(if (i == sel) Modifier.border(2.dp, pal.p, RoundedCornerShape(12.dp)) else Modifier)
                                .plainClick { sel = i; if (r.t >= 0 && Player.cur == t.id) Player.seekMs(maxOf(0, r.t - 1000)) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top
                        ) {
                            T(if (r.t >= 0) Lyr.fmt(r.t) else "--:--.--", 12f, color = pal.pd, alpha = if (r.t >= 0) 1f else .5f, weight = if (r.t >= 0) 700 else 500, lh = 16.2f, feat = "tnum", modifier = Modifier.widthIn(min = 64.dp).alignByBaseline())
                            T(if (r.s.isNotEmpty()) r.s else "\u266a (jeda)", 14f, color = if (i == pi) pal.pd else pal.tx, weight = if (i == pi) 700 else 500, lh = 18.9f, modifier = Modifier.weight(1f).alignByBaseline())
                        }
                    }
                }
            }
            val n = rows.count { it.s.isNotEmpty() || it.t >= 0 }; val d = rows.count { it.t >= 0 }
            T("$d dari $n baris sudah diberi waktu", 12f, alpha = .7f, modifier = f.m(2f, 4f))
            val cur = rows.getOrNull(sel)
            fun nud(dm: Long) {
                val c = cur ?: return
                if (c.t < 0) { Ov.toast("Baris ini belum punya waktu"); return }
                c.t = maxOf(0L, c.t + dm)
                if (Player.cur == t.id) Player.seekMs(maxOf(0L, c.t - 400))
            }
            // .lyn{display:flex;gap:6px;justify-content:center;flex-wrap:wrap;margin-top:10px}
            FlowRow(f.m(10f, 0f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NudBtn("\u22120.5") { nud(-500) }
                NudBtn("\u22120.1") { nud(-100) }
                Box(Modifier.height(34.dp).widthIn(min = 86.dp), contentAlignment = Alignment.Center) { T(if (cur != null && cur.t >= 0) Lyr.fmt(cur.t) else "--:--.--", 14f, color = pal.pd, weight = 700, feat = "tnum") }
                NudBtn("+0.1") { nud(100) }
                NudBtn("+0.5") { nud(500) }
                NudBtn("") { cur?.let { if (it.t >= 0) it.t = -1 } }
            }
            FlexGrow(listOf(1f, 2.3f), f.m(12f, 0f)) {
                Btn("\u21b6 Ulangi", ghost = true, k = BtnK.Lyc) {
                    var i = if (cur != null && cur.t >= 0) sel else sel - 1
                    while (i >= 0 && rows[i].t < 0 && rows[i].s.isEmpty()) i--
                    if (i >= 0) { val old = rows[i].t; rows[i].t = -1; sel = i; if (old >= 0 && Player.cur == t.id) Player.seekMs(maxOf(0L, old - 1500)) }
                }
                Btn("TANDAI BARIS", k = BtnK.Lyc, fw = 800, ls = .6f) {
                    if (Player.cur != t.id || !Player.playing) { Ov.toast("Putar lagunya dulu \u25b6"); return@Btn }
                    val c = rows.getOrNull(sel) ?: return@Btn
                    if (c.s.isEmpty() && c.t < 0) return@Btn
                    c.t = maxOf(0L, Player.e.currentPosition - LAT)
                    var nx = sel + 1
                    while (nx < rows.size && rows[nx].t < 0 && rows[nx].s.isEmpty()) nx++
                    if (nx >= rows.size) Ov.toast("Semua baris sudah ditandai \u2713 Tekan Simpan") else sel = nx
                }
            }
            val nB1 = "Putar lagunya, lalu ketuk "
            val nB2 = "TANDAI"
            val nB3 = " tepat saat baris yang disorot mulai dinyanyikan (otomatis dikurangi 0,1 dtk untuk waktu reaksi). Ketuk sebuah baris untuk memilih & melompat ke sana; \u00b10.1 untuk menggeser halus. Dynamic Island hanya menampilkan baris yang sudah diberi waktu."
            T(nB1 + nB2 + nB3, 12f, alpha = .65f, lh = 16.8f, rich = knRich(nB1 to false, nB2 to true, nB3 to false), modifier = f.m(8f, 8f))
            SheetRow(f.m(14f, 0f)) {
                Btn("\u25c2 Teks", ghost = true, k = BtnK.Sheet) { text = Lyr.ser(rows.map { LyLine(it.t, it.s) }); vw = "txt" }
                Btn("Simpan", k = BtnK.Sheet) { save() }
            }
        }
    }
}

@Composable
private fun NudBtn(label: String, onClick: () -> Unit) {
    val pal = LocalPal.current
    Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(pal.ch).tap(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        if (label.isEmpty()) Ic("trash", 13f, pal.pd) else T(label, 13f, color = pal.pd, weight = 700)
    }
}
