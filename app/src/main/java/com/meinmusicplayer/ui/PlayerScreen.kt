package com.meinmusicplayer.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.palette.graphics.Palette
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.Lyrics
import com.meinmusicplayer.model.PlaybackUiState
import com.meinmusicplayer.model.PlayerController
import com.meinmusicplayer.model.RepeatMode
import com.meinmusicplayer.model.SettingsStore
import com.meinmusicplayer.model.SleepTimerMode
import com.meinmusicplayer.model.SleepTimerState
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.Format
import com.meinmusicplayer.util.TextConvert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

// ------------------------------------------------------------ cover colour

@Composable
fun rememberCoverColor(bitmap: Bitmap?): Color {
    var color by remember { mutableStateOf(MeinColors.SurfaceVariant) }
    LaunchedEffect(bitmap) {
        if (bitmap == null) {
            color = MeinColors.SurfaceVariant
        } else {
            color = withContext(Dispatchers.Default) {
                runCatching {
                    val palette = Palette.from(bitmap).maximumColorCount(16).generate()
                    val rgb = palette.vibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                    if (rgb != null) Color(rgb) else MeinColors.SurfaceVariant
                }.getOrDefault(MeinColors.SurfaceVariant)
            }
        }
    }
    return color
}

private fun darken(color: Color, factor: Float): Color = Color(
    red = color.red * factor,
    green = color.green * factor,
    blue = color.blue * factor,
    alpha = 1f,
)

// ------------------------------------------------------------ dynamic cover

@Composable
fun DynamicCoverBackground(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val exo = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(uri) {
        onDispose { exo.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exo
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        },
        update = { it.player = exo },
        modifier = modifier,
    )
}

// ------------------------------------------------------------ sleep timer text

@Composable
fun sleepTimerLabel(state: SleepTimerState): String? {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.mode, state.endsAtEpochMs) {
        while (state.mode == SleepTimerMode.MINUTES) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    return when (state.mode) {
        SleepTimerMode.OFF -> null
        SleepTimerMode.END_OF_TRACK -> "播完本曲後停止"
        SleepTimerMode.MINUTES -> {
            val remain = (state.endsAtEpochMs - now).coerceAtLeast(0)
            val totalSec = remain / 1000
            "睡眠定時 %d:%02d".format(totalSec / 60, totalSec % 60)
        }
    }
}

// ------------------------------------------------------------ player page

@Composable
fun PlayerScreen(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onClose: () -> Unit,
) {
    val state by player.state.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val sleep by player.sleepTimer.collectAsState()
    val track = state.current
    if (track == null) {
        Box(Modifier.fillMaxSize().background(MeinColors.Background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("尚未播放任何歌曲", color = MeinColors.TextSecondary)
                Spacer(Modifier.height(16.dp))
                Text("關閉", color = MeinColors.AccentSoft, modifier = Modifier.clickable { onClose() }.padding(12.dp))
            }
        }
        return
    }

    val bitmap = artwork.bitmap(track, 1200)
    val spec = specs.spec(track)
    val coverColor = rememberCoverColor(bitmap)
    var dynamicUri by remember(track.id) { mutableStateOf<Uri?>(null) }
    LaunchedEffect(track.id) {
        dynamicUri = runCatching { repository.dynamicCoverFor(track) }.getOrNull()
    }
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var lyricsLoaded by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(track.id) {
        lyrics = runCatching { repository.lyricsFor(track) }.getOrNull()
        lyricsLoaded = true
    }
    val fontScale by settings.lyricFontScale.collectAsState()

    BoxWithConstraints(Modifier.fillMaxSize().background(MeinColors.Background)) {
        val duo = maxWidth >= 600.dp && maxWidth > maxHeight * 1.05f || maxWidth >= 900.dp
        // Background: dynamic cover video full-screen, else cover-colour wash.
        if (dynamicUri != null) {
            DynamicCoverBackground(dynamicUri!!, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.78f))
                    )
                )
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(darken(coverColor, 0.55f), MeinColors.Background)
                    )
                )
            )
        }

        if (duo) {
            DuoLayout(
                track = track, state = state, bitmap = bitmap, spec = spec,
                coverColor = coverColor, lyrics = lyrics, lyricsLoaded = lyricsLoaded,
                fontScale = fontScale, player = player, actions = actions,
                isFavorite = track.id in favorites,
                onFavorite = { repository.toggleFavorite(track.id) },
                sleepLabel = sleepTimerLabel(sleep),
                onClose = onClose,
                onFontScale = { settings.setLyricFontScale(it) },
            )
        } else {
            PortraitLayout(
                track = track, state = state, bitmap = bitmap, spec = spec,
                coverColor = coverColor, player = player, actions = actions,
                isFavorite = track.id in favorites,
                onFavorite = { repository.toggleFavorite(track.id) },
                sleepLabel = sleepTimerLabel(sleep),
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun PlayerTopBar(
    track: Track,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    actions: MeinActions,
    onClose: () -> Unit,
    title: String = "正在播放",
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "收起播放頁", tint = MeinColors.TextPrimary)
        }
        Text(
            title,
            color = MeinColors.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "播放選單", tint = MeinColors.TextPrimary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (isFavorite) "取消收藏" else "收藏這首歌") },
                    leadingIcon = { Icon(if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null) },
                    onClick = { menuOpen = false; onFavorite() },
                )
                DropdownMenuItem(
                    text = { Text("加入歌單") },
                    leadingIcon = { Icon(Icons.Filled.PlaylistAdd, null) },
                    onClick = { menuOpen = false; actions.addToPlaylist(track) },
                )
                DropdownMenuItem(
                    text = { Text("睡眠定時") },
                    leadingIcon = { Icon(Icons.Filled.Bedtime, null) },
                    onClick = { menuOpen = false; actions.showSleepTimer() },
                )
                DropdownMenuItem(
                    text = { Text("播放佇列") },
                    leadingIcon = { Icon(Icons.Filled.QueueMusic, null) },
                    onClick = { menuOpen = false; actions.openQueue() },
                )
                DropdownMenuItem(
                    text = { Text("歌曲規格詳情") },
                    onClick = { menuOpen = false; actions.showSpec(track) },
                )
            }
        }
    }
}

