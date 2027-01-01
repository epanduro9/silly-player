package com.sillyplayer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.sillyplayer.app.MainActivity
import com.sillyplayer.app.NavidromeApp
import com.sillyplayer.app.R
import com.sillyplayer.app.data.Mood
import com.sillyplayer.app.ui.paletteFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class WidgetAction(
    val openPlayer: Boolean = false,
    val startMood: String? = null,
    val startSmart: Boolean = false,
    val openDuet: Boolean = false,
    val message: String? = null
)

/** Widget click actions. All intents are explicit + package-scoped. */
object WidgetActions {
    const val TOGGLE = "com.sillyplayer.app.widget.TOGGLE"
    const val NEXT = "com.sillyplayer.app.widget.NEXT"
    const val PREV = "com.sillyplayer.app.widget.PREV"
    const val MOOD = "com.sillyplayer.app.widget.MOOD"
    const val SMART = "com.sillyplayer.app.widget.SMART"
    const val PAGE_NEXT = "com.sillyplayer.app.widget.PAGE_NEXT"
    const val PAGE_PREV = "com.sillyplayer.app.widget.PAGE_PREV"
    const val EXTRA_MOOD_ID = "mood_id"
    const val EXTRA_WIDGET_ID = "widget_id"

    /** MainActivity extras (widget tap -> app behaviour). */
    const val EXTRA_OPEN_PLAYER = "open_player"
    const val EXTRA_START_MOOD = "start_mood"
    const val EXTRA_START_SMART = "start_smart"
    const val EXTRA_WIDGET_MESSAGE = "widget_message"
    const val EXTRA_OPEN_DUET = "open_duet"

    fun fromIntent(intent: Intent?): WidgetAction? {
        if (intent == null) return null
        val action = WidgetAction(
            openPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false),
            startMood = intent.getStringExtra(EXTRA_START_MOOD),
            startSmart = intent.getBooleanExtra(EXTRA_START_SMART, false),
            openDuet = intent.getBooleanExtra(EXTRA_OPEN_DUET, false),
            message = intent.getStringExtra(EXTRA_WIDGET_MESSAGE)
        )
        return if (action == WidgetAction()) null else action
    }
}

/**
 * v4.1 home-screen widgets: rendering + update plumbing.
 *
 * Two widgets: now-playing (artwork/title/artist/transport, themed
 * gradient from the active palette) and a wide Moods + Smart Radio
 * strip that pages left/right (RemoteViews has no horizontal scroll
 * list — see WidgetPaging).
 *
 * Security/privacy: click PendingIntents are explicit (component +
 * package) and immutable; widget state prefs hold only title/artist/
 * playing/song-id/page — never credentials, tokens or stream/artwork
 * URLs. Artwork is loaded in-process (the auth URL never leaves the
 * app) and cached as a plain image file for process-death renders.
 */
object WidgetUpdater {
    private const val PREFS = "widget_state"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var pendingUpdate: Runnable? = null

    @Volatile private var cachedArtSongId: String? = null
    @Volatile private var cachedArtBitmap: Bitmap? = null
    private val tileBitmaps = mutableMapOf<String, Bitmap>()

    // ---------- public entry points ----------

    /** Debounced full refresh (playback/track/theme changes). */
    fun updateAll(context: Context) {
        val appContext = context.applicationContext
        pendingUpdate?.let { handler.removeCallbacks(it) }
        val runnable = Runnable { renderAll(appContext) }
        pendingUpdate = runnable
        handler.postDelayed(runnable, 250L)
    }

    fun updateNowPlaying(context: Context) = renderAll(context.applicationContext)

