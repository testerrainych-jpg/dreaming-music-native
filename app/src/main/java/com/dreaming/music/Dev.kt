package com.dreaming.music

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat

class DevAudio(val id: Long, val title: String, val artist: String, val album: String, val durMs: Long, val track: Int, val name: String, val uri: String)

/** Izin runtime + pemindaian musik perangkat (MediaStore). */
object Dev {
    var launcher: ActivityResultLauncher<Array<String>>? = null
    var pending = 0
    private val EXT = listOf(".3gp", ".aac", ".amr", ".flac", ".m4a", ".mka", ".mp3", ".mp4", ".oga", ".ogg", ".opus", ".wav")

    private fun audioPerm() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun has(): Boolean = ContextCompat.checkSelfPermission(Dm.app, audioPerm()) == PackageManager.PERMISSION_GRANTED

    fun hasNotif(): Boolean = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(Dm.app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ask() {
        try { launcher?.launch(arrayOf(audioPerm())) } catch (e: Throwable) { }
    }

    fun askNotif() {
        if (hasNotif()) return
        try { launcher?.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) } catch (e: Throwable) { }
    }

    fun onPerm(res: Map<String, Boolean>) {
        if (res.containsKey(audioPerm())) {
            val ok = res[audioPerm()] == true
            Lib.devPerm = ok
            if (ok) { Ov.toast("Izin diberikan ✓ memindai musik…"); scan(false) }
            else Ov.toast("Izin akses audio belum diberikan")
        }
    }

    fun query(minMs: Long): List<DevAudio> {
        val out = ArrayList<DevAudio>()
        val ctx = Dm.app
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        ctx.contentResolver.query(base, proj, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iT = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iA = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iL = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iD = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iK = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val iN = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val name = c.getString(iN) ?: ""
                val ln = name.lowercase()
                if (name.isNotEmpty() && EXT.none { ln.endsWith(it) }) continue
                val d = c.getLong(iD)
                if (minMs > 0 && d < minMs) continue
                fun clean(s: String?) = if (s == null || s == "<unknown>") "" else s
                val id = c.getLong(iId)
                out.add(DevAudio(id, clean(c.getString(iT)), clean(c.getString(iA)), clean(c.getString(iL)), d, c.getInt(iK) % 1000, name.replace(Regex("\\.[^.]+$"), ""), ContentUris.withAppendedId(base, id).toString()))
            }
        }
        return out
    }

    fun scan(silent: Boolean) {
        if (!has()) { Lib.devPerm = false; return }
        Lib.devPerm = true
        if (Lib.devBusy) return
        Lib.devBusy = true
        val min = if (Lib.devMin) 30000L else 0L
        bgWork({ try { query(min) } catch (e: Throwable) { null } }) { arr ->
            Lib.devBusy = false
            if (arr == null) { Ov.toast("Gagal membaca musik di perangkat"); return@bgWork }
            Lib.mergeDev(arr)
            Player.libChanged()
            Lib.save()
            if (!silent) Ov.toast(if (arr.isNotEmpty()) "${arr.size} lagu ditemukan di perangkat ✓" else "Tidak ada file audio di perangkat")
        }
    }

    /** Dipanggil setelah login/mulai sesi (devAuto pada web). */
    fun auto() {
        if (Dm.sess.isEmpty()) return
        if (has()) { scan(true) }
        else {
            Lib.devPerm = false
            if (Dm.str("kw_pa", "") != "1") {
                Dm.putStr("kw_pa", "1")
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (Dm.sess.isEmpty() || has()) return@postDelayed
                    Ov.toast("Izinkan akses file audio agar semua lagu di HP muncul ♪")
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ ask() }, 1400)
                }, 1500)
            }
        }
    }

    /** Dipanggil saat aplikasi kembali ke depan: kalau izin baru diberikan lewat Pengaturan, pindai. */
    fun onResume() {
        if (Dm.sess.isEmpty()) return
        val h = has()
        if (h && !Lib.devPerm && !Lib.devBusy) scan(true)
        if (!h) Lib.devPerm = false
    }
}
