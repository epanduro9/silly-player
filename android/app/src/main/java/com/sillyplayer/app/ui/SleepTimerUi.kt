package com.sillyplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.playback.SleepTimerMath
import com.sillyplayer.app.playback.SleepTimerMode

/**
 * v4.1 sleep timer UI: a pill button for the full player / car layout
 * (moon + live countdown while armed) and the picker dialog. The
 * timer itself lives in PlayerManager; Settings and the mini player
 * surface the same state.
 */
@Composable
fun SleepTimerButton(vm: AppViewModel, big: Boolean = false) {
    val p = LocalPalette.current
    val state by vm.player.state.collectAsState()
    val timer = state.sleepTimer
    var showDialog by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (timer.active) p.accent else p.card)
            .clickable { showDialog = true }
            .padding(horizontal = 14.dp, vertical = if (big) 12.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Bedtime,
            contentDescription = "Sleep timer",
            tint = if (timer.active) p.onAccent else p.accent,
            modifier = Modifier.size(if (big) 24.dp else 19.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            if (timer.active) {
                SleepTimerMath.formatRemaining(timer.remainingMs)
            } else {
                "Sleep"
            },
            color = if (timer.active) p.onAccent else p.text,
            fontSize = if (big) 16.sp else 14.sp,
            maxLines = 1, softWrap = false
        )
    }
    if (showDialog) {
        SleepTimerDialog(vm = vm, onDismiss = { showDialog = false })
    }
}

@Composable
fun SleepTimerDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val state by vm.player.state.collectAsState()
    val sync by vm.listenTogether.state.collectAsState()
    val timer = state.sleepTimer
    val song = state.currentSong
    val endOfTrackAvailable = song != null && !song.isRadio && state.durationMs > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text("Sleep timer", color = p.text, fontSize = 19.sp) },
        text = {
            Column {
                if (timer.active) {
                    Text(
                        timer.label + " — volume fades out over the last " +
                            "${(timer.fadeWindowMs / 1000L).coerceAtLeast(1L)} seconds, " +
                            "then playback pauses on this device only.",
                        color = p.accent, fontSize = 14.sp
                    )
                    Spacer(Modifier.height(12.dp))
                } else {
                    Text(
                        "Fade out and pause after…",
                        color = p.muted, fontSize = 14.sp
                    )
                    Spacer(Modifier.height(10.dp))
                }
                // Minute presets, two rows of three big targets.
                SleepTimerMath.MINUTE_OPTIONS.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { minutes ->
                            val selected = timer.mode == SleepTimerMode.MINUTES &&
                                timer.minutes == minutes
                            Text(
                                "$minutes min",
                                color = if (selected) p.onAccent else p.text,
                                fontSize = 15.sp, maxLines = 1, softWrap = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) p.accent else p.card)
                                    .clickable {
                                        vm.player.setSleepTimerMinutes(minutes)
                                        vm.showMessage(
                                            "Sleep timer: $minutes minutes. " +
                                                "Volume will fade, then pause here only."
                                        )
                                        onDismiss()
                                    }
                                    .padding(vertical = 12.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    when {
                        song?.isRadio == true ->
                            "End of track isn't available for live radio"
                        endOfTrackAvailable -> "End of this track"
                        else -> "End of track (play a song first)"
                    },
                    color = if (endOfTrackAvailable) p.text else p.muted,
                    fontSize = 15.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (timer.mode == SleepTimerMode.END_OF_TRACK) {
                                p.accent
                            } else {
                                p.card
                            }
                        )
                        .clickable(enabled = endOfTrackAvailable) {
                            if (vm.player.setSleepEndOfTrack()) {
                                vm.showMessage(
                                    "Sleep timer: pauses at the end of this track."
                                )
                                onDismiss()
                            }
                        }
                        .padding(vertical = 12.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Dim the player", color = p.text, fontSize = 15.sp)
                        Text(
                            "Gently darken the screen while the timer runs",
                            color = p.muted, fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = timer.dimEnabled,
                        onCheckedChange = { vm.player.setSleepDimEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = p.onAccent,
                            checkedTrackColor = p.accent
                        )
                    )
                }
                if (sync.inSession) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "You're in Listen Together: when the timer finishes it " +
                            "leaves the session on this phone first, then pauses " +
                            "here only — your partner keeps playing.",
                        color = p.muted, fontSize = 12.sp
                    )
                }
                if (song?.isRadio == true) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Live radio pauses on this device only; the station " +
                            "keeps broadcasting.",
                        color = p.muted, fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            if (timer.active) {
                TextButton(onClick = {
                    vm.player.cancelSleepTimer()
                    vm.showMessage("Sleep timer cancelled — volume restored.")
                    onDismiss()
                }) {
                    Text("Cancel timer", color = p.accent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = p.muted)
            }
        }
    )
}
