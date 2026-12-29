package com.sillyplayer.app.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * v3.9 shared playlists / covers / playlist order / Free Radio models
 * and pure logic for the homelab backend (Web v8 contract, see
 * the relay README). No Android types in this
 * file so the parsers, ordering and radio model run on a plain JVM
 * harness. The HTTP client is SharedApi.kt; Repository wraps both.
 *
 * Backend: <player-origin>/shared/v1 (see AppConfig.playerOrigin).
 * Auth: X-Navidrome-User / X-Navidrome-Token (md5 password+salt) /
 * X-Navidrome-Salt headers (u/t/s query accepted for image loads).
 * coverUrl values are relative — prepend the origin + auth.
 */


/** A backend failure with the server's stable error code mapped to the
 *  app's SHRD-019 / RADIO-020 family by the repository. */
class SharedApiException(
    val serverCode: String,
    message: String,
    val httpStatus: Int = 0
) : Exception(message)

/** One Free Radio station from GET /radio (fetched, never hardcoded). */
data class RadioStation(
    val id: String,
    val name: String,
    val provider: String?,
    val genre: String?,
    val description: String?,
    val streamUrl: String,
    val format: String?,
    val artUrl: String?,
    val homepage: String?,
    val emoji: String?,
    val colors: List<String>
) {
    /** The station as a queue Song: id "radio:<stationId>", duration 0,
     *  live stream + art carried on the Song (see Song.radioStream). */
    fun toSong(): Song = Song(
        id = "radio:$id",
        title = name,
        album = "Free Radio",
        albumId = null,
        artist = listOfNotNull(provider, genre).joinToString(" · ")
            .ifBlank { "Live radio" },
        artistId = null,
        duration = 0,
        track = null,
        discNumber = null,
        bitRate = null,
        suffix = format,
        size = null,
        contentType = null,
        coverArt = null,
        genre = genre,
        year = null,
        starred = null,
        musicBrainzId = null,
        path = null,
        radioStream = streamUrl,
        radioArt = artUrl
    )
}

object RadioModel {
    fun isRadioId(id: String?): Boolean = id?.startsWith("radio:") == true
    fun stationIdOf(songId: String?): String? =
        songId?.takeIf { isRadioId(it) }?.removePrefix("radio:")
            ?.takeIf { it.isNotBlank() }

    /** A synced track is radio when it carries a stream or a radio id. */
    fun isRadioTrack(id: String?, radioStream: String?): Boolean =
        !radioStream.isNullOrBlank() || isRadioId(id)
}

/** Shared playlist header (list shape). */
data class SharedPlaylistSummary(
    val id: String,
    val name: String,
    val createdBy: String?,
    val songCount: Int,
    val coverVersion: Long?,
    /** Relative cover path from the server; resolve via the client. */
    val coverUrl: String?,
    val updatedAt: String? = null
) {
    /** Key in the per-user /order list. */
    val orderKey: String get() = "shared:$id"
}

/** One song in a shared playlist: the song snapshot plus who added it. */
data class SharedEntry(
    val song: Song,
    val entryId: String,
    val addedBy: String?,
    val addedAt: String?
)

/** Full shared playlist (detail shape). */
data class SharedPlaylist(
    val summary: SharedPlaylistSummary,
    val entries: List<SharedEntry>
) {
    val id: String get() = summary.id
    val name: String get() = summary.name
    val songs: List<Song> get() = entries.map { it.song }
}

/** Per-user playlist order + favorites (GET/PUT /order). Keys are
 *  Navidrome playlist ids; shared playlists are "shared:<id>". */
data class PlaylistOrder(
    val order: List<String> = emptyList(),
    val favorites: List<String> = emptyList()
)

/** A custom cover for an ordinary Navidrome playlist. */
data class PlaylistCover(
    val playlistId: String,
    val version: Long?,
    val coverUrl: String?
)

/**
 * Playlist list ordering (v3.9): favorites (★) pinned to the top, then
 * the saved /order sequence, then anything the order doesn't know yet
 * (new playlists) in their incoming order. The same order is persisted
 * to the backend so the web player and the app match. Pure.
 */
