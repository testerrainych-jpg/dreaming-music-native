package com.dreaming.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** Nama asisten perintah di baris "Tanya …" pada halaman Cari. */
const val ASK_NAME = "Dreaming"

/** Saran perintah yang bergulir otomatis di halaman kosong. */
val ASK_SUGGEST_A = listOf("Lirik terlalu cepat", "Ke reff", "Timer tidur 30 menit", "Lagu apa ini?", "Suka lagu ini", "Lagu teratas bulan ini?")
val ASK_SUGGEST_B = listOf("Streak aku berapa?", "Lagu berikutnya", "Lirik terlalu lambat", "Acak lagu", "Cek pembaruan", "Laporkan bug")

fun openAsk() { Ask.show() }

class AskChip(val label: String, val act: () -> Unit)

/** Kartu lagu di dalam jawaban asisten (lagu perpustakaan [id] atau lagu dari statistik [stat]). */
class AskCard(val title: String, val artist: String, val dur: String, val id: Long = -1L, val stat: SongStat? = null)

class AskReply(
    val text: String,
    val card: AskCard? = null,
    val chips: List<AskChip> = emptyList(),
    val undo: (() -> Unit)? = null,
    val after: (() -> Unit)? = null
)

class AskMsg(val mine: Boolean, text: String = "") {
    var text by mutableStateOf(text)
    var typing by mutableStateOf(false)
    var card by mutableStateOf<AskCard?>(null)
    var chips by mutableStateOf<List<AskChip>>(emptyList())
    var undo by mutableStateOf<(() -> Unit)?>(null)
    var undone by mutableStateOf(false)
    /** animasi masuk sudah pernah diputar (supaya tidak diulang saat daftar bergulir) */
    var shown = false
}

/** Keadaan halaman asisten perintah "Tanya Dreaming". */
object Ask {
    var open by mutableStateOf(false)
    val msgs = mutableStateListOf<AskMsg>()
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var scrollTick by mutableIntStateOf(0)
    private var job: Job? = null

    fun show() { open = true }
    fun hide() { open = false }

    fun clear() {
        job?.cancel(); job = null
        busy = false
        msgs.clear()
        scrollTick++
    }

    /** Pesan asisten tanpa jeda mengetik (mis. penjelasan bantuan). */
    fun say(r: AskReply) {
        val a = AskMsg(false, r.text)
        a.card = r.card; a.chips = r.chips; a.undo = r.undo
        msgs.add(a)
        scrollTick++
    }

