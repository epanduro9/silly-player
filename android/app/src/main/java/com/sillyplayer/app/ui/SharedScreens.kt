package com.sillyplayer.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.Playlist
import com.sillyplayer.app.data.PlaylistOrdering
import com.sillyplayer.app.data.RadioStation
import com.sillyplayer.app.data.SharedPlaylist
import com.sillyplayer.app.data.SharedPlaylistSummary
import com.sillyplayer.app.data.Song
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * v3.9 shared playlists, playlist order/favorites, custom covers and
 * Free Radio UI. Backend contract: see SharedModels.kt. Everything
 * here degrades gracefully when the shared backend is unreachable —
 * the rest of the app (library, playback, Listen Together) is
 * untouched.
 */

// ---------- unified playlist entries (own + shared) ----------

sealed interface PlaylistEntry {
    val key: String
    val name: String
    val songCount: Int

    data class Own(val playlist: Playlist) : PlaylistEntry {
        override val key: String get() = playlist.id ?: ""
        override val name: String get() = playlist.displayName
        override val songCount: Int get() = playlist.songCount ?: 0
    }

    data class Shared(val summary: SharedPlaylistSummary) : PlaylistEntry {
        override val key: String get() = summary.orderKey
        override val name: String get() = summary.name
        override val songCount: Int get() = summary.songCount
    }
}

fun playlistEntries(
    own: List<Playlist>,
    shared: List<SharedPlaylistSummary>
): List<PlaylistEntry> =
    own.filter { !it.id.isNullOrBlank() }.map { PlaylistEntry.Own(it) } +
        shared.map { PlaylistEntry.Shared(it) }

/** Current radio station id + playing, without recomposing on every
 *  500 ms position tick (the v2.3 Home lag lesson). */
@Composable
fun rememberCurrentRadio(vm: AppViewModel): Pair<String?, Boolean> {
    val flow = remember(vm) {
        vm.player.state
            .map { (it.currentSong?.takeIf { s -> s.isRadio }?.id) to it.isPlaying }
            .distinctUntilChanged()
    }
    val value by flow.collectAsState(initial = null to false)
    return value
}

private fun parseHexColor(hex: String?): Color? =
    hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }

/** Station art: gradient + emoji behind the station image, so a
 *  missing/failed image is still a colourful tile, never a hole. */
@Composable
fun StationArt(station: RadioStation, modifier: Modifier = Modifier) {
    val colors = station.colors.mapNotNull { parseHexColor(it) }
    val brush = if (colors.size >= 2) {
        Brush.linearGradient(colors)
    } else {
        Brush.linearGradient(listOf(Color(0xFF4A7FD6), Color(0xFF8FD0C5)))
    }
    Box(modifier.background(brush), contentAlignment = Alignment.Center) {
        Text(station.emoji ?: "📻", fontSize = 34.sp)
        if (!station.artUrl.isNullOrBlank()) {
            AsyncImage(
                model = station.artUrl,
                contentDescription = station.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFE63B2E))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text("● LIVE", color = Color.White, fontSize = 10.sp, maxLines = 1, softWrap = false)
    }
}

// ---------- Home sections ----------

