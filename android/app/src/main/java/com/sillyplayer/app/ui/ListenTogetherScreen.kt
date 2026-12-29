package com.sillyplayer.app.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.sync.LobbySession
import com.sillyplayer.app.sync.SyncRole
import kotlin.math.sin

/**
 * Listen Together UI (v3.2): Home card, in-session banner, and the
 * lobby/session screen. the owner's design: no code needed for the main
 * path — open the lobby, see who's live and what they're playing, tap
 * to join mid-session and land synced. Codes remain for private
 * sessions and as a fallback. Themed from the active palette with a
 * small animated equalizer (animated is good), wrap-content sizing
 * throughout so nothing clips at larger font scales.
 */

/** Animated equalizer bars; [active] false freezes them low (paused). */
@Composable
private fun EqualizerBars(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    val tState = rememberAnimatedSeconds(active = true)
    Canvas(modifier.size(width = 26.dp, height = 20.dp)) {
        val t = tState.value
        val bars = 4
        val barW = size.width / (bars * 2 - 1)
        for (i in 0 until bars) {
            val level = if (active) {
                0.35f + 0.6f * (0.5f + 0.5f * sin(t * 3.1f + i * 1.9f))
            } else {
                0.22f
            }
            val h = size.height * level
            drawRoundRect(
                color = color,
                topLeft = Offset(i * barW * 2, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2, barW / 2)
            )
        }
    }
}

/** Home entry card, under Surprise me. Reflects live session state. */
@Composable
fun ListenTogetherCard(vm: AppViewModel, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    val tState = rememberAnimatedSeconds(active = true)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val t = tState.value
            drawRect(
                Brush.horizontalGradient(
                    listOf(p.card, p.accent2.copy(alpha = 0.55f), p.accent.copy(alpha = 0.75f))
                )
            )
            // Slow drifting glow orbs, same family as the Surprise card.
            for (i in 0 until 4) {
                val fx = ((i * 0.29f + t * 0.01f * (1 + i % 3)) % 1.15f) - 0.07f
                val fy = 0.5f + 0.36f * sin(t * 0.6f + i * 2.1f)
                drawCircle(
                    Color.White.copy(alpha = 0.10f),
                    radius = size.height * (0.3f + 0.1f * (i % 3)),
                    center = Offset(size.width * fx, size.height * fy)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape)
                    .background(p.accent.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Groups, contentDescription = null,
                    tint = p.onAccent, modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Listen Together", color = p.text, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (sync.role) {
                        SyncRole.HOST ->
                            "Hosting · code ${sync.code ?: ""} · ${sync.members.size} in session"
                        SyncRole.GUEST ->
                            "Listening with ${sync.hostName ?: "the host"} · ${sync.members.size} in session"
                        SyncRole.NONE ->
                            "Start a session or tap into one that's live"
                    },
                    color = p.text.copy(alpha = 0.82f), fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            EqualizerBars(
                color = p.accent,
                active = sync.inSession
            )
        }
    }
}

/**
 * Slim in-session strip above the mini player (all tabs): role, code,
 * member count, Leave. Tap opens the session screen.
 */
