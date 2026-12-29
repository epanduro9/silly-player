package com.sillyplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.UpdateLogic
import com.sillyplayer.app.data.UpdateState

/**
 * v3.5 in-app updater UI. The banner is a non-modal strip above the
 * mini player (same family as the Listen Together banner): it never
 * interrupts playback or driving, and "Later" snoozes it for a day.
 * The dialog only opens when the owner taps the banner or Settings >
 * Check for updates.
 */

@Composable
fun UpdateBanner(vm: AppViewModel) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    val state by vm.updater.state.collectAsState()

    val (title, subtitle, actionLabel) = when (val s = state) {
        is UpdateState.Available -> {
            if (s.snoozed) return
            Triple(
                "Update available — ${s.manifest.displayVersion}",
                "Tap to see what's new",
                "Update"
            )
        }
        is UpdateState.Downloading -> Triple(
            "Downloading update — ${s.manifest.displayVersion}",
            "${(s.progress * 100).toInt()}% downloaded",
            "View"
        )
        is UpdateState.Ready -> Triple(
            "Update ready — ${s.manifest.displayVersion}",
            "Downloaded and verified. Tap to install.",
            "Install"
        )
        is UpdateState.NeedsPermission -> Triple(
            "Update ready — ${s.manifest.displayVersion}",
            "One permission needed before installing",
            "Install"
        )
        else -> return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .clickable { vm.updater.openDialog() }
            .padding(start = 14.dp, end = 6.dp, top = if (car) 12.dp else 8.dp, bottom = if (car) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.SystemUpdate,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(if (car) 30.dp else 24.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = p.text, fontSize = if (car) 17.sp else 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = p.muted, fontSize = if (car) 14.sp else 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = { vm.updater.openDialog() }) {
            Text(actionLabel, color = p.accent, fontSize = if (car) 16.sp else 14.sp, maxLines = 1, softWrap = false)
        }
        if (state is UpdateState.Available) {
            TextButton(onClick = { vm.updater.snooze() }) {
                Text("Later", color = p.muted, fontSize = if (car) 16.sp else 14.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun UpdateDialog(vm: AppViewModel) {
    val p = LocalPalette.current
    val state by vm.updater.state.collectAsState()
    val open by vm.updater.dialogOpen.collectAsState()
    if (!open) return

    val updater = vm.updater
    when (val s = state) {
        is UpdateState.Checking -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("Checking for updates", color = p.text) },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = p.accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Asking your homelab…", color = p.text, fontSize = 14.sp)
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("Close", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.Idle -> {
            // Idle means no check has reported yet — never claim
            // up-to-date from it (Dec 29 false "up to date").
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("Check for updates", color = p.text) },
                text = {
                    Text(
                        "You're on Navidrome Player ${updater.currentDisplayVersion}. Tap Check to ask your homelab for the newest version.",
                        color = p.text, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { updater.checkManual() }) {
                        Text("Check", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("Close", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.UpToDate -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("You're up to date", color = p.text) },
                text = {
                    Text(
                        "Navidrome Player ${updater.currentDisplayVersion} is the newest version on your homelab.",
                        color = p.text, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("OK", color = p.accent)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.Available -> {
            val mandatory = UpdateLogic.isMandatory(s.manifest, updater.currentVersionCode)
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("Update to ${s.manifest.displayVersion}", color = p.text) },
                text = {
                    Column {
                        Text(
                            "You're on ${updater.currentDisplayVersion}. " +
                                "The update downloads from your homelab and installs over this version — " +
                                "your login, settings, and downloads stay.",
                            color = p.text, fontSize = 14.sp
                        )
                        if (s.manifest.releaseNotes.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(s.manifest.releaseNotes, color = p.muted, fontSize = 13.sp)
                        }
                        if (s.manifest.sizeBytes > 0) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Download size: ${s.manifest.sizeBytes / 1024 / 1024} MB",
                                color = p.muted, fontSize = 12.sp
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { updater.startDownload() }) {
                        Text("Update", color = p.accent)
                    }
                },
                dismissButton = {
                    if (!mandatory) {
                        TextButton(onClick = { updater.snooze() }) {
                            Text("Later", color = p.muted)
                        }
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.Downloading -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("Downloading ${s.manifest.displayVersion}", color = p.text) },
                text = {
                    Column {
                        LinearProgressIndicator(
                            progress = { s.progress },
                            color = p.accent,
                            trackColor = p.card,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (s.totalBytes > 0) {
                                "${(s.progress * 100).toInt()}% · " +
                                    "${s.downloadedBytes / 1024 / 1024} of ${s.totalBytes / 1024 / 1024} MB"
                            } else {
                                "${s.downloadedBytes / 1024 / 1024} MB downloaded"
                            },
                            color = p.muted, fontSize = 13.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Music keeps playing. The download is checked before anything installs.",
                            color = p.muted, fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { updater.cancelDownload() }) {
                        Text("Cancel download", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.Ready -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("${s.manifest.displayVersion} is ready", color = p.text) },
                text = {
                    Text(
                        "Downloaded and verified. Android will ask you to confirm the install — " +
                            "your login, settings, and downloads carry over.",
                        color = p.text, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { updater.install() }) {
                        Text("Install", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("Later", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.NeedsPermission -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("One permission needed", color = p.text) },
                text = {
                    Text(
                        "Android needs your OK before this app can install updates. " +
                            "Tap Open settings, turn on \"Allow from this source\" for Navidrome Player, " +
                            "then come back and tap Install. You only do this once.",
                        color = p.text, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { updater.openInstallPermissionSettings() }) {
                        Text("Open settings", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("Cancel", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
        is UpdateState.Failed -> {
            AlertDialog(
                onDismissRequest = { updater.closeDialog() },
                title = { Text("Update problem", color = p.text) },
                text = {
                    Column {
                        Text("Error code: ${s.error.code}", color = p.accent, fontSize = 15.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(s.error.message, color = p.text, fontSize = 14.sp)
                        if (!s.error.detail.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(s.error.detail, color = p.muted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Details are in Settings > Diagnostics if you want to send them to Muse.",
                            color = p.muted, fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (s.manifest != null) updater.startDownload() else updater.checkManual()
                    }) {
                        Text("Try again", color = p.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updater.closeDialog() }) {
                        Text("Close", color = p.muted)
                    }
                },
                containerColor = p.surface
            )
        }
    }
}