object PlaylistOrdering {

    fun orderedKeys(
        keys: List<String>,
        order: List<String>,
        favorites: List<String>
    ): List<String> {
        val known = keys.distinct()
        val favSet = favorites.toSet()
        val orderIndex = order.withIndex().associate { (i, k) -> k to i }
        val incomingIndex = known.withIndex().associate { (i, k) -> k to i }
        return known.sortedWith(
            compareBy<String>(
                { if (it in favSet) 0 else 1 },
                { orderIndex[it] ?: Int.MAX_VALUE },
                { incomingIndex[it] ?: Int.MAX_VALUE }
            )
        )
    }

    /** Move [key] to [targetIndex] within its own section (favorites
     *  stay in the favorites block, the rest stay below it — a drag can
     *  never un-pin a favorite or pin a non-favorite by accident).
     *  Returns the new full key list. */
    fun moveWithinSection(
        keys: List<String>,
        favorites: List<String>,
        key: String,
        targetIndex: Int
    ): List<String> {
        val from = keys.indexOf(key)
        if (from < 0) return keys
        val favCount = keys.count { it in favorites.toSet() }
        val isFav = key in favorites.toSet()
        val sectionStart = if (isFav) 0 else favCount
        val sectionEnd = if (isFav) favCount else keys.size
        val clamped = targetIndex.coerceIn(sectionStart, (sectionEnd - 1).coerceAtLeast(sectionStart))
        if (clamped == from) return keys
        val out = keys.toMutableList()
        out.removeAt(from)
        out.add(clamped, key)
        return out
    }

    /** The /order payload for a displayed key list + favorite set. */
    fun toOrder(displayedKeys: List<String>, favorites: Collection<String>): PlaylistOrder =
        PlaylistOrder(
            order = displayedKeys.distinct(),
            favorites = displayedKeys.filter { it in favorites.toSet() }
        )
}

// ---------- JSON parsing (tolerant: missing fields never throw) ----------

