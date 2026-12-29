package com.sillyplayer.app.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sillyplayer.app.NavidromeApp

/**
 * v4.1 sleep timer AlarmManager backup. The in-process deadline loop
 * in PlayerManager is the primary clock (the foreground playback
 * service keeps it alive screen-off); this receiver only matters if
 * doze delays that loop past the deadline. Explicit intent, not
 * exported — nothing outside the app can trigger it. If the process
 * was dead, nothing was playing and no timer exists in memory, so
 * this is a harmless no-op.
 */
class SleepTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SLEEP_TIMER) return
        val app = context.applicationContext as? NavidromeApp ?: return
        app.playerManager.onSleepAlarm()
    }

    companion object {
        const val ACTION_SLEEP_TIMER =
            "com.sillyplayer.app.action.SLEEP_TIMER"
    }
}
