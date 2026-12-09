package com.dreaming.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Leaderboard: lagu populer per negara (iTunes RSS, cadangan Deezer). */
object Lb {
    val LBC: List<Pair<String, String>> = listOf(
        "gl" to "Global (seluruh dunia)", "id" to "Indonesia", "jp" to "Jepang", "kr" to "Korea Selatan", "us" to "Amerika Serikat", "gb" to "Inggris", "my" to "Malaysia", "sg" to "Singapura", "ph" to "Filipina", "th" to "Thailand", "vn" to "Vietnam", "in" to "India", "cn" to "Tiongkok", "hk" to "Hong Kong", "tw" to "Taiwan", "au" to "Australia", "nz" to "Selandia Baru", "ca" to "Kanada", "mx" to "Meksiko", "br" to "Brasil", "ar" to "Argentina", "cl" to "Cile", "co" to "Kolombia", "pe" to "Peru", "ec" to "Ekuador", "uy" to "Uruguay", "py" to "Paraguay", "bo" to "Bolivia", "ve" to "Venezuela", "cr" to "Kosta Rika", "pa" to "Panama", "gt" to "Guatemala", "do" to "Republik Dominika", "sv" to "El Salvador", "hn" to "Honduras", "ni" to "Nikaragua", "jm" to "Jamaika", "tt" to "Trinidad dan Tobago", "de" to "Jerman", "fr" to "Prancis", "it" to "Italia", "es" to "Spanyol", "pt" to "Portugal", "nl" to "Belanda", "be" to "Belgia", "ch" to "Swiss", "at" to "Austria", "se" to "Swedia", "no" to "Norwegia", "dk" to "Denmark", "fi" to "Finlandia", "ie" to "Irlandia", "is" to "Islandia", "lu" to "Luksemburg", "mt" to "Malta", "cy" to "Siprus", "pl" to "Polandia", "cz" to "Ceko", "sk" to "Slovakia", "hu" to "Hungaria", "ro" to "Rumania", "bg" to "Bulgaria", "gr" to "Yunani", "hr" to "Kroasia", "rs" to "Serbia", "si" to "Slovenia", "lt" to "Lituania", "lv" to "Latvia", "ee" to "Estonia", "al" to "Albania", "mk" to "Makedonia Utara", "md" to "Moldova", "by" to "Belarus", "ua" to "Ukraina", "ru" to "Rusia", "tr" to "Turki", "am" to "Armenia", "az" to "Azerbaijan", "kz" to "Kazakhstan", "uz" to "Uzbekistan", "il" to "Israel", "sa" to "Arab Saudi", "ae" to "Uni Emirat Arab", "qa" to "Qatar", "kw" to "Kuwait", "bh" to "Bahrain", "om" to "Oman", "jo" to "Yordania", "lb" to "Lebanon", "eg" to "Mesir", "dz" to "Aljazair", "tn" to "Tunisia", "ma" to "Maroko", "za" to "Afrika Selatan", "ng" to "Nigeria", "ke" to "Kenya", "gh" to "Ghana", "tz" to "Tanzania", "ug" to "Uganda", "zm" to "Zambia", "zw" to "Zimbabwe", "sn" to "Senegal", "ci" to "Pantai Gading", "cm" to "Kamerun", "ao" to "Angola", "mz" to "Mozambik", "bw" to "Botswana", "na" to "Namibia", "mu" to "Mauritius", "pk" to "Pakistan", "lk" to "Sri Lanka", "np" to "Nepal", "kh" to "Kamboja", "la" to "Laos", "mm" to "Myanmar", "bn" to "Brunei", "mo" to "Makau", "mn" to "Mongolia", "mv" to "Maladewa", "fj" to "Fiji"
    )

    class LbR {
        var items by mutableStateOf<List<OItem>>(emptyList())
        var via by mutableStateOf("")
        var ts by mutableLongStateOf(0L)
        var busy by mutableStateOf(false)
        var err by mutableStateOf("")
        var job: Job? = null
    }

