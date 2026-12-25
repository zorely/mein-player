package com.meinmusicplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.TextConvert
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

private enum class VisionTab(val label: String) {
    ALBUMS("專輯"), ARTISTS("歌手")
}

private data class VisionItem(
    val key: String,
    val name: String,
    val subtitle: String,
    val coverTrack: Track?,
    val open: () -> Unit,
)

/**
 * 封面視界: a fisheye wall of circular cover bubbles. The centre bubble is
 * enlarged, edge bubbles shrink and dim. Drag to browse, pinch to zoom,
 * tap a bubble to open that album / artist. Only bubbles near
 * the viewport are composed and covers come from the thumbnail cache, so
 * panning stays smooth with a large library.
 */
@Composable
fun CoverVisionScreen(
    repository: LibraryRepository,
    artwork: ArtworkCache,
    actions: MeinActions,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val tracks by repository.tracks.collectAsState()
    var tab by remember { mutableStateOf(VisionTab.ALBUMS) }
    var fullscreen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val albums = remember(tracks) { groupAlbums(tracks) }
    val artists = remember(tracks) { groupArtists(tracks) }

    val allItems: List<VisionItem> = when (tab) {
        VisionTab.ALBUMS -> albums.map { album ->
            VisionItem(
                key = "al-" + album.key,
                name = TextConvert.toTraditional(album.title),
                subtitle = ArtistName.format(album.artist, album.artistEn),
                coverTrack = album.tracks.firstOrNull(),
                open = { onClose(); actions.openAlbum(album.key) },
            )
        }
        VisionTab.ARTISTS -> artists.map { artist ->
            VisionItem(
                key = "ar-" + artist.key,
                name = ArtistName.format(artist.name, artist.nameEn),
                subtitle = "${artist.albumCount} 張專輯 · ${artist.tracks.size} 首",
                coverTrack = artist.tracks.firstOrNull(),
                open = { onClose(); actions.openArtist(artist.key) },
            )
        }
    }
    // Search filters the wall to matching covers.
    val items = if (query.isBlank()) allItems else {
        val q = query.trim().lowercase()
        allItems.filter {
            it.name.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        StarField(Modifier.fillMaxSize(), count = 26)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "關閉封面視界", tint = MeinColors.TextPrimary)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) query = ""
                }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "搜尋",
                        tint = if (searchOpen) MeinColors.AccentSoft else MeinColors.TextSecondary,
                    )
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.Filled.QueueMusic, contentDescription = "在播佇列", tint = MeinColors.TextSecondary)
                }
                IconButton(onClick = { fullscreen = !fullscreen }) {
                    Icon(
                        if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = if (fullscreen) "退出全螢幕" else "全螢幕",
                        tint = MeinColors.TextSecondary,
                    )
                }
            }
            if (!fullscreen) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(MeinColors.SurfaceVariant)
                            .padding(4.dp)
                    ) {
                        Row {
                            VisionTab.entries.forEach { option ->
                                val count = when (option) {
                                    VisionTab.ALBUMS -> albums.size
                                    VisionTab.ARTISTS -> artists.size
                                }
                                val selected = tab == option
                                Box(
                                    Modifier.clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) MeinColors.Accent
                                            else Color.Transparent
                                        )
                                        .clickable { tab = option }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        "${option.label} $count",
                                        color = if (selected) Color(0xFF0B1026)
                                        else MeinColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!fullscreen && searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            if (tab == VisionTab.ALBUMS) "搜尋專輯或歌手" else "搜尋歌手",
                            color = MeinColors.TextTertiary,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = MeinColors.TextTertiary)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "清除搜尋", tint = MeinColors.TextTertiary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (query.isNotBlank()) "找不到符合的封面"
                            else when (tab) {
                                VisionTab.ALBUMS -> "還沒有專輯"
                                VisionTab.ARTISTS -> "還沒有歌手"
                            },
                            color = MeinColors.TextSecondary,
                        )
                    }
                } else {
                    BubbleWall(
                        items = items,
                        artwork = artwork,
                        tabKey = tab.name,
                        showCapsule = !fullscreen,
                    )
                }
            }
        }
    }
}