@Composable
fun ListenTogetherBanner(vm: AppViewModel, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    if (!sync.inSession) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EqualizerBars(color = p.accent, active = !sync.reconnecting)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    sync.reconnecting -> "Reconnecting…"
                    sync.role == SyncRole.HOST -> "Hosting Listen Together"
                    else -> "Listening with ${sync.hostName ?: "the host"}"
                },
                color = p.text, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "Code ${sync.code ?: ""} · ${sync.members.size} in session" +
                    " · you both control playback",
                color = p.muted, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = { vm.listenTogether.leaveSession() }) {
            Text("Leave", color = p.accent, fontSize = 14.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun ListenTogetherScreen(vm: AppViewModel, onBack: () -> Unit, onOpenDuet: () -> Unit = {}) {
    val sync by vm.listenTogether.state.collectAsState()
    val car = LocalCarLayout.current

    // Lobby polling lives exactly as long as this screen (manager keeps
    // the socket for a session, closes it otherwise).
    DisposableEffect(Unit) {
        vm.listenTogether.openLobby()
        onDispose { vm.listenTogether.closeLobby() }
    }

    if (car && !sync.inSession) {
        // v3.3 car layout: start/join on the left, live lobby on the
        // right — everything visible at once on the wide screen.
        Column(Modifier.fillMaxSize()) {
            ListenTogetherHeader(vm, onBack)
            DuetEntryCard(vm, onOpenDuet)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f)) {
                    StartSessionCard(vm)
                    JoinByCodeCard(vm)
                }
                Column(Modifier.weight(1.2f)) {
                    SectionHeader("Live sessions")
                    LobbyList(vm, Modifier.weight(1f))
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item { ListenTogetherHeader(vm, onBack) }
        item { DuetEntryCard(vm, onOpenDuet) }

        if (sync.inSession) {
            item { SessionPanel(vm) }
        } else {
            item { StartSessionCard(vm) }
            item { SectionHeader("Live sessions") }
            item { LobbyList(vm) }
            item { JoinByCodeCard(vm) }
        }
    }
}

@Composable
private fun ListenTogetherHeader(vm: AppViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    val car = LocalCarLayout.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(if (car) 56.dp else 48.dp)) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = p.text)
        }
        Column(Modifier.weight(1f)) {
            Text("Listen Together", color = p.text, fontSize = if (car) 28.sp else 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Same song, same moment — with whoever's live",
                color = p.muted, fontSize = if (car) 15.sp else 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        EqualizerBars(color = p.accent, active = sync.inSession)
    }
}