@Composable
private fun PortraitLayout(
    track: Track,
    state: PlaybackUiState,
    bitmap: Bitmap?,
    spec: com.meinmusicplayer.model.AudioSpec?,
    coverColor: Color,
    player: PlayerController,
    actions: MeinActions,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    sleepLabel: String?,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    Column(
        Modifier.fillMaxSize().navigationBarsPadding()
            .padding(horizontal = MeinDesign.ScreenPadding),
    ) {
        PlayerTopBar(track, isFavorite, onFavorite, actions, onClose)
        Spacer(Modifier.height(8.dp))
        var dragTotal by remember(track.id) { mutableFloatStateOf(0f) }
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .pointerInput(track.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onDragEnd = {
                            val threshold = with(density) { 72.dp.toPx() }
                            if (dragTotal < -threshold) player.next()
                            else if (dragTotal > threshold) player.previous()
                            dragTotal = 0f
                        },
                        onDragCancel = { dragTotal = 0f },
                    ) { _, amount -> dragTotal += amount }
                }
        ) {
            ArtworkView(bitmap, track.album + track.artist, Modifier.fillMaxSize(), corner = MeinDesign.CornerLarge)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    displayTitle(track),
                    color = MeinColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    displayArtist(track),
                    color = MeinColors.AccentSoft,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    displayAlbum(track),
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏",
                    tint = if (isFavorite) Color(0xFFFF7A9C) else MeinColors.TextSecondary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        QualityBadges(spec)
        if (sleepLabel != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(MeinColors.SurfaceVariant)
                    .clickable { actions.showSleepTimer() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Bedtime, null, tint = MeinColors.Amber, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(sleepLabel, color = MeinColors.Amber, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.weight(1f))
        ProgressBlock(state, player, coverColor)
        TransportControls(state, player, large = true)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.openLyrics) {
                Icon(Icons.Filled.Lyrics, contentDescription = "歌詞", tint = MeinColors.TextSecondary)
            }
            IconButton(onClick = actions.openQueue) {
                Icon(Icons.Filled.QueueMusic, contentDescription = "播放佇列", tint = MeinColors.TextSecondary)
            }
            IconButton(onClick = actions.showSleepTimer) {
                Icon(
                    Icons.Filled.Bedtime,
                    contentDescription = "睡眠定時",
                    tint = if (sleepLabel != null) MeinColors.Amber else MeinColors.TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DuoLayout(
    track: Track,
    state: PlaybackUiState,
    bitmap: Bitmap?,
    spec: com.meinmusicplayer.model.AudioSpec?,
    coverColor: Color,
    lyrics: Lyrics?,
    lyricsLoaded: Boolean,
    fontScale: Float,
    player: PlayerController,
    actions: MeinActions,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    sleepLabel: String?,
    onClose: () -> Unit,
    onFontScale: (Float) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            // Left: cover fills its half and melts into the lyric side.
            Box(Modifier.fillMaxHeight().weight(0.92f)) {
                ArtworkView(bitmap, track.album + track.artist, Modifier.fillMaxSize(), corner = 0.dp)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, MeinColors.Background.copy(alpha = 0.92f))
                        )
                    )
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                        )
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 28.dp, end = 40.dp, bottom = 206.dp)
                ) {
                    Text(
                        displayTitle(track),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(displayArtist(track), color = MeinColors.AccentSoft, fontSize = 16.sp, maxLines = 1)
                    Spacer(Modifier.height(8.dp))
                    QualityBadges(spec)
                }
            }
            // Right: pure lyrics.
            Box(Modifier.fillMaxHeight().weight(1.08f).padding(top = 60.dp, end = 28.dp, bottom = 196.dp)) {
                if (lyrics != null && lyrics.lines.isNotEmpty()) {
                    LyricsView(
                        lyrics = lyrics,
                        positionMs = state.positionMs,
                        fontScale = fontScale,
                        accent = MeinColors.AccentSoft,
                        onSeek = { player.seekTo(it) },
                        onFontScale = onFontScale,
                    )
                } else {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(displayTitle(track), color = MeinColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (lyricsLoaded) "這首歌沒有本地歌詞" else "載入歌詞中…",
                            color = MeinColors.TextSecondary,
                        )
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter)) {
            PlayerTopBar(track, isFavorite, onFavorite, actions, onClose)
        }
        // Floating control bar.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 14.dp)
                .clip(RoundedCornerShape(MeinDesign.CornerLarge))
                .background(MeinColors.Surface.copy(alpha = 0.88f))
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(track), color = MeinColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(
                        sleepLabel ?: displayArtist(track),
                        color = if (sleepLabel != null) MeinColors.Amber else MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "收藏",
                        tint = if (isFavorite) Color(0xFFFF7A9C) else MeinColors.TextSecondary,
                    )
                }
                IconButton(onClick = actions.openQueue) {
                    Icon(Icons.Filled.QueueMusic, contentDescription = "播放佇列", tint = MeinColors.TextSecondary)
                }
            }
            ProgressBlock(state, player, coverColor, compact = true)
            TransportControls(state, player, large = false)
        }
    }
}