    fun updateMoods(context: Context, widgetId: Int? = null) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = if (widgetId != null) {
            intArrayOf(widgetId)
        } else {
            manager.getAppWidgetIds(ComponentName(appContext, MoodWidgetProvider::class.java))
        }
        for (id in ids) {
            runCatching { manager.updateAppWidget(id, moodViews(appContext, id)) }
        }
    }

    fun onWidgetDeleted(context: Context, widgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (id in widgetIds) {
            editor.remove("page_$id").remove("width_$id")
        }
        editor.apply()
    }

    fun onOptionsChanged(context: Context, widgetId: Int, minWidthDp: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("width_$widgetId", minWidthDp).apply()
        updateMoods(context, widgetId)
    }

    fun movePage(context: Context, widgetId: Int, delta: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val perPage = WidgetPaging.perPageForWidthDp(prefs.getInt("width_$widgetId", 320))
        val current = prefs.getInt("page_$widgetId", 0)
        val next = if (delta >= 0) {
            WidgetPaging.nextPage(current, perPage = perPage)
        } else {
            WidgetPaging.prevPage(current, perPage = perPage)
        }
        prefs.edit().putInt("page_$widgetId", next).apply()
        updateMoods(context, widgetId)
    }

    // ---------- now playing ----------

    private fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val nowIds = manager.getAppWidgetIds(
            ComponentName(context, NowPlayingWidgetProvider::class.java)
        )
        val moodIds = manager.getAppWidgetIds(
            ComponentName(context, MoodWidgetProvider::class.java)
        )
        if (nowIds.isEmpty() && moodIds.isEmpty()) return
        val app = context.applicationContext as? NavidromeApp
        // Snapshot first (synchronous, cheap) so a process-death
        // render still shows the last song.
        if (app != null) writeSnapshot(context, app)
        scope.launch {
            val artwork = if (nowIds.isNotEmpty() && app != null) {
                loadArtwork(context, app)
            } else {
                null
            }
            for (id in nowIds) {
                runCatching {
                    manager.updateAppWidget(id, nowPlayingViews(context, artwork))
                }
            }
            for (id in moodIds) {
                runCatching { manager.updateAppWidget(id, moodViews(context, id)) }
            }
        }
    }

    private fun writeSnapshot(context: Context, app: NavidromeApp) {
        val state = app.playerManager.state.value
        val song = state.currentSong ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("np_title", song.displayTitle)
            .putString("np_artist", song.displayArtist)
            .putString("np_song_id", song.id)
            .putBoolean("np_playing", state.isPlaying)
            .apply()
    }

    private suspend fun loadArtwork(context: Context, app: NavidromeApp): Bitmap? {
        val song = app.playerManager.state.value.currentSong
        val songId = song?.id
        if (songId != null && songId == cachedArtSongId) return cachedArtBitmap
        val artFile = File(context.cacheDir, "widget-artwork.png")
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (song == null) {
            // Process-death render: last cached artwork, if any.
            return withContext(Dispatchers.IO) {
                runCatching {
                    if (artFile.exists()) BitmapFactory.decodeFile(artFile.path) else null
                }.getOrNull()
            }
        }
        val url = app.playerManager.state.value.queueArtUrl
            ?: app.repo.artworkUrlFor(song, 300)
        if (url.isNullOrBlank()) {
            // No picture anywhere: generated placeholder, never blank.
            val placeholder = rounded(
                com.sillyplayer.app.playback.CoverArt.placeholderBitmap(
                    song.album ?: song.displayTitle
                ), 28f
            )
            cachedArtSongId = songId
            cachedArtBitmap = placeholder
            return placeholder
        }
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(192)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val drawable = (result as? SuccessResult)?.drawable ?: return@runCatching null
                val raw = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(raw)
                drawable.setBounds(0, 0, 192, 192)
                drawable.draw(canvas)
                rounded(raw, 28f)
            }.getOrNull()
        }
        // Fetch failed (offline, missing art): placeholder instead of
        // a blank widget square.
        val effective = bitmap ?: rounded(
            com.sillyplayer.app.playback.CoverArt.placeholderBitmap(
                song.album ?: song.displayTitle
            ), 28f
        )
        cachedArtSongId = songId
        cachedArtBitmap = effective
        if (bitmap != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    artFile.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                    }
                    prefs.edit().putString("np_art_song_id", songId).apply()
                }
            }
        }
        return effective
    }

    private fun nowPlayingViews(context: Context, artwork: Bitmap?): RemoteViews {
        val app = context.applicationContext as? NavidromeApp
        val palette = paletteFor(app?.settings?.theme ?: com.sillyplayer.app.data.AppThemeId.PASTEL_DREAM)
        val views = RemoteViews(context.packageName, R.layout.widget_now_playing)
        views.setImageViewBitmap(
            R.id.widget_bg,
            gradientBitmap(palette.surface.toArgb(), palette.card.toArgb(), 560, 220, 44f)
        )
        val live = app?.playerManager?.state?.value
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val song = live?.currentSong
        val title: String
        val artist: String
        val status: String
        val playing: Boolean
        if (song != null && live != null) {
            title = song.displayTitle
            artist = song.displayArtist
            playing = live.isPlaying
            val smart = app.smartRadio.state.value
            status = when {
                live.sleepTimer.active -> "☾ ${live.sleepTimer.label}"
                smart.active -> "◉ ${smart.seedLabel}"
                song.isRadio -> "● LIVE"
                !playing -> "Paused"
                else -> song.displayAlbum
            }
        } else if (prefs.getString("np_title", null) != null) {
            title = prefs.getString("np_title", "Nothing playing")!!
            artist = prefs.getString("np_artist", "")!!
            status = "Last played · tap to open"
            playing = false
        } else {
            title = "Nothing playing"
            artist = "Tap to open the player"
            status = ""
            playing = false
        }
        views.setTextViewText(R.id.widget_title, title)
        views.setTextViewText(R.id.widget_artist, artist)
        views.setTextViewText(R.id.widget_status, status)
        views.setTextColor(R.id.widget_title, palette.text.toArgb())
        views.setTextColor(R.id.widget_artist, palette.muted.toArgb())
        views.setTextColor(R.id.widget_status, palette.accent.toArgb())
        if (artwork != null) {
            views.setImageViewBitmap(R.id.widget_artwork, artwork)
        } else {
            views.setImageViewResource(R.id.widget_artwork, R.mipmap.ic_launcher)
        }
        views.setImageViewResource(
            R.id.widget_play_pause,
            if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )
        views.setInt(R.id.widget_play_pause, "setColorFilter", palette.accent.toArgb())
        views.setInt(R.id.widget_prev, "setColorFilter", palette.text.toArgb())
        views.setInt(R.id.widget_next, "setColorFilter", palette.text.toArgb())
        views.setOnClickPendingIntent(R.id.widget_root, openPlayerIntent(context))
        views.setOnClickPendingIntent(
            R.id.widget_play_pause, actionIntent(context, WidgetActions.TOGGLE, 1)
        )
        views.setOnClickPendingIntent(
            R.id.widget_next, actionIntent(context, WidgetActions.NEXT, 2)
        )
        views.setOnClickPendingIntent(
            R.id.widget_prev, actionIntent(context, WidgetActions.PREV, 3)
        )
        return views
    }

    // ---------- moods + smart radio ----------

    private data class Tile(
        val label: String,
        val glyph: String,
        val colorA: Int,
        val colorB: Int,
        val moodId: String? // null = Smart Radio
    )

    private fun tiles(context: Context): List<Tile> {
        val app = context.applicationContext as? NavidromeApp
        val palette = paletteFor(app?.settings?.theme ?: com.sillyplayer.app.data.AppThemeId.PASTEL_DREAM)
        val glyphs = mapOf(
            Mood.ENERGETIC to "⚡", Mood.CALM to "❀", Mood.HAPPY to "☀",
            Mood.MELANCHOLY to "☁", Mood.FOCUS to "◎", Mood.WORKOUT to "🏋",
            Mood.NIGHT_DRIVE to "☾", Mood.PARTY to "✦"
        )
        return listOf(
            Tile(
                "Smart Radio", "◉",
                palette.accent.toArgb(), palette.accent2.toArgb(), null
            )
        ) + Mood.entries.map { mood ->
            Tile(
                mood.title, glyphs[mood] ?: "♪",
                mood.colorA.toInt(), mood.colorB.toInt(), mood.id
            )
        }
    }

    private fun moodViews(context: Context, widgetId: Int): RemoteViews {
        val app = context.applicationContext as? NavidromeApp
        val palette = paletteFor(app?.settings?.theme ?: com.sillyplayer.app.data.AppThemeId.PASTEL_DREAM)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val perPage = WidgetPaging.perPageForWidthDp(prefs.getInt("width_$widgetId", 320))
        val page = WidgetPaging.clampPage(prefs.getInt("page_$widgetId", 0), perPage = perPage)
        val items = WidgetPaging.pageItems(page, perPage = perPage)
        val allTiles = tiles(context)
        val views = RemoteViews(context.packageName, R.layout.widget_moods)
        views.setImageViewBitmap(
            R.id.mood_widget_bg,
            gradientBitmap(palette.surface.toArgb(), palette.card.toArgb(), 640, 260, 44f)
        )
        val smart = app?.smartRadio?.state?.value
        views.setTextViewText(
            R.id.mood_widget_title,
            if (smart?.active == true) "◉ ${smart.seedLabel}" else "Moods & Smart Radio"
        )
        views.setTextColor(R.id.mood_widget_title, palette.text.toArgb())
        views.setTextViewText(
            R.id.mood_widget_page_label,
            WidgetPaging.pageLabel(page, perPage = perPage)
        )
        views.setTextColor(R.id.mood_widget_page_label, palette.muted.toArgb())
        views.setTextColor(R.id.mood_widget_page_prev, palette.accent.toArgb())
        views.setTextColor(R.id.mood_widget_page_next, palette.accent.toArgb())
        views.setOnClickPendingIntent(
            R.id.mood_widget_page_prev,
            actionIntent(context, WidgetActions.PAGE_PREV, 100 + widgetId, widgetId)
        )
        views.setOnClickPendingIntent(
            R.id.mood_widget_page_next,
            actionIntent(context, WidgetActions.PAGE_NEXT, 200 + widgetId, widgetId)
        )
        val tileIds = listOf(
            R.id.mood_tile_0, R.id.mood_tile_1, R.id.mood_tile_2,
            R.id.mood_tile_3, R.id.mood_tile_4
        )
        val bgIds = listOf(
            R.id.mood_tile_bg_0, R.id.mood_tile_bg_1, R.id.mood_tile_bg_2,
            R.id.mood_tile_bg_3, R.id.mood_tile_bg_4
        )
        val iconIds = listOf(
            R.id.mood_tile_icon_0, R.id.mood_tile_icon_1, R.id.mood_tile_icon_2,
            R.id.mood_tile_icon_3, R.id.mood_tile_icon_4
        )
        val labelIds = listOf(
            R.id.mood_tile_label_0, R.id.mood_tile_label_1, R.id.mood_tile_label_2,
            R.id.mood_tile_label_3, R.id.mood_tile_label_4
        )
        for (slot in tileIds.indices) {
            val itemIndex = items.getOrNull(slot)
            if (itemIndex == null) {
                views.setViewVisibility(tileIds[slot], View.GONE)
                continue
            }
            val tile = allTiles[itemIndex]
            views.setViewVisibility(tileIds[slot], View.VISIBLE)
            views.setImageViewBitmap(
                bgIds[slot],
                tileBitmap(tile.label, tile.colorA, tile.colorB)
            )
            views.setTextViewText(iconIds[slot], tile.glyph)
            views.setTextViewText(labelIds[slot], tile.label)
            views.setOnClickPendingIntent(
                tileIds[slot],
                if (tile.moodId == null) {
                    actionIntent(context, WidgetActions.SMART, 300 + slot)
                } else {
                    actionIntent(
                        context, WidgetActions.MOOD, 400 + itemIndex,
                        moodId = tile.moodId
                    )
                }
            )
        }
        return views
    }

    // ---------- intents (explicit + package-scoped + immutable) ----------

    private fun actionIntent(
        context: Context,
        action: String,
        requestCode: Int,
        widgetId: Int? = null,
        moodId: String? = null
    ): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).apply {
            this.action = action
            setPackage(context.packageName)
            data = Uri.parse("widget://$action/$requestCode/${moodId ?: ""}")
            widgetId?.let { putExtra(WidgetActions.EXTRA_WIDGET_ID, it) }
            moodId?.let { putExtra(WidgetActions.EXTRA_MOOD_ID, it) }
        }
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun openPlayerIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WidgetActions.EXTRA_OPEN_PLAYER, true)
        }
        return PendingIntent.getActivity(
            context, 900, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun openAppIntent(
        context: Context,
        startMoodId: String? = null,
        startSmart: Boolean = false,
        message: String? = null
    ): Intent = Intent(context, MainActivity::class.java).apply {
        setPackage(context.packageName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startMoodId?.let { putExtra(WidgetActions.EXTRA_START_MOOD, it) }
        if (startSmart) putExtra(WidgetActions.EXTRA_START_SMART, true)
        message?.let { putExtra(WidgetActions.EXTRA_WIDGET_MESSAGE, it) }
    }

    // ---------- bitmaps ----------

    private fun gradientBitmap(
        colorA: Int, colorB: Int, width: Int, height: Int, radius: Float
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                colorA, colorB, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(0f, 0f, width.toFloat(), height.toFloat()), radius, radius, paint
        )
        return bitmap
    }

    private fun tileBitmap(label: String, colorA: Int, colorB: Int): Bitmap {
        val key = "$label/$colorA/$colorB"
        return tileBitmaps.getOrPut(key) {
            gradientBitmap(colorA, colorB, 240, 240, 40f)
        }
    }

    private fun rounded(source: Bitmap, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(
            android.graphics.PorterDuff.Mode.SRC_IN
        )
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }
}
