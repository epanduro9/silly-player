package com.sillyplayer.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Credentials live in EncryptedSharedPreferences — never in code or logs. */
class CredentialStore(context: Context) {
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "navidrome_credentials",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var serverUrl: String
        get() = prefs.getString("server_url", AppConfig.defaultServerUrl) ?: AppConfig.defaultServerUrl
        set(v) = prefs.edit().putString("server_url", v).apply()

    var username: String
        get() = prefs.getString("username", AppConfig.defaultUsername) ?: AppConfig.defaultUsername
        set(v) = prefs.edit().putString("username", v).apply()

    var password: String
        get() = prefs.getString("password", "") ?: ""
        set(v) = prefs.edit().putString("password", v).apply()

    val isConfigured: Boolean get() = password.isNotEmpty()

    fun clear() = prefs.edit().clear().apply()
}

enum class AppThemeId {
    PASTEL_DREAM, COTTON_CANDY, MIDNIGHT, MATCHA, SUNSET, TVA,
    // v2.6 — the owner approved all five mockups Dec 14.
    OCEAN, SNOW, NATURE, CLOUD, FRUTIGER_AERO,
    // v2.7 — Galaxy / Sakura / Vaporwave approved Dec 14 (Autumn rejected).
    GALAXY, SAKURA, VAPORWAVE,
    // v2.7 — Rainy Day approved Dec 14 too.
    RAINY_DAY,
    // v2.8 — Cozy Café / Pixel Arcade / V8 Engine / Command Center,
    // approved Dec 14.
    COZY_CAFE, PIXEL_ARCADE, V8_ENGINE, COMMAND_CENTER,
    // v2.8 — Frutiger sisters picked Dec 14 (Dark Aero not picked).
    AQUA, METRO, AURORA,
    // v2.8 — Mountain River approved Dec 14 too.
    MOUNTAIN_RIVER,
    // v2.8 — moon themes approved Dec 14 (no astronaut helmet).
    ON_THE_MOON, MOONLIGHT,
    // v3.9 — five character-inspired themes matching Web v8 (Dec 24):
    // original colors/motifs/ears drawn in code, no copied art or logos.
    CHIIKAWA, HACHIWARE, USAGI, MOMONGA, CINNAMOROLL,
    // v4.0 — ten Ghibli-inspired themes from the owner's approved mockups
    // (Dec 29): layered code-drawn scenes, no copied art or logos.
    TOTORO_FOREST, SPIRITED_BATHHOUSE, HOWL_CASTLE, KIKI_DELIVERY,
    PONYO_OCEAN, LAPUTA_SKY, MONONOKE_FOREST, ARRIETTY_GARDEN,
    WHISPER_HEART, WIND_RISES
}

enum class PlayerStyle {
    VINYL, SQUARE, TVA_MONITOR, TVA_TEMPAD,
    // v2.6 — one matching player style per new theme.
    OCEAN_BUBBLE, SNOW_GLOBE, NATURE_WREATH, CLOUD_REST, FRUTIGER_AQUARIUM,
    // v2.7 — ringed planet, blossom frame, motorcycle ride into the city,
    // art behind rainy glass.
    GALAXY_PLANET, SAKURA_BLOSSOM, VAPORWAVE_RIDE, RAINY_GLASS,
    // v2.8 — steaming cup, pixel frame, tachometer, mission HUD.
    CAFE_CUP, PIXEL_FRAME, V8_TACH, COMMAND_HUD,
    AQUA_GEL, METRO_TILES, AURORA_ORB, RIVER_FALLS,
    EARTHRISE, MOON_PHASES,
    // v3.9 — pals player styles: ears frame the artwork, motifs bob
    // around it, progress fills a themed trail (see PlayerStyles).
    CHIIKAWA_MEADOW, HACHIWARE_STARS, USAGI_BOUNCE, MOMONGA_GLIDE,
    CINNAMOROLL_CAFE,
    // v4.0 — Ghibli player styles: unique composition per theme,
    // progress built into the scene (see GhibliThemes.kt).
    TOTORO_HOLLOW, BATHHOUSE_LANTERNS, HOWL_TURRET, KIKI_BAKERY,
    PONYO_WAVE, LAPUTA_ISLAND, MONONOKE_KODAMA, ARRIETTY_CLOVER,
    WHISPER_WINDOW, WIND_FLIGHT
}
/**
 * v3.0 streaming quality. AUTO is the default: lossless on Wi-Fi,
 * MP3 256 kbps on metered (mobile-data) connections — raw FLAC is
 * 700–2900 kbps, which over cell + home upload meant buffering and
 * SRV-001 timeouts when the owner tested far from home in the car.
 * Downloads are not affected (always original quality).
 */
enum class StreamQuality { AUTO, ALWAYS_LOSSLESS, ALWAYS_COMPRESSED }

/**
 * v3.3 car / landscape layout. AUTO (default) switches to the wide
 * head-unit layout on landscape screens at least 560dp wide — the owner's
 * a double-DIN head unit and phone landscape both qualify,
 * phone portrait never does. ON forces it (e.g. a head unit reporting a
 * portrait-ish size), OFF never uses it.
 */