    fun send(raw: String) {
        val t = raw.trim()
        if (t.isEmpty() || busy) return
        input = ""
        msgs.add(AskMsg(true, t))
        val a = AskMsg(false, "")
        a.typing = true
        msgs.add(a)
        scrollTick++
        busy = true
        job = AppScope.launch {
            try {
                delay(380)
                val r = AskBrain.reply(t)
                if (BuildConfig.DEBUG_NAV) android.util.Log.i("DMTEST", "ask '" + t + "' -> '" + r.text.replace('\n', '|') + "' chips=" + r.chips.size + " undo=" + (r.undo != null) + " card=" + (r.card != null))
                a.typing = false
                a.text = r.text; a.card = r.card; a.chips = r.chips; a.undo = r.undo
                busy = false
                scrollTick++
                val f = r.after
                if (f != null) { delay(650); f() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Guard.err("ask", e)
                a.typing = false
                a.text = "Maaf, ada yang tidak beres saat memproses itu. Coba lagi ya."
                busy = false
            }
        }
    }
}

/** Mesin perintah lokal (tanpa internet); bila tidak paham dan kunci Gemini ada, pertanyaan diteruskan ke Gemini. */
object AskBrain {
    private class Q(raw: String) {
        val raw: String = raw.trim()
        val q: String = " " + raw.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N},.]+"), " ").replace(Regex("(?<![0-9])[,.]|[,.](?![0-9])"), " ").replace(Regex("\\s+"), " ").trim() + " "
        fun has(vararg w: String): Boolean = w.any { q.contains(it) }
        fun word(vararg w: String): Boolean = w.any { q.contains(" $it ") }
    }

    private fun chip(label: String): AskChip = AskChip(label) { Ask.send(label) }

    private fun dec(x: Double): String {
        val s = String.format(Locale.US, "%.1f", x)
        return (if (s.endsWith(".0")) s.dropLast(2) else s).replace('.', ',')
    }

    private fun clock(afterMin: Long): String {
        val c = Calendar.getInstance()
        c.add(Calendar.MINUTE, afterMin.toInt())
        return String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    private fun lenText(min: Int): String = if (min % 60 == 0) "${min / 60} jam" else if (min > 60) "${min / 60} jam ${min % 60} menit" else "$min menit"

    private val NUM_WORDS: List<Pair<String, Int>> = listOf(
        "empat puluh lima" to 45, "tiga puluh lima" to 35, "dua puluh lima" to 25, "lima belas" to 15, "sembilan puluh" to 90,
        "enam puluh" to 60, "lima puluh" to 50, "empat puluh" to 40, "tiga puluh" to 30, "dua puluh" to 20, "sepuluh" to 10,
        "sembilan" to 9, "delapan" to 8, "tujuh" to 7, "enam" to 6, "lima" to 5, "empat" to 4, "tiga" to 3, "dua" to 2, "satu" to 1
    )

    /** Lama dalam menit dari kalimat ("30 menit", "1 jam", "setengah jam", "lima belas menit"); null bila tidak ada. */
    private fun minutesOf(q: Q): Int? {
        if (q.has("setengah jam")) return 30
        val m = Regex("(\\d+(?:[.,]\\d+)?)\\s*(jam|menit|mnt|min|j)\\b").find(q.q)
        if (m != null) {
            val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val u = m.groupValues[2]
            return Math.round(if (u == "jam" || u == "j") v * 60.0 else v).toInt()
        }
        val d = Regex("\\b(\\d+)\\b").find(q.q)
        if (d != null) return d.groupValues[1].toIntOrNull()
        for ((w, n) in NUM_WORDS) {
            if (q.q.contains(" $w ")) return if (q.has(" jam ")) n * 60 else n
        }
        return null
    }

    private fun cur(): Track? = Lib.tr(Player.cur)

    private val NOTHING = AskReply("Belum ada lagu yang diputar. Putar satu lagu dulu, lalu coba lagi.")

    private fun cardOf(t: Track): AskCard {
        val ms = if (Player.cur == t.id && Player.dur > 0) Player.dur else (t.durS * 1000f).toLong()
        return AskCard(t.t.ifEmpty { "Tanpa judul" }, t.a.ifEmpty { "Artis tidak diketahui" }, if (ms > 0) fm(ms) else "", t.id)
    }

    suspend fun reply(raw: String): AskReply {
        val q = Q(raw)
        return sleepIntent(q) ?: lyricIntent(q) ?: chorusIntent(q) ?: likeIntent(q) ?: whatSong(q) ?: topSongs(q) ?: streakIntent(q)
            ?: guardIntent(q) ?: playIntent(q) ?: searchIntent(q) ?: miscIntent(q) ?: smart(q)
    }

    // ---------------- timer tidur ----------------
    private fun sleepIntent(q: Q): AskReply? {
        val isTimer = q.has("timer", "sleep") || (q.has("tidur") && q.has("menit", "jam", "matikan", "berhenti", "setelah", "batal"))
        if (!isTimer) return null
        val prevEnd = Player.sleepEnd
        val prevEot = Player.sleepEot
        val prevLeftMin = Math.ceil(Player.sleepLeftMs() / 60000.0).toInt()
        val restore: () -> Unit = {
            if (prevEot) Player.setSleepEot()
            else if (prevEnd > 0 && prevLeftMin > 0) Player.setSleep(prevLeftMin)
            else Player.clearSleep()
        }
        val active = Player.sleepEnd > 0 || Player.sleepEot
        if (q.has("batal", "matikan timer", "hapus", "hentikan timer", "nonaktif", "cancel")) {
            if (!active) return AskReply("Tidak ada timer tidur yang aktif.")
            Player.clearSleep()
            return AskReply("Timer tidur dibatalkan.", undo = restore)
        }
        if (q.has("akhir lagu", "lagu habis", "lagu selesai", "setelah lagu ini", "sesudah lagu ini", "habis lagu")) {
            Player.setSleepEot()
            return AskReply("Timer tidur diatur sampai akhir lagu ini. Musik berhenti saat lagu selesai.", undo = restore)
        }
        if (q.has("sisa", "berapa lama", "tinggal berapa", "status", "cek timer")) {
            if (Player.sleepEot) return AskReply("Timer tidur aktif sampai akhir lagu ini.")
            if (Player.sleepEnd > 0) {
                val left = Math.ceil(Player.sleepLeftMs() / 60000.0).toInt().coerceAtLeast(1)
                return AskReply("Sisa timer tidur sekitar ${lenText(left)}. Musik berhenti pukul ${clock(left.toLong())}.", undo = null)
            }
            return AskReply("Tidak ada timer tidur yang aktif.")
        }
        val min = minutesOf(q)
        if (min == null) {
            return AskReply(
                "Berapa lama timer tidurnya?",
                chips = listOf(chip("Timer tidur 15 menit"), chip("Timer tidur 30 menit"), chip("Timer tidur 45 menit"), chip("Timer tidur 1 jam"), chip("Timer tidur akhir lagu"))
            )
        }
        if (min < 1) return AskReply("Timer tidur minimal 1 menit.")
        if (min > 720) return AskReply("Timer tidur paling lama 12 jam. Coba durasi yang lebih singkat.")
        Player.setSleep(min)
        return AskReply("Timer tidur diatur ${lenText(min)}. Musik berhenti pukul ${clock(min.toLong())}.", undo = restore)
    }

    // ---------------- geseran waktu lirik ----------------
    private fun lyOffText(off: Long): String = when {
        off == 0L -> "Geseran sekarang: tidak ada."
        off < 0L -> "Geseran sekarang: ${dec(-off / 1000.0)} detik lebih lambat."
        else -> "Geseran sekarang: ${dec(off / 1000.0)} detik lebih cepat."
    }

    private fun lyricIntent(q: Q): AskReply? {
        if (!q.has("lirik")) return null
        val wantEditor = q.has("sinkron", "edit lirik", "ketuk lirik", "atur lirik")
        val dir: Int = when {   // +1 = lirik dimajukan (tampil lebih awal), -1 = dimundurkan (tampil lebih lambat), 0 = kembalikan
            q.has("kembalikan", "reset", "normal", "default", "hapus geseran", "tanpa geseran") -> 0
            q.has("lebih cepat", "dimajukan", "majukan", "maju", "telat", "terlambat", "terlalu lambat", "kelambatan", "ketinggalan", "ketinggalan", "lambat") && !q.has("lebih lambat", "terlalu cepat") -> 1
            q.has("lebih lambat", "terlalu cepat", "kecepatan", "kecepetan", "keduluan", "duluan", "dimundurkan", "mundurkan", "mundur", "cepat") -> -1
            else -> 2
        }
        val t = cur() ?: return NOTHING
        if (wantEditor && dir == 2) {
            if (Lyr.get(t).isEmpty()) return noLyrics(t)
            return AskReply("Membuka editor lirik untuk ${t.t.ifEmpty { "lagu ini" }}.", after = { lyricsEditor(t, "time") })
        }
        if (dir == 2) {
            return AskReply(
                "Mau lirik dimajukan atau dimundurkan? ${lyOffText(Lyr.off(t))}",
                chips = listOf(chip("Lirik lebih cepat"), chip("Lirik lebih lambat"), chip("Kembalikan geseran lirik"))
            )
        }
        if (Lyr.get(t).isEmpty()) return noLyrics(t)
        val old = Lyr.off(t)
        val step: Long = run {
            val m = Regex("(\\d+(?:[.,]\\d+)?)\\s*(detik|dtk|s|ms|milidetik)\\b").find(q.q)
            if (m == null) 500L else {
                val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.5
                val ms = if (m.groupValues[2] == "ms" || m.groupValues[2] == "milidetik") v else v * 1000.0
                Math.round(ms).coerceIn(50L, 10000L)
            }
        }
        val nw = when (dir) { 0 -> 0L; 1 -> old + step; else -> old - step }.coerceIn(-10000L, 10000L)
        Lyr.setOff(t, nw)
        val undo: () -> Unit = { Lyr.setOff(t, old) }
        val chips = listOf(chip("Lirik lebih cepat"), chip("Lirik lebih lambat"), chip("Kembalikan geseran lirik"), AskChip("Sinkronkan lirik") { lyricsEditor(t, "time") })
        val head = when (dir) {
            0 -> "Geseran lirik dikembalikan seperti semula."
            1 -> "Lirik dimajukan ${dec(step / 1000.0)} detik."
            else -> "Lirik dimundurkan ${dec(step / 1000.0)} detik."
        }
        return AskReply("$head Disimpan untuk lagu ini saja. ${lyOffText(nw)}", card = cardOf(t), chips = if (dir == 0) chips.filter { it.label != "Kembalikan geseran lirik" } else chips, undo = undo)
    }

    private fun noLyrics(t: Track): AskReply = AskReply(
        "${t.t.ifEmpty { "Lagu ini" }} belum punya lirik, jadi belum ada yang bisa digeser. Cari liriknya dulu lewat sumber lirik.",
        chips = listOf(AskChip("Cari lirik") { lyricsSourceSheet() })
    )

    // ---------------- ke reff ----------------
    /** Waktu awal blok baris yang berulang (reff) pada lirik bersinkron, urut naik. */
    private fun chorusStarts(lines: List<LyLine>): List<Long> {
        val sy = lines.filter { it.t >= 0 }.sortedBy { it.t }
        if (sy.size < 4) return emptyList()
        fun norm(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), "")
        val keys = sy.map { norm(it.s) }
        val cnt = HashMap<String, Int>()
        for (k in keys) if (k.length >= 6) cnt[k] = (cnt[k] ?: 0) + 1
        val rep = keys.map { it.length >= 6 && (cnt[it] ?: 0) >= 2 }
        fun blocks(minLen: Int): List<Long> {
            val out = ArrayList<Long>()
            var i = 0
            while (i < sy.size) {
                if (!rep[i]) { i++; continue }
                var j = i
                while (j + 1 < sy.size && rep[j + 1]) j++
                if (j - i + 1 >= minLen) out.add(sy[i].t)
                i = j + 1
            }
            return out
        }
        val b2 = blocks(2)
        return if (b2.isNotEmpty()) b2 else blocks(1)
    }

    private fun chorusIntent(q: Q): AskReply? {
        if (!q.has("reff", "refrain", "chorus", " ref ", "reffnya", "refnya")) return null
        val t = cur() ?: return NOTHING
        val lines = Lyr.get(t)
        if (Lyr.kind(t) != "sync") {
            return AskReply(
                "${t.t.ifEmpty { "Lagu ini" }} belum punya lirik bersinkron waktu, jadi aku belum bisa menemukan bagian reff. Cari lirik bersinkron dulu ya.",
                chips = listOf(AskChip("Cari lirik") { lyricsSourceSheet() })
            )
        }
        val starts = chorusStarts(lines)
        if (starts.isEmpty()) return AskReply("Aku tidak menemukan bagian yang berulang di lirik lagu ini, jadi reff-nya belum bisa dikenali.")
        val off = Lyr.off(t)
        val now = Player.pos
        val here = now + off
        if (q.has("pertama")) return jump(t, starts.first(), off, now)
        val next = starts.firstOrNull { it > here + 2000L }
            ?: return AskReply(
                "Sudah tidak ada reff lagi setelah posisi ini. Mau kembali ke reff pertama?",
                chips = listOf(AskChip("Ke reff pertama") { Ask.send("Ke reff pertama") })
            )
        return jump(t, next, off, now)
    }

    private fun jump(t: Track, lineMs: Long, off: Long, from: Long): AskReply {
        var ms = (lineMs - off).coerceAtLeast(0L)
        if (Player.dur > 3000L) ms = ms.coerceAtMost(Player.dur - 2000L)
        Player.seekMs(ms)
        return AskReply("Melompat ke reff di ${fm(ms)}.", card = cardOf(t), undo = { Player.seekMs(from) })
    }

    // ---------------- suka / batal suka ----------------
    private fun likeIntent(q: Q): AskReply? {
        val un = q.has("batal suka", "batalkan suka", "hapus dari favorit", "hapus dari lagu yang disukai", "hapus dari disukai", "tidak suka lagu ini", "gak suka lagu ini", "nggak suka lagu ini", "unlike", "hilangkan dari favorit", "buang dari favorit", "bukan favorit")
        val li = !un && (q.has("suka lagu ini", "sukai", "favoritkan", "tambah ke favorit", "tambahkan ke favorit", "tambah ke lagu yang disukai", "tambahkan ke lagu yang disukai", "simpan lagu ini", "like lagu ini", "love lagu ini") || q.word("like", "love") || q.q.trim() == "suka")
        if (!un && !li) return null
        val t = cur() ?: return NOTHING
        val name = t.t.ifEmpty { "Lagu ini" }
        if (un) {
            if (!t.f) return AskReply("$name memang belum ada di lagu yang disukai.", card = cardOf(t))
            toggleFav(t)
            return AskReply("$name dihapus dari lagu yang disukai.", card = cardOf(t), undo = { if (!t.f) toggleFav(t) })
        }
        if (t.f) return AskReply("$name sudah ada di lagu yang disukai.", card = cardOf(t))
        toggleFav(t)
        return AskReply("$name ditambahkan ke lagu yang disukai.", card = cardOf(t), undo = { if (t.f) toggleFav(t) })
    }

    // ---------------- lagu apa ini ----------------
    private fun whatSong(q: Q): AskReply? {
        if (q.has("cocok", "rekomendasi", "enak", "bagus", "untuk", "buat ")) return null
        if (!q.has("lagu apa", "judul lagu", "judul apa", "ini lagu apa", "siapa penyanyi", "siapa yang nyanyi", "siapa yang menyanyi", "siapa artis", "sedang diputar", "lagi diputar", "lagi main", "sedang main", "lagu yang diputar", "lagu ini apa")) return null
        val t = cur() ?: return NOTHING
        val ar = t.a.ifEmpty { "artis yang tidak diketahui" }
        val al = if (t.al.isNotEmpty() && t.al != "Dreaming Music") " dari album ${t.al}" else ""
        return AskReply("Ini ${t.t.ifEmpty { "lagu tanpa judul" }} dari $ar$al.", card = cardOf(t), chips = if (t.f) emptyList() else listOf(chip("Suka lagu ini")))
    }

    // ---------------- lagu teratas bulan ini ----------------
    private val MONTHS = arrayOf("Januari", "Februari", "Maret", "April", "Mei", "Juni", "Juli", "Agustus", "September", "Oktober", "November", "Desember")

    private fun topSongs(q: Q): AskReply? {
        if (!q.has("lagu teratas", "lagu terbanyak", "paling sering", "paling banyak diputar", "top lagu", "lagu favorit aku", "lagu paling", "teratas bulan")) return null
        val now = Calendar.getInstance()
        val y = now.get(Calendar.YEAR); val m = now.get(Calendar.MONTH)
        fun inMonth(ms: Long): Boolean {
            if (ms <= 0L) return false
            val c = Calendar.getInstance(); c.timeInMillis = ms
            return c.get(Calendar.YEAR) == y && c.get(Calendar.MONTH) == m
        }
        val list = Stats.songs.values.filter { it.n > 0 && inMonth(it.last) }
            .sortedWith(compareByDescending<SongStat> { it.n }.thenByDescending { it.s }.thenByDescending { it.last }).take(5)
        val mn = MONTHS[m]
        if (list.isEmpty()) return AskReply("Belum ada lagu yang tercatat bulan $mn. Dengarkan beberapa lagu dulu, nanti aku rangkum di sini.")
        val sb = StringBuilder("Lagu yang paling sering kamu putar bulan $mn:")
        for ((i, s) in list.withIndex()) sb.append("\n").append(i + 1).append(". ").append(s.t.ifEmpty { "Tanpa judul" }).append(" \u2014 ").append(s.a.ifEmpty { "Artis tidak diketahui" }).append(" (").append(s.n).append("\u00d7)")
        sb.append("\nDihitung dari lagu yang terakhir kamu dengar bulan ini.")
        val top = list[0]
        val loc = statLocal(top)
        val card = AskCard(top.t.ifEmpty { "Tanpa judul" }, top.a.ifEmpty { "Artis tidak diketahui" }, if (top.dur > 0) fm(top.dur * 1000L) else "", loc?.id ?: -1L, if (loc == null) top else null)
        val chips = listOf(AskChip(if (loc != null) "Putar ${top.t}".take(40) else "Cari ${top.t}".take(40)) {
            if (loc != null) { Player.fromNext = "Asisten"; Player.play(loc.id, Lib.all()) }
            else { Ask.hide(); openSearch((top.t + " " + top.a).trim()) }
        })
        return AskReply(sb.toString(), card = card, chips = chips)
    }

    // ---------------- streak ----------------
    private fun streakIntent(q: Q): AskReply? {
        if (!q.has("streak", "beruntun", "api aku", "api ku")) return null
        val i = Stats.info()
        val n = Mh.shown(i)
        val head = if (n <= 0) "Kamu belum punya streak." else "Streak kamu $n hari."
        return AskReply("$head ${Mh.status(i)}", chips = listOf(AskChip("Buka Streak") { Ask.hide(); Mh.open("streak") }))
    }

    // ---------------- Penjaga: pembaruan & bug ----------------
    private fun guardIntent(q: Q): AskReply? {
        if (q.has("pembaruan", "update", "versi terbaru", "versi baru")) {
            return AskReply(
                "Aku periksa pembaruan aplikasi sekarang, lalu membuka Penjaga supaya hasilnya kelihatan.",
                chips = listOf(AskChip("Buka Penjaga") { guardSheet() }),
                after = {
                    AppScope.launch { try { Guard.checkUpdate(true) } catch (e: CancellationException) { throw e } catch (e: Throwable) { } }
                    guardSheet()
                }
            )
        }
        if (q.has("bug", "crash", "error", "force close", "rusak", "macet", "ngelag", "nge lag", "lemot", "masalah", "tidak berfungsi", "gak jalan", "ga jalan", "nggak jalan", "aplikasi berhenti", "keluar sendiri", "periksa aplikasi", "cek aplikasi", "kesehatan")) {
            return AskReply(
                "Maaf kalau ada yang mengganggu. Aku bisa memeriksa kesehatan aplikasi sekarang, atau kamu kirim laporan bug supaya penyebabnya dicatat.",
                chips = listOf(AskChip("Periksa sekarang") { guardSheet() }, AskChip("Laporkan bug") { guardReportSheet() })
            )
        }
        return null
    }

    // ---------------- kontrol pemutaran ----------------
    private fun playIntent(q: Q): AskReply? {
        val move = Regex("(maju|mundur|skip|lompat|geser)\\s*(\\d+)\\s*(detik|dtk|menit|s)\\b").find(q.q)
        if (move != null && !q.has("lirik")) {
            val t = cur() ?: return NOTHING
            val n = move.groupValues[2].toLongOrNull() ?: return null
            val ms = n * (if (move.groupValues[3] == "menit") 60000L else 1000L)
            val from = Player.pos
            val fwd = move.groupValues[1] != "mundur"
            var to = if (fwd) from + ms else from - ms
            to = to.coerceAtLeast(0L)
            if (Player.dur > 3000L) to = to.coerceAtMost(Player.dur - 1500L)
            Player.seekMs(to)
            return AskReply((if (fwd) "Maju " else "Mundur ") + "${move.groupValues[2]} ${if (move.groupValues[3] == "menit") "menit" else "detik"}. Sekarang di ${fm(to)}.", card = cardOf(t), undo = { Player.seekMs(from) })
        }
        if (q.has("lagu berikutnya", "lagu selanjutnya", "lagu next", "lewati", "ganti lagu", "skip lagu") || q.word("next", "skip", "berikutnya", "selanjutnya")) {
            if (cur() == null) return NOTHING
            Player.nx()
            val n = cur()
            return AskReply(if (n != null) "Memutar lagu berikutnya: ${n.t.ifEmpty { "Tanpa judul" }}." else "Memutar lagu berikutnya.", card = n?.let { cardOf(it) })
        }
        if (q.has("lagu sebelumnya", "lagu sebelum", "kembali ke lagu", "ulangi lagu dari awal", "dari awal") || q.word("previous", "sebelumnya", "prev")) {
            if (cur() == null) return NOTHING
            Player.pv()
            val n = cur()
            return AskReply(if (n != null) "Kembali ke ${n.t.ifEmpty { "lagu sebelumnya" }}." else "Kembali ke lagu sebelumnya.", card = n?.let { cardOf(it) })
        }
        if (q.has("jeda", "pause", "hentikan lagu", "stop lagu", "berhenti putar", "diam kan", "diamkan") || q.word("pause", "stop", "jeda")) {
            if (cur() == null) return NOTHING
            if (!Player.playing) return AskReply("Musik sudah dijeda.")
            Player.pause()
            return AskReply("Musik dijeda.", undo = { Player.resume() })
        }
        if (q.has("lanjutkan musik", "lanjutkan lagu", "putar lagi", "mainkan lagi", "lanjut putar", "resume") || q.q.trim() == "putar" || q.q.trim() == "lanjut" || q.q.trim() == "lanjutkan") {
            if (cur() == null) return NOTHING
            if (Player.playing) return AskReply("Musik sedang diputar.")
            Player.resume()
            return AskReply("Melanjutkan musik.", undo = { Player.pause() })
        }
        if (q.has("acak", "shuffle")) {
            val on = !q.has("matikan", "nonaktif", "jangan", "batal", "tanpa")
            val now = Player.mode == 1
            if (on != now) Player.toggleShuffle()
            return AskReply(if (on) "Acak lagu dinyalakan." else "Acak lagu dimatikan.", undo = { if ((Player.mode == 1) != now) Player.toggleShuffle() })
        }
        return null
    }

    // ---------------- cari / putar lagu ----------------
    private val SEARCH_RE = Regex("^\\s*(?:tolong\\s+|coba\\s+)?(?:putarkan|putar|mainkan|setelkan|setel|carikan|cari|dengarkan|play|search)\\s+(?:lagu\\s+|musik\\s+|lagunya\\s+)?(.+?)\\s*(?:dong|ya|deh|please|plis)?\\s*$", RegexOption.IGNORE_CASE)

    private fun searchIntent(q: Q): AskReply? {
        val m = SEARCH_RE.find(q.raw) ?: return null
        val term = m.groupValues[1].trim().trim('"', '\u201c', '\u201d').trim()
        if (term.length < 2 || term.lowercase(Locale.ROOT) in setOf("lagu", "musik", "lagunya", "ini", "itu")) return null
        return AskReply(
            "Membuka pencarian untuk \u201c$term\u201d.",
            after = { Ask.hide(); openSearch(term) }
        )
    }

    // ---------------- lain-lain ----------------
    private fun helpReply(): AskReply = AskReply(
        "Beberapa hal yang bisa kulakukan:\n" +
            "\u2022 Suka atau batal suka lagu yang diputar\n" +
            "\u2022 Timer tidur (\u201ctimer tidur 30 menit\u201d)\n" +
            "\u2022 Geser waktu lirik (\u201clirik terlalu cepat\u201d)\n" +
            "\u2022 Lompat ke reff\n" +
            "\u2022 Lagu berikutnya, sebelumnya, jeda, acak\n" +
            "\u2022 Cari dan putar lagu (\u201cputar Hindia\u201d)\n" +
            "\u2022 Cek streak dan lagu teratas bulan ini\n" +
            "\u2022 Cek pembaruan dan laporkan bug",
        chips = listOf(chip("Lagu apa ini?"), chip("Ke reff"), chip("Timer tidur 30 menit"), chip("Streak aku berapa?"))
    )

    fun help(): AskReply = helpReply()

    private fun miscIntent(q: Q): AskReply? {
        if (q.has("bantuan", "bisa apa", "fitur apa", "kamu bisa", "apa saja yang bisa", "cara pakai", "tolong aku") || q.q.trim() == "help") return helpReply()
        if (q.has("pengaturan", "setelan", "settings", "atur tema", "ganti tema", "mode gelap", "mode kaca")) {
            return AskReply("Pengaturan ada di menu di kanan atas halaman utama. Aku bisa membukakannya.", chips = listOf(AskChip("Buka pengaturan") { openSettings() }))
        }
        if (q.has("terima kasih", "makasih", "thanks", "thank you", "tengkyu")) return AskReply("Sama-sama! Kabari aku kalau butuh yang lain.")
        if (q.word("halo", "hai", "hi", "hello", "hey", "pagi", "siang", "sore", "malam")) return AskReply("${Mh.greeting()}! Ada yang bisa aku bantu? Coba suruh aku memutar, mencari, atau mengatur sesuatu.", chips = listOf(chip("Lagu apa ini?"), chip("Timer tidur 30 menit")))
        return null
    }

    // ---------------- Gemini (opsional) ----------------
    private suspend fun smart(q: Q): AskReply {
        if (Dm.sess.isNotEmpty() && Ai.key.isEmpty()) { try { Ai.load() } catch (e: Throwable) { } }
        val key = Ai.key
        val unknown = AskReply(
            "Aku belum paham yang itu. Coba perintah seperti \u201cLirik terlalu cepat\u201d, \u201cTimer tidur 30 menit\u201d, atau \u201cPutar Hindia\u201d. Isi API key Gemini di chat AI supaya aku bisa menjawab pertanyaan bebas juga.",
            chips = listOf(chip("Lagu apa ini?"), chip("Ke reff"), chip("Bantuan"))
        )
        if (key.isEmpty()) return unknown
        val t = cur()
        val ctx = if (t != null) "Lagu yang sedang ${if (Player.playing) "diputar" else "dijeda"}: ${t.t} oleh ${t.a}." else "Tidak ada lagu yang sedang diputar."
        val sys = "Kamu adalah $ASK_NAME, asisten di dalam aplikasi musik Android \"Dreaming Music\". Jawab dalam bahasa Indonesia yang ramah, jelas, dan singkat (maksimal 3 kalimat). " +
            "Kamu hanya bisa melakukan hal yang ada di aplikasi: suka lagu, timer tidur, geser lirik, lompat ke reff, kontrol pemutaran, mencari lagu, cek streak, cek pembaruan. " +
            "Jangan berpura-pura sudah melakukan sesuatu yang tidak kamu lakukan. Bila diminta aksi di luar itu, jelaskan dengan jujur bahwa belum bisa. $ctx"
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q.raw.take(1500))))))
        return try {
            val a = Ai.req(body, key, Ai.model).trim()
            if (a.isEmpty()) unknown else AskReply(a)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AskReply("Aku belum paham yang itu, dan Gemini sedang tidak bisa dihubungi (${e.message ?: "kesalahan jaringan"}). Coba perintah seperti \u201cTimer tidur 30 menit\u201d.", chips = listOf(chip("Bantuan")))
        }
    }
}
