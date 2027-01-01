package com.sillyplayer.app.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Image
import com.sillyplayer.app.data.PlaylistOrdering
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Groups
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.Album
import com.sillyplayer.app.data.SongSort
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.Artist
import com.sillyplayer.app.data.Mood
import com.sillyplayer.app.data.Playlist
import com.sillyplayer.app.data.Song
import kotlinx.coroutines.launch

// ---------- Setup ----------

@Composable
fun SetupScreen(vm: AppViewModel, onConnected: () -> Unit) {
    val p = LocalPalette.current
    var server by remember { mutableStateOf(vm.creds.serverUrl) }
    var user by remember { mutableStateOf(vm.creds.username) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Text("Navidrome Player", color = p.accent, fontSize = 28.sp)
        Spacer(Modifier.height(8.dp))
        Text("Connect to your server", color = p.text, fontSize = 18.sp)
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = server, onValueChange = { server = it },
            label = { Text("Server address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = textFieldColors(p)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = user, onValueChange = { user = it },
            label = { Text("Username") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = textFieldColors(p)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = pass, onValueChange = { pass = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            colors = textFieldColors(p)
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                busy = true
                localError = null
                vm.connectAndSave(server, user, pass) { ok, err ->
                    busy = false
                    if (ok) onConnected() else localError = err
                }
            },
            enabled = !busy && server.isNotBlank() && user.isNotBlank() && pass.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (busy) CircularProgressIndicator(color = p.onAccent, modifier = Modifier.size(22.dp))
            else Text("Connect", fontSize = 16.sp)
        }
        if (localError != null) {
            Spacer(Modifier.height(16.dp))
            Text(localError!!, color = Color(0xFFFF8A80), fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text("Uses the Subsonic API. Your password stays on your phone.", color = p.muted, fontSize = 12.sp)
    }
}

@Composable
fun textFieldColors(p: Palette) = TextFieldDefaults.colors(
    focusedContainerColor = p.surface,
    unfocusedContainerColor = p.surface,
    focusedTextColor = p.text,
    unfocusedTextColor = p.text,
    focusedLabelColor = p.accent,
    unfocusedLabelColor = p.muted,
    focusedIndicatorColor = p.accent,
    unfocusedIndicatorColor = p.muted
)

/** Centered "nothing here" state. Every list screen uses this (or ErrorBox)
 *  so an empty result never renders as a blank screen — the Artists bug. */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = p.muted, fontSize = 15.sp, textAlign = TextAlign.Center)
            if (onRetry != null) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    shape = RoundedCornerShape(20.dp)
                ) { Text("Retry") }
            }
        }
    }
}

// ---------- Home ----------

/** "Good morning/afternoon/evening" (+ baked owner name, personal flavor). v2.5
 *  always said evening, whatever the time. */