enum class CarLayoutMode { AUTO, ON, OFF }

/** v2.7 reorganize: how a song list is ordered. DEFAULT = the order the
 *  server/playlist/album defines. RANDOM is a one-off shuffle of the list
 *  itself (distinct from playback shuffle) and is never persisted. */
enum class SongSort { DEFAULT, TITLE_ASC, TITLE_DESC, ARTIST, ALBUM, DURATION_ASC, DURATION_DESC, RANDOM }

/** Plain (non-secret) app settings. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("navidrome_settings", Context.MODE_PRIVATE)
    private val gson = Gson()

    var theme: AppThemeId
        get() = runCatching { AppThemeId.valueOf(prefs.getString("theme", AppThemeId.PASTEL_DREAM.name)!!) }.getOrDefault(AppThemeId.PASTEL_DREAM)
        set(v) = prefs.edit().putString("theme", v.name).apply()

    var playerStyle: PlayerStyle
        get() = runCatching { PlayerStyle.valueOf(prefs.getString("player_style", PlayerStyle.VINYL.name)!!) }.getOrDefault(PlayerStyle.VINYL)
        set(v) = prefs.edit().putString("player_style", v.name).apply()

    var streamQuality: StreamQuality
        get() = when (prefs.getString("stream_quality", StreamQuality.AUTO.name)) {
            // v2.x values migrate: ORIGINAL was the untouched default, so it
            // becomes AUTO; an explicit MP3 choice stays compressed.
            "ORIGINAL" -> StreamQuality.AUTO
            "MP3_320", "MP3_192" -> StreamQuality.ALWAYS_COMPRESSED
            else -> runCatching {
                StreamQuality.valueOf(prefs.getString("stream_quality", StreamQuality.AUTO.name)!!)
            }.getOrDefault(StreamQuality.AUTO)
        }
        set(v) = prefs.edit().putString("stream_quality", v.name).apply()

    var gapless: Boolean
        get() = prefs.getBoolean("gapless", true)
        set(v) = prefs.edit().putBoolean("gapless", v).apply()

    var crossfadeSeconds: Int
        get() = prefs.getInt("crossfade_seconds", 0)
        set(v) = prefs.edit().putInt("crossfade_seconds", v).apply()

    var replayGain: Boolean
        get() = prefs.getBoolean("replay_gain", false)
        set(v) = prefs.edit().putBoolean("replay_gain", v).apply()

    /** v3.8: in-app volume slider level, 0..1 (default full). Composes
     *  with ReplayGain in PlayerManager — see VolumeMath. The mute flag
     *  is separate so unmuting returns to the slider's level. */
    var userVolume: Float
        get() = prefs.getFloat("user_volume", 1f).coerceIn(0f, 1f)
        set(v) = prefs.edit().putFloat("user_volume", v.coerceIn(0f, 1f)).apply()

    var volumeMuted: Boolean
        get() = prefs.getBoolean("volume_muted", false)
        set(v) = prefs.edit().putBoolean("volume_muted", v).apply()

    /** v3.3: car / landscape layout mode (see CarLayoutMode). */
    var carLayoutMode: CarLayoutMode
        get() = runCatching {
            CarLayoutMode.valueOf(prefs.getString("car_layout_mode", CarLayoutMode.AUTO.name)!!)
        }.getOrDefault(CarLayoutMode.AUTO)
        set(v) = prefs.edit().putString("car_layout_mode", v.name).apply()

    var searchMissingArtwork: Boolean
        get() = prefs.getBoolean("search_missing_artwork", true)
        set(v) = prefs.edit().putBoolean("search_missing_artwork", v).apply()

    var showFlacBadge: Boolean
        get() = prefs.getBoolean("show_flac_badge", true)
        set(v) = prefs.edit().putBoolean("show_flac_badge", v).apply()

    var offlineCacheMb: Int
        get() = prefs.getInt("offline_cache_mb", 2048)
        set(v) = prefs.edit().putInt("offline_cache_mb", v).apply()

    /** v2.6: downloads on a metered (mobile-data) connection need this on.
     *  Default off so a stray album download in the car cannot quietly eat
     *  the data plan; the download buttons explain instead of failing. */
    var downloadOnMobileData: Boolean
        get() = prefs.getBoolean("download_on_mobile_data", false)
        set(v) = prefs.edit().putBoolean("download_on_mobile_data", v).apply()

    /** v2.7: remembered sort choice per list screen ("songs", "liked",
     *  "downloads", "playlist", "album"). RANDOM is not stored. */
    fun sortFor(screen: String): SongSort =
        runCatching { SongSort.valueOf(prefs.getString("sort_$screen", SongSort.DEFAULT.name)!!) }
            .getOrDefault(SongSort.DEFAULT)

    fun setSortFor(screen: String, sort: SongSort) {
        if (sort == SongSort.RANDOM) return
        prefs.edit().putString("sort_$screen", sort.name).apply()
    }

    /** v2.7: songs the player discovered it cannot decode raw (e.g. ALAC
     *  hiding in an .m4a). Their streams are requested transcoded from
     *  then on, so the silent-playback retry happens only once ever. */
    var transcodeSongIds: Set<String>
        get() {
            val json = prefs.getString("transcode_song_ids", "[]") ?: "[]"
            return runCatching {
                gson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type).toSet()
            }.getOrDefault(emptySet())
        }
        set(v) = prefs.edit().putString("transcode_song_ids", gson.toJson(v.toList())).apply()

    fun markTranscode(songId: String) {
        val current = transcodeSongIds
        if (songId !in current) transcodeSongIds = current + songId
    }

    /** Public flavor: optional own update-server manifest URL
     *  (https://…/latest.json). Blank = GitHub Releases. The personal
     *  flavor ignores this and always uses its homelab manifest. */
    var updateServerUrl: String
        get() = prefs.getString("update_server_url", "") ?: ""
        set(v) = prefs.edit().putString("update_server_url", v.trim()).apply()

    var listenBrainzEnabled: Boolean
        get() = prefs.getBoolean("listenbrainz_enabled", false)
        set(v) = prefs.edit().putBoolean("listenbrainz_enabled", v).apply()

    var listenBrainzToken: String
        get() = prefs.getString("listenbrainz_token", "") ?: ""
        set(v) = prefs.edit().putString("listenbrainz_token", v).apply()

    /** albumId -> custom artwork content Uri string (picked on device, local override only).
     *  Parsed once and cached: artworkUrlFor() reads this for every list row
     *  on every recomposition, and re-parsing JSON there was pure churn. */
    @Volatile private var customArtworkCache: Map<String, String>? = null
    var customArtwork: Map<String, String>
        get() {
            customArtworkCache?.let { return it }
            val json = prefs.getString("custom_artwork", "{}") ?: "{}"
            val parsed = runCatching {
                gson.fromJson<Map<String, String>>(json, object : TypeToken<Map<String, String>>() {}.type)
            }.getOrDefault(emptyMap())
            customArtworkCache = parsed
            return parsed
        }
        set(v) {
            customArtworkCache = v
            prefs.edit().putString("custom_artwork", gson.toJson(v)).apply()
        }

    /** v4.1 sleep timer: dim the player while the timer runs. */
    var sleepDimEnabled: Boolean
        get() = prefs.getBoolean("sleep_dim_enabled", false)
        set(v) = prefs.edit().putBoolean("sleep_dim_enabled", v).apply()

    /** v4.1 karaoke lyrics: calmer highlight (no glow pulse / scale). */
    var lyricsReducedMotion: Boolean
        get() = prefs.getBoolean("lyrics_reduced_motion", false)
        set(v) = prefs.edit().putBoolean("lyrics_reduced_motion", v).apply()

    /**
     * v4.1 Smart Radio steering: songId -> +1 (more like this) /
     * -1 (less like this). Persisted so thumbs keep steering future
     * stations; capped so the pref never grows without bound.
     */
    var smartThumbs: Map<String, Int>
        get() {
            val json = prefs.getString("smart_radio_thumbs", "{}") ?: "{}"
            return runCatching {
                gson.fromJson<Map<String, Int>>(
                    json, object : TypeToken<Map<String, Int>>() {}.type
                )
            }.getOrDefault(emptyMap())
        }
        set(v) = prefs.edit()
            .putString("smart_radio_thumbs", gson.toJson(v.entries.toList().takeLast(500).associate { it.key to it.value }))
            .apply()

    fun setSmartThumb(songId: String, vote: Int) {
        val current = smartThumbs.toMutableMap()
        if (vote == 0) current.remove(songId) else current[songId] = vote.coerceIn(-1, 1)
        smartThumbs = current
    }

    /**
     * v4.1 Duet Stats: last known opt-in state from the server
     * (null = never fetched). The server is the source of truth;
     * this cache only stops heartbeat/action reports immediately
     * when the owner has opted out, without a stats fetch first.
     */
    var duetEnabledCache: Boolean?
        get() = if (prefs.contains("duet_enabled")) {
            prefs.getBoolean("duet_enabled", true)
        } else null
        set(v) {
            if (v == null) prefs.edit().remove("duet_enabled").apply()
            else prefs.edit().putBoolean("duet_enabled", v).apply()
        }

    /**
     * Persisted Subsonic auth salt per username. The salt is not a secret
     * (it travels in every cover/stream URL); persisting it keeps those
     * URLs stable across restarts so image caches actually hit. A fresh
     * random salt per process (the old behaviour) invalidated every
     * cached cover on each app restart.
     */
    fun authSaltFor(username: String): String {
        val key = "auth_salt_" + md5(username).take(16)
        prefs.getString(key, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val fresh = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(key, fresh).apply()
        return fresh
    }

    /** Recently played song ids (newest first, max 30). */
    var recentSongIds: List<String>
        get() {
            val json = prefs.getString("recent_song_ids", "[]") ?: "[]"
            return runCatching {
                gson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type)
            }.getOrDefault(emptyList())
        }
        set(v) = prefs.edit().putString("recent_song_ids", gson.toJson(v.take(30))).apply()

    fun pushRecent(songId: String) {
        val list = (listOf(songId) + recentSongIds).distinct().take(30)
        recentSongIds = list
    }
}