/** Live-session list with loading/error/empty states (phone + car). */
@Composable
private fun LobbyList(vm: AppViewModel, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    when {
        sync.lobbyLoading && sync.lobby.isEmpty() -> Box(
            modifier.fillMaxWidth().padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = p.accent)
        }
        sync.lobbyError != null && sync.lobby.isEmpty() -> Box(modifier) {
            ErrorBox(
                error = sync.lobbyError!!,
                serverHost = vm.repo.serverHost(),
                onRetry = { vm.listenTogether.openLobby() }
            )
        }
        sync.lobby.isEmpty() -> Box(modifier) {
            EmptyState(
                "No live sessions right now.\nStart one and it'll show up here for everyone."
            )
        }
        // Car passes a weighted modifier (own scroll region); on the
        // phone this sits inside the screen's LazyColumn, so rows render
        // in a plain Column — a nested LazyColumn would crash on
        // unbounded height.
        else -> if (LocalCarLayout.current) {
            LazyColumn(modifier = modifier) {
                items(sync.lobby, key = { it.code }) { session ->
                    LobbyRow(
                        session = session,
                        joining = sync.connecting,
                        onJoin = { vm.listenTogether.joinSession(session.code) }
                    )
                }
            }
        } else {
            Column(modifier) {
                sync.lobby.forEach { session ->
                    LobbyRow(
                        session = session,
                        joining = sync.connecting,
                        onJoin = { vm.listenTogether.joinSession(session.code) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StartSessionCard(vm: AppViewModel) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    var private by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .padding(16.dp)
    ) {
        Text("Start a session", color = p.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            "You host: whatever you play, everyone in the session hears in sync. " +
                "Play something first, or start now and pick a song after.",
            color = p.muted, fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (private) Icons.Default.Lock else Icons.Default.Public,
                contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Private (code only)", color = p.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (private) "Hidden from the lobby — share the code to invite"
                    else "Listed in the lobby — anyone can tap in",
                    color = p.muted, fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = private,
                onCheckedChange = { private = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = p.onAccent,
                    checkedTrackColor = p.accent,
                    uncheckedThumbColor = p.muted,
                    uncheckedTrackColor = p.surface
                )
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { vm.listenTogether.startSession(private) },
            enabled = !sync.connecting,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (sync.connecting) {
                CircularProgressIndicator(color = p.onAccent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                Text("Start session", fontSize = 16.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun LobbyRow(session: LobbySession, joining: Boolean, onJoin: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .clickable(enabled = !joining, onClick = onJoin)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (session.playing) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = if (session.playing) "Playing" else "Paused",
                tint = p.onAccent, modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${session.host}'s session",
                color = p.text, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (session.nowPlayingTitle != null) {
                    "♪ ${session.nowPlayingTitle}" +
                        (session.nowPlayingArtist?.let { " — $it" } ?: "") +
                        if (session.playing) "" else " (paused)"
                } else {
                    "Nothing playing yet"
                },
                color = p.muted, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                session.members.joinToString(", "),
                color = p.muted, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            EqualizerBars(color = p.accent, active = session.playing)
            Spacer(Modifier.height(4.dp))
            Text("Join", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun JoinByCodeCard(vm: AppViewModel) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    var code by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .padding(16.dp)
    ) {
        Text("Join with a code", color = p.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            "For private sessions. Joining replaces your queue with the host's.",
            color = p.muted, fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) },
                label = { Text("Session code") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.weight(1f),
                colors = textFieldColors(p)
            )
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = { vm.listenTogether.joinSession(code) },
                enabled = code.isNotBlank() && !sync.connecting,
                modifier = Modifier.height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Join", fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun SessionPanel(vm: AppViewModel) {
    val p = LocalPalette.current
    val sync by vm.listenTogether.state.collectAsState()
    val playerState by vm.player.state.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val isHost = sync.role == SyncRole.HOST
    val code = sync.code ?: ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.card)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            when {
                sync.reconnecting -> "Reconnecting…"
                isHost -> "You're hosting"
                else -> "Listening with ${sync.hostName ?: "the host"}"
            },
            color = p.text, fontSize = 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                sync.reconnecting -> "Connection dropped — rejoining automatically, stay put"
                isHost && sync.isPrivate -> "Private session — only people with the code can join"
                isHost -> "Live in the lobby — anyone can tap in, or share the code"
                sync.waitingForHost -> "Waiting for the host to play something…"
                else -> "Synced together — you both control playback"
            },
            color = p.muted, fontSize = 13.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            code,
            color = p.accent, fontSize = 44.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 6.sp, maxLines = 1, softWrap = false
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    vm.showMessage("Code $code copied")
                },
                colors = ButtonDefaults.buttonColors(containerColor = p.surface, contentColor = p.text),
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy code", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = {
                    val text = "Join my Listen Together session! " +
                        "Open the player, tap Listen Together, and join code $code — " +
                        "or find me in the live sessions list. " +
                        "Web player: ${com.sillyplayer.app.data.AppConfig.playerOrigin(vm.repo.creds.serverUrl)}"
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share session"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = p.surface, contentColor = p.text),
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", maxLines = 1, softWrap = false)
            }
        }

        playerState.currentSong?.let { song ->
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "${song.displayTitle} — ${song.displayArtist}",
                    color = p.text, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                EqualizerBars(color = p.accent, active = playerState.isPlaying)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "In this session (${sync.members.size})",
            color = p.text, fontSize = 15.sp,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        sync.members.forEach { member ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (member.isHost) Icons.Default.Groups else Icons.Default.Person,
                    contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    member.name,
                    color = p.text, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (member.isHost) {
                    Text(
                        "HOST",
                        color = p.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1, softWrap = false
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.listenTogether.leaveSession() },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.surface, contentColor = p.text),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                if (isHost) "End session" else "Leave session",
                fontSize = 16.sp, maxLines = 1, softWrap = false
            )
        }
        if (!isHost) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Leaving keeps the music playing on your own.",
                color = p.muted, fontSize = 12.sp, textAlign = TextAlign.Center
            )
        }
    }
}