private fun greetingForHour(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val part = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    return if (com.sillyplayer.app.data.AppConfig.ownerName.isBlank()) part
        else "$part, ${com.sillyplayer.app.data.AppConfig.ownerName}"
}

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onOpenPlaylist: (String) -> Unit,
    onOpenListenTogether: () -> Unit = {},
    onOpenShared: (String) -> Unit = {},
    onOpenRadio: () -> Unit = {},
    onOpenDuet: () -> Unit = {},
    onOpenAddMusic: () -> Unit = {}
) {
    val p = LocalPalette.current
    val home by vm.home.collectAsState()
    val theme by vm.theme.collectAsState()
    val isTva = theme == AppThemeId.TVA
    val dlState by vm.downloads.state.collectAsState()
    // NOTE: do not collect vm.player.state here. v2.2 did (and never used
    // it), so the whole Home list recomposed on every 500 ms position tick
    // while music played — a steady lag source.
    var addSong by remember { mutableStateOf<Song?>(null) }
    // v3.3 car layout: grids + two-column song rows use the width.
    val car = LocalCarLayout.current
    val contentW = carContentWidthDp()
    val songCols = CarLayoutMath.songColumns(contentW, car)

    val sharedData by vm.shared.collectAsState()
    LaunchedEffect(Unit) { vm.refreshHome(); vm.refreshShared() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            // v2.2: with the TVA theme the Home header carries the TVA
            // identity (drawn retro clock emblem + TVA mark, as in the TVA
            // home mockup). Other themes keep the plain greeting.
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isTva) {
                    Text("TVA", color = Color(0xFFFF9A3D), fontSize = 20.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    greetingForHour(),
                    color = p.text,
                    fontSize = 24.sp,
                    modifier = Modifier.weight(1f)
                )
                if (isTva) {
                    TvaClockEmblem(diameter = 40.dp)
                } else {
                    // v2.6: each new theme gets its motif in the header,
                    // like the TVA clock. Old themes draw nothing here.
                    ThemeMotifIcon(theme, Modifier.size(42.dp))
                }
            }
        }
        item {
            val surpriseLoading by vm.surpriseLoading.collectAsState()
            if (car) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SurpriseMeCard(
                            loading = surpriseLoading,
                            onTap = { vm.surpriseMix() },
                            onLongPress = { vm.surpriseAlbum() }
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        ListenTogetherCard(vm, onOpen = onOpenListenTogether)
                    }
                }
            } else {
                SurpriseMeCard(
                    loading = surpriseLoading,
                    onTap = { vm.surpriseMix() },
                    onLongPress = { vm.surpriseAlbum() }
                )
            }
        }
        // v3.2 Listen Together: lobby entry (start / tap into a live session).
        if (!car) {
            item { ListenTogetherCard(vm, onOpen = onOpenListenTogether) }
        }
        // v4.1 Smart Radio tile + Duet Stats entry.
        item { SmartRadioCard(vm) }
        item { DuetEntryCard(vm, onOpenDuet) }
        // v3.0 Moods: same tiles as Android Auto, tap plays a queue.
        item { SectionHeader("Moods") }
        item {
            val moodLoading by vm.moodLoading.collectAsState()
            if (car) {
                // Big square tiles in a grid — same identity as the
                // Android Auto Moods screen, sized to the panel.
                val cols = CarLayoutMath.moodColumns(contentW, car)
                val tileW = ((contentW - 32 - (cols - 1) * 12) / cols).dp
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Mood.entries.chunked(cols).forEach { rowMoods ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowMoods.forEach { mood ->
                                MoodCard(
                                    mood = mood,
                                    loading = moodLoading == mood,
                                    tileWidth = tileW,
                                    tileHeight = (tileW.value * 0.82f).dp,
                                    onTap = { vm.playMood(mood) }
                                )
                            }
                        }
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(Mood.entries, key = { it.id }) { mood ->
                        MoodCard(
                            mood = mood,
                            loading = moodLoading == mood,
                            onTap = { vm.playMood(mood) }
                        )
                    }
                }
            }
        }
        // v3.9: shared playlists + Free Radio (backend-fed, degrade alone).
        item { SharedPlaylistsHomeRow(vm, onOpenShared) }
        item { RadioHomeRow(vm, onOpenRadio) }
        // v4.4: Add music downloader entry + Recently Added (tap to play).
        item { AddMusicHomeCard(vm, onOpenAddMusic) }
        recentlyAddedSection(vm, home, dlState, songCols) { addSong = it }
        // v3.0: spinner/error only when there is nothing cached to show;
        // a refresh on slow mobile data keeps the loaded Home visible.
        if (home.loading && home.discovery.isEmpty() && home.recent.isEmpty() && home.quickPicks.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) } }
        } else if (home.error != null && home.discovery.isEmpty() && home.recent.isEmpty() && home.quickPicks.isEmpty()) {
            item {
                ErrorBox(error = home.error!!, serverHost = vm.repo.serverHost(), onRetry = { vm.refreshHome(force = true) })
            }
        } else if (home.discovery.isEmpty() && home.recent.isEmpty() && home.quickPicks.isEmpty()) {
            item {
                EmptyState(
                    "Nothing here yet. Play something from the Library and it will show up here.",
                    onRetry = { vm.refreshHome(force = true) }
                )
            }
        } else {
            if (home.discovery.isNotEmpty()) {
                item { SectionHeader("Discovery Discovery") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(home.discovery, key = { i, it -> "${it.playlist.id ?: it.playlist.displayName}#$i" }) { _, card ->
                            // Real count + first track's cover from the full
                            // getPlaylist fetch (the header alone has neither).
                            PlaylistCard(
                                card.playlist.copy(songCount = card.songCount),
                                card.playlist.id?.let { sharedData.playlistCovers[it] } ?: card.artUrl,
                                cardWidth = if (car) 190.dp else 150.dp
                            ) {
                                card.playlist.id?.let(onOpenPlaylist)
                            }
                        }
                    }
                }
            }
            if (home.recent.isNotEmpty()) {
                item {
                    SectionHeader(
                        "Recently played",
                        trailing = if (isTva) {
                            { TvaClockEmblem(diameter = 22.dp) }
                        } else {
                            null
                        }
                    )
                }
                songRows(vm, home.recent, dlState, songCols, "recent",
                    onSongClick = { index, _ -> vm.player.playQueue(home.recent, index) },
                    onAddToPlaylist = { addSong = it })
            }
            if (home.quickPicks.isNotEmpty()) {
                item { SectionHeader("Quick picks") }
                songRows(vm, home.quickPicks, dlState, songCols, "quick",
                    onSongClick = { index, _ -> vm.player.playQueue(home.quickPicks, index) },
                    onAddToPlaylist = { addSong = it })
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}

// ---------- Discovery ----------

