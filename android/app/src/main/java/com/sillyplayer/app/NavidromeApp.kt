package com.sillyplayer.app

import android.app.Application
import android.app.ActivityManager
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.sillyplayer.app.data.AppConfig
import com.sillyplayer.app.data.CredentialStore
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.NavidromeRepository
import com.sillyplayer.app.data.RetryTransientInterceptor
import com.sillyplayer.app.data.SettingsStore
import com.sillyplayer.app.data.UpdateManager
import com.sillyplayer.app.data.installCrashLogger
import com.sillyplayer.app.data.navidromeHttpClient
import com.sillyplayer.app.playback.DownloadManager
import com.sillyplayer.app.playback.PlayerManager
import android.widget.Toast
import com.sillyplayer.app.playback.SmartRadioManager
import com.sillyplayer.app.sync.DuetHooks
import com.sillyplayer.app.sync.ListenTogetherManager
import com.sillyplayer.app.widget.WidgetUpdater

class NavidromeApp : Application(), ImageLoaderFactory {
    val creds: CredentialStore by lazy { CredentialStore(this) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val repo: NavidromeRepository by lazy { NavidromeRepository(this, creds, settings) }
    val playerManager: PlayerManager by lazy { PlayerManager(this, repo) }
    val downloads: DownloadManager by lazy { DownloadManager(this, repo) }

    /** v3.2 Listen Together: app-scoped so a session (and its socket)
     *  survives activity recreation and keeps broadcasting from the
     *  background / car. Display name = Navidrome username. */
    val listenTogether: ListenTogetherManager by lazy {
        ListenTogetherManager(
            playerManager, { creds.username },
            { AppConfig.syncRelayUrl(creds.serverUrl) },
            // v4.1 Duet Stats reporting (quiet; opt-out stops sends).
            duet = DuetHooks(
                heartbeat = { code, members, playing, track ->
                    repo.duetHeartbeatQuiet(code, members, playing, track)
                },
                action = { code, members, action, track ->
                    repo.duetActionQuiet(code, members, action, track)
                },
                enabledCache = { settings.duetEnabledCache }
            )
        )
    }

    /** v4.1 Smart Radio: app-scoped so phone, widget and Auto share
     *  one station engine and one refill watcher. */
    val smartRadio: SmartRadioManager by lazy {
        SmartRadioManager(
            context = this,
            repo = repo,
            playerManager = playerManager,
            isInSession = { listenTogether.state.value.inSession },
            downloads = {
                downloads.state.value.downloaded.values.map { it.toSong() }
            }
        ).apply {
            // Toast until the ViewModel replaces it with the snackbar.
            onMessage = { msg ->
                Toast.makeText(this@NavidromeApp, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** v3.5 in-app updater (manifest + APK; homelab personal / GitHub public). App-scoped
     *  so a download survives activity recreation. */
    val updater: UpdateManager by lazy { UpdateManager(this) }

    override fun onCreate() {
        super.onCreate()
        ErrorLog.init(this)
        // v4.1: playback/track/sleep changes refresh home-screen
        // widgets; sleep-timer finish toasts until the ViewModel
        // replaces it with the in-app snackbar.
        playerManager.onWidgetStateChanged = { WidgetUpdater.updateAll(this) }
        playerManager.onSleepTimerFinished = { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        // Record hard crashes in Diagnostics (CRASH-010) before the process
        // dies, so the next crash leaves details instead of silence.
        installCrashLogger(this)
    }

    /**
     * One shared image loader for the whole app (vinyl label, square art,
     * mini player, playlist cards, both TVA styles, Android Auto art).
     * v1 used Coil's default loader with no explicit disk cache and — worse —
     * artwork URLs that changed on every call, so nothing was ever cached.
     * Now URLs are stable (StableAuth) and this loader keeps a 250 MB disk
     * cache, so art survives player-style switches, restarts, and offline use.
     */
    override fun newImageLoader(): ImageLoader {
        // Same timeouts/retry as the API client (v3.0): artwork over
        // mobile data gets the longer read window and one retry instead
        // of failing to a placeholder on a single slow response.
        val okHttp = navidromeHttpClient()
            .addInterceptor(RetryTransientInterceptor())
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(okHttp)
            .memoryCache {
                // Capped by absolute size, not just a heap percentage:
                // maxSizePercent scales with the device's memory class, so
                // on a big-heap phone 15% was well over 100 MB of bitmaps —
                // exactly the kind of footprint that invites the
                // low-memory killer while scrolling a long list with music
                // playing. 12% of the memory class, hard-capped at 72 MB,
                // still holds ~450 row thumbnails or ~110 album cards.
                val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memoryClassBytes = (am?.memoryClass ?: 256) * 1024L * 1024L
                val capBytes = minOf(memoryClassBytes * 12 / 100, 72L * 1024L * 1024L)
                MemoryCache.Builder(this)
                    .maxSizeBytes(capBytes.toInt())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(250L * 1024L * 1024L)
                    .build()
            }
            // No loader-wide crossfade: in fast-scrolling lists it keeps two
            // bitmaps alive per row and animates constantly. Large art
            // (player) opts into crossfade per request in CoverImage.
            .build()
    }
}
