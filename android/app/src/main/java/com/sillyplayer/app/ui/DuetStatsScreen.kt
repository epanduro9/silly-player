package com.sillyplayer.app.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.DuetActions
import com.sillyplayer.app.data.DuetFormat
import com.sillyplayer.app.data.DuetGroup
import com.sillyplayer.app.data.DuetPair
import com.sillyplayer.app.data.DuetTopTrack
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * v4.1 Duet Stats: how much time you've spent listening together,
 * with whom, what you played, and who queues/skips/picks. Reached
 * from Listen Together, Home and Settings. Opt-out lives here too —
 * turning it off stops all heartbeat/action reporting.
 */
@Composable
fun DuetStatsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val duet by vm.duet.collectAsState()
    val car = LocalCarLayout.current

    LaunchedEffect(Unit) { vm.refreshDuet() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onBack, modifier = Modifier.size(if (car) 56.dp else 48.dp)) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = p.text)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Duet Stats", color = p.text,
                        fontSize = if (car) 28.sp else 24.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Your Listen Together story, counted",
                        color = p.muted, fontSize = if (car) 15.sp else 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.Default.Favorite, contentDescription = null,
                    tint = p.accent, modifier = Modifier.size(26.dp)
                )
            }
        }

        val stats = duet.stats
        when {
            duet.loading && stats == null -> item {
                Box(
                    Modifier.fillMaxWidth().padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = p.accent)
                }
            }
            duet.error != null && stats == null -> item {
                ErrorBox(
                    error = duet.error!!,
                    serverHost = vm.repo.serverHost(),
                    onRetry = { vm.refreshDuet(force = true) }
                )
            }
            stats != null && !stats.enabled -> item {
                DuetCard {
                    Text(
                        "Duet Stats is off",
                        color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Nothing is being counted. Turn it back on below and " +
                            "your next Listen Together session starts counting again.",
                        color = p.muted, fontSize = 14.sp
                    )
                }
            }
            stats != null && stats.isEmpty -> item {
                DuetCard {
                    Text(
                        "No duets yet",
                        color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Start a Listen Together session with someone and this " +
                            "fills up: hours together, your top tracks as a pair, " +
                            "and who queues and skips the most.",
                        color = p.muted, fontSize = 14.sp
                    )
                }
            }
            stats != null -> {
                item {
                    DuetCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(p.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Groups, contentDescription = null,
                                    tint = p.onAccent, modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    DuetFormat.together(stats.totals.secondsTogether),
                                    color = p.text, fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "across ${DuetFormat.sessions(stats.totals.sessions)}" +
                                        " with ${stats.pairs.size} " +
                                        if (stats.pairs.size == 1) "person" else "people",
                                    color = p.muted, fontSize = 13.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (stats.pairs.isNotEmpty()) {
                    item { SectionHeader("Your duets") }
                    items(stats.pairs.size) { index ->
                        PairCard(vm, stats.pairs[index])
                    }
                }
                if (stats.groups.isNotEmpty()) {
                    item { SectionHeader("Group sessions") }
                    items(stats.groups.size) { index ->
                        GroupCard(stats.groups[index])
                    }
                }
            }
        }

        item { SectionHeader("Privacy") }
        item {
            DuetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Count my listening together",
                            color = p.text, fontSize = 15.sp
                        )
                        Text(
                            "While you're in a Listen Together session with " +
                                "someone else, the app reports who's in the " +
                                "session, whether music is playing, the current " +
                                "track, and your own queue/skip/pick taps — " +
                                "about every 30 seconds. That's all: no " +
                                "location, no listening outside sessions, " +
                                "nothing leaves your own server. Turn this off " +
                                "and reporting stops immediately.",
                            color = p.muted, fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = stats?.enabled ?: (vm.settings.duetEnabledCache ?: true),
                        onCheckedChange = { vm.setDuetEnabled(it) },
                        enabled = !duet.toggling,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = p.onAccent,
                            checkedTrackColor = p.accent
                        )
                    )
                }
                if (duet.toggling) {
                    Spacer(Modifier.height(8.dp))
                    Text("Saving…", color = p.muted, fontSize = 12.sp)
                }
                duet.error?.let { error ->
                    if (stats != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${error.message} (${error.code})",
                            color = p.accent, fontSize = 12.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { vm.refreshDuet(force = true) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.card, contentColor = p.text
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Retry") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuetCard(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun PairCard(vm: AppViewModel, pair: DuetPair) {
    val p = LocalPalette.current
    val me = vm.creds.username
    val other = pair.other
        ?: pair.users.firstOrNull { !it.equals(me, ignoreCase = true) }
        ?: pair.users.firstOrNull()
        ?: "Someone"
    DuetCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(p.accent.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    other.take(1).uppercase(),
                    color = p.onAccent, fontSize = 20.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "You & $other", color = p.text, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    DuetFormat.together(pair.secondsTogether) +
                        " · ${DuetFormat.sessions(pair.sessions)}" +
                        lastTogetherText(pair.lastTogetherAt),
                    color = p.muted, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        WhoDoesWhat(pair.actions)
        TopTracks(pair.topTracks)
    }
}

@Composable
private fun GroupCard(group: DuetGroup) {
    val p = LocalPalette.current
    DuetCard {
        Text(
            group.users.joinToString(", "),
            color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Text(
            DuetFormat.together(group.secondsTogether) +
                " · ${DuetFormat.sessions(group.sessions)}" +
                lastTogetherText(group.lastTogetherAt),
            color = p.muted, fontSize = 13.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        WhoDoesWhat(group.actions)
        TopTracks(group.topTracks)
    }
}

@Composable
private fun WhoDoesWhat(actions: Map<String, DuetActions>) {
    val p = LocalPalette.current
    val lines = DuetFormat.whoDoesWhat(actions)
    if (lines.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    lines.forEach { line ->
        Text("• $line", color = p.text.copy(alpha = 0.88f), fontSize = 13.sp)
    }
    // Full counts, small: who did how much of everything.
    Spacer(Modifier.height(6.dp))
    actions.entries.sortedBy { it.key }.forEach { (user, a) ->
        if (a.total > 0) {
            Text(
                "$user: ${a.queues} queued · ${a.skip} skips · ${a.pick} picks · " +
                    "${a.play} plays · ${a.pause} pauses · ${a.seek} seeks",
                color = p.muted, fontSize = 12.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TopTracks(tracks: List<DuetTopTrack>) {
    val p = LocalPalette.current
    if (tracks.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    Text(
        "Top tracks together", color = p.accent, fontSize = 13.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(4.dp))
    tracks.take(5).forEachIndexed { index, track ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${index + 1}", color = p.muted, fontSize = 13.sp,
                modifier = Modifier.width(22.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    track.displayTitle, color = p.text, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.displayArtist, color = p.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                DuetFormat.duration(track.seconds) +
                    if (track.plays > 0) " · ${track.plays}×" else "",
                color = p.muted, fontSize = 12.sp, maxLines = 1, softWrap = false
            )
        }
    }
}

/** " · last together Mar 4" from an ISO timestamp, when parseable. */
private fun lastTogetherText(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val instant = runCatching { Instant.parse(iso) }.getOrNull()
        ?: runCatching {
            java.time.OffsetDateTime.parse(iso).toInstant()
        }.getOrNull()
        ?: return ""
    val formatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
        .withZone(ZoneId.systemDefault())
    return " · last together ${formatter.format(instant)}"
}

/** Entry card for Home / Listen Together (v4.1). */
@Composable
fun DuetEntryCard(vm: AppViewModel, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val duet by vm.duet.collectAsState()
    val stats = duet.stats
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(CircleShape)
                .background(p.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Favorite, contentDescription = null,
                tint = p.accent, modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Duet Stats", color = p.text, fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                when {
                    stats == null -> "Your listening-together story"
                    !stats.enabled -> "Off — tap to turn counting back on"
                    stats.totals.secondsTogether > 0 ->
                        "${DuetFormat.together(stats.totals.secondsTogether)} together · " +
                            DuetFormat.sessions(stats.totals.sessions)
                    else -> "No duets yet — start a session together"
                },
                color = p.muted, fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Default.ChevronRight, contentDescription = null, tint = p.muted
        )
    }
}