@Composable
fun SharedPlaylistsHomeRow(
    vm: AppViewModel,
    onOpenShared: (String) -> Unit
) {
    val p = LocalPalette.current
    val shared by vm.shared.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshShared() }

    SectionHeader("Shared playlists")
    if (shared.sharedPlaylists.isEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(p.card)
                .clickable { showCreate = true }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Groups, contentDescription = null, tint = p.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        shared.loading && !shared.loaded -> "Loading shared playlists…"
                        shared.error != null -> "Shared playlists couldn't load (${shared.error!!.code}) — tap to create one anyway"
                        else -> "Make a playlist together"
                    },
                    color = p.text, fontSize = 15.sp
                )
                Text(
                    "Shared with ${com.sillyplayer.app.data.AppConfig.partnerLabel} — you both add songs, covers and order sync",
                    color = p.muted, fontSize = 13.sp
                )
            }
            Icon(Icons.Default.Add, contentDescription = "New shared playlist", tint = p.accent)
        }
    } else {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shared.sharedPlaylists, key = { it.id }) { summary ->
                Column(
                    Modifier
                        .width(150.dp)
                        .clickable { onOpenShared(summary.id) }
                ) {
                    Box {
                        val cover = vm.repo.sharedCoverUrl(summary.coverUrl)
                        if (cover != null) {
                            CoverImage(cover, summary.name, Modifier.size(150.dp), decodePx = 400)
                        } else {
                            Box(
                                Modifier
                                    .size(150.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        Brush.linearGradient(listOf(p.accent, p.accent2))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Groups, contentDescription = null,
                                    tint = p.onAccent, modifier = Modifier.size(48.dp)
                                )
                            }
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(p.accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("SHARED", color = p.onAccent, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        summary.name, color = p.text, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        countLabel(summary.songCount, "song") +
                            (summary.createdBy?.let { " · by $it" } ?: ""),
                        color = p.muted, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item {
                Column(
                    Modifier
                        .width(150.dp)
                        .clickable { showCreate = true },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(150.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.card),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add, contentDescription = "New shared playlist",
                            tint = p.accent, modifier = Modifier.size(40.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("New shared playlist", color = p.text, fontSize = 14.sp)
                    Text("With ${com.sillyplayer.app.data.AppConfig.partnerLabel}", color = p.muted, fontSize = 12.sp)
                }
            }
        }
    }
    if (showCreate) {
        CreateSharedPlaylistDialog(
            vm = vm,
            onDismiss = { showCreate = false },
            onCreated = { playlist ->
                showCreate = false
                playlist?.let { onOpenShared(it.id) }
            }
        )
    }
}

@Composable
fun RadioHomeRow(vm: AppViewModel, onSeeAll: () -> Unit) {
    val p = LocalPalette.current
    val shared by vm.shared.collectAsState()
    val (currentRadioId, radioPlaying) = rememberCurrentRadio(vm)
    LaunchedEffect(Unit) { vm.refreshShared() }

    SectionHeader("Free Radio", onSeeAll = onSeeAll)
    when {
        shared.radio.isNotEmpty() -> LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shared.radio, key = { it.id }) { station ->
                val isCurrent = currentRadioId == "radio:${station.id}"
                Column(
                    Modifier
                        .width(150.dp)
                        .clickable { vm.playRadio(station) }
                ) {
                    Box {
                        StationArt(
                            station,
                            Modifier
                                .size(150.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        LiveBadge(Modifier.align(Alignment.TopStart).padding(8.dp))
                        if (isCurrent) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(p.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (radioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (radioPlaying) "Pause" else "Play",
                                    tint = p.onAccent
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        station.name, color = p.text, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOfNotNull(station.provider, station.genre).joinToString(" · "),
                        color = p.muted, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        shared.loading && !shared.loaded -> Box(
            Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator(color = p.accent) }
        shared.radioError != null -> Text(
            "Free Radio couldn't load (${shared.radioError!!.code}). Tap to retry.",
            color = p.muted, fontSize = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { vm.refreshShared(force = true) }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        else -> Text(
            "No radio stations right now. Tap to retry.",
            color = p.muted, fontSize = 14.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { vm.refreshShared(force = true) }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

// ---------- Free Radio full screen ----------

@Composable
fun RadioScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val shared by vm.shared.collectAsState()
    val (currentRadioId, radioPlaying) = rememberCurrentRadio(vm)
    val car = LocalCarLayout.current
    LaunchedEffect(Unit) { vm.refreshShared() }

    Column(Modifier.fillMaxSize()) {
        Text("Free Radio", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(16.dp))
        Text(
            "Live stations, free forever. Tap one to listen — pause and resume joins back at the live edge.",
            color = p.muted, fontSize = 14.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )
        when {
            shared.radio.isNotEmpty() -> LazyColumn(
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                items(shared.radio, key = { it.id }) { station ->
                    val isCurrent = currentRadioId == "radio:${station.id}"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.playRadio(station) }
                            .padding(horizontal = 16.dp, vertical = if (car) 12.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            StationArt(
                                station,
                                Modifier
                                    .size(if (car) 76.dp else 64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            LiveBadge(Modifier.align(Alignment.TopStart).padding(4.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                station.name,
                                color = if (isCurrent) p.accent else p.text,
                                fontSize = if (car) 18.sp else 16.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(station.provider, station.genre)
                                    .joinToString(" · "),
                                color = p.muted, fontSize = 13.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            station.description?.let {
                                Text(
                                    it, color = p.muted, fontSize = 12.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(if (car) 60.dp else 48.dp)
                                .clip(CircleShape)
                                .background(if (isCurrent) p.accent else p.card),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isCurrent && radioPlaying) Icons.Default.Pause
                                else Icons.Default.PlayArrow,
                                contentDescription = if (isCurrent && radioPlaying) "Pause" else "Play ${station.name}",
                                tint = if (isCurrent) p.onAccent else p.accent
                            )
                        }
                    }
                }
            }
            shared.loading && !shared.loaded -> Box(
                Modifier.fillMaxSize(), contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = p.accent) }
            else -> EmptyState(
                "Free Radio couldn't load" +
                    (shared.radioError?.let { " (${it.code}): ${it.message}" } ?: "."),
                modifier = Modifier.fillMaxSize(),
                onRetry = { vm.refreshShared(force = true) }
            )
        }
    }
}

// ---------- Library > Playlists tab (own + shared, drag reorder) ----------

@Composable
fun PlaylistsTabContent(
    vm: AppViewModel,
    onOpenPlaylist: (String) -> Unit,
    onOpenShared: (String) -> Unit,
    onOpenLiked: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    val p = LocalPalette.current
    val lib by vm.library.collectAsState()
    val shared by vm.shared.collectAsState()
    val dlState by vm.downloads.state.collectAsState()
    val car = LocalCarLayout.current
    var showCreate by remember { mutableStateOf(false) }
    var showCreateShared by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshShared() }

    val entries = remember(lib.playlists, shared.sharedPlaylists) {
        playlistEntries(lib.playlists, shared.sharedPlaylists)
    }
    val entryByKey = remember(entries) { entries.associateBy { it.key } }
    val favorites = shared.order.favorites
    var displayedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val rowHeightDp = if (car) 92.dp else 78.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeightDp.toPx() }

    // Re-sync from server order/favorites whenever they change and the
    // user is not mid-drag.
    val syncSignature = remember(entries, shared.order) {
        entries.map { it.key } to shared.order
    }
    LaunchedEffect(syncSignature) {
        if (draggingKey == null) {
            displayedKeys = PlaylistOrdering.orderedKeys(
                entries.map { it.key }, shared.order.order, shared.order.favorites
            )
        }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpenDownloads() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(p.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, tint = p.onAccent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Downloads", color = p.text, fontSize = 15.sp)
                    Text(
                        "${countLabel(dlState.downloaded.size, "song")} on this phone",
                        color = p.muted, fontSize = 13.sp
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpenLiked() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(p.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Favorite, contentDescription = null, tint = p.onAccent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Liked Songs", color = p.text, fontSize = 15.sp)
                    Text(countLabel(lib.likedCount, "song"), color = p.muted, fontSize = 13.sp)
                }
            }
        }
        item {
            // Clear creation buttons, always visible at the top.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.weight(1f).height(if (car) 58.dp else 50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("New playlist", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = { showCreateShared = true },
                    modifier = Modifier.weight(1f).height(if (car) 58.dp else 50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null, tint = p.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("New shared playlist", maxLines = 1, softWrap = false)
                }
            }
            Text(
                "★ pins a playlist to the top. Long-press and drag ≡ to reorder — the order syncs with the web player.",
                color = p.muted, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            if (lib.error != null) {
                Text(
                    "Playlists could not load (${lib.error!!.code}). Tap to retry.",
                    color = p.muted, fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.refreshLibrary(force = true) }
                        .padding(16.dp)
                )
            }
            if (shared.error != null && shared.sharedPlaylists.isEmpty()) {
                Text(
                    "Shared playlists could not load (${shared.error!!.code}). Tap to retry.",
                    color = p.muted, fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.refreshShared(force = true) }
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
        }
        itemsIndexed(displayedKeys, key = { _, key -> key }) { _, key ->
            val entry = entryByKey[key] ?: return@itemsIndexed
            val isDragging = draggingKey == key
            val isFavorite = key in favorites
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeightDp)
                    .zIndex(if (isDragging) 1f else 0f)
                    .offset { IntOffset(0, if (isDragging) dragOffsetPx.roundToInt() else 0) }
                    .background(if (isDragging) p.card else Color.Transparent)
                    .clickable {
                        when (entry) {
                            is PlaylistEntry.Own -> entry.playlist.id?.let(onOpenPlaylist)
                            is PlaylistEntry.Shared -> onOpenShared(entry.summary.id)
                        }
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (entry) {
                    is PlaylistEntry.Own -> CoverImage(
                        vm.repo.artworkUrlForPlaylist(entry.playlist, 200),
                        entry.name,
                        Modifier.size(if (car) 64.dp else 52.dp),
                        decodePx = 200
                    )
                    is PlaylistEntry.Shared -> {
                        val cover = vm.repo.sharedCoverUrl(entry.summary.coverUrl)
                        if (cover != null) {
                            CoverImage(
                                cover, entry.name,
                                Modifier.size(if (car) 64.dp else 52.dp),
                                decodePx = 200
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(if (car) 64.dp else 52.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Groups, contentDescription = null,
                                    tint = p.onAccent
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.name, color = p.text,
                        fontSize = if (car) 17.sp else 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when (entry) {
                            is PlaylistEntry.Own -> countLabel(entry.songCount, "song")
                            is PlaylistEntry.Shared ->
                                "Shared · ${countLabel(entry.songCount, "song")}" +
                                    (entry.summary.createdBy?.let { " · by $it" } ?: "")
                        },
                        color = p.muted, fontSize = if (car) 14.sp else 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { vm.togglePlaylistFavorite(key, displayedKeys) },
                    modifier = Modifier.size(if (car) 56.dp else 48.dp)
                ) {
                    Icon(
                        if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isFavorite) "Unpin from top" else "Pin to top",
                        tint = if (isFavorite) Color(0xFFF2C84B) else p.muted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(if (car) 56.dp else 48.dp)
                        .pointerInput(key, favorites) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingKey = key
                                    dragOffsetPx = 0f
                                },
                                onDragEnd = {
                                    vm.savePlaylistOrder(
                                        PlaylistOrdering.toOrder(displayedKeys, favorites)
                                    )
                                    draggingKey = null
                                    dragOffsetPx = 0f
                                },
                                onDragCancel = {
                                    draggingKey = null
                                    dragOffsetPx = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetPx += dragAmount.y
                                    val currentIndex = displayedKeys.indexOf(key)
                                    if (currentIndex >= 0) {
                                        val target = currentIndex +
                                            (dragOffsetPx / rowHeightPx).roundToInt()
                                        val moved = PlaylistOrdering.moveWithinSection(
                                            displayedKeys, favorites, key, target
                                        )
                                        val newIndex = moved.indexOf(key)
                                        if (newIndex != currentIndex) {
                                            displayedKeys = moved
                                            dragOffsetPx -= (newIndex - currentIndex) * rowHeightPx
                                        }
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.DragHandle,
                        contentDescription = "Long-press and drag to reorder",
                        tint = if (isDragging) p.accent else p.muted
                    )
                }
            }
        }
        if (displayedKeys.isEmpty() && !lib.loading) {
            item {
                EmptyState("No playlists yet — tap New playlist or New shared playlist above.")
            }
        }
    }
    if (showCreate) {
        CreatePlaylistDialog(vm = vm, onDismiss = { showCreate = false })
    }
    if (showCreateShared) {
        CreateSharedPlaylistDialog(
            vm = vm,
            onDismiss = { showCreateShared = false },
            onCreated = { playlist ->
                showCreateShared = false
                playlist?.let { onOpenShared(it.id) }
            }
        )
    }
}

// ---------- create shared / add songs dialogs ----------

@Composable
fun CreateSharedPlaylistDialog(
    vm: AppViewModel,
    songs: List<Song> = emptyList(),
    label: String? = null,
    onDismiss: () -> Unit,
    onCreated: (SharedPlaylist?) -> Unit = {}
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New shared playlist", color = p.text) },
        text = {
            Column {
                Text(
                    "You and ${com.sillyplayer.app.data.AppConfig.partnerLabel} both see it and can add songs." +
                        if (songs.isNotEmpty()) {
                            " It will start with ${songs.size} songs" +
                                (label?.let { " from $it" } ?: "") + "."
                        } else "",
                    color = p.muted, fontSize = 14.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    colors = textFieldColors(p)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    vm.createSharedPlaylist(name.trim(), songs) { onCreated(it) }
                }
            }) { Text("Create", color = p.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.muted) }
        },
        containerColor = p.surface
    )
}

/** Search the library and tap songs to add them (shared detail). */
@Composable
fun AddSongsSearchDialog(
    vm: AppViewModel,
    playlistName: String,
    onAdd: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun runSearch() {
        if (query.isBlank() || busy) return
        busy = true
        scope.launch {
            when (val r = vm.searchAll(query)) {
                is ApiResult.Ok -> {
                    results = r.value.third
                    searched = true
                }
                is ApiResult.Err -> vm.showMessage("Search failed (${r.code}): ${r.message}")
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add songs to $playlistName", color = p.text) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search songs") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = p.muted)
                    },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { runSearch() }
                    ),
                    colors = textFieldColors(p),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { runSearch() },
                    enabled = query.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.accent, contentColor = p.onAccent
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) { Text(if (busy) "Searching…" else "Search") }
                Spacer(Modifier.height(8.dp))
                when {
                    results.isNotEmpty() -> LazyColumn(Modifier.height(300.dp)) {
                        items(results, key = { it.id ?: it.displayTitle }) { song ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAdd(song) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverImage(
                                    vm.repo.artworkUrlFor(song, 200), song.displayAlbum,
                                    Modifier.size(44.dp), decodePx = 200
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        song.displayTitle, color = p.text, fontSize = 14.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        song.displayArtist, color = p.muted, fontSize = 12.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    Icons.Default.Add, contentDescription = "Add",
                                    tint = p.accent
                                )
                            }
                        }
                    }
                    searched && !busy -> Text(
                        "No songs found for \"$query\".",
                        color = p.muted, fontSize = 14.sp
                    )
                    else -> Text(
                        "Search, then tap a song to add it. It shows who added it.",
                        color = p.muted, fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = p.accent) }
        },
        containerColor = p.surface
    )
}

// ---------- shared playlist detail ----------

@Composable
fun SharedPlaylistDetailScreen(vm: AppViewModel, sharedId: String, onBack: () -> Unit) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    var playlist by remember { mutableStateOf<SharedPlaylist?>(null) }
    var loadError by remember { mutableStateOf<AppError?>(null) }
    var loading by remember { mutableStateOf(true) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showAddSongs by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var addSong by remember { mutableStateOf<Song?>(null) }
    val dlState by vm.downloads.state.collectAsState()
    val scope = rememberCoroutineScope()

    // Local entry order for drag reorder; re-synced on load.
    var entryOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var draggingEntry by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val rowHeightDp = if (car) 96.dp else 84.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeightDp.toPx() }

    fun applyLoaded(loaded: SharedPlaylist) {
        playlist = loaded
        entryOrder = loaded.entries.map { it.entryId }
    }

    fun reload() {
        loading = true
        loadError = null
        scope.launch {
            when (val r = vm.loadSharedPlaylist(sharedId)) {
                is ApiResult.Ok -> applyLoaded(r.value)
                is ApiResult.Err -> loadError = AppError(r.code, r.message)
            }
            loading = false
        }
    }

    LaunchedEffect(sharedId) { reload() }

    val coverLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            vm.uploadSharedCover(sharedId, uri) { updated ->
                updated?.let { applyLoaded(it) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        when {
            loading && playlist == null -> Box(
                Modifier.fillMaxSize(), contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(color = p.accent) }
            loadError != null && playlist == null -> ErrorBox(
                error = loadError!!, serverHost = vm.repo.serverHost(),
                onRetry = { reload() }
            )
            playlist == null -> EmptyState(
                "Shared playlist could not be loaded.",
                modifier = Modifier.fillMaxSize(), onRetry = { reload() }
            )
            else -> {
                val pl = playlist!!
                val coverUrl = vm.repo.sharedCoverUrl(pl.summary.coverUrl)
                val entryById = pl.entries.associateBy { it.entryId }
                val orderedEntries = entryOrder.mapNotNull { entryById[it] }
                    .ifEmpty { pl.entries }
                val songs = orderedEntries.map { it.song }

                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(if (car) 128.dp else 96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { coverLauncher.launch("image/*") }
                    ) {
                        if (coverUrl != null) {
                            CoverImage(
                                coverUrl, pl.name,
                                Modifier.matchParentSize(), decodePx = 400
                            )
                        } else {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Groups, contentDescription = null,
                                    tint = p.onAccent, modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(p.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Image, contentDescription = "Change cover",
                                tint = p.accent, modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pl.name, color = p.text, fontSize = 22.sp)
                        Text(
                            "Shared playlist · ${countLabel(pl.entries.size, "song")}",
                            color = p.muted, fontSize = 14.sp
                        )
                        pl.summary.createdBy?.let {
                            Text("Created by $it", color = p.muted, fontSize = 13.sp)
                        }
                        Row {
                            TextButton(onClick = { coverLauncher.launch("image/*") }) {
                                Text("Change cover", color = p.accent, fontSize = 13.sp)
                            }
                            if (coverUrl != null) {
                                TextButton(onClick = {
                                    vm.deleteSharedCover(sharedId) { updated ->
                                        updated?.let { applyLoaded(it) }
                                    }
                                }) {
                                    Text("Remove cover", color = p.muted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                    IconButton(onClick = { renameText = pl.name; showRename = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = p.muted)
                    }
                    IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = p.muted)
                    }
                }
                DetailActionButtons(
                    onPlayAll = { vm.player.playQueue(songs, 0, queueArtUrl = coverUrl) },
                    onPlayNext = { vm.playNextAll(songs, pl.name) },
                    onAddToQueue = { vm.queueAll(songs, pl.name) },
                    onDownload = { vm.downloadSongs(songs, pl.name) },
                    downloadLabel = "Download playlist"
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { showAddSongs = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.card, contentColor = p.text
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = p.accent)
                        Spacer(Modifier.width(6.dp))
                        Text("Add songs")
                    }
                    Button(
                        onClick = { reload() },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.card, contentColor = p.text
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Refresh")
                    }
                }
                Text(
                    "Long-press ≡ to reorder. Songs show who added them.",
                    color = p.muted, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                if (orderedEntries.isEmpty()) {
                    EmptyState(
                        "No songs yet. Tap Add songs, or use Add to playlist on any song.",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        itemsIndexed(
                            orderedEntries,
                            key = { _, entry -> entry.entryId }
                        ) { index, entry ->
                            val isDragging = draggingEntry == entry.entryId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeightDp)
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .offset {
                                        IntOffset(
                                            0,
                                            if (isDragging) dragOffsetPx.roundToInt() else 0
                                        )
                                    }
                                    .background(if (isDragging) p.card else Color.Transparent),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.weight(1f)) {
                                    SongRow(
                                        entry.song,
                                        vm.repo.artworkUrlFor(entry.song, 200),
                                        vm.settings.showFlacBadge,
                                        onClick = {
                                            vm.player.playQueue(
                                                songs, index, queueArtUrl = coverUrl
                                            )
                                        },
                                        onLike = { vm.toggleStar(entry.song) },
                                        onAddToPlaylist = { addSong = entry.song },
                                        onPlayNext = { vm.playNext(entry.song) },
                                        onAddToQueue = { vm.queueSong(entry.song) },
                                        onStartRadio = { vm.startSmartRadioFromSong(entry.song) },
                                        downloadState = vm.downloadStateFor(entry.song, dlState),
                                        onDownload = { vm.downloadSong(entry.song) },
                                        onRemoveDownload = { vm.removeDownload(entry.song) },
                                        extraLine = entry.addedBy?.let { "added by $it" }
                                    )
                                }
                                IconButton(onClick = {
                                    vm.removeSongFromShared(sharedId, entry.entryId) { updated ->
                                        updated?.let { applyLoaded(it) }
                                    }
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Remove from shared playlist",
                                        tint = p.muted
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .pointerInput(entry.entryId) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggingEntry = entry.entryId
                                                    dragOffsetPx = 0f
                                                },
                                                onDragEnd = {
                                                    vm.reorderShared(sharedId, entryOrder) { updated ->
                                                        if (updated != null) {
                                                            applyLoaded(updated)
                                                        } else {
                                                            reload()
                                                        }
                                                    }
                                                    draggingEntry = null
                                                    dragOffsetPx = 0f
                                                },
                                                onDragCancel = {
                                                    draggingEntry = null
                                                    dragOffsetPx = 0f
                                                    reload()
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetPx += dragAmount.y
                                                    val currentIndex =
                                                        entryOrder.indexOf(entry.entryId)
                                                    if (currentIndex >= 0) {
                                                        val target = (currentIndex +
                                                            (dragOffsetPx / rowHeightPx).roundToInt())
                                                            .coerceIn(0, entryOrder.size - 1)
                                                        if (target != currentIndex) {
                                                            val moved = entryOrder.toMutableList()
                                                            moved.removeAt(currentIndex)
                                                            moved.add(target, entry.entryId)
                                                            entryOrder = moved
                                                            dragOffsetPx -=
                                                                (target - currentIndex) * rowHeightPx
                                                        }
                                                    }
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.DragHandle,
                                        contentDescription = "Long-press and drag to reorder",
                                        tint = if (isDragging) p.accent else p.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename shared playlist", color = p.text) },
            text = {
                OutlinedTextField(
                    value = renameText, onValueChange = { renameText = it },
                    label = { Text("Name") }, singleLine = true,
                    colors = textFieldColors(p)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRename = false
                    if (renameText.isNotBlank()) {
                        vm.renameSharedPlaylist(sharedId, renameText.trim()) { updated ->
                            updated?.let { applyLoaded(it) }
                        }
                    }
                }) { Text("Save", color = p.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) {
                    Text("Cancel", color = p.muted)
                }
            },
            containerColor = p.surface
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete shared playlist?", color = p.text) },
            text = {
                Text(
                    "This deletes it for both of you. The songs stay in your library.",
                    color = p.text
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    vm.deleteSharedPlaylist(sharedId) { onBack() }
                }) { Text("Delete", color = Color(0xFFFF8A80)) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text("Cancel", color = p.muted)
                }
            },
            containerColor = p.surface
        )
    }
    if (showAddSongs) {
        AddSongsSearchDialog(
            vm = vm,
            playlistName = playlist?.name ?: "shared playlist",
            onAdd = { song ->
                vm.addSongsToShared(sharedId, listOf(song), playlist?.name) { updated ->
                    updated?.let { applyLoaded(it) }
                }
            },
            onDismiss = { showAddSongs = false }
        )
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}
