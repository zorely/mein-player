package com.meinmusicplayer.widget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.meinmusicplayer.playback.PlaybackService

/** Routes widget transport taps to the MediaSession via MediaController. */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            try {
                val controller = future.get()
                when (action) {
                    ACTION_TOGGLE -> if (controller.isPlaying) controller.pause() else controller.play()
                    ACTION_NEXT -> controller.seekToNext()
                    ACTION_PREV -> controller.seekToPrevious()
                }
                controller.release()
            } catch (_: Throwable) {
                // Session not running yet; nothing to control.
            } finally {
                pending.finish()
            }
        }, MoreExecutors.directExecutor())
    }

    companion object {
        const val ACTION_TOGGLE = "com.meinmusicplayer.WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.meinmusicplayer.WIDGET_NEXT"
        const val ACTION_PREV = "com.meinmusicplayer.WIDGET_PREV"
    }
}