@Composable
fun DiscoveryScreen(vm: AppViewModel, onOpenPlaylist: (String) -> Unit) {
    val p = LocalPalette.current
    val sharedData by vm.shared.collectAsState()
    val home by vm.home.collectAsState()
    val liked by vm.liked.collectAsState()
    val discovery by vm.discovery.collectAsState()
    val dlState by vm.downloads.state.collectAsState()
    var addSong by remember { mutableStateOf<Song?>(null) }
    val car = LocalCarLayout.current
    val songCols = CarLayoutMath.songColumns(carContentWidthDp(), car)

    // Picks live in the ViewModel (cached per seed artist). v2.2 computed
    // them in this composition — up to 79 sequential album fetches,
    // cancelled and restarted on every tab switch.
    val seed = home.recent.firstOrNull() ?: liked.firstOrNull()
    LaunchedEffect(seed?.id) { vm.loadDiscovery(seed) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Text("Made for you", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
        }
        if (home.discovery.isNotEmpty()) {
            item { SectionHeader("Discovery Discovery") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(home.discovery, key = { i, it -> "${it.playlist.id ?: it.playlist.displayName}#$i" }) { _, card ->
                        PlaylistCard(
                            card.playlist.copy(songCount = card.songCount), card.artUrl,
                            cardWidth = if (car) 190.dp else 150.dp
                        ) {
                            card.playlist.id?.let(onOpenPlaylist)
                        }
                    }
                }
            }
        }
        if (discovery.loading && discovery.songs.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) } }
        }
        if (discovery.songs.isNotEmpty()) {
            item { SectionHeader(discovery.label ?: "More like this") }
            songRows(vm, discovery.songs, dlState, songCols, "discovery",
                onSongClick = { index, _ -> vm.player.playQueue(discovery.songs, index) },
                onAddToPlaylist = { addSong = it })
        }
        if (liked.isNotEmpty()) {
            item { SectionHeader("Because you liked ${liked.first().displayArtist}") }
            songRows(vm, liked.take(10), dlState, songCols, "liked10",
                onSongClick = { index, _ -> vm.player.playQueue(liked, index) },
                onAddToPlaylist = { addSong = it })
        }
        if (home.discovery.isEmpty() && discovery.songs.isEmpty() && liked.isEmpty() && !discovery.loading) {
            item {
                EmptyState("Play or like a few songs and recommendations will show up here.")
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}

// ---------- Library ----------

@Composable
fun LibraryScreen(
    vm: AppViewModel,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenLiked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenShared: (String) -> Unit = {}
) {
    val p = LocalPalette.current
    val lib by vm.library.collectAsState()
    val songsData by vm.songs.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) } // 0 artists, 1 albums, 2 songs, 3 playlists, 4 radio
    val dlState by vm.downloads.state.collectAsState()
    var addSong by remember { mutableStateOf<Song?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    val car = LocalCarLayout.current
    val contentW = carContentWidthDp()
    val songCols = CarLayoutMath.songColumns(contentW, car)

    LaunchedEffect(Unit) { vm.refreshLibrary(); vm.refreshShared() }
    // Songs load once into the ViewModel and stay cached; v2.2 re-ran
    // hundreds of sequential fetches on every visit to this tab.
    var songsSort by remember { mutableStateOf(vm.settings.sortFor("songs")) }
    var songsSeed by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(tab) { if (tab == 2) vm.loadAllSongs() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Artists", "Albums", "Songs", "Playlists", "Radio").forEachIndexed { i, label ->
                val selected = tab == i
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (car) 58.dp else 48.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) p.accent else p.card)
                        .clickable { tab = i }
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label, color = if (selected) p.onAccent else p.text,
                        fontSize = if (car) 16.sp else 13.sp, maxLines = 1, softWrap = false
                    )
                }
            }
        }
        // Only Artists/Albums gate on the library load. Playlists always
        // renders so Downloads and Liked Songs stay reachable offline even
        // when the server load failed (v2.2 showed the error box instead).
        when (tab) {
            0, 1 -> {
                // v3.0: keep cached artists/albums visible during a
                // refresh; spinner/error only on a cold, empty load.
                val hasContent = lib.artists.isNotEmpty() || lib.albums.isNotEmpty()
                if (lib.loading && !hasContent) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
                } else if (lib.error != null && !hasContent) {
                    ErrorBox(error = lib.error!!, serverHost = vm.repo.serverHost(), onRetry = { vm.refreshLibrary(force = true) })
                } else if (tab == 0) {
                    if (lib.artists.isEmpty()) {
                        EmptyState(
                            "No artists found. If your music is on the server, tap Retry.",
                            modifier = Modifier.fillMaxSize(),
                            onRetry = { vm.refreshLibrary(force = true) }
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                            val artistChunks = lib.artists.chunked(songCols)
                            itemsIndexed(artistChunks, key = { i, _ -> "artists#$i" }) { _, chunk ->
                                Row {
                                    chunk.forEach { artist ->
                                        Row(
                                            modifier = Modifier.weight(1f)
                                                .clickable { artist.id?.let(onOpenArtist) }
                                                .padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CoverImage(vm.repo.coverArtUrl(artist.coverArt, 200), artist.name, Modifier.size(if (car) 64.dp else 52.dp), decodePx = 200)
                                            Spacer(Modifier.width(12.dp))
                                            Column {
                                                Text(artist.name ?: "Unknown artist", color = p.text, fontSize = if (car) 17.sp else 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                                Text(countLabel(artist.albumCount ?: 0, "album"), color = p.muted, fontSize = if (car) 14.sp else 13.sp)
                                            }
                                        }
                                    }
                                    repeat(songCols - chunk.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                } else {
                    if (lib.albums.isEmpty()) {
                        EmptyState(
                            "No albums found. If your music is on the server, tap Retry.",
                            modifier = Modifier.fillMaxSize(),
                            onRetry = { vm.refreshLibrary(force = true) }
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(CarLayoutMath.gridColumns(contentW, car)),
                            contentPadding = PaddingValues(16.dp, bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(lib.albums, key = { i, it -> "${it.id ?: it.name ?: ""}#$i" }) { _, album ->
                                AlbumCard(
                                    album, vm.repo.artworkUrlForAlbum(album, 400),
                                    cardWidth = ((contentW - 32 -
                                        (CarLayoutMath.gridColumns(contentW, car) - 1) * 12) /
                                        CarLayoutMath.gridColumns(contentW, car)).dp
                                ) { album.id?.let(onOpenAlbum) }
                            }
                        }
                    }
                }
            }
            2 -> {
                when {
                    songsData.loading && songsData.songs.isEmpty() ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
                    songsData.error != null && songsData.songs.isEmpty() ->
                        ErrorBox(error = songsData.error!!, serverHost = vm.repo.serverHost(), onRetry = { vm.loadAllSongs(force = true) })
                    songsData.songs.isEmpty() ->
                        EmptyState(
                            "No songs found. If your music is on the server, tap Retry.",
                            modifier = Modifier.fillMaxSize(),
                            onRetry = { vm.loadAllSongs(force = true) }
                        )
                    else -> Column {
                        val displayedSongs = remember(songsData.songs, songsSort, songsSeed) {
                            songsData.songs.sortedFor(songsSort, songsSeed)
                        }
                        SortBar(
                            sort = songsSort,
                            onSortChange = { songsSort = it; vm.settings.setSortFor("songs", it) },
                            onRandomize = { songsSort = SongSort.RANDOM; songsSeed = System.nanoTime() }
                        )
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 96.dp)) {
                        if (songsData.capped) {
                            item {
                                Text(
                                    "Showing the first ${songsData.songs.size} songs.",
                                    color = p.muted, fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        songRows(vm, displayedSongs, dlState, songCols, "songs",
                            onSongClick = { index, _ -> vm.player.playQueue(displayedSongs, index) },
                            onAddToPlaylist = { addSong = it })
                        }
                    }
                }
            }
            3 -> PlaylistsTabContent(
                vm = vm,
                onOpenPlaylist = onOpenPlaylist,
                onOpenShared = onOpenShared,
                onOpenLiked = onOpenLiked,
                onOpenDownloads = onOpenDownloads
            )
            else -> RadioScreen(vm)
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
    if (showCreate) {
        CreatePlaylistDialog(vm = vm, onDismiss = { showCreate = false })
    }
}


/**
 * Play all / Play next / Add to queue / Download for album & playlist
 * detail. Phone: stacked full-width buttons (unchanged). Car: one row
 * of four big buttons so the song list starts higher on the short
 * head-unit screen.
 */
@Composable
fun DetailActionButtons(
    onPlayAll: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: () -> Unit,
    downloadLabel: String
) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    if (car) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onPlayAll,
                modifier = Modifier.weight(1.2f).height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play all", fontSize = 16.sp, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = onPlayNext,
                modifier = Modifier.weight(1f).height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play next", fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = onAddToQueue,
                modifier = Modifier.weight(1f).height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.QueueMusic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add to queue", fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = onDownload,
                modifier = Modifier.weight(1f).height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Download", fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
        }
    } else {
        Button(
            onClick = onPlayAll,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Play all")
        }
        Spacer(Modifier.height(8.dp))
        // v3.1: queue the whole list without interrupting playback.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPlayNext,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play next")
            }
            Button(
                onClick = onAddToQueue,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.QueueMusic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add to queue")
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onDownload,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.Download, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(downloadLabel)
        }
    }
}

// ---------- Playlist detail ----------

@Composable
fun PlaylistDetailScreen(vm: AppViewModel, playlistId: String, onBack: () -> Unit) {
    val p = LocalPalette.current
    var playlist by remember { mutableStateOf<Playlist?>(null) }
    var loadError by remember { mutableStateOf<AppError?>(null) }
    var loading by remember { mutableStateOf(true) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val dlState by vm.downloads.state.collectAsState()
    var renameText by remember { mutableStateOf("") }
    var plSort by remember { mutableStateOf(vm.settings.sortFor("playlist")) }
    var plSeed by remember { mutableLongStateOf(System.nanoTime()) }
    var addSong by remember { mutableStateOf<Song?>(null) }
    val sharedData by vm.shared.collectAsState()
    val coverLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) vm.uploadPlaylistCover(playlistId, uri) }
    // Lifecycle-bound scope: leaving the screen cancels the load, and the
    // repository now rethrows cancellation instead of reporting SRV-001.
    // v2.2 used an unmanaged CoroutineScope that outlived the screen.
    val scope = rememberCoroutineScope()

    fun reload() {
        loading = true
        loadError = null
        scope.launch {
            when (val r = vm.loadPlaylist(playlistId)) {
                is ApiResult.Ok -> playlist = r.value
                is ApiResult.Err -> loadError = AppError(r.code, r.message)
            }
            loading = false
        }
    }

    LaunchedEffect(playlistId) { reload(); vm.refreshShared() }

    Column(modifier = Modifier.fillMaxSize()) {
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
        } else if (loadError != null) {
            ErrorBox(error = loadError!!, serverHost = vm.repo.serverHost(), onRetry = { reload() })
        } else if (playlist == null) {
            EmptyState("Playlist could not be loaded.", modifier = Modifier.fillMaxSize(), onRetry = { reload() })
        } else {
            val pl = playlist!!
            // Indexed pairs: sorting/randomizing changes display order, but
            // remove-from-playlist must still address the song's real index
            // on the server.
            val displayedPairs = remember(pl.song, plSort, plSeed) {
                pl.song.orEmpty().withIndex().toList().sortedFor(plSort, plSeed) { it.value }
            }
            val displayedSongs = remember(displayedPairs) { displayedPairs.map { it.value } }
            val customCover = sharedData.playlistCovers[playlistId]
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(if (LocalCarLayout.current) 128.dp else 96.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { coverLauncher.launch("image/*") }
                ) {
                    CoverImage(
                        customCover ?: vm.repo.coverArtUrl(pl.coverArt, 400),
                        pl.displayName, Modifier.matchParentSize(), decodePx = 400
                    )
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape).background(p.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Image, contentDescription = "Change cover", tint = p.accent, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(pl.displayName, color = p.text, fontSize = 22.sp)
                    Text(countLabel(pl.song?.size ?: pl.songCount ?: 0, "song"), color = p.muted, fontSize = 14.sp)
                    Row {
                        TextButton(onClick = { coverLauncher.launch("image/*") }) {
                            Text("Change cover", color = p.accent, fontSize = 13.sp)
                        }
                        if (customCover != null) {
                            TextButton(onClick = { vm.deletePlaylistCover(playlistId) }) {
                                Text("Remove cover", color = p.muted, fontSize = 13.sp)
                            }
                        }
                    }
                }
                IconButton(onClick = { renameText = pl.displayName; showRename = true }) {
                    Icon(Icons.Default.Edit, contentDescription = "Rename", tint = p.muted)
                }
                IconButton(onClick = { showDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = p.muted)
                }
            }
            DetailActionButtons(
                onPlayAll = { vm.player.playQueue(displayedSongs, 0, queueArtUrl = customCover) },
                onPlayNext = { vm.playNextAll(displayedSongs, pl.displayName) },
                onAddToQueue = { vm.queueAll(displayedSongs, pl.displayName) },
                onDownload = { vm.downloadPlaylist(playlistId) },
                downloadLabel = "Download playlist"
            )
            Spacer(Modifier.height(8.dp))
            if (!pl.song.isNullOrEmpty()) {
                SortBar(
                    sort = plSort,
                    onSortChange = { plSort = it; vm.settings.setSortFor("playlist", it) },
                    onRandomize = { plSort = SongSort.RANDOM; plSeed = System.nanoTime() }
                )
            }
            if (pl.song.isNullOrEmpty()) {
                EmptyState("No songs in this playlist yet.", modifier = Modifier.fillMaxSize())
            } else {
                val songCols = CarLayoutMath.songColumns(
                    carContentWidthDp(), LocalCarLayout.current
                )
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    val pairChunks = displayedPairs.withIndex().chunked(songCols)
                    itemsIndexed(pairChunks, key = { i, _ -> "plpairs#$i" }) { _, chunk ->
                        Row {
                            chunk.forEach { (index, pair) ->
                                val song = pair.value
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.weight(1f)) {
                                        SongRow(
                                            song, vm.repo.artworkUrlFor(song, 200), vm.settings.showFlacBadge,
                                            onClick = { vm.player.playQueue(displayedSongs, index, queueArtUrl = customCover) },
                                            onLike = { vm.toggleStar(song) },
                                            onAddToPlaylist = { addSong = song },
                                            onPlayNext = { vm.playNext(song) },
                                            onAddToQueue = { vm.queueSong(song) },
                                            onStartRadio = { vm.startSmartRadioFromSong(song) },
                                            downloadState = vm.downloadStateFor(song, dlState),
                                            onDownload = { vm.downloadSong(song) },
                                            onRemoveDownload = { vm.removeDownload(song) }
                                        )
                                    }
                                    IconButton(onClick = {
                                        vm.removeSongFromPlaylist(playlistId, pair.index) { reload() }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove from playlist", tint = p.muted)
                                    }
                                }
                            }
                            repeat(songCols - chunk.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename playlist", color = p.text) },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Name") }, singleLine = true, colors = textFieldColors(p))
            },
            confirmButton = {
                TextButton(onClick = {
                    showRename = false
                    vm.renamePlaylist(playlistId, renameText) { reload() }
                }) { Text("Save", color = p.accent) }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("Cancel", color = p.muted) } },
            containerColor = p.surface
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete playlist?", color = p.text) },
            text = { Text("This removes the playlist from the server. The songs stay in your library.", color = p.text) },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    vm.deletePlaylist(playlistId) { onBack() }
                }) { Text("Delete", color = Color(0xFFFF8A80)) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel", color = p.muted) } },
            containerColor = p.surface
        )
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}

