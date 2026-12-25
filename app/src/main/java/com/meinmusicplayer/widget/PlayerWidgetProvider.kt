package com.meinmusicplayer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.meinmusicplayer.MainActivity
import com.meinmusicplayer.R

/**
 * Home-screen widget: current track + transport controls.
 * State is mirrored into SharedPreferences "widget_state" by the player
 * controller; controls go through [WidgetActionReceiver] to the
 * MediaSession. Fully local, no network.
 */
class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_UPDATE) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
            ids.forEach { updateWidget(context, manager, it) }
        }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString("title", null) ?: "Mein Player"
        val artist = prefs.getString("artist", null) ?: "Mein Player"
        val isPlaying = prefs.getBoolean("isPlaying", false)

        val views = RemoteViews(context.packageName, R.layout.widget_player)
        views.setTextViewText(R.id.widget_title, title)
        views.setTextViewText(R.id.widget_artist, artist)
        views.setImageViewResource(
            R.id.widget_toggle,
            if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        )
        views.setOnClickPendingIntent(R.id.widget_toggle, actionIntent(context, WidgetActionReceiver.ACTION_TOGGLE, 1))
        views.setOnClickPendingIntent(R.id.widget_next, actionIntent(context, WidgetActionReceiver.ACTION_NEXT, 2))
        views.setOnClickPendingIntent(R.id.widget_prev, actionIntent(context, WidgetActionReceiver.ACTION_PREV, 3))
        val openApp = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_title, openApp)
        views.setOnClickPendingIntent(R.id.widget_artwork, openApp)
        manager.updateAppWidget(widgetId, views)
    }

    private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val PREFS = "widget_state"
        const val ACTION_WIDGET_UPDATE = "com.meinmusicplayer.WIDGET_UPDATE"
    }
}
