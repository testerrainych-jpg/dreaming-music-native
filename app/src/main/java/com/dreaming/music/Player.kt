package com.dreaming.music

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Canvas as GCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as MPlayer
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.ByteArrayOutputStream
import java.io.File

/** Wrapper untuk notifikasi: tombol Berikutnya/Sebelumnya memakai logika antrean kita. */
class QueuePlayer(p: MPlayer) : ForwardingPlayer(p) {
    override fun getAvailableCommands(): MPlayer.Commands =
        super.getAvailableCommands().buildUpon()
            .addAll(MPlayer.COMMAND_SEEK_TO_NEXT, MPlayer.COMMAND_SEEK_TO_PREVIOUS, MPlayer.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, MPlayer.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
    override fun hasNextMediaItem() = true
    override fun hasPreviousMediaItem() = true
    override fun seekToNext() { Player.nx() }
    override fun seekToPrevious() { Player.pv() }
    override fun seekToNextMediaItem() { Player.nx() }
    override fun seekToPreviousMediaItem() { Player.pv() }
}

/** Pemutar utama: antrean, mode, timer tidur. Setara A/play/step/tg/pv/nx pada web. */
private const val SLEEP_FADE_MS = 15000L
private const val EOT_FADE_MS = 8000L

object Player {
    var cur by mutableLongStateOf(-1L)
    var playing by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var pos by mutableLongStateOf(0L)
    var dur by mutableLongStateOf(0L)
    var busy by mutableLongStateOf(-1L)
    var mode by mutableIntStateOf(0)
    var ra by mutableStateOf(false)
    var vol by mutableFloatStateOf(1f)
    var sleepEnd by mutableLongStateOf(0L)
    var sleepEot by mutableStateOf(false)
    var sleepTick by mutableIntStateOf(0)
    var sleepFired by mutableIntStateOf(0)
    private var fadeMul = 1f
    var ver by mutableIntStateOf(0)
    var q: MutableList<Long> = ArrayList()
        set(v) { field = v; qver++ }
    var qver by mutableIntStateOf(0)
    private val hist = ArrayList<Long>()
    private val h = Handler(Looper.getMainLooper())
    private var eng: ExoPlayer? = null
    private var ctl: Any? = null
    private var tok = 0
    private var looping = false
    private var artFor = -1L
    private var defArt: ByteArray? = null
    var from = ""
    var fromNext = ""