private fun JsonObject.str(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

private fun JsonObject.int(key: String): Int? =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

private fun JsonObject.long(key: String): Long? =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull()

private fun JsonObject.arr(key: String): JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.obj(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

object SharedParse {

    fun radioStations(root: JsonObject): List<RadioStation> =
        root.arr("stations").orEmpty().mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val stream = o.str("streamUrl")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            RadioStation(
                id = id,
                name = o.str("name") ?: id,
                provider = o.str("provider"),
                genre = o.str("genre"),
                description = o.str("description"),
                streamUrl = stream,
                format = o.str("format"),
                artUrl = o.str("artUrl"),
                homepage = o.str("homepage"),
                emoji = o.str("emoji"),
                colors = o.arr("colors").orEmpty().mapNotNull {
                    it.takeIf { e -> e.isJsonPrimitive && e.asJsonPrimitive.isString }?.asString
                }
            )
        }

    fun order(root: JsonObject): PlaylistOrder = PlaylistOrder(
        order = root.arr("order").orEmpty().mapNotNull {
            it.takeIf { e -> e.isJsonPrimitive && e.asJsonPrimitive.isString }?.asString
        },
        favorites = root.arr("favorites").orEmpty().mapNotNull {
            it.takeIf { e -> e.isJsonPrimitive && e.asJsonPrimitive.isString }?.asString
        }
    )

    fun summary(o: JsonObject): SharedPlaylistSummary? {
        val id = o.str("id") ?: return null
        return SharedPlaylistSummary(
            id = id,
            name = o.str("name") ?: "Untitled shared playlist",
            createdBy = o.str("createdBy"),
            songCount = o.int("songCount") ?: o.arr("songs")?.size() ?: 0,
            coverVersion = o.long("coverVersion"),
            coverUrl = o.str("coverUrl"),
            updatedAt = o.str("updatedAt")
        )
    }

    fun summaries(root: JsonObject): List<SharedPlaylistSummary> =
        root.arr("playlists").orEmpty().mapNotNull { el ->
            if (el.isJsonObject) summary(el.asJsonObject) else null
        }

    /** Song snapshot -> Song. Fields mirror the songMeta the clients
     *  send on add; anything absent stays null. */
    fun song(o: JsonObject): Song? {
        val id = o.str("id") ?: return null
        return Song(
            id = id,
            title = o.str("title"),
            album = o.str("album"),
            albumId = o.str("albumId"),
            artist = o.str("artist"),
            artistId = o.str("artistId"),
            duration = o.int("duration"),
            track = o.int("track"),
            discNumber = o.int("discNumber"),
            bitRate = o.int("bitRate"),
            suffix = o.str("suffix"),
            size = o.long("size"),
            contentType = o.str("contentType"),
            coverArt = o.str("coverArt"),
            genre = o.str("genre"),
            year = o.int("year"),
            starred = o.str("starred"),
            musicBrainzId = o.str("musicBrainzId"),
            path = null
        )
    }

    fun playlist(root: JsonObject): SharedPlaylist? {
        val o = root.obj("playlist") ?: root
        val sum = summary(o) ?: return null
        val entries = o.arr("songs").orEmpty().mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val so = el.asJsonObject
            val song = song(so) ?: return@mapNotNull null
            SharedEntry(
                song = song,
                entryId = so.str("entryId") ?: return@mapNotNull null,
                addedBy = so.str("addedBy"),
                addedAt = so.str("addedAt")
            )
        }
        return SharedPlaylist(
            summary = sum.copy(songCount = if (o.arr("songs") != null) entries.size else sum.songCount),
            entries = entries
        )
    }

    fun covers(root: JsonObject): Map<String, PlaylistCover> {
        val covers = root.obj("covers") ?: return emptyMap()
        val out = LinkedHashMap<String, PlaylistCover>()
        for ((playlistId, el) in covers.entrySet()) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            out[playlistId] = PlaylistCover(
                playlistId = playlistId,
                version = o.long("version"),
                coverUrl = o.str("coverUrl")
            )
        }
        return out
    }

    /** The songMeta snapshot sent when adding songs to a shared
     *  playlist. Radio songs are never added (no library id). */
    fun songMeta(song: Song): JsonObject {
        val o = JsonObject()
        o.addProperty("id", song.id)
        song.title?.let { o.addProperty("title", it) }
        song.artist?.let { o.addProperty("artist", it) }
        song.album?.let { o.addProperty("album", it) }
        song.albumId?.let { o.addProperty("albumId", it) }
        song.artistId?.let { o.addProperty("artistId", it) }
        song.coverArt?.let { o.addProperty("coverArt", it) }
        song.duration?.let { o.addProperty("duration", it) }
        song.genre?.let { o.addProperty("genre", it) }
        song.suffix?.let { o.addProperty("suffix", it) }
        song.bitRate?.let { o.addProperty("bitRate", it) }
        song.track?.let { o.addProperty("track", it) }
        song.year?.let { o.addProperty("year", it) }
        return o
    }

    fun songsBody(songs: List<Song>): JsonObject {
        val arr = JsonArray()
        songs.filter { !it.id.isNullOrBlank() && !it.isRadio }
            .forEach { arr.add(songMeta(it)) }
        return JsonObject().apply { add("songs", arr) }
    }

    /** Server error envelope {error:{code,message}} -> exception. */
    fun errorFrom(status: Int, body: String?): SharedApiException {
        val parsed = body?.let {
            runCatching { com.google.gson.JsonParser.parseString(it) }.getOrNull()
                ?.takeIf { e -> e.isJsonObject }?.asJsonObject?.obj("error")
        }
        val code = parsed?.str("code") ?: "http_$status"
        val message = parsed?.str("message")
            ?: "The shared-playlists server answered HTTP $status."
        return SharedApiException(code, message, status)
    }
}

private fun JsonArray?.orEmpty(): List<com.google.gson.JsonElement> =
    this?.toList() ?: emptyList()