    var cc by mutableStateOf("id")
    var on by mutableStateOf(false)
    var show by mutableIntStateOf(50)
    private val st = HashMap<String, LbR>()
    private const val TTL = 20 * 60 * 1000L
    private const val DZ_GLOBAL = "3155776842"
    private val DZ = mapOf("us" to "1313621735")

    fun init() {
        try { cc = JSONObject(Dm.str("lb_set", "{}")).optString("cc", "id") } catch (e: Throwable) { }
        if (LBC.none { it.first == cc }) cc = "id"
    }
    private fun save() { Dm.putStr("lb_set", JSONObject().put("cc", cc).toString()) }

    fun name(c: String): String = LBC.firstOrNull { it.first == c }?.second ?: c.uppercase()
    fun flag(c: String): String = if (c == "gl") "🌍" else c.uppercase().map { String(Character.toChars(127397 + it.code)) }.joinToString("")
    fun home(c: String): String = flag(c) + " " + (if (c == "gl") "Dunia" else c.uppercase())
    fun whenStr(ts: Long): String { if (ts == 0L) return ""; val c = java.util.Calendar.getInstance(); c.timeInMillis = ts; return String.format(Locale.US, "%02d.%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)) }

    private fun cache(): JSONObject = try { JSONObject(Dm.str("lb_cache", "{}")) } catch (e: Throwable) { JSONObject() }
    private fun cacheSet(c: String, r: LbR) {
        val o = cache()
        val a = JSONArray()
        for (x in r.items) a.put(JSONObject().put("key", x.key).put("src", x.src).put("xid", x.xid).put("pv", x.pv).put("t", x.t).put("a", x.a).put("al", x.al).put("img", x.img))
        o.put(c, JSONObject().put("ts", r.ts).put("via", r.via).put("items", a))
        val ks = o.keys().asSequence().toMutableList()
        if (ks.size > 8) { ks.sortBy { o.optJSONObject(it)?.optLong("ts") ?: 0L }; while (ks.size > 8) o.remove(ks.removeAt(0)) }
        Dm.putStr("lb_cache", o.toString())
    }

    fun r(c: String): LbR = st.getOrPut(c) {
        val R0 = LbR()
        val ca = cache().optJSONObject(c)
        val arr = ca?.optJSONArray("items")
        if (ca != null && arr != null && arr.length() > 0) {
            R0.items = arr.mapObj { x -> OItem("song", key = x.s("key"), src = x.s("src").ifEmpty { "it" }, xid = x.s("xid"), pv = x.s("pv"), t = x.s("t"), a = x.s("a"), al = x.s("al"), img = x.s("img")) }
            R0.via = ca.optString("via"); R0.ts = ca.optLong("ts")
        }
        R0
    }

    private fun lab(o: JSONObject?): String { val v = o?.opt("label"); return if (v == null || v == JSONObject.NULL) "" else v.toString() }

    private suspend fun fetchItunes(c: String): Pair<List<OItem>, String> {
        val j = Net.obj("https://itunes.apple.com/$c/rss/topsongs/limit=100/json", 9000)
        val e = j.o("feed")?.opt("entry")
        val arr: List<JSONObject> = when (e) { is JSONArray -> e.mapObj { it }; is JSONObject -> listOf(e); else -> emptyList() }
        val out = ArrayList<OItem>()
        for (x in arr) {
            val id = x.o("id")?.o("attributes")?.s("im:id") ?: ""
            if (id.isEmpty()) continue
            var t = lab(x.o("im:name"))
            if (t.isEmpty()) t = lab(x.o("title")).replace(Regex("\\s+-\\s+[^-]*$"), "")
            if (t.isEmpty()) continue
            val imgs = x.a("im:image")
            val im = if (imgs != null && imgs.length() > 0) lab(imgs.optJSONObject(imgs.length() - 1)) else ""
            val lk = x.opt("link")
            val links: List<JSONObject> = when (lk) { is JSONArray -> lk.mapObj { it }; is JSONObject -> listOf(lk); else -> emptyList() }
            var pv = ""
            for (l in links) { val at = l.o("attributes"); if (at != null && at.s("href").isNotEmpty() && (at.s("im:assetType") == "preview" || at.s("type").contains("audio"))) { pv = at.s("href"); break } }
            val col = x.o("im:collection")?.o("im:name")?.let { lab(it) } ?: ""
            out.add(OItem("song", key = "it:$id", src = "it", xid = id, pv = pv, t = t, a = lab(x.o("im:artist")).ifEmpty { "Unknown" }, al = col, img = im.replace(Regex("/\\d+x\\d+(bb)?\\."), "/300x300bb.")))
        }
        if (out.isEmpty()) throw NetErr("Chart kosong")
        return Pair(out, "iTunes")
    }

    private suspend fun dzFind(c: String): String {
        val m = try { JSONObject(Dm.str("lb_dz", "{}")) } catch (e: Throwable) { JSONObject() }
        if (m.optString(c).isNotEmpty()) return m.optString(c)
        val en = try { Locale("", c.uppercase()).getDisplayCountry(Locale.ENGLISH).ifEmpty { name(c) } } catch (e: Throwable) { name(c) }
        val want = "top $en".lowercase()
        val j = Dz.get("/search/playlist?q=${enc("Top $en")}&limit=25", 8000)
        val d = (j.a("data") ?: JSONArray()).mapObj { it }.filter { it.s("id").isNotEmpty() && it.s("title").trim().lowercase() == want }
            .sortedWith(compareByDescending<JSONObject> { if (Regex("deezer", RegexOption.IGNORE_CASE).containsMatchIn(it.o("user")?.s("name") ?: "")) 1 else 0 }.thenByDescending { it.n("nb_tracks") })
        if (d.isEmpty()) return ""
        val id = d[0].s("id")
        m.put(c, id); Dm.putStr("lb_dz", m.toString())
        return id
    }

    private suspend fun fetchDeezer(c: String): Pair<List<OItem>, String> {
        val pid = if (c == "gl") DZ_GLOBAL else (DZ[c] ?: dzFind(c))
        if (pid.isEmpty()) throw NetErr("Playlist chart negara ini tidak ada di Deezer")
        val j = Dz.get("/playlist/${enc(pid)}/tracks?limit=100", 9000)
        val items = (j.a("data") ?: JSONArray()).mapObj { x -> if (Dz.ok(x)) Dz.song(x) else null }
        if (items.isEmpty()) throw NetErr("Chart Deezer kosong")
        return Pair(items, "Deezer")
    }

    private fun why(errs: List<Throwable>): String {
        val m = errs.joinToString(" ") { it.message ?: "" }
        return if (Regex("Waktu habis|Jaringan|tidak bisa dihubungi", RegexOption.IGNORE_CASE).containsMatchIn(m)) "Tidak bisa terhubung ke server chart. Periksa koneksi internet lalu coba lagi." else "Chart untuk negara ini belum tersedia. Coba pilih negara lain."
    }

    fun load(c: String, force: Boolean = false) {
        val R0 = r(c)
        if (R0.busy) return
        if (!force && R0.items.isNotEmpty() && System.currentTimeMillis() - R0.ts < TTL) return
        R0.busy = true; R0.err = ""
        R0.job = AppScope.launch {
            var res: Pair<List<OItem>, String>? = null
            val errs = ArrayList<Throwable>()
            try {
                if (c != "gl") { try { res = fetchItunes(c) } catch (e: CancellationException) { throw e } catch (e: Throwable) { errs.add(e) } }
                if (res == null) { try { res = fetchDeezer(c) } catch (e: CancellationException) { throw e } catch (e: Throwable) { errs.add(e) } }
            } finally { R0.busy = false }
            if (res != null) { R0.items = res.first.take(100); R0.via = res.second; R0.ts = System.currentTimeMillis(); R0.err = ""; cacheSet(c, R0) }
            else R0.err = why(errs)
        }
    }

    fun pickCc(c: String) {
        if (LBC.none { it.first == c }) return
        cc = c; save(); show = 50; load(c)
    }
}