    val e: ExoPlayer
        get() {
            eng?.let { return it }
            val ctx = Dm.app
            // UA dipasang per permintaan lewat ResolvingDataSource (UA pabrik DefaultHttpDataSource selalu menimpa header): Wikimedia butuh UA aplikasi, sisanya UA peramban
            val http0 = DefaultHttpDataSource.Factory().setUserAgent(null).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(15000)
            val http = ResolvingDataSource.Factory(http0, ResolvingDataSource.Resolver { spec ->
                val host = spec.uri.host ?: ""
                spec.withAdditionalHeaders(mapOf("User-Agent" to (if (host.endsWith("wikimedia.org")) Net.APP_UA else Net.UA)))
            })
            val p = ExoPlayer.Builder(ctx)
                .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)))
                .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
            p.addListener(object : MPlayer.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    sync()
                    if (state == MPlayer.STATE_ENDED) onEnded()
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { sync() }
                override fun onAudioSessionIdChanged(audioSessionId: Int) { Eq.attach(audioSessionId) }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    sync()
                    if (isPlaying) Lib.tr(cur)?.let {
                        if (it.on) { it.fails = 0; it.err = false }
                        val id = it.id
                        h.postDelayed({ if (cur == id) Lyr.track(Lib.tr(id)) }, 600)
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    playing = false
                    val t = Lib.tr(cur)
                    if (t != null && t.on) { sync(); Online.onError(t) }
                    else { Ov.toast("File ini tidak bisa diputar"); sync() }
                }
            })
            eng = p
            try { Eq.attach(p.audioSessionId) } catch (e: Throwable) { }
            try { p.volume = vol * fadeMul } catch (e: Throwable) { }
            return p
        }

    fun init(ctx: Context) {
        try { vol = Dm.str("kn_vol", "1").toFloat().coerceIn(0f, 1f) } catch (e: Throwable) { vol = 1f }
        e
    }

    /** Hubungkan ke layanan (agar notifikasi muncul dan pemutaran tetap jalan di latar). */
    fun bindService() {
        if (ctl != null) return
        try {
            val ctx = Dm.app
            val t = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
            ctl = MediaController.Builder(ctx, t).buildAsync()
        } catch (e: Throwable) { }
    }

    // ---------- state ----------
    private fun sync() {
        val p = eng ?: return
        val on = p.playWhenReady && p.playbackState != MPlayer.STATE_ENDED && p.playbackState != MPlayer.STATE_IDLE
        if (playing != on) playing = on
        tick()
        schedule()
    }

    private fun tick() {
        val p = eng ?: return
        if (cur < 0) { pos = 0; dur = 0; progress = 0f; Stats.tick(null, false); return }
        val d0 = p.duration
        val tt = Lib.tr(cur)
        val d = if (d0 != C.TIME_UNSET && d0 > 0) d0 else ((tt?.durS ?: 0f) * 1000).toLong()
        val ps = if (p.playbackState == MPlayer.STATE_IDLE && p.mediaItemCount == 0) 0L else p.currentPosition.coerceAtLeast(0)
        pos = ps; dur = d
        progress = if (d > 0) (ps.toFloat() / d).coerceIn(0f, 1f) else 0f
        if (sleepEnd > 0 || sleepEot) sleepTick++   // hanya perlu bila timer tidur aktif (hindari rakit-ulang 4x/dtk)
        Stats.tick(tt, p.isPlaying)
    }

    private val loop = object : Runnable {
        override fun run() {
            looping = false
            tick()
            if (sleepEnd > 0 && SystemClock.elapsedRealtime() >= sleepEnd) {
                pause(); clearSleep(); sleepFired++; Ov.toast("Timer tidur: musik dihentikan 🌙")
            } else fadeStep()
            schedule()
        }
    }

    private fun schedule() {
        if (looping) return
        if (playing || sleepEnd > 0) { looping = true; h.postDelayed(loop, if (fadeMul < 1f) 100 else if (playing) 250 else 1000) }
    }

    /** Timer tidur "Meredup": volume turun perlahan di akhir waktu (15 dtk) / akhir lagu (8 dtk). */
    private fun fadeStep() {
        var m = 1f
        if (AmbCfg.fade == 0 && playing) {
            if (sleepEnd > 0) {
                val left = sleepEnd - SystemClock.elapsedRealtime()
                if (left < SLEEP_FADE_MS) m = (left.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
            } else if (sleepEot && dur > 0) {
                val left = dur - pos
                if (left < EOT_FADE_MS) m = (left.toFloat() / EOT_FADE_MS).coerceIn(0f, 1f)
            }
        }
        if (m != fadeMul) { fadeMul = m; applyVol() }
    }

    private fun applyVol() { try { eng?.volume = vol * fadeMul } catch (e: Throwable) { } }

    // ---------- timer tidur ----------
    fun sleepLeftMs(): Long = if (sleepEnd > 0) maxOf(0, sleepEnd - SystemClock.elapsedRealtime()) else 0
    fun clearSleep() { sleepEnd = 0; sleepEot = false; sleepTick++; if (fadeMul != 1f) { fadeMul = 1f; applyVol() } }
    fun setSleep(min: Int) { sleepEnd = SystemClock.elapsedRealtime() + min * 60000L; sleepEot = false; if (fadeMul != 1f) { fadeMul = 1f; applyVol() }; schedule() }
    fun setSleepEot() { sleepEnd = 0; sleepEot = true; if (fadeMul != 1f) { fadeMul = 1f; applyVol() }; schedule() }

    private fun eot(): Boolean {
        if (sleepEot) {
            pause(); clearSleep(); sleepFired++; Ov.toast("Timer tidur: musik dihentikan 🌙"); return true
        }
        return false
    }

    // ---------- mulai/atur ----------
    private fun uriFor(t: Track): Uri? = when (t.kind) {
        K_BUILTIN -> { Lib.ensureBuiltinFiles(); Uri.fromFile(File(t.path)) }
        K_FILE -> Uri.fromFile(File(t.path))
        K_DEV -> Uri.parse(t.path)
        else -> if (t.u.isNotEmpty()) Uri.parse(t.u) else null
    }

    private fun metaFor(t: Track, art: ByteArray?): MediaMetadata {
        val b = MediaMetadata.Builder().setTitle(t.t).setArtist(t.a)
        if (t.al.isNotEmpty()) b.setAlbumTitle(t.al)
        if (art != null) b.setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        return b.build()
    }

    private fun itemFor(t: Track, u: Uri, art: ByteArray?): MediaItem =
        MediaItem.Builder().setMediaId(t.id.toString()).setUri(u).setMediaMetadata(metaFor(t, art)).build()

    private fun defaultArt(): ByteArray {
        defArt?.let { return it }
        val ib = ImageBitmap(512, 512)
        val cd = CanvasDrawScope()
        cd.draw(Density(1f), LayoutDirection.Ltr, GCanvas(ib), GSize(512f, 512f)) { drawDefaultCover() }
        val out = ByteArrayOutputStream()
        ib.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 92, out)
        defArt = out.toByteArray()
        return defArt!!
    }

    /** Muat cover lalu perbarui metadata notifikasi tanpa mengganggu pemutaran. */
    fun refreshMeta() {
        val t = Lib.tr(cur) ?: return
        val id = t.id
        val d = Covers.desc(t)
        Thread {
            var bytes: ByteArray? = null
            try {
                if (d.isNotEmpty()) {
                    val b = Covers.load(d, 1024)
                    if (b != null) {
                        val out = ByteArrayOutputStream()
                        b.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 88, out)
                        bytes = out.toByteArray()
                    }
                }
                if (bytes == null) bytes = defaultArt()
            } catch (x: Throwable) { }
            h.post {
                if (cur != id) return@post
                val p = eng ?: return@post
                if (p.mediaItemCount == 0) return@post
                val tt = Lib.tr(id) ?: return@post
                try {
                    val old = p.getMediaItemAt(0)
                    p.replaceMediaItem(0, old.buildUpon().setMediaMetadata(metaFor(tt, bytes)).build())
                } catch (x: Throwable) { }
            }
        }.start()
    }

    fun play(id: Long, ids: List<Long>? = null) {
        val t = Lib.tr(id) ?: return
        Guard.note("putar " + (if (t.on) "online" else "lokal") + " \"" + t.t.take(40) + "\"")
        if (fromNext.isNotEmpty()) { from = fromNext; fromNext = "" }
        if (ids != null) q = ArrayList(ids) else if (!q.contains(id)) q = ArrayList(Lib.all())
        if (t.on) { Online.play(t); return }
        startLocal(t)
    }

    fun startLocal(t: Track) {
        val u = uriFor(t)
        if (u == null) { Ov.toast("File ini tidak bisa diputar"); return }
        bindService()
        val p = e
        val same = cur == t.id && p.mediaItemCount > 0
        tok++
        busy = -1L
        cur = t.id
        if (!same) {
            p.setMediaItem(itemFor(t, u, null))
            p.prepare()
            refreshMeta()
        } else {
            if (p.playbackState == MPlayer.STATE_IDLE) p.prepare()
            if (p.playbackState == MPlayer.STATE_ENDED) p.seekTo(0)
        }
        p.play()
        ver++
        if (!Dev.hasNotif() && Dm.str("kw_pn", "") != "1") {
            Dm.putStr("kw_pn", "1")
            Dev.askNotif()
        }
    }

    /** Pemutaran lagu online: stream sudah diambil, tinggal diputar. */
    /** Mulai memuat lagu online: pindah ke lagu ini, jeda yang lama, tampilkan status memuat. */
    fun beginOnline(t: Track) {
        bindService()
        val p = e
        tok++
        cur = t.id
        busy = t.id
        p.pause()
        pos = 0; dur = (t.durS * 1000).toLong(); progress = 0f
        ver++
        if (!Dev.hasNotif() && Dm.str("kw_pn", "") != "1") {
            Dm.putStr("kw_pn", "1")
            Dev.askNotif()
        }
        sync()
    }

    fun markBusy(id: Long) { busy = id }
    fun clearBusy() { busy = -1L }

    fun startUrl(t: Track, url: String, startMs: Long = 0) {
        bindService()
        val p = e
        tok++
        busy = -1L
        cur = t.id
        t.u = url
        p.setMediaItem(itemFor(t, Uri.parse(url), null), startMs.coerceAtLeast(0))
        p.prepare()
        refreshMeta()
        p.play()
        ver++
    }

    fun pause() { eng?.pause(); sync() }

    fun resume() {
        val p = e
        if (p.playbackState == MPlayer.STATE_IDLE && p.mediaItemCount > 0) p.prepare()
        if (p.playbackState == MPlayer.STATE_ENDED) p.seekTo(0)
        p.play()
    }

    fun tg() {
        if (Lib.tr(cur) == null) {
            val l = Lib.viewList().ifEmpty { Lib.all() }
            if (l.isNotEmpty()) play(l[0], l) else Ov.toast("Belum ada lagu")
            return
        }
        val t = Lib.tr(cur)!!
        if (t.on && (t.err || e.mediaItemCount == 0) && busy != t.id) { Online.play(t); return }
        if (playing) pause() else resume()
    }

    fun stopSilently() {
        // tombol X pada notifikasi: jeda dan sembunyikan notifikasi
        eng?.let { it.pause(); it.stop() }
        sync()
    }

    fun seekMs(ms: Long) {
        val p = eng ?: return
        if (p.mediaItemCount == 0) return
        p.seekTo(ms.coerceAtLeast(0))
        tick()
    }

    fun back10() { val p = eng ?: return; seekMs(maxOf(0L, p.currentPosition - 10000)) }
    fun fwd10() {
        val p = eng ?: return
        val d = p.duration
        if (d != C.TIME_UNSET && d > 0) seekMs(minOf(d - 100, p.currentPosition + 10000))
    }

    fun toggleShuffle() {
        mode = if (mode == 1) 0 else 1
        Ov.toast(if (mode == 1) "Acak: hidup" else "Acak: mati")
    }

    fun cycleRepeat() {
        if (mode == 2) { mode = 0; ra = false; Ov.toast("Ulang: mati") }
        else if (ra) { ra = false; mode = 2; Ov.toast("Ulangi satu lagu") }
        else { ra = true; Ov.toast("Ulangi semua") }
    }

    fun queueNext(t: Track) {
        if (Lib.tr(cur) == null) { play(t.id, listOf(t.id)); return }
        val nq = ArrayList(q); nq.remove(t.id)
        var i = nq.indexOf(cur)
        if (i < 0) { nq.add(0, cur); i = 0 }
        nq.add(i + 1, t.id); q = nq
        Ov.toast("Diputar berikutnya \u2713")
    }

    /** "Selipkan ke antrean": masuk setelah lagu berikutnya (posisi ke-2 di depan). */
    fun queueSlip(t: Track) {
        if (Lib.tr(cur) == null) { play(t.id, listOf(t.id)); return }
        val nq = ArrayList(q); nq.remove(t.id)
        var i = nq.indexOf(cur)
        if (i < 0) { nq.add(0, cur); i = 0 }
        nq.add(minOf(i + 2, nq.size), t.id); q = nq
        Ov.toast("Diselipkan ke antrean \u2713")
    }

    fun queueAdd(t: Track) {
        if (Lib.tr(cur) == null) { play(t.id, listOf(t.id)); return }
        val nq = ArrayList(q)
        if (!nq.contains(cur)) nq.add(0, cur)
        if (nq.contains(t.id)) { Ov.toast("Sudah ada di antrean"); return }
        nq.add(t.id); q = nq
        Ov.toast("Ditambahkan ke antrean \u2713")
    }

    fun cycleMode() {
        mode = (mode + 1) % 3
        Ov.toast(arrayOf("Putar berurutan", "Acak", "Ulangi satu lagu")[mode])
    }

    private fun onEnded() {
        Stats.trackEnded()
        if (eot()) return
        step(1, true)
    }

    fun step(d: Int, auto: Boolean = false) {
        if (q.isEmpty()) return
        val i = q.indexOf(cur)
        if (mode == 2 && auto) { e.seekTo(0); e.play(); return }
        val n: Long
        if (mode == 1 && q.size > 1) {
            if (d < 0 && hist.isNotEmpty()) n = hist.removeAt(hist.size - 1)
            else {
                if (d > 0) hist.add(cur)
                var r: Long
                do { r = q[(Math.random() * q.size).toInt()] } while (r == cur)
                n = r
            }
        } else {
            var k = i + d
            if (k >= q.size) {
                if (auto && mode == 0 && !ra) {
                    if (Online.radio()) return
                    pause(); e.seekTo(0); tick(); return
                }
                k = 0
            }
            if (k < 0) k = q.size - 1
            n = q[k]
        }
        play(n)
    }

    fun pv() {
        if (Lib.tr(cur) == null) return tg()
        if (pos > 3000) seekMs(0) else step(-1)
    }

    fun nx() {
        if (Lib.tr(cur) == null) return tg()
        step(1)
    }

    fun prev() = pv()
    fun next() = nx()

    fun slot(i: Int) {
        val t = homeSlots().getOrNull(i)
        if (t == null) { Ov.toast("Belum ada lagu"); return }
        if (cur == t.id) tg() else play(t.id, if (q.contains(t.id)) q else Lib.all())
    }

    /** [track utama, track berikutnya] untuk dua kartu pemutar di Home (hm() pada web). */
    fun homeSlots(): List<Track?> {
        val l0 = Lib.tracks
        val c = Lib.tr(cur)
        if (c == null) return listOf(l0.getOrNull(0), l0.getOrNull(1))
        val l = if (q.contains(cur) && q.size > 1) q else Lib.all()
        val k = l.indexOf(cur)
        val nx = Lib.tr(l[(if (k < 0) 0 else k + 1) % l.size]) ?: c
        return listOf(c, nx)
    }

    fun changeVol(v: Float) {
        vol = v.coerceIn(0f, 1f)
        applyVol()
    }

    fun saveVol() { Dm.putStr("kn_vol", vol.toString()) }

    // ---------- perubahan pustaka ----------
    fun onTrackRemoved(id: Long) {
        q.remove(id)
        hist.remove(id)
        if (cur == id) {
            eng?.let { it.pause(); it.stop(); it.clearMediaItems() }
            cur = -1L
            sync()
        }
    }

    fun libChanged() {
        if (cur >= 0 && Lib.tr(cur) == null) {
            eng?.let { it.pause(); it.stop(); it.clearMediaItems() }
            cur = -1L
            sync()
        } else if (cur >= 0) refreshMeta()
        ver++
    }

    fun reset() {
        eng?.let { it.pause(); it.stop(); it.clearMediaItems() }
        cur = -1L; q = ArrayList(); hist.clear(); ra = false; clearSleep(); busy = -1L; from = ""
        sync()
    }
}