// ---------- Liked songs ----------

@Composable
fun LikedScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val liked by vm.liked.collectAsState()
    val dlState by vm.downloads.state.collectAsState()
    var addSong by remember { mutableStateOf<Song?>(null) }

    var likedSort by remember { mutableStateOf(vm.settings.sortFor("liked")) }
    var likedSeed by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(Unit) { vm.refreshLiked() }

    Column(modifier = Modifier.fillMaxSize()) {
        Text("Liked Songs", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(16.dp))
        if (liked.isNotEmpty()) {
            SortBar(
                sort = likedSort,
                onSortChange = { likedSort = it; vm.settings.setSortFor("liked", it) },
                onRandomize = { likedSort = SongSort.RANDOM; likedSeed = System.nanoTime() }
            )
        }
        if (liked.isEmpty()) {
            EmptyState("Tap the heart on any song to like it.", modifier = Modifier.fillMaxSize())
        } else {
            val displayedLiked = remember(liked, likedSort, likedSeed) { liked.sortedFor(likedSort, likedSeed) }
            val songCols = CarLayoutMath.songColumns(carContentWidthDp(), LocalCarLayout.current)
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                songRows(vm, displayedLiked, dlState, songCols, "liked",
                    onSongClick = { index, _ -> vm.player.playQueue(displayedLiked, index) },
                    onAddToPlaylist = { addSong = it })
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}

// ---------- Album / Artist detail ----------

@Composable
fun AlbumDetailScreen(vm: AppViewModel, albumId: String) {
    val p = LocalPalette.current
    var albumSort by remember { mutableStateOf(vm.settings.sortFor("album")) }
    var albumSeed by remember { mutableLongStateOf(System.nanoTime()) }
    var album by remember { mutableStateOf<Album?>(null) }
    val dlState by vm.downloads.state.collectAsState()
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<AppError?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var addSong by remember { mutableStateOf<Song?>(null) }
    var addAlbum by remember { mutableStateOf(false) }

    // One getAlbum call: Navidrome returns the songs inside the album
    // object, so v2.2's second getAlbumSongs call was a duplicate fetch.
    LaunchedEffect(albumId, reloadTick) {
        loading = true
        loadError = null
        when (val r = vm.loadAlbum(albumId)) {
            is ApiResult.Ok -> album = r.value
            is ApiResult.Err -> loadError = AppError(r.code, r.message)
        }
        loading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
        } else if (loadError != null) {
            ErrorBox(error = loadError!!, serverHost = vm.repo.serverHost(), onRetry = { reloadTick++ })
        } else {
            val songs = album?.song.orEmpty()
            val displayedAlbumSongs = remember(songs, albumSort, albumSeed) { songs.sortedFor(albumSort, albumSeed) }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(album?.let { vm.repo.artworkUrlForAlbum(it, 400) }, album?.name, Modifier.size(if (LocalCarLayout.current) 128.dp else 96.dp), decodePx = 400)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(album?.name ?: "Unknown album", color = p.text, fontSize = 22.sp)
                    Text(album?.artist ?: "", color = p.muted, fontSize = 14.sp)
                    Text(countLabel(songs.size, "song"), color = p.muted, fontSize = 14.sp)
                }
            }
            DetailActionButtons(
                onPlayAll = { vm.player.playQueue(displayedAlbumSongs, 0) },
                onPlayNext = { vm.playNextAll(displayedAlbumSongs, album?.name ?: "album") },
                onAddToQueue = { vm.queueAll(displayedAlbumSongs, album?.name ?: "album") },
                onDownload = { vm.downloadAlbum(albumId) },
                downloadLabel = "Download album"
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { addAlbum = true },
                enabled = songs.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = p.accent)
                Spacer(Modifier.width(8.dp))
                Text("Add album to playlist")
            }
            Spacer(Modifier.height(8.dp))
            if (songs.isNotEmpty()) {
                SortBar(
                    sort = albumSort,
                    onSortChange = { albumSort = it; vm.settings.setSortFor("album", it) },
                    onRandomize = { albumSort = SongSort.RANDOM; albumSeed = System.nanoTime() }
                )
            }
            if (songs.isEmpty()) {
                EmptyState("No songs in this album.", modifier = Modifier.fillMaxSize())
            } else {
                val songCols = CarLayoutMath.songColumns(carContentWidthDp(), LocalCarLayout.current)
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    songRows(vm, displayedAlbumSongs, dlState, songCols, "album",
                        onSongClick = { index, _ -> vm.player.playQueue(displayedAlbumSongs, index) },
                        onAddToPlaylist = { addSong = it })
                }
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
    if (addAlbum) {
        AddSongsToPlaylistDialog(
            vm = vm,
            songs = album?.song.orEmpty(),
            label = album?.name ?: "album",
            onDismiss = { addAlbum = false }
        )
    }
}

