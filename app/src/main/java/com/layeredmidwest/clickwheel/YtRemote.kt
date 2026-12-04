package com.layeredmidwest.clickwheel

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/** Only exists so Android grants access to other apps' media sessions. */
class YtListener : NotificationListenerService()

data class YtQueueItem(val id: Long, val title: String, val subtitle: String)

data class YtSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val queue: List<YtQueueItem>,
    val activeQueueId: Long,
)

/** Reads and controls YouTube Music's media session. */
class YtRemote(private val context: Context) {

    companion object {
        const val YT_MUSIC = "com.google.android.apps.youtube.music"
    }

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, YtListener::class.java)

    fun hasAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(YT_MUSIC, 0); true
    } catch (e: Exception) { false }

    private fun controller(): MediaController? = try {
        sessions.getActiveSessions(listener).firstOrNull { it.packageName == YT_MUSIC }
    } catch (e: SecurityException) { null }

    fun snapshot(): YtSnapshot? {
        val c = controller() ?: return null
        val md = c.metadata ?: return null
        val st = c.playbackState
        val playing = st?.state == PlaybackState.STATE_PLAYING
        var pos = st?.position ?: 0L
        if (playing && st != null && st.lastPositionUpdateTime > 0) {
            pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        }
        val queue = try {
            c.queue.orEmpty().map {
                YtQueueItem(it.queueId, it.description.title?.toString() ?: "", it.description.subtitle?.toString() ?: "")
            }
        } catch (e: Exception) { emptyList() }
        return YtSnapshot(
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "",
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "",
            album = md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART),
            durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            positionMs = pos,
            playing = playing,
            queue = queue,
            activeQueueId = st?.activeQueueItemId ?: -1L,
        )
    }

    fun playPause() {
        val c = controller() ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun pause() { controller()?.transportControls?.pause() }
    fun next() { controller()?.transportControls?.skipToNext() }
    fun previous() { controller()?.transportControls?.skipToPrevious() }
    fun playQueueItem(id: Long) { controller()?.transportControls?.skipToQueueItem(id) }
}
