package com.sillyplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.DownloadCandidate
import com.sillyplayer.app.data.DownloadFormat
import com.sillyplayer.app.data.DownloadJob
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.DownloadState
import kotlinx.coroutines.delay

/**
 * v4.4 "Add music": search Soulseek by song/artist or paste a
 * YouTube/Spotify/Apple link, pick a result (FLAC first), watch the
 * download land in the library. YouTube fallback button when Soulseek
 * has nothing. Jobs show who added them; finished songs can also go
 * straight into a shared playlist. DL-xxx errors show plainly; a
 * server without the downloader gets the calm DL-001 setup state.
 */

// ---------- Home entry card ----------

@Composable
fun AddMusicHomeCard(vm: AppViewModel, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val dl by vm.downloader.collectAsState()
    val active = dl.jobs.count { it.isActive }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .clickable(onClick = onOpen)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(p.accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = p.onAccent)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Add music", color = p.text, fontSize = 18.sp)
            Text(
                when {
                    active > 0 -> "Downloading $active " +
                        if (active == 1) "song…" else "songs…"
                    dl.notConfigured -> "Downloader not set up on this server"
                    else -> "Search a song or paste a link — FLAC first"
                },
                color = p.muted, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (active > 0) {
            CircularProgressIndicator(
                color = p.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp
            )
        }
    }
}

// ---------- Recently Added (Home) ----------

/**
 * Calm Home section matching the existing rows: newest albums as
 * cards (tap plays the album), then newest songs as rows (tap plays
 * the recently-added queue from that song).
 */
fun LazyListScope.recentlyAddedSection(
    vm: AppViewModel,
    home: HomeData,
    dlState: DownloadState,
    songCols: Int,
    onAddToPlaylist: (Song) -> Unit
) {
    if (home.recentlyAddedAlbums.isEmpty() && home.recentlyAddedSongs.isEmpty()) return
    item { SectionHeader("Recently added") }
    if (home.recentlyAddedAlbums.isNotEmpty()) {
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    home.recentlyAddedAlbums,
                    key = { i, album -> "ra-album-${album.id ?: album.name}#$i" }
                ) { _, album ->
                    AlbumCard(
                        album, vm.repo.artworkUrlForAlbum(album, 400),
                        cardWidth = 132.dp
                    ) { vm.playAlbum(album) }
                }
            }
        }
    }
    if (home.recentlyAddedSongs.isNotEmpty()) {
        songRows(
            vm, home.recentlyAddedSongs, dlState, songCols, "recently-added",
            onSongClick = { index, _ ->
                vm.player.playQueue(home.recentlyAddedSongs, index)
            },
            onAddToPlaylist = onAddToPlaylist
        )
    }
}

// ---------- Add music screen ----------

