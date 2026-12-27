package com.dreaming.music

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player as MPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Layanan latar: sesi media + notifikasi (cover, judul, seekbar, sebelumnya/putar/berikutnya, mundur 10, tutup). */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    private val cmdBack = SessionCommand("dm.back10", Bundle.EMPTY)
    private val cmdClose = SessionCommand("dm.close", Bundle.EMPTY)

    override fun onCreate() {
        super.onCreate()
        Guard.init(application)
        // proses baru yang dimulai langsung oleh sistem (layanan dihidupkan ulang / tombol media) belum melewati MainActivity
        Dm.init(application)
        val layout = ImmutableList.of(
            CommandButton.Builder().setDisplayName("Mundur 10 detik").setIconResId(R.drawable.ic_back10).setSessionCommand(cmdBack).build(),
            CommandButton.Builder().setDisplayName("Tutup").setIconResId(R.drawable.ic_close).setSessionCommand(cmdClose).build()
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cb = object : MediaSession.Callback {
            override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(cmdBack).add(cmdClose).build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(s).setAvailableSessionCommands(cmds).setCustomLayout(layout).build()
            }

            override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, cmd: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                when (cmd.customAction) {
                    "dm.back10" -> Player.back10()
                    "dm.close" -> Player.stopSilently()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }
        session = MediaSession.Builder(this, QueuePlayer(Player.e)).setCallback(cb).setSessionActivity(open).setCustomLayout(layout).build()
        val np = DefaultMediaNotificationProvider.Builder(this).setChannelId("dm_play").setChannelName(R.string.play_channel).build()
        np.setSmallIcon(R.drawable.ic_notif)
        setMediaNotificationProvider(np)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == MPlayer.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
