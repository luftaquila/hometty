package io.luftaquila.hometty.platform

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import io.luftaquila.hometty.core.CliUsageException

/** Controls the player another app is running, through its media session. */
class MusicAccess(private val context: Context) {
    /** Sends [action] to the newest other media session, or tells its app and state. */
    fun control(action: String): String {
        val sessions =
            context
                .getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(context, NotificationAccess::class.java))
        val controller =
            sessions.firstOrNull { it.packageName != context.packageName }
                ?: error("no media player")
        when (action) {
            "" -> {
                val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                return "${controller.packageName}: ${if (playing) "playing" else "paused"}"
            }
            "play" -> controller.transportControls.play()
            "pause" -> controller.transportControls.pause()
            "next" -> controller.transportControls.skipToNext()
            "previous" -> controller.transportControls.skipToPrevious()
            else -> throw CliUsageException("music: expected play, pause, next or previous")
        }
        return "${controller.packageName}: $action"
    }
}
