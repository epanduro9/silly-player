package com.sillyplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.CarLayoutMode
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.PlayerStyle
import com.sillyplayer.app.data.StreamQuality
import com.sillyplayer.app.data.UpdateState

@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = if (car) 16.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = if (car) 17.sp else 15.sp)
            if (subtitle != null) {
                Text(subtitle, color = p.muted, fontSize = if (car) 14.sp else 13.sp)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    val p = LocalPalette.current
    SettingRow(title, subtitle) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = p.onAccent, checkedTrackColor = p.accent)
        )
    }
}

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onOpenSetup: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenDuet: () -> Unit = {}
) {
    val p = LocalPalette.current
    val theme by vm.theme.collectAsState()
    val style by vm.playerStyle.collectAsState()
    var quality by remember { mutableStateOf(vm.settings.streamQuality) }
    var replayGain by remember { mutableStateOf(vm.settings.replayGain) }
    var searchArt by remember { mutableStateOf(vm.settings.searchMissingArtwork) }
    var flacBadge by remember { mutableStateOf(vm.settings.showFlacBadge) }
    var scrobble by remember { mutableStateOf(vm.settings.listenBrainzEnabled) }
    var lbToken by remember { mutableStateOf(vm.settings.listenBrainzToken) }
    var cacheMb by remember { mutableStateOf(vm.settings.offlineCacheMb) }
    var downloadMobile by remember { mutableStateOf(vm.settings.downloadOnMobileData) }
    var showStylePicker by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var lyricsCalm by remember { mutableStateOf(vm.settings.lyricsReducedMotion) }
    val playback by vm.player.state.collectAsState()
    val carMode by vm.carLayoutMode.collectAsState()
    val updateState by vm.updater.state.collectAsState()
    // Disk read; do it once, not on every recomposition.
    val cacheBytes = remember { vm.player.cacheSizeBytes() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Text("Settings", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(16.dp))
        }
        item { SectionHeader("Server") }
        item {
            SettingRow(
                title = "Connected",
                subtitle = "${vm.repo.serverHost() ?: vm.creds.serverUrl}\n${vm.creds.username}",
                onClick = onOpenSetup
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item { SectionHeader("Playback") }
        item {
            SettingRow(
                title = "Streaming quality",
                subtitle = when (quality) {
                    StreamQuality.AUTO -> "Auto — lossless on Wi-Fi, MP3 256 kbps on mobile data"
                    StreamQuality.ALWAYS_LOSSLESS -> "Always lossless (FLAC)"
                    StreamQuality.ALWAYS_COMPRESSED -> "Always compressed (MP3 256 kbps)"
                },
                onClick = {
                    quality = when (quality) {
                        StreamQuality.AUTO -> StreamQuality.ALWAYS_LOSSLESS
                        StreamQuality.ALWAYS_LOSSLESS -> StreamQuality.ALWAYS_COMPRESSED
                        StreamQuality.ALWAYS_COMPRESSED -> StreamQuality.AUTO
                    }
                    vm.setQuality(quality)
                }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            // No toggle: gapless is inherent to ExoPlayer playlist playback.
            // The old switch was stored but never read — a dead setting.
            SettingRow("Gapless playback", "Always on — tracks play back-to-back with no gap")
        }
        item {
            // Not implemented yet (needs a second player or volume ramping
            // done carefully). Labelled honestly instead of pretending.
            SettingRow("Crossfade", "Not yet active — planned for a future version")
        }
        item {
            SettingToggle(
                "ReplayGain",
                "Balances volume between tracks using the gain tags Navidrome sends",
                replayGain
            ) {
                replayGain = it
                vm.setReplayGain(it)
            }
        }
        item {
            // v4.1 sleep timer (same dialog as the player).
            SettingRow(
                title = "Sleep timer",
                subtitle = com.sillyplayer.app.playback.SleepTimerMath.statusLabel(
                    playback.sleepTimer
                ) + " · fades out, then pauses",
                onClick = { showSleepDialog = true }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingToggle(
                "Calm lyrics",
                "Karaoke lyrics without the glow and glide (reduced motion)",
                lyricsCalm
            ) {
                lyricsCalm = it
                vm.settings.lyricsReducedMotion = it
            }
        }
        item { SectionHeader("Appearance") }
        item {
            SettingRow(
                title = "Car / landscape layout",
                subtitle = when (carMode) {
                    CarLayoutMode.AUTO ->
                        "Auto — wide layout on landscape screens (car head unit)"
                    CarLayoutMode.ON -> "On — always use the wide car layout"
                    CarLayoutMode.OFF -> "Off — always use the phone layout"
                },
                onClick = {
                    vm.setCarLayoutMode(
                        when (carMode) {
                            CarLayoutMode.AUTO -> CarLayoutMode.ON
                            CarLayoutMode.ON -> CarLayoutMode.OFF
                            CarLayoutMode.OFF -> CarLayoutMode.AUTO
                        }
                    )
                }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingRow("Theme", themeDisplayName(theme), onClick = onOpenThemes) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingRow(
                title = "Player style",
                subtitle = playerStyleDisplayName(style),
                onClick = { showStylePicker = true }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item { SectionHeader("Library") }
        item {
            SettingToggle("Search for missing artwork", "Allow online cover search (Cover Art Archive / iTunes) from the player", searchArt) {
                searchArt = it
                vm.settings.searchMissingArtwork = it
            }
        }
        item {
            SettingRow(
                title = "Offline cache",
                subtitle = "Using ${cacheBytes / 1024 / 1024} MB of ${cacheMb} MB (size change applies after restarting the app)",
                onClick = {
                    cacheMb = when (cacheMb) {
                        512 -> 1024
                        1024 -> 2048
                        2048 -> 4096
                        else -> 512
                    }
                    vm.settings.offlineCacheMb = cacheMb
                }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingToggle(
                "Download on mobile data",
                "Off: downloads wait for Wi-Fi so they cannot eat your data plan",
                downloadMobile
            ) {
                downloadMobile = it
                vm.settings.downloadOnMobileData = it
            }
        }
        item {
            SettingToggle("Show FLAC badge", "Marks lossless tracks in lists", flacBadge) {
                flacBadge = it
                vm.settings.showFlacBadge = it
            }
        }
        item { SectionHeader("Account") }
        item {
            SettingRow(
                title = "Duet Stats",
                subtitle = "Time listened together, top shared songs — or turn counting off",
                onClick = onOpenDuet
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingToggle("ListenBrainz scrobbling", "Needs a ListenBrainz token below", scrobble) {
                scrobble = it
                vm.settings.listenBrainzEnabled = it
            }
        }
        item {
            OutlinedTextField(
                value = lbToken,
                onValueChange = {
                    lbToken = it
                    vm.settings.listenBrainzToken = it
                },
                label = { Text("ListenBrainz token") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors = textFieldColors(p)
            )
        }
        item { SectionHeader("Updates") }
        item {
            // v3.5 in-app updater: manual check always reports; the
            // launch check is throttled + silent. Current version is
            // read from the package, never hardcoded.
            SettingRow(
                title = "Check for updates",
                subtitle = when (val s = updateState) {
                    is UpdateState.Checking -> "Checking for updates…"
                    is UpdateState.Available ->
                        "${s.manifest.displayVersion} is available — you're on ${vm.updater.currentDisplayVersion}"
                    is UpdateState.Downloading ->
                        "Downloading ${s.manifest.displayVersion} — ${(s.progress * 100).toInt()}%"
                    is UpdateState.Ready, is UpdateState.NeedsPermission ->
                        "Update downloaded — tap to install"
                    is UpdateState.UpToDate ->
                        "You're up to date (${vm.updater.currentDisplayVersion})"
                    is UpdateState.Failed -> "Last check failed (${s.error.code}) — tap to retry"
                    is UpdateState.Idle ->
                        if (com.sillyplayer.app.data.AppConfig.publicVariant)
                            "Version ${vm.updater.currentDisplayVersion} · updates from GitHub Releases"
                        else "Version ${vm.updater.currentDisplayVersion} · updates come from your homelab"
                },
                onClick = { vm.updater.checkManual() }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        if (com.sillyplayer.app.data.AppConfig.publicVariant) {
            item {
                var updateUrl by remember { mutableStateOf(vm.settings.updateServerUrl) }
                OutlinedTextField(
                    value = updateUrl,
                    onValueChange = {
                        updateUrl = it
                        vm.settings.updateServerUrl = it
                    },
                    label = { Text("Own update-server URL (optional)") },
                    placeholder = { Text("https://example.com/updates/latest.json") },
                    supportingText = {
                        Text("Leave blank for GitHub Releases. Point this at your own latest.json to self-host updates.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = textFieldColors(p)
                )
            }
        }
        item { SectionHeader("Help") }
        item {
            SettingRow("Downloads", "Music saved on this phone", onClick = onOpenDownloads) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            SettingRow("Diagnostics", "Recent errors with codes", onClick = onOpenDiagnostics) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.muted)
            }
        }
        item {
            Text(
                "${if (com.sillyplayer.app.data.AppConfig.publicVariant) "Silly Player" else "Navidrome Player"} ${vm.updater.currentDisplayVersion} (${vm.updater.currentVersionName})",
                color = p.muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
    if (showSleepDialog) {
        SleepTimerDialog(vm) { showSleepDialog = false }
    }
    if (showStylePicker) {
        PlayerStylePickerDialog(
            current = style,
            onPick = {
                vm.setPlayerStyle(it)
                showStylePicker = false
            },
            onDismiss = { showStylePicker = false }
        )
    }
}

@Composable
fun ThemePickerScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val theme by vm.theme.collectAsState()
    val themeCols = if (LocalCarLayout.current) 2 else 1
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Text("Themes", color = p.text, fontSize = 24.sp, modifier = Modifier.padding(16.dp))
        }
        val themeChunks = AppThemeId.values().toList().chunked(themeCols)
        items(themeChunks, key = { it.first().name }) { chunk ->
          Row {
           chunk.forEach { id ->
            Row(
                modifier = Modifier.weight(1f).clickable { vm.setTheme(id) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .height(52.dp)
                        .fillMaxWidth(0.20f)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    // Frozen frame of the theme's real backdrop.
                    ThemeBackdrop(id, animated = false)
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .height(18.dp)
                            .fillMaxWidth(0.34f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(paletteFor(id).accent)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(themeDisplayName(id), color = p.text, fontSize = 16.sp)
                    Text(themeDescription(id), color = p.muted, fontSize = 13.sp)
                }
                if (theme == id) {
                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = p.accent)
                }
            }
           }
           repeat(themeCols - chunk.size) { Spacer(Modifier.weight(1f)) }
          }
        }
    }
}

@Composable
fun DiagnosticsScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val entries by ErrorLog.entries.collectAsState()
    val clipboard = LocalClipboardManager.current
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Diagnostics", color = p.text, fontSize = 24.sp, modifier = Modifier.weight(1f))
            if (entries.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) { Text("Clear log", color = p.accent) }
            }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No errors recorded yet.", color = p.muted)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                itemsIndexed(entries, key = { i, it -> "${it.timestamp}-${it.code}-$i" }) { _, err ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .background(p.card, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(err.code, color = p.accent, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Text(err.timeText, color = p.muted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(err.message, color = p.text, fontSize = 14.sp)
                        if (!err.detail.isNullOrBlank()) {
                            Text(err.detail, color = p.muted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(err.copyText(vm.repo.serverHost())))
                        }) { Text("Copy details", color = p.accent) }
                    }
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear diagnostics log?", color = p.text) },
            text = { Text("This removes the recorded errors from this device.", color = p.text) },
            confirmButton = {
                TextButton(onClick = {
                    ErrorLog.clear()
                    confirmClear = false
                }) { Text("Clear", color = p.accent) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = p.muted) } },
            containerColor = p.surface
        )
    }
}


/** Player-style picker. Nine styles since v2.6 — tap-to-cycle stopped
 *  being usable, so this is a proper list with descriptions. */
@Composable
private fun PlayerStylePickerDialog(
    current: PlayerStyle,
    onPick: (PlayerStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Player style", color = p.text) },
        text = {
            LazyColumn(modifier = Modifier.height(430.dp)) {
                items(PlayerStyle.values().toList(), key = { it.name }) { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(style) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(playerStyleDisplayName(style), color = p.text, fontSize = 15.sp)
                            Text(playerStyleDescription(style), color = p.muted, fontSize = 12.sp)
                        }
                        if (style == current) {
                            Icon(Icons.Default.Check, contentDescription = "Selected", tint = p.accent)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = p.accent) }
        },
        containerColor = p.surface
    )
}