@Composable
fun ArtistDetailScreen(vm: AppViewModel, artistId: String, onOpenAlbum: (String) -> Unit) {
    val p = LocalPalette.current
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var name by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<AppError?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var artistSongsForPlaylist by remember { mutableStateOf<List<Song>?>(null) }

    LaunchedEffect(artistId, reloadTick) {
        loading = true
        loadError = null
        when (val r = vm.loadArtistDetail(artistId)) {
            is ApiResult.Ok -> {
                name = r.value.name ?: ""
                albums = r.value.album.orEmpty()
            }
            is ApiResult.Err -> loadError = AppError(r.code, r.message)
        }
        loading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(name, color = p.text, fontSize = 24.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { vm.shuffleArtist(artistId, name) },
                modifier = Modifier.weight(1f).height(if (LocalCarLayout.current) 58.dp else 50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Shuffle artist", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = {
                    vm.withArtistSongs(artistId, name) { songs ->
                        artistSongsForPlaylist = songs
                    }
                },
                modifier = Modifier.weight(1f).height(if (LocalCarLayout.current) 58.dp else 50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = p.accent)
                Spacer(Modifier.width(6.dp))
                Text("Add to playlist", maxLines = 1, softWrap = false)
            }
        }
        // v4.1: endless similar picks seeded by this artist.
        Button(
            onClick = { vm.startSmartRadioFromArtist(artistId, name) },
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(if (LocalCarLayout.current) 58.dp else 50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent)
            Spacer(Modifier.width(6.dp))
            Text("Smart Radio", maxLines = 1, softWrap = false)
        }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
        } else if (loadError != null) {
            ErrorBox(error = loadError!!, serverHost = vm.repo.serverHost(), onRetry = { reloadTick++ })
        } else if (albums.isEmpty()) {
            EmptyState("No albums for this artist.", modifier = Modifier.fillMaxSize())
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(
                    CarLayoutMath.gridColumns(carContentWidthDp(), LocalCarLayout.current)
                ),
                contentPadding = PaddingValues(16.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(albums, key = { i, it -> "${it.id ?: it.name ?: ""}#$i" }) { _, album ->
                    val artistContentW = carContentWidthDp()
                    val artistCols = CarLayoutMath.gridColumns(
                        artistContentW, LocalCarLayout.current
                    )
                    AlbumCard(
                        album, vm.repo.artworkUrlForAlbum(album, 400),
                        cardWidth = ((artistContentW - 32 - (artistCols - 1) * 12) / artistCols).dp
                    ) { album.id?.let(onOpenAlbum) }
                }
            }
        }
    }
    artistSongsForPlaylist?.let { songs ->
        AddSongsToPlaylistDialog(
            vm = vm, songs = songs, label = name,
            onDismiss = { artistSongsForPlaylist = null }
        )
    }
}

