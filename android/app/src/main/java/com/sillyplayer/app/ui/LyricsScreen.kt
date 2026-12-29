package com.sillyplayer.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lyrics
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.LyricsParser
import com.sillyplayer.app.data.LyricsResult
import com.sillyplayer.app.data.Song

/**
 * v4.1 karaoke lyrics overlay for the full player (phone + car).
 *
 * Big lines, the sung line glowing in the theme accent and gently
 * scaled up, auto-scrolling to keep it centred, tap a timed line to
 * seek there. Unsynced lyrics render the same big readable list
 * without highlight/seek; no lyrics and load failures get honest
 * states with Retry. Reduced-motion toggle calms the glow/scale.
 */
@Composable
fun KaraokeLyricsOverlay(vm: AppViewModel, song: Song, onClose: () -> Unit) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    val playback by vm.player.state.collectAsState()
    var lyrics by remember(song.id) { mutableStateOf<LyricsResult?>(null) }
    var loading by remember(song.id) { mutableStateOf(true) }
    var error by remember(song.id) { mutableStateOf<AppError?>(null) }
    var reloadTick by remember(song.id) { mutableStateOf(0) }
    var reducedMotion by remember { mutableStateOf(vm.settings.lyricsReducedMotion) }

    LaunchedEffect(song.id, reloadTick) {
        loading = true
        error = null
        when (val result = vm.loadLyrics(song)) {
            is ApiResult.Ok -> lyrics = result.value
            is ApiResult.Err -> {
                lyrics = null
                error = AppError(result.code, result.message)
            }
        }
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg.copy(alpha = 0.96f))
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Lyrics, contentDescription = null,
                    tint = p.accent, modifier = Modifier.size(if (car) 30.dp else 24.dp)
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.displayTitle, color = p.text,
                        fontSize = if (car) 24.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        song.displayArtist +
                            when {
                                lyrics?.synced == true -> " · karaoke"
                                lyrics != null -> " · lyrics (not timed)"
                                else -> ""
                            },
                        color = p.muted, fontSize = if (car) 16.sp else 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = reducedMotion,
                        onCheckedChange = {
                            reducedMotion = it
                            vm.settings.lyricsReducedMotion = it
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = p.onAccent,
                            checkedTrackColor = p.accent
                        )
                    )
                    Text("Calm", color = p.muted, fontSize = 10.sp)
                }
                IconButton(onClose, modifier = Modifier.size(if (car) 64.dp else 52.dp)) {
                    Icon(
                        Icons.Default.Close, contentDescription = "Close lyrics",
                        tint = p.text, modifier = Modifier.size(if (car) 34.dp else 28.dp)
                    )
                }
            }

            when {
                loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = p.accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Loading lyrics…", color = p.muted, fontSize = 15.sp)
                    }
                }
                error != null -> Box(
                    Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            error!!.message, color = p.text, fontSize = 16.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Error code: ${error!!.code}",
                            color = p.accent, fontSize = 13.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { reloadTick++ },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.accent, contentColor = p.onAccent
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text("Retry") }
                    }
                }
                lyrics == null || lyrics!!.isEmpty -> Box(
                    Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Lyrics, contentDescription = null,
                            tint = p.muted, modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            if (song.isRadio) {
                                "Live radio has no lyrics here — enjoy the broadcast."
                            } else {
                                "No lyrics on your server for this song yet."
                            },
                            color = p.text, fontSize = 17.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Add lyrics in Navidrome and they'll sing along here.",
                            color = p.muted, fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    val result = lyrics!!
                    val positionMs = playback.positionMs
                    val currentIndex = if (result.synced) {
                        LyricsParser.currentIndex(result.lines, positionMs)
                    } else {
                        -1
                    }
                    val listState = rememberLazyListState()
                    // Keep the sung line centred; calm mode jumps
                    // instead of gliding. Only scrolls on line change.
                    LaunchedEffect(currentIndex, reducedMotion) {
                        if (currentIndex >= 0) {
                            val target = (currentIndex - 2).coerceAtLeast(0)
                            if (reducedMotion) {
                                listState.scrollToItem(target)
                            } else {
                                listState.animateScrollToItem(target)
                            }
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = 24.dp, vertical = 48.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(
                            if (car) 22.dp else 16.dp
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(
                            result.lines,
                            key = { index, line -> "$index-${line.startMs}-${line.text.hashCode()}" }
                        ) { index, line ->
                            if (line.text.isBlank()) {
                                Spacer(Modifier.height(if (car) 18.dp else 12.dp))
                            } else {
                                val isCurrent = index == currentIndex
                                val isPast = result.synced && currentIndex >= 0 &&
                                    index < currentIndex
                                val targetColor = when {
                                    isCurrent -> p.accent
                                    isPast -> p.muted.copy(alpha = 0.55f)
                                    else -> p.text.copy(alpha = 0.82f)
                                }
                                val color by animateColorAsState(
                                    targetValue = targetColor,
                                    animationSpec = tween(
                                        if (reducedMotion) 0 else 350
                                    ),
                                    label = "lyricColor"
                                )
                                val scale by animateFloatAsState(
                                    targetValue = if (isCurrent && !reducedMotion) {
                                        1.08f
                                    } else {
                                        1f
                                    },
                                    animationSpec = tween(350),
                                    label = "lyricScale"
                                )
                                Text(
                                    line.text,
                                    color = color,
                                    fontSize = when {
                                        car && isCurrent -> 38.sp
                                        car -> 30.sp
                                        isCurrent -> 27.sp
                                        else -> 21.sp
                                    },
                                    lineHeight = when {
                                        car && isCurrent -> 44.sp
                                        car -> 36.sp
                                        isCurrent -> 33.sp
                                        else -> 27.sp
                                    },
                                    fontWeight = if (isCurrent) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(
                                        shadow = if (isCurrent && !reducedMotion) {
                                            Shadow(
                                                color = p.accent2.copy(alpha = 0.85f),
                                                blurRadius = 22f
                                            )
                                        } else {
                                            null
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .scale(scale)
                                        .clip(RoundedCornerShape(14.dp))
                                        .then(
                                            if (line.startMs != null) {
                                                Modifier.clickable {
                                                    vm.player.seekTo(line.startMs)
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