@Composable
private fun BubbleWall(
    items: List<VisionItem>,
    artwork: ArtworkCache,
    tabKey: String,
    showCapsule: Boolean,
) {
    var panX by remember(tabKey) { mutableFloatStateOf(0f) }
    var panY by remember(tabKey) { mutableFloatStateOf(0f) }
    var zoom by remember(tabKey) { mutableFloatStateOf(1f) }
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val spacing = with(density) { 112.dp.toPx() } * zoom
        val cols = ceil(sqrt(items.size.toDouble())).toInt().coerceAtLeast(1)
        val rows = ceil(items.size.toDouble() / cols).toInt().coerceAtLeast(1)
        val maxDist = hypot(widthPx, heightPx) / 2f

        // Hex-packed centres relative to the wall centre, before panning.
        val centres = remember(items, cols, rows, spacing) {
            items.indices.map { index ->
                val col = index % cols
                val row = index / cols
                val x = (col - (cols - 1) / 2f + if (row % 2 == 1) 0.5f else 0f) * spacing
                val y = (row - (rows - 1) / 2f) * spacing * 0.87f
                x to y
            }
        }
        // Clamp pan so the wall cannot be dragged away entirely.
        val limitX = (cols * spacing) / 2f
        val limitY = (rows * spacing * 0.87f) / 2f
        val clampedPanX = panX.coerceIn(-limitX, limitX)
        val clampedPanY = panY.coerceIn(-limitY, limitY)

        val focusedIndex = remember(centres, clampedPanX, clampedPanY) {
            centres.indices.minByOrNull { i ->
                hypot(centres[i].first + clampedPanX, centres[i].second + clampedPanY)
            } ?: -1
        }
        // True fisheye displacement: bubbles near the centre are pushed
        // radially outward, so the enlarged centre bubble keeps a clear
        // gap from its neighbours instead of overlapping them.
        val displayCentres = centres.map { (cx, cy) ->
            val x = cx + clampedPanX
            val y = cy + clampedPanY
            val dist = hypot(x, y)
            val sigma = spacing * 1.7f
            val push = 1f + 0.38f * kotlin.math.exp(-(dist * dist) / (sigma * sigma))
            (x * push) to (y * push)
        }

        Box(
            Modifier.fillMaxSize().pointerInput(tabKey, items.size) {
                // One finger: drag to pan, tap to open. Two fingers: pinch.
                awaitPointerEventScope {
                    var downX = 0f
                    var downY = 0f
                    var downTime = 0L
                    var moved = 0f
                    var prevPinchDist = 0f
                    var pinching = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        when {
                            pressed.size >= 2 -> {
                                pinching = true
                                val dist = (pressed[0].position - pressed[1].position)
                                    .getDistance()
                                if (prevPinchDist > 0f && dist > 0f) {
                                    zoom = (zoom * dist / prevPinchDist)
                                        .coerceIn(0.55f, 2.4f)
                                }
                                prevPinchDist = dist
                                pressed.forEach { it.consume() }
                            }
                            pressed.size == 1 -> {
                                val change = pressed[0]
                                if (!change.previousPressed) {
                                    downX = change.position.x
                                    downY = change.position.y
                                    downTime = change.uptimeMillis
                                    moved = 0f
                                    pinching = false
                                    prevPinchDist = 0f
                                } else {
                                    val dx = change.position.x - change.previousPosition.x
                                    val dy = change.position.y - change.previousPosition.y
                                    moved += abs(dx) + abs(dy)
                                    panX += dx
                                    panY += dy
                                    change.consume()
                                }
                            }
                            else -> {
                                val up = event.changes.firstOrNull()
                                if (up != null && !pinching && moved < 24f &&
                                    up.uptimeMillis - downTime < 400
                                ) {
                                    // Tap: open the bubble under the finger.
                                    val tapX = downX - widthPx / 2f
                                    val tapY = downY - heightPx / 2f
                                    var best = -1
                                    var bestDist = Float.MAX_VALUE
                                    displayCentres.forEachIndexed { i, (cx, cy) ->
                                        val d = hypot(cx - tapX, cy - tapY)
                                        if (d < bestDist) {
                                            bestDist = d
                                            best = i
                                        }
                                    }
                                    if (best >= 0 && bestDist < spacing * 0.62f) {
                                        items[best].open()
                                    }
                                }
                                pinching = false
                                prevPinchDist = 0f
                                moved = 0f
                            }
                        }
                    }
                }
            }
        ) {
            // Draw far bubbles first; the focused centre bubble ends on top.
            val drawOrder = displayCentres.indices.sortedByDescending { i ->
                hypot(displayCentres[i].first, displayCentres[i].second)
            }
            drawOrder.forEach { index ->
                val (x, y) = displayCentres[index]
                // Cull bubbles outside the viewport.
                if (abs(x) > widthPx / 2f + spacing || abs(y) > heightPx / 2f + spacing) {
                    return@forEach
                }
                val dist = hypot(x, y)
                val t = (dist / maxDist).coerceIn(0f, 1f)
                // Fisheye: centre large and bright, edges small and dim.
                val scale = 1.30f - 0.85f * t
                val alpha = 1f
                val sizePx = spacing * 0.80f * scale
                val item = items[index]
                val bitmap = artwork.bitmap(item.coverTrack, 256)
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                (widthPx / 2f + x - sizePx / 2f).roundToInt(),
                                (heightPx / 2f + y - sizePx / 2f).roundToInt(),
                            )
                        }
                        .size(with(density) { sizePx.toDp() })
                        .graphicsLayer { this.alpha = alpha }
                        .clip(CircleShape)
                        .background(MeinColors.SurfaceVariant)
                ) {
                    ArtworkView(
                        bitmap,
                        item.key,
                        Modifier.fillMaxSize(),
                        corner = 999.dp,
                    )
                    if (index == focusedIndex) {
                        Box(
                            Modifier.fillMaxSize().clip(CircleShape)
                                .background(Color.Transparent)
                        )
                    }
                }
            }
        }

        if (showCapsule && focusedIndex in items.indices) {
            val focused = items[focusedIndex]
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MeinColors.Surface.copy(alpha = 0.92f))
                    .clickable { focused.open() }
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MarqueeText(
                        focused.name,
                        color = MeinColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    if (focused.subtitle.isNotBlank()) {
                        Text(
                            focused.subtitle,
                            color = MeinColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