// ---------- Search ----------

@Composable
fun SearchScreen(vm: AppViewModel, onOpenArtist: (String) -> Unit, onOpenAlbum: (String) -> Unit) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    val dlState by vm.downloads.state.collectAsState()
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<AppError?>(null) }
    var addSong by remember { mutableStateOf<Song?>(null) }
    val scope = rememberCoroutineScope()
    val searchSongCols = CarLayoutMath.songColumns(carContentWidthDp(), LocalCarLayout.current)

    fun runSearch() {
        if (query.isBlank() || busy) return
        busy = true
        searchError = null
        scope.launch {
            when (val r = vm.searchAll(query)) {
                is ApiResult.Ok -> {
                    artists = r.value.first
                    albums = r.value.second
                    songs = r.value.third
                    searched = true
                }
                is ApiResult.Err -> searchError = AppError(r.code, r.message)
            }
            busy = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search songs, albums, artists") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = p.muted) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSearch = { runSearch() }
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            colors = textFieldColors(p)
        )
        Button(
            onClick = { runSearch() },
            enabled = query.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
            shape = RoundedCornerShape(16.dp)
        ) { Text("Search") }
        when {
            busy -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
            searchError != null -> ErrorBox(error = searchError!!, serverHost = vm.repo.serverHost(), onRetry = { runSearch() })
            searched && artists.isEmpty() && albums.isEmpty() && songs.isEmpty() ->
                EmptyState("No results for \"$query\".", modifier = Modifier.fillMaxSize())
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                if (artists.isNotEmpty()) {
                    item { SectionHeader("Artists") }
                    itemsIndexed(artists, key = { i, it -> "${it.id ?: it.name ?: ""}#$i" }) { _, artist ->
                        Row(Modifier.fillMaxWidth().clickable { artist.id?.let(onOpenArtist) }.padding(16.dp)) {
                            Text(artist.name ?: "", color = p.text, fontSize = 15.sp)
                        }
                    }
                }
                if (albums.isNotEmpty()) {
                    item { SectionHeader("Albums") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(albums, key = { i, it -> "${it.id ?: it.name ?: ""}#$i" }) { _, album ->
                                AlbumCard(
                                    album, vm.repo.artworkUrlForAlbum(album, 400),
                                    cardWidth = if (LocalCarLayout.current) 190.dp else 150.dp
                                ) { album.id?.let(onOpenAlbum) }
                            }
                        }
                    }
                }
                if (songs.isNotEmpty()) {
                    item { SectionHeader("Songs") }
                    songRows(
                        vm, songs, dlState,
                        searchSongCols,
                        "search",
                        onSongClick = { index, _ -> vm.player.playQueue(songs, index) },
                        onAddToPlaylist = { addSong = it }
                    )
                }
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}

