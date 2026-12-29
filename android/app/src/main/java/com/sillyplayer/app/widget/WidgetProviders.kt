package com.sillyplayer.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.sillyplayer.app.NavidromeApp
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.Mood
import com.sillyplayer.app.data.isOnline
import com.sillyplayer.app.playback.MusicService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** v4.1 now-playing widget provider (see WidgetUpdater). */
class NowPlayingWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetUpdater.updateNowPlaying(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetUpdater.onWidgetDeleted(context, appWidgetIds)
    }
}

/** v4.1 wide Moods + Smart Radio widget provider. */
class MoodWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(id)
            val minWidth = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
                ?: 320
            WidgetUpdater.onOptionsChanged(context, id, minWidth)
        }
        WidgetUpdater.updateMoods(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        val minWidth = newOptions?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
            ?: 320
        WidgetUpdater.onOptionsChanged(context, appWidgetId, minWidth)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetUpdater.onWidgetDeleted(context, appWidgetIds)
    }
}

/**
 * Widget click receiver. Not exported — only this app's explicit
 * PendingIntents can reach it.
 *
 * Transport acts directly on the player when a queue exists (no app
 * opening); with nothing queued it opens the player instead. Mood /
 * Smart Radio start playback in the background (widget interaction
 * is a foreground-service start exemption; MusicService is promoted
 * first so the process survives the library load), and fall back to
 * opening the app with the request when signed out, offline, in a
 * Listen Together session, or if the background start is refused.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? NavidromeApp ?: return
        when (intent?.action) {
            WidgetActions.TOGGLE -> {
                if (app.playerManager.state.value.currentSong == null) {
                    openApp(context, message = null)
                } else {
                    app.playerManager.togglePlayPause()
                    WidgetUpdater.updateAll(context)
                }
            }
            WidgetActions.NEXT -> {
                if (app.playerManager.state.value.currentSong == null) {
                    openApp(context, message = null)
                } else {
                    app.playerManager.next()
                    WidgetUpdater.updateAll(context)
                }
            }
            WidgetActions.PREV -> {
                if (app.playerManager.state.value.currentSong == null) {
                    openApp(context, message = null)
                } else {
                    app.playerManager.previous()
                    WidgetUpdater.updateAll(context)
                }
            }
            WidgetActions.PAGE_NEXT -> {
                val id = intent.getIntExtra(WidgetActions.EXTRA_WIDGET_ID, -1)
                if (id >= 0) WidgetUpdater.movePage(context, id, +1)
            }
            WidgetActions.PAGE_PREV -> {
                val id = intent.getIntExtra(WidgetActions.EXTRA_WIDGET_ID, -1)
                if (id >= 0) WidgetUpdater.movePage(context, id, -1)
            }
            WidgetActions.MOOD -> {
                val mood = Mood.byId(
                    intent.getStringExtra(WidgetActions.EXTRA_MOOD_ID) ?: ""
                ) ?: return
                startMood(context, app, mood)
            }
            WidgetActions.SMART -> startSmart(context, app)
        }
    }

    private fun openApp(
        context: Context,
        startMoodId: String? = null,
        startSmart: Boolean = false,
        message: String? = null
    ) {
        runCatching {
            context.startActivity(
                WidgetUpdater.openAppIntent(context, startMoodId, startSmart, message)
            )
        }
    }

    /**
     * Promote MusicService so the process (and the library load)
     * survives the broadcast. Returns false when the system refuses
     * a background foreground-service start — caller opens the app.
     */
    private fun promoteService(context: Context): Boolean = runCatching {
        ContextCompat.startForegroundService(
            context, Intent(context, MusicService::class.java)
        )
        true
    }.getOrDefault(false)

    private fun startMood(context: Context, app: NavidromeApp, mood: Mood) {
        if (!app.repo.creds.isConfigured) {
            openApp(
                context, startMoodId = mood.id,
                message = "Sign in first, then tap ${mood.title} again."
            )
            return
        }
        if (!isOnline(context)) {
            openApp(
                context, startMoodId = mood.id,
                message = "You're offline — ${mood.title} needs your library."
            )
            return
        }
        if (!promoteService(context)) {
            openApp(context, startMoodId = mood.id)
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val queue = app.repo.moodQueue(mood, 40)
                withContext(Dispatchers.Main) {
                    if (queue.isEmpty()) {
                        ErrorLog.log(
                            "WID-024",
                            "The ${mood.title} widget could not load a queue."
                        )
                        Toast.makeText(
                            context,
                            "${mood.title} could not load — check the connection.",
                            Toast.LENGTH_LONG
                        ).show()
                        openApp(context, startMoodId = mood.id)
                    } else {
                        app.playerManager.playQueue(queue, 0)
                        WidgetUpdater.updateAll(context)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun startSmart(context: Context, app: NavidromeApp) {
        if (!app.repo.creds.isConfigured) {
            openApp(
                context, startSmart = true,
                message = "Sign in first, then Smart Radio can build a station."
            )
            return
        }
        if (app.listenTogether.state.value.inSession) {
            openApp(
                context, startSmart = true,
                message = "You're in Listen Together — leave the session first " +
                    "so Smart Radio doesn't replace everyone's queue."
            )
            return
        }
        if (!isOnline(context) && app.downloads.state.value.downloaded.isEmpty()) {
            openApp(
                context, startSmart = true,
                message = "You're offline and nothing is downloaded for Smart Radio."
            )
            return
        }
        if (!promoteService(context)) {
            openApp(context, startSmart = true)
            return
        }
        app.smartRadio.startGeneric()
        WidgetUpdater.updateAll(context)
    }
}