@Composable
fun AddMusicScreen(vm: AppViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val dl by vm.downloader.collectAsState()
    val shared by vm.shared.collectAsState()
    var input by remember { mutableStateOf(dl.query) }

    // Jobs poll while the screen is open; leaving stops the loop
    // (the server keeps downloading either way).
    LaunchedEffect(Unit) {
        vm.refreshShared()
        vm.refreshDownloadStatus()
        while (true) {
            vm.refreshDownloadJobs()
            delay(3000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = p.text)
            }
            Column(Modifier.weight(1f)) {
                Text("Add music", color = p.text, fontSize = 24.sp)
                Text(
                    "Search a song or artist, or paste a YouTube / Spotify / Apple link",
                    color = p.muted, fontSize = 13.sp
                )
            }
        }

        if (dl.notConfigured) {
            NotConfiguredCard()
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; vm.setDownloaderQuery(it) },
                placeholder = { Text("Song, artist, or paste a link…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = textFieldColors(p),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { vm.searchDownloads(input) }
                ),
                trailingIcon = {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = { input = ""; vm.setDownloaderQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = p.muted)
                        }
                    }
                }
            )
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = { vm.searchDownloads(input) },
                enabled = input.isNotBlank() && !dl.searching,
                colors = ButtonDefaults.buttonColors(
                    containerColor = p.accent, contentColor = p.onAccent
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(56.dp)
            ) {
                if (dl.searching) {
                    CircularProgressIndicator(
                        color = p.onAccent, modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            }
        }

        // Optional: finished downloads also land in a shared playlist.
        if (shared.sharedPlaylists.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Groups, contentDescription = null, tint = p.muted, modifier = Modifier.size(18.dp))
                Text("Also add to:", color = p.muted, fontSize = 13.sp)
                SharedPlaylistChip("Just the library", dl.sharedPlaylistId == null) {
                    vm.setDownloaderSharedPlaylist(null)
                }
                shared.sharedPlaylists.forEach { playlist ->
                    SharedPlaylistChip(playlist.name, dl.sharedPlaylistId == playlist.id) {
                        vm.setDownloaderSharedPlaylist(playlist.id)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        dl.error?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.card)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(err.code, color = p.accent, fontSize = 13.sp)
                    Text(err.message, color = p.text, fontSize = 14.sp)
                }
                TextButton(onClick = { vm.clearDownloaderError() }) {
                    Text("Dismiss", color = p.accent)
                }
            }
        }

        dl.pendingConfirm?.let { pending ->
            AlertDialog(
                onDismissRequest = { vm.dismissPendingDownload() },
                containerColor = p.surface,
                title = {
                    Text(
                        if (pending.kind == "duplicate") "Already in library"
                        else "Below quality floor",
                        color = p.text
                    )
                },
                text = { Text("${pending.code} — ${pending.message}", color = p.muted) },
                confirmButton = {
                    TextButton(onClick = { vm.confirmPendingDownload() }) {
                        Text("Download anyway", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissPendingDownload() }) {
                        Text("Cancel", color = p.muted)
                    }
                }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            val result = dl.result
            if (dl.searching) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = p.accent)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (DownloadFormat.isLink(dl.query)) {
                                    "Reading that ${DownloadFormat.linkKind(dl.query) ?: "link"}…"
                                } else "Searching Soulseek…",
                                color = p.muted, fontSize = 14.sp
                            )
                        }
                    }
                }
            } else if (result != null) {
                if (result.resolvedTitle != null || result.inLibrary) {
                    item {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.card)
                                .padding(14.dp)
                        ) {
                            Text(
                                listOfNotNull(
                                    result.resolvedArtist,
                                    result.resolvedTitle
                                ).joinToString(" — ").ifBlank { "That link" },
                                color = p.text, fontSize = 16.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                            result.resolvedAlbum?.let {
                                Text(it, color = p.muted, fontSize = 13.sp)
                            }
                            if (result.inLibrary) {
                                Spacer(Modifier.height(6.dp))
                                InLibraryBadge()
                                result.libraryMatches.take(3).forEach { match ->
                                    Text(
                                        "In library: $match", color = p.muted,
                                        fontSize = 12.sp, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                if (result.candidates.isEmpty()) {
                    item {
                        EmptyState(
                            "No Soulseek results for that. Try different words, " +
                                "or use the YouTube fallback below."
                        )
                    }
                }
                result.groups.forEach { group ->
                    item {
                        SectionHeader(
                            when {
                                group.likely && group.label == "Likely match" ->
                                    "Likely match · FLAC first"
                                group.likely -> "Likely match · ${group.label}"
                                else -> group.label
                            }
                        )
                    }
                    itemsIndexed(
                        group.candidates,
                        key = { i, c -> "dl-${group.label}-${c.id}#$i" }
                    ) { _, candidate ->
                        CandidateRow(
                            candidate = candidate,
                            starting = candidate.id in dl.startingIds,
                            onTap = { vm.startDownload(candidate) }
                        )
                    }
                }
                // YouTube fallback after a search (unless /status says
                // yt-dlp is off): Soulseek misses happen.
                if (dl.status?.youtubeEnabled != false) item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Button(
                            onClick = { vm.startYoutubeFallback() },
                            enabled = "youtube" !in dl.startingIds && dl.query.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.card, contentColor = p.text
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            if ("youtube" in dl.startingIds) {
                                CircularProgressIndicator(
                                    color = p.accent,
                                    modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Starting YouTube download…")
                            } else {
                                Icon(
                                    Icons.Default.Download, contentDescription = null,
                                    tint = p.accent
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Download from YouTube instead")
                            }
                        }
                        Text(
                            "YouTube audio is compressed — Soulseek FLAC sounds better when it exists.",
                            color = p.muted, fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            } else if (!dl.jobsLoaded || dl.jobs.isEmpty()) {
                item {
                    EmptyState(
                        "Type a song or artist, or paste a link from " +
                            "YouTube, Spotify or Apple Music. Pick a result " +
                            "and it lands in your library — FLAC first."
                    )
                }
            }

            if (dl.jobs.isNotEmpty()) {
                item { SectionHeader("Downloads") }
                itemsIndexed(dl.jobs, key = { i, job -> "job-${job.id}#$i" }) { _, job ->
                    JobRow(
                        job = job,
                        cancelling = job.id in dl.cancellingIds,
                        onCancel = { vm.cancelDownload(job) }
                    )
                }
            } else if (dl.jobsLoading && !dl.jobsLoaded) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator(color = p.accent) }
                }
            }
        }
    }
}

@Composable
private fun NotConfiguredCard() {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.LibraryMusic, contentDescription = null,
            tint = p.accent, modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text("Downloader not configured on this server", color = p.text, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "This server doesn't have the Add music downloader set up yet " +
                "(DL-001). Everything else — your library, playlists, " +
                "Listen Together — keeps working as normal. The server " +
                "owner can enable it on the relay.",
            color = p.muted, fontSize = 14.sp
        )
    }
}

@Composable
private fun SharedPlaylistChip(label: String, selected: Boolean, onTap: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) p.accent else p.card)
            .clickable(onClick = onTap)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            label,
            color = if (selected) p.onAccent else p.text,
            fontSize = 13.sp, maxLines = 1
        )
    }
}