@Composable
private fun ProgressBlock(
    state: PlaybackUiState,
    player: PlayerController,
    accent: Color,
    compact: Boolean = false,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = state.durationMs.coerceAtLeast(0)
    val position = if (dragging) (dragValue * duration).toLong() else state.positionMs
    Column {
        Slider(
            value = if (dragging) dragValue
            else if (duration > 0) (state.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                if (duration > 0) player.seekTo((dragValue * duration).toLong())
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = MeinColors.TextPrimary,
                activeTrackColor = MeinColors.AccentSoft,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
            modifier = Modifier.fillMaxWidth().height(if (compact) 28.dp else 36.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(Format.duration(position), color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Text(
                "-" + Format.duration((duration - position).coerceAtLeast(0)),
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun TransportControls(state: PlaybackUiState, player: PlayerController, large: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { player.setShuffle(!state.shuffle) }) {
            Icon(
                Icons.Filled.Shuffle,
                contentDescription = "隨機播放",
                tint = if (state.shuffle) MeinColors.Amber else MeinColors.TextSecondary,
            )
        }
        IconButton(onClick = { player.previous() }, modifier = Modifier.size(if (large) 56.dp else 48.dp)) {
            Icon(Icons.Filled.SkipPrevious, contentDescription = "上一首", tint = MeinColors.TextPrimary, modifier = Modifier.size(if (large) 40.dp else 34.dp))
        }
        Box(
            Modifier.size(if (large) 76.dp else 60.dp)
                .clip(CircleShape)
                .background(MeinColors.TextPrimary)
                .clickable { player.togglePlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "暫停" else "播放",
                tint = MeinColors.Background,
                modifier = Modifier.size(if (large) 42.dp else 34.dp),
            )
        }
        IconButton(onClick = { player.next() }, modifier = Modifier.size(if (large) 56.dp else 48.dp)) {
            Icon(Icons.Filled.SkipNext, contentDescription = "下一首", tint = MeinColors.TextPrimary, modifier = Modifier.size(if (large) 40.dp else 34.dp))
        }
        IconButton(onClick = { player.cycleRepeat() }) {
            Icon(
                if (state.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                contentDescription = "循環播放",
                tint = if (state.repeat == RepeatMode.OFF) MeinColors.TextSecondary else MeinColors.Amber,
            )
        }
    }
}

// ------------------------------------------------------------ lyrics page

@Composable
fun LyricsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    artwork: ArtworkCache,
    onClose: () -> Unit,
) {
    val state by player.state.collectAsState()
    val track = state.current
    val fontScale by settings.lyricFontScale.collectAsState()
    if (track == null) {
        Box(Modifier.fillMaxSize().background(MeinColors.Background), contentAlignment = Alignment.Center) {
            Text("尚未播放任何歌曲", color = MeinColors.TextSecondary)
        }
        return
    }
    val bitmap = artwork.bitmap(track, 1200)
    val coverColor = rememberCoverColor(bitmap)
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var loaded by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(track.id) {
        lyrics = runCatching { repository.lyricsFor(track) }.getOrNull()
        loaded = true
    }
    // Keep text readable: lift a too-dark cover colour toward the accent.
    val accent = remember(coverColor) {
        val luminance = 0.299f * coverColor.red + 0.587f * coverColor.green + 0.114f * coverColor.blue
        if (luminance < 0.35f) MeinColors.AccentSoft
        else Color(
            red = (coverColor.red + 0.45f).coerceAtMost(1f),
            green = (coverColor.green + 0.45f).coerceAtMost(1f),
            blue = (coverColor.blue + 0.45f).coerceAtMost(1f),
        )
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(darken(coverColor, 0.5f), MeinColors.Background))
        )
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "收起歌詞", tint = MeinColors.TextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(displayArtist(track), color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                if (lyrics != null) {
                    BadgeChip(lyrics!!.source, MeinColors.AccentSoft)
                    Spacer(Modifier.width(12.dp))
                }
            }
            val current = lyrics
            if (current != null && current.lines.isNotEmpty()) {
                LyricsView(
                    lyrics = current,
                    positionMs = state.positionMs,
                    fontScale = fontScale,
                    accent = accent,
                    onSeek = { player.seekTo(it) },
                    onFontScale = { settings.setLyricFontScale(it) },
                    modifier = Modifier.weight(1f).padding(horizontal = MeinDesign.ScreenPadding),
                )
                Text(
                    "點按歌詞跳到該句 · 雙指縮放調整字體",
                    color = MeinColors.TextTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.Lyrics,
                        title = if (loaded) "沒有本地歌詞" else "載入歌詞中…",
                        detail = if (loaded)
                            "這首歌沒有內置歌詞，專輯資料夾裡也沒有同名的 .ttml 或 .lrc 檔案。Mein Player 只讀本地歌詞，不會連網查詢。"
                        else "正在讀取本地歌詞檔案。",
                    )
                }
            }
        }
    }
}

@Composable
fun LyricsView(
    lyrics: Lyrics,
    positionMs: Long,
    fontScale: Float,
    accent: Color,
    onSeek: (Long) -> Unit,
    onFontScale: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val currentIndex = lyrics.lineIndexAt(positionMs)
    var localScale by remember(fontScale) { mutableFloatStateOf(fontScale) }
    val scaleState = rememberUpdatedState(localScale)
    val saveScale = rememberUpdatedState(onFontScale)

    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0 && !listState.isScrollInProgress) {
            val viewport = listState.layoutInfo.viewportSize.height
            runCatching {
                listState.animateScrollToItem(currentIndex, -(viewport / 3))
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().pointerInput(Unit) {
            // Two-finger pinch only; one finger keeps scrolling the list.
            awaitPointerEventScope {
                var prevDistance = 0f
                var pinching = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size >= 2) {
                        val distance = (pressed[0].position - pressed[1].position).getDistance()
                        if (prevDistance > 0f && distance > 0f) {
                            val next = (scaleState.value * (distance / prevDistance))
                                .coerceIn(0.7f, 2.2f)
                            localScale = next
                            pressed.forEach { it.consume() }
                        }
                        prevDistance = distance
                        pinching = true
                    } else {
                        if (pinching) saveScale.value(scaleState.value)
                        pinching = false
                        prevDistance = 0f
                    }
                }
            }
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { Spacer(Modifier.height(120.dp)) }
        itemsIndexed(lyrics.lines, key = { index, line -> "$index-${line.startMs}" }) { index, line ->
            val isCurrent = index == currentIndex
            val baseSize = (if (isCurrent) 26f else 20f) * localScale
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { onSeek(line.startMs) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (line.words.isNotEmpty()) {
                    Text(
                        buildAnnotatedString {
                            line.words.forEach { word ->
                                val sung = positionMs >= word.startMs
                                withStyle(
                                    SpanStyle(
                                        color = when {
                                            isCurrent && sung -> accent
                                            isCurrent -> MeinColors.TextPrimary
                                            else -> MeinColors.TextSecondary.copy(alpha = 0.55f)
                                        },
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    )
                                ) { append(TextConvert.toTraditional(word.text)) }
                            }
                        },
                        fontSize = baseSize.sp,
                        lineHeight = (baseSize * 1.35f).sp,
                    )
                } else {
                    Text(
                        TextConvert.toTraditional(line.text),
                        color = if (isCurrent) MeinColors.TextPrimary
                        else MeinColors.TextSecondary.copy(alpha = 0.55f),
                        fontSize = baseSize.sp,
                        lineHeight = (baseSize * 1.35f).sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                line.transliteration?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        TextConvert.toTraditional(it),
                        color = if (isCurrent) accent.copy(alpha = 0.9f)
                        else MeinColors.TextTertiary.copy(alpha = 0.7f),
                        fontSize = (baseSize * 0.62f).sp,
                    )
                }
                line.translation?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        TextConvert.toTraditional(it),
                        color = if (isCurrent) MeinColors.TextSecondary
                        else MeinColors.TextTertiary.copy(alpha = 0.7f),
                        fontSize = (baseSize * 0.66f).sp,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(160.dp)) }
    }
}

