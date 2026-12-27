package com.dreaming.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class NetErr(msg: String, val status: Int = 0, val flag: Boolean = false) : Exception(msg)

/** Scope umum untuk pekerjaan jaringan/online yang hasilnya mengubah state UI. */
val AppScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> Guard.err("AppScope", e) })

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

object Net {
    private val pool = Executors.newCachedThreadPool()
    /** Wikimedia (dan sebagian API terbuka) mewajibkan UA yang menyebut aplikasinya; UA mirip peramban dari IP pusat data kena 429. */
    const val APP_UA = "DreamingMusic/1.0 (https://github.com/testerrainych-jpg/dreaming-music-native)"
    const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private fun raw(url: String, method: String, headers: Map<String, String>, body: String?, ms: Int): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = ms; c.readTimeout = ms
            c.requestMethod = method
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "*/*")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                try { c.errorStream?.close() } catch (e: Throwable) { }
                throw NetErr("HTTP $code", code)
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            try { c.disconnect() } catch (e: Throwable) { }
        }
    }

    suspend fun text(url: String, ms: Int = 9000, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null): String =
        try {
            withTimeout(ms.toLong() + 1500) {
                suspendCancellableCoroutine { cont ->
                    val fut = pool.submit {
                        try { cont.resume(raw(url, method, headers, body, ms)) }
                        catch (e: NetErr) { if (cont.isActive) cont.resumeWithException(e) }
                        catch (e: IOException) { if (cont.isActive) cont.resumeWithException(NetErr(if (e is java.net.SocketTimeoutException) "Waktu habis" else "Jaringan gagal")) }
                        catch (e: Throwable) { if (cont.isActive) cont.resumeWithException(NetErr("Jaringan gagal")) }
                    }
                    cont.invokeOnCancellation { try { fut.cancel(true) } catch (e: Throwable) { } }
                }
            }
        } catch (e: TimeoutCancellationException) { throw NetErr("Waktu habis") }

    suspend fun json(url: String, ms: Int = 9000, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null): Any {
        val t = text(url, ms, method, headers, body)
        try { return JSONTokener(t).nextValue() ?: throw NetErr("Respons bukan JSON") } catch (e: NetErr) { throw e } catch (e: Throwable) { throw NetErr("Respons bukan JSON") }
    }

    suspend fun obj(url: String, ms: Int = 9000, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null): JSONObject =
        json(url, ms, method, headers, body) as? JSONObject ?: throw NetErr("Format tidak dikenal")

    suspend fun arr(url: String, ms: Int = 9000): JSONArray = json(url, ms) as? JSONArray ?: throw NetErr("Format tidak dikenal")

    /** Jalankan semua sekaligus; yang pertama berhasil dipakai, sisanya dibatalkan. Bila semua gagal → error pertama. */
    suspend fun <T> any(ps: List<suspend () -> T>): T = coroutineScope {
        if (ps.isEmpty()) throw NetErr("Tidak ada sumber")
        val ch = Channel<Result<T>>(ps.size)
        val jobs = ps.map { f ->
            launch(Dispatchers.Default) {
                val r = try { Result.success(f()) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) }
                ch.trySend(r)
            }
        }
        var first: Throwable? = null
        var n = ps.size
        var out: Result<T>? = null
        while (n > 0) {
            val r = ch.receive(); n--
            if (r.isSuccess) { out = r; break }
            if (first == null) first = r.exceptionOrNull()
        }
        jobs.forEach { it.cancel() }
        if (out != null) out.getOrThrow() else throw (first ?: NetErr("Gagal"))
    }
}

fun JSONObject.s(k: String): String { val v = opt(k); return if (v == null || v == JSONObject.NULL) "" else v.toString() }
fun JSONObject.n(k: String): Double { val v = opt(k); return when (v) { is Number -> v.toDouble(); is String -> v.toDoubleOrNull() ?: 0.0; else -> 0.0 } }
fun JSONObject.o(k: String): JSONObject? = optJSONObject(k)
fun JSONObject.a(k: String): JSONArray? = optJSONArray(k)
inline fun JSONArray.each(f: (JSONObject) -> Unit) { for (i in 0 until length()) optJSONObject(i)?.let(f) }
fun <T> JSONArray.mapObj(f: (JSONObject) -> T?): List<T> { val r = ArrayList<T>(); for (i in 0 until length()) { val x = optJSONObject(i) ?: continue; f(x)?.let { r.add(it) } }; return r }