// ---------- Add to playlist / Create playlist dialogs ----------

@Composable
fun AddToPlaylistDialog(vm: AppViewModel, song: Song, onDismiss: () -> Unit) {
    AddSongsToPlaylistDialog(vm, listOf(song), song.displayTitle, onDismiss)
}

/** v3.9: add one song, a whole album or a whole artist to an own or
 *  shared playlist, or create a new one (own or shared) with them. */
@Composable
fun AddSongsToPlaylistDialog(
    vm: AppViewModel,
    songs: List<Song>,
    label: String,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val lib by vm.library.collectAsState()
    val shared by vm.shared.collectAsState()
    var createMode by remember { mutableStateOf(0) } // 0 none, 1 own, 2 shared
    var newName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.refreshShared() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist", color = p.text) },
        text = {
            Column {
                Text(
                    if (songs.size == 1) label else "$label · ${songs.size} songs",
                    color = p.muted, fontSize = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(12.dp))
                val entries = playlistEntries(lib.playlists, shared.sharedPlaylists)
                if (entries.isEmpty()) {
                    Text("No playlists yet — create one below.", color = p.muted, fontSize = 14.sp)
                } else {
                    val orderedKeys = PlaylistOrdering.orderedKeys(
                        entries.map { it.key }, shared.order.order, shared.order.favorites
                    )
                    val byKey = entries.associateBy { it.key }
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(orderedKeys, key = { it }) { key ->
                            val entry = byKey[key] ?: return@items
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    when (entry) {
                                        is PlaylistEntry.Own -> entry.playlist.id?.let {
                                            vm.addSongsToPlaylist(it, songs, entry.name)
                                        }
                                        is PlaylistEntry.Shared ->
                                            vm.addSongsToShared(entry.summary.id, songs, entry.name)
                                    }
                                    onDismiss()
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when (entry) {
                                    is PlaylistEntry.Own -> CoverImage(
                                        vm.repo.artworkUrlForPlaylist(entry.playlist, 200),
                                        entry.name, Modifier.size(40.dp), decodePx = 200
                                    )
                                    is PlaylistEntry.Shared -> {
                                        val cover = vm.repo.sharedCoverUrl(entry.summary.coverUrl)
                                        if (cover != null) {
                                            CoverImage(cover, entry.name, Modifier.size(40.dp), decodePx = 200)
                                        } else {
                                            Box(
                                                Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                                    .background(p.accent),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Default.Groups, contentDescription = null, tint = p.onAccent)
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.name, color = p.text, fontSize = 15.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (entry is PlaylistEntry.Shared) {
                                            "Shared playlist · ${countLabel(entry.songCount, "song")}"
                                        } else countLabel(entry.songCount, "song"),
                                        color = p.muted, fontSize = 12.sp
                                    )
                                }
                                if (key in shared.order.favorites) {
                                    Icon(
                                        Icons.Default.Star, contentDescription = null,
                                        tint = Color(0xFFF2C84B), modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                when (createMode) {
                    0 -> {
                        Row {
                            TextButton(onClick = { createMode = 1 }) {
                                Text("＋ New playlist", color = p.accent)
                            }
                            TextButton(onClick = { createMode = 2 }) {
                                Text("＋ New shared playlist", color = p.accent)
                            }
                        }
                    }
                    else -> {
                        OutlinedTextField(
                            value = newName, onValueChange = { newName = it },
                            label = {
                                Text(if (createMode == 2) "New shared playlist name" else "New playlist name")
                            },
                            singleLine = true,
                            colors = textFieldColors(p)
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    if (createMode == 2) {
                                        vm.createSharedPlaylist(newName.trim(), songs) { onDismiss() }
                                    } else {
                                        vm.createPlaylistWithSongs(newName.trim(), songs) { onDismiss() }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                        ) { Text("Create and add") }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = p.muted) } },
        containerColor = p.surface
    )
}

@Composable
fun CreatePlaylistDialog(
    vm: AppViewModel,
    songs: List<Song> = emptyList(),
    label: String? = null,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New playlist", color = p.text) },
        text = {
            Column {
                if (songs.isNotEmpty()) {
                    Text(
                        "Starts with ${songs.size} songs" + (label?.let { " from $it" } ?: "") + ".",
                        color = p.muted, fontSize = 14.sp
                    )
                    Spacer(Modifier.height(12.dp))
                }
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
                    vm.createPlaylistWithSongs(name.trim(), songs) {}
                    onDismiss()
                }
            }) { Text("Create", color = p.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = p.muted) } },
        containerColor = p.surface
    )
}

// ---------- Downloads ----------

@Composable
fun DownloadsScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    var dlSort by remember { mutableStateOf(vm.settings.sortFor("downloads")) }
    var dlSeed by remember { mutableLongStateOf(System.nanoTime()) }
    val dlState by vm.downloads.state.collectAsState()
    var addSong by remember { mutableStateOf<Song?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Text("Downloads", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(16.dp))
        Text(
            "Music saved on this phone. It plays with no network.",
            color = p.muted, fontSize = 14.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )
        if (dlState.downloaded.isNotEmpty()) {
            SortBar(
                sort = dlSort,
                onSortChange = { dlSort = it; vm.settings.setSortFor("downloads", it) },
                onRandomize = { dlSort = SongSort.RANDOM; dlSeed = System.nanoTime() }
            )
        }
        if (dlState.downloaded.isEmpty()) {
            EmptyState(
                "Nothing downloaded yet.\nTap the download icon on a song, album, or playlist.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val downloadedSongs = remember(dlState.downloaded) {
                dlState.downloaded.values.map { it.toSong() }
            }
            val displayedDownloads = remember(downloadedSongs, dlSort, dlSeed) {
                // Downloads used to always show title order; keep that as
                // this screen's "default" so nothing changes until he sorts.
                if (dlSort == SongSort.DEFAULT) downloadedSongs.sortedFor(SongSort.TITLE_ASC, dlSeed)
                else downloadedSongs.sortedFor(dlSort, dlSeed)
            }
            val songCols = CarLayoutMath.songColumns(carContentWidthDp(), LocalCarLayout.current)
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                songRows(vm, displayedDownloads, dlState, songCols, "downloads",
                    onSongClick = { index, _ -> vm.player.playQueue(displayedDownloads, index) },
                    onAddToPlaylist = { addSong = it })
            }
        }
    }
    addSong?.let { song ->
        AddToPlaylistDialog(vm = vm, song = song, onDismiss = { addSong = null })
    }
}