// ------------------------------------------------------------ queue page

@Composable
fun QueueScreen(
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onClose: () -> Unit,
) {
    val state by player.state.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        if (state.currentIndex > 2) {
            runCatching { listState.scrollToItem(state.currentIndex - 2) }
        }
    }
    Column(Modifier.fillMaxSize().background(MeinColors.Background).statusBarsPadding().navigationBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "收起佇列", tint = MeinColors.TextPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text("播放佇列", color = MeinColors.TextPrimary, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${state.queue.size} 首" +
                        (if (state.shuffle) " · 隨機" else "") +
                        when (state.repeat) {
                            RepeatMode.ALL -> " · 全部循環"
                            RepeatMode.ONE -> " · 單曲循環"
                            RepeatMode.OFF -> ""
                        },
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (state.queue.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.QueueMusic,
                title = "佇列是空的",
                detail = "從歌曲、專輯或歌單點按一首歌，播放佇列就會出現在這裡。",
            )
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(state.queue, key = { index, track -> "$index-${track.id}" }) { index, track ->
                    SongRow(
                        track = track,
                        artwork = artwork,
                        specs = specs,
                        isCurrent = index == state.currentIndex,
                        isPlaying = state.isPlaying,
                        isFavorite = track.id in favorites,
                        playCount = playCounts[track.id] ?: 0,
                        onClick = { player.playQueue(state.queue, index) },
                        onLongClick = { actions.trackMenu(track, state.queue, index) },
                        onFavoriteClick = { repository.toggleFavorite(track.id) },
                        trailing = {
                            Row {
                                IconButton(
                                    onClick = { if (index > 0) player.moveQueueItem(index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "上移", tint = MeinColors.TextTertiary, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { if (index < state.queue.lastIndex) player.moveQueueItem(index, index + 1) },
                                    enabled = index < state.queue.lastIndex,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "下移", tint = MeinColors.TextTertiary, modifier = Modifier.size(20.dp))
                                }
                                IconButton(
                                    onClick = { player.removeQueueItem(index) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "從佇列移除", tint = MeinColors.TextTertiary, modifier = Modifier.size(20.dp))
                                }
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
