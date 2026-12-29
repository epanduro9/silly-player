package com.sillyplayer.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.DownloadState

/**
 * v3.3: true when the car / landscape layout is active (head unit or
 * forced in Settings). Provided once by MainActivity from the window
 * size + Settings mode; screens/components read it to widen grids,
 * enlarge touch targets and switch the player composition. Phone
 * portrait is always false in AUTO, so the phone layout is untouched.
 */
val LocalCarLayout = compositionLocalOf { false }

/** Content width in dp after the side rail (car) — for grid math. */
@Composable
fun carContentWidthDp(): Int {
    val config = LocalConfiguration.current
    val car = LocalCarLayout.current
    return config.screenWidthDp - if (car) CarLayoutMath.RAIL_WIDTH_DP else 0
}

/**
 * Renders [content] designed at [designWidth]x[designHeight] dp scaled
 * to [targetWidth] dp wide (height scales with it). The 23 player-style
 * artworks are fixed-size compositions (212–350dp); scaling the whole
 * stage keeps every style's internal geometry — rings, frames, dock
 * shelves, tach numbers — exactly as designed at any head-unit size,
 * instead of re-laying-out 23 scenes. Touch targets inside the stage
 * are artwork only (no buttons), so scaling is safe.
 */
@Composable
fun ScaledStage(
    designWidth: Dp,
    designHeight: Dp,
    targetWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scale = targetWidth.value / designWidth.value
    Layout(
        content = {
            Box(
                modifier = Modifier.requiredSize(designWidth, designHeight),
                contentAlignment = Alignment.Center
            ) { content() }
        },
        modifier = modifier
    ) { measurables, _ ->
        val placeable = measurables.first().measure(
            Constraints.fixed(designWidth.roundToPx(), designHeight.roundToPx())
        )
        val w = targetWidth.roundToPx()
        val h = (designHeight.value * scale).dp.roundToPx()
        layout(w, h) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/**
 * Song rows for a LazyColumn, one per row on the phone and two
 * side-by-side in car layout when the width allows (see
 * CarLayoutMath.songColumns). Same SongRow, same callbacks everywhere;
 * [onSongClick] receives the song's index in [songs] so playback queues
 * keep displayed order. Keys are index-backed (duplicate songs safe).
 */
fun LazyListScope.songRows(
    vm: AppViewModel,
    songs: List<Song>,
    dlState: DownloadState,
    columns: Int,
    keyPrefix: String,
    onSongClick: (Int, Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit
) {
    if (columns <= 1) {
        itemsIndexed(songs, key = { i, song -> "$keyPrefix-${song.id ?: song.displayTitle}#$i" }) { index, song ->
            SongRow(
                song, vm.repo.artworkUrlFor(song, 200), vm.settings.showFlacBadge,
                onClick = { onSongClick(index, song) },
                onLike = { vm.toggleStar(song) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                onPlayNext = { vm.playNext(song) },
                onAddToQueue = { vm.queueSong(song) },
                onStartRadio = { vm.startSmartRadioFromSong(song) },
                downloadState = vm.downloadStateFor(song, dlState),
                onDownload = { vm.downloadSong(song) },
                onRemoveDownload = { vm.removeDownload(song) }
            )
        }
    } else {
        val chunks = songs.withIndex().chunked(columns)
        itemsIndexed(chunks, key = { i, _ -> "$keyPrefix-chunk#$i" }) { _, chunk ->
            Row {
                chunk.forEach { (index, song) ->
                    Box(Modifier.weight(1f)) {
                        SongRow(
                            song, vm.repo.artworkUrlFor(song, 200), vm.settings.showFlacBadge,
                            onClick = { onSongClick(index, song) },
                            onLike = { vm.toggleStar(song) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            onPlayNext = { vm.playNext(song) },
                            onAddToQueue = { vm.queueSong(song) },
                            onStartRadio = { vm.startSmartRadioFromSong(song) },
                            downloadState = vm.downloadStateFor(song, dlState),
                            onDownload = { vm.downloadSong(song) },
                            onRemoveDownload = { vm.removeDownload(song) }
                        )
                    }
                }
                // Keep a lone last row at half width, aligned with the grid.
                repeat(columns - chunk.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