@Composable
private fun InLibraryBadge() {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(p.accent)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Check, contentDescription = null,
            tint = p.onAccent, modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text("Already in library", color = p.onAccent, fontSize = 12.sp)
    }
}

@Composable
private fun CandidateRow(
    candidate: DownloadCandidate,
    starting: Boolean,
    onTap: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.card),
            contentAlignment = Alignment.Center
        ) {
            Text(
                (candidate.format ?: "?").uppercase().take(4),
                color = if (candidate.isFlac) p.accent else p.muted,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                candidate.displayTitle, color = p.text, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                candidate.displayArtist +
                    (candidate.album?.let { " · $it" } ?: ""),
                color = p.muted, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val meta = DownloadFormat.candidateMeta(candidate)
            if (meta.isNotBlank()) {
                Text(
                    meta, color = p.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (candidate.belowQualityFloor) {
                Text(
                    "Below quality floor", color = Color(0xFFFFB74D), fontSize = 12.sp
                )
            }
            if (candidate.inLibrary) {
                Spacer(Modifier.height(4.dp))
                InLibraryBadge()
            }
        }
        when {
            starting -> CircularProgressIndicator(
                color = p.accent, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp
            )
            candidate.inLibrary -> Icon(
                Icons.Default.Check, contentDescription = "Already in library",
                tint = p.accent
            )
            else -> Icon(
                Icons.Default.Download, contentDescription = "Download",
                tint = p.accent
            )
        }
    }
}

@Composable
private fun JobRow(job: DownloadJob, cancelling: Boolean, onCancel: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    job.title, color = p.text, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    job.artist,
                    job.addedBy?.let { "added by $it" },
                    job.sharedPlaylistName?.let { "→ $it" },
                    job.source?.replaceFirstChar { it.uppercase() },
                    job.peer?.let { "from $it" }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        sub, color = p.muted, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                job.statusLabel,
                color = when {
                    job.isFailed -> Color(0xFFFF8A80)
                    job.isDone -> p.accent
                    else -> p.muted
                },
                fontSize = 13.sp
            )
            if (job.isActive) {
                if (cancelling) {
                    CircularProgressIndicator(
                        color = p.accent, modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    TextButton(onClick = onCancel) {
                        Text("Cancel", color = p.accent)
                    }
                }
            }
        }
        if (job.isActive) {
            Spacer(Modifier.height(10.dp))
            val progress = job.progress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = p.accent,
                    trackColor = p.surface,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            } else {
                LinearProgressIndicator(
                    color = p.accent,
                    trackColor = p.surface,
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
            val detail = listOfNotNull(
                job.progress?.let { "${(it * 100).toInt()}%" },
                listOfNotNull(
                    DownloadFormat.size(job.downloadedBytes),
                    DownloadFormat.size(job.totalBytes)
                ).takeIf { it.isNotEmpty() }?.joinToString(" of "),
                DownloadFormat.speed(job.speedBytesPerSec),
                job.etaSec?.let { "about ${DownloadFormat.duration(it.toInt())} left" }
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(detail, color = p.muted, fontSize = 12.sp)
            }
        }
        job.warnings.forEach { warning ->
            Spacer(Modifier.height(6.dp))
            Text(warning, color = Color(0xFFFFB74D), fontSize = 12.sp)
        }
        if (job.playlistAdd == "pending") {
            Spacer(Modifier.height(6.dp))
            Text("Adding to shared playlist…", color = p.muted, fontSize = 12.sp)
        } else if (job.playlistAdd == "added") {
            Spacer(Modifier.height(6.dp))
            Text("Added to shared playlist ♡", color = p.accent, fontSize = 12.sp)
        } else if (job.playlistAdd == "failed") {
            Spacer(Modifier.height(6.dp))
            Text(
                "DL-015 — in the library, but the shared-playlist add failed.",
                color = Color(0xFFFFB74D), fontSize = 12.sp
            )
        }
        if (job.isFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                "${job.errorCode ?: "DL-007"} — " +
                    (job.errorMessage ?: "That download failed. Pick another result or try YouTube."),
                color = Color(0xFFFF8A80), fontSize = 13.sp
            )
        }
    }
}
