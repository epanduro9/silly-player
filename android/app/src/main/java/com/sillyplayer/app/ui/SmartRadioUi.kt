package com.sillyplayer.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.Song
import kotlin.math.sin

/**
 * v4.1 Smart Radio UI: the Home tile (next to Moods) and the status
 * bar in the full player (seed label, thumbs steering, exit). The
 * engine is SmartRadioManager; this file only renders its state.
 */
@Composable
fun SmartRadioCard(vm: AppViewModel, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val smart by vm.smartRadio.state.collectAsState()
    val tState = rememberAnimatedSeconds(active = true)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = !smart.loading) { vm.startSmartRadio() }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val t = tState.value
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color(0xFF7B2FF7), Color(0xFFF107A3))
                )
            )
            // Radio rings drifting from the icon end.
            val cx = size.height * 0.72f
            val cy = size.height * 0.5f
            for (i in 0 until 3) {
                val phase = ((t * 0.25f + i / 3f) % 1f)
                drawCircle(
                    Color.White.copy(alpha = 0.28f * (1f - phase)),
                    radius = size.height * (0.18f + 0.55f * phase),
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
            }
            for (i in 0 until 4) {
                val x = ((i * 0.27f + t * 0.01f * (1 + i % 2)) % 1.1f) - 0.05f
                drawCircle(
                    Color.White.copy(alpha = 0.10f),
                    radius = size.height * (0.22f + 0.08f * (i % 3)),
                    center = Offset(
                        size.width * x,
                        size.height * (0.3f + 0.4f * (0.5f + 0.5f * sin(t * 0.6f + i)))
                    )
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                if (smart.loading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp
                    )
                } else {
                    Icon(
                        Icons.Default.Radio, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Smart Radio", color = Color.White, fontSize = 18.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        smart.loading -> "Building your station…"
                        smart.active -> "On air · ${smart.seedLabel}"
                        else -> "Endless similar picks from your library"
                    },
                    color = Color.White.copy(alpha = 0.88f), fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            if (smart.active) {
                IconButton(onClick = { vm.smartRadio.stop() }) {
                    Icon(
                        Icons.Default.Close, contentDescription = "Stop Smart Radio",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Status bar inside the full player while a station runs: seed,
 * thumbs up/down for the current track, exit. Renders nothing when
 * Smart Radio is off (except a brief error, when there is one).
 */
@Composable
fun SmartRadioStatusBar(vm: AppViewModel, song: Song, big: Boolean = false) {
    val p = LocalPalette.current
    val smart by vm.smartRadio.state.collectAsState()
    if (!smart.active && !smart.loading) return
    val thumb = vm.smartRadio.thumbFor(song.id)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .padding(horizontal = 12.dp, vertical = if (big) 10.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            Icons.Default.Radio, contentDescription = null,
            tint = p.accent, modifier = Modifier.size(if (big) 28.dp else 22.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                if (smart.loading) "Building station…" else smart.seedLabel,
                color = p.text, fontSize = if (big) 16.sp else 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (smart.suspendedForSession) {
                    "Paused refills while listening together"
                } else {
                    "Endless picks · thumbs steer it"
                },
                color = p.muted, fontSize = if (big) 13.sp else 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { vm.smartRadio.thumbUp(song) },
            modifier = Modifier.size(if (big) 56.dp else 44.dp)
        ) {
            Icon(
                Icons.Default.ThumbUp,
                contentDescription = "More like this",
                tint = if (thumb == 1) p.accent else p.muted,
                modifier = Modifier.size(if (big) 28.dp else 22.dp)
            )
        }
        IconButton(
            onClick = { vm.smartRadio.thumbDown(song) },
            modifier = Modifier.size(if (big) 56.dp else 44.dp)
        ) {
            Icon(
                Icons.Default.ThumbDown,
                contentDescription = "Less like this — skip",
                tint = if (thumb == -1) p.accent else p.muted,
                modifier = Modifier.size(if (big) 28.dp else 22.dp)
            )
        }
        IconButton(
            onClick = { vm.smartRadio.stop() },
            modifier = Modifier.size(if (big) 56.dp else 44.dp)
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "Exit Smart Radio",
                tint = p.muted,
                modifier = Modifier.size(if (big) 28.dp else 22.dp)
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}
