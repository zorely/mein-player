package com.meinmusicplayer.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import com.meinmusicplayer.model.LYRIC_OFFSET_GLOBAL_KEY
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.effectiveLyricOffsetMs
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

/** Cover hue at readable saturation/brightness for lyric text. */
private fun coverLyricColor(color: Color, dim: Boolean = false): Color {
    val maxC = maxOf(color.red, color.green, color.blue)
    val minC = minOf(color.red, color.green, color.blue)
    val delta = maxC - minC
    val hue = when {
        delta == 0f -> 265f
        maxC == color.red -> 60f * (((color.green - color.blue) / delta) % 6f)
        maxC == color.green -> 60f * ((color.blue - color.red) / delta + 2f)
        else -> 60f * ((color.red - color.green) / delta + 4f)
    }
    return hueColor(hue, saturation = if (dim) 0.38f else 0.52f,
        value = if (dim) 0.82f else 1f)
}

/** Cover colour lifted toward white by [amount] (0..1), hue kept. */
private fun lighten(color: Color, amount: Float): Color = Color(
    red = color.red + (1f - color.red) * amount,
    green = color.green + (1f - color.green) * amount,
    blue = color.blue + (1f - color.blue) * amount,
    alpha = 1f,
)

// ------------------------------------------------------------ dynamic cover

@Composable
fun DynamicCoverBackground(
    uri: Uri,
    modifier: Modifier = Modifier,
    onError: (String) -> Unit = {},
    // Landscape: fit the whole video by height on the left, still
    // playing; the cover-colour gradient melts it into the lyrics.
    fitFullHeight: Boolean = false,
) {
    val context = LocalContext.current
    var failed by remember(uri) { mutableStateOf(false) }
    var videoAspect by remember(uri) { mutableFloatStateOf(0f) }
    val exo = remember(uri) {
        // Second decoder beside the audio player: never decode the
        // video's audio track, and cap resolution — tall artwork can
        // be 1080x1920+, full-size decode + fullscreen blur is a
        // memory/GPU spike that can get the process killed with no
        // crash log. 720x1280 is plenty behind the gradient.
        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true)
                    .setMaxVideoSize(720, 1280)
            )
        }
        runCatching {
            ExoPlayer.Builder(context).setTrackSelector(trackSelector).build()
        }.getOrNull()?.apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ALL
            setMediaItem(MediaItem.fromUri(uri))
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    if (videoSize.height > 0) {
                        videoAspect = videoSize.width.toFloat() / videoSize.height
                    }
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    failed = true
                    onError(error.errorCodeName + ": " + (error.message ?: "未知錯誤"))
                }
            })
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(uri) {
        onDispose {
            // Stop before release so the surface/codec teardown is
            // ordered; a bare release while PlayerView is detaching
            // can race native codec shutdown.
            runCatching { exo?.stop() }
            runCatching { exo?.clearMediaItems() }
            runCatching { exo?.release() }
        }
    }
    // On decode failure render nothing so the static cover beneath shows.
    if (failed || exo == null) return
    // Whole video, never cropped/zoomed: sized by its real aspect,
    // top-aligned like the static cover; blank area shows the blurred
    // static-cover colour extension underneath.
    Box(modifier) {
    // TextureView (not PlayerView/SurfaceView) so the feather mask
    // composites over the video and the bottom edge melts into the
    // colour extension with no seam line.
    androidx.compose.runtime.key(uri) {
    AndroidView(
        factory = { ctx ->
            android.view.TextureView(ctx).apply {
                isOpaque = true // opaque: transparent TextureView keeps last frame = ghost on track switch
                exo.setVideoTextureView(this)
            }
        },
        update = { exo.setVideoTextureView(it) },
        modifier = if (videoAspect > 0f && fitFullHeight) {
            Modifier.align(Alignment.CenterStart).fillMaxHeight()
                .aspectRatio(videoAspect)
        } else if (videoAspect > 0f) {
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .aspectRatio(videoAspect).featherBottom(0.68f)
        } else {
            Modifier.fillMaxSize()
        },
        onRelease = { view -> runCatching { exo.clearVideoTextureView(view) } },
    )
    }
    }
}

/**
 * Playback position interpolated between the controller's 50ms ticks.
 * Highlighting straight off the tick made lyrics step/lag behind the
 * audio; extrapolating from the last tick with the frame clock keeps
 * word highlight and line changes in sync. Snaps on seek/pause.
 */
@Composable
fun rememberDisplayPosition(positionMs: Long, isPlaying: Boolean): Long {
    var display by remember { mutableLongStateOf(positionMs) }
    val anchor = remember { longArrayOf(positionMs, 0L) }
    LaunchedEffect(positionMs, isPlaying) {
        anchor[0] = positionMs
        anchor[1] = System.nanoTime() / 1_000_000
        display = positionMs
    }
    // Frame loop only while ticks keep arriving: if the position
    // stops advancing (pause, stall, screenshot fake) the loop exits
    // instead of spinning forever, and restarts on the next tick.
    LaunchedEffect(positionMs, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            val now = System.nanoTime() / 1_000_000
            if (now - anchor[1] > 400L) break
            androidx.compose.runtime.withFrameMillis {
                val elapsed = System.nanoTime() / 1_000_000 - anchor[1]
                // Cap extrapolation just past one tick so a stalled
                // controller cannot run the lyrics ahead.
                display = anchor[0] + elapsed.coerceIn(0L, 120L)
            }
        }
    }
    return display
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
    initialPlayerMenuOpen: Boolean = false,
    animateWaveform: Boolean = true,
    initialBottomIconsVisible: Boolean = true,
    // Screenshot-only: render the dynamic-cover adaptive UI state
    // without a real video file.
    forceDynamicCoverUi: Boolean = false,
    // Root hosts the cover during the album->player expand so the
    // same dynamic-cover instance grows without restarting.
    externalCover: Boolean = false,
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
    // Capsule Kbps is the real average (file size / duration), never
    // a theoretical PCM value (24Bit x 48kHz x 2 = 2304) or a missing
    // cached value (FLAC parsed before Kbps was computed).
    val allTracks by repository.tracks.collectAsState()
    // Real Kbps from the library copy of this track (restored/queue
    // tracks can carry size 0); a cached value equal to the theoretical
    // PCM rate (24Bit x 48kHz x 2 = 2304) is never shown.
    val libraryTrack = allTracks.firstOrNull { it.id == track.id }
    val sizeForKbps = maxOf(track.sizeBytes, libraryTrack?.sizeBytes ?: 0L)
    val durationForKbps = maxOf(track.durationMs, libraryTrack?.durationMs ?: 0L)
    val spec = specs.spec(track)?.let { s ->
        val real = if (sizeForKbps > 0 && durationForKbps > 0)
            (sizeForKbps * 8.0 / (durationForKbps / 1000.0) / 1000.0).toInt().takeIf { it > 0 }
        else null
        val theoretical = if (s.bitDepth != null && s.sampleRateHz != null && s.channels != null)
            s.bitDepth * s.sampleRateHz * s.channels / 1000 else null
        s.copy(bitrateKbps = real ?: s.bitrateKbps?.takeIf { it != theoretical })
    }
    // Same-song versions for the quality picker: same title + artist,
    // best spec first (Hi-Res, then HiFi, then sample rate / bit depth).
    val versions = remember(allTracks, track.id) {
        allTracks.filter {
            it.title.trim().equals(track.title.trim(), ignoreCase = true) &&
                it.artist.trim().equals(track.artist.trim(), ignoreCase = true)
        }.sortedWith(
            compareByDescending<Track> { it.spec?.isHiRes == true }
                .thenByDescending { it.spec?.isHiFi == true }
                .thenByDescending { it.spec?.sampleRateHz ?: 0 }
                .thenByDescending { it.spec?.bitDepth ?: 0 }
                .thenByDescending { it.sizeBytes }
        ).ifEmpty { listOf(track) }
    }
    val coverColor = rememberCoverColor(bitmap)
    var dynamicUri by remember(track.id) { mutableStateOf<Uri?>(null) }
    var dynamicError by remember(track.id) { mutableStateOf<String?>(null) }
    var showDiagnostic by remember(track.id) { mutableStateOf(false) }
    var diagnosticText by remember(track.id) { mutableStateOf("") }
    var diagnosticRefreshTick by remember(track.id) { mutableStateOf(0) }
    val configuration = LocalConfiguration.current
    // Fullscreen portrait cover prefers the tall animated artwork;
    // landscape/duo keeps the square one.
    val preferTall = configuration.screenHeightDp >= configuration.screenWidthDp
    // Dynamic covers need READ_MEDIA_VIDEO. If missing, ask right here
    // on the player page (system remembers the grant; no rescan needed,
    // the cover is queried live per track).
    val playerContext = LocalContext.current
    var videoPermissionTick by remember { mutableStateOf(0) }
    val videoPermissionLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted -> if (granted) videoPermissionTick++ }
    LaunchedEffect(track.id) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            playerContext.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            videoPermissionLauncher.launch(android.Manifest.permission.READ_MEDIA_VIDEO)
        }
    }
    LaunchedEffect(track.id, preferTall, videoPermissionTick, diagnosticRefreshTick) {
        dynamicUri = runCatching {
            repository.dynamicCoverFor(track, preferTall)
        }.getOrNull()
    }
    LaunchedEffect(showDiagnostic, track.id, diagnosticRefreshTick) {
        if (showDiagnostic) {
            diagnosticText = runCatching { repository.dynamicCoverDiagnostic(track) }
                .getOrElse { "診斷失敗：${it.message}" }
        }
    }
    var lyrics by remember(track.id) { mutableStateOf<Lyrics?>(null) }
    var lyricsLoaded by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(track.id) {
        lyrics = runCatching { repository.lyricsFor(track) }.getOrNull()
        lyricsLoaded = true
    }
    val fontScale by settings.lyricFontScale.collectAsState()
    val lyricOffsets by settings.lyricOffsetsMs.collectAsState()
    val mpeghDecoder by settings.mpeghDecoder.collectAsState()
    val mpeghPcmBits by settings.mpeghPcmBits.collectAsState()
    val lyricOffsetMs = effectiveLyricOffsetMs(lyricOffsets, track.id)

    var pullDownTotal by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(if (externalCover) Color.Transparent else MeinColors.Background)
            // Pull down anywhere on the player page to go back
            // (no top-left arrow any more).
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { pullDownTotal = 0f },
                    onDragEnd = {
                        if (pullDownTotal > 90.dp.toPx()) onClose()
                        pullDownTotal = 0f
                    },
                    onDragCancel = { pullDownTotal = 0f },
                ) { _, dragAmount -> pullDownTotal += dragAmount }
            },
    ) {
        val duo = maxWidth >= 600.dp && maxWidth > maxHeight * 1.05f || maxWidth >= 900.dp
        if (externalCover) {
            // Cover drawn by Root's expanding host underneath.
        } else if (duo) {
            LandscapeCoverBlend(
                bitmap = bitmap,
                seed = track.album + track.artist,
                coverColor = coverColor,
                dynamicUri = dynamicUri,
                onDynamicError = { dynamicError = it },
            )
        } else {
            FullscreenCover(
                bitmap = bitmap,
                seed = track.album + track.artist,
                coverColor = coverColor,
                dynamicUri = dynamicUri,
                dynamic = dynamicUri != null || forceDynamicCoverUi,
                onDynamicError = { dynamicError = it },
            )
        }

        if (duo) {
            DuoLayout(
                track = track, state = state, bitmap = bitmap, spec = spec,
                dynamicUri = dynamicUri,
                coverColor = coverColor, lyrics = lyrics, lyricsLoaded = lyricsLoaded,
                fontScale = fontScale, player = player, actions = actions,
                isFavorite = track.id in favorites,
                onFavorite = { repository.toggleFavorite(track.id) },
                sleepLabel = sleepTimerLabel(sleep),
                onClose = onClose,
                onCoverLongPress = { showDiagnostic = true },
                onDynamicError = { dynamicError = it },
                onFontScale = { settings.setLyricFontScale(it) },
                lyricOffsetMs = lyricOffsetMs,
            )
        } else {
            PortraitLayout(
                track = track, state = state, bitmap = bitmap, spec = spec,
                dynamicUri = dynamicUri, lyrics = lyrics,
                coverColor = coverColor, player = player, actions = actions,
                isFavorite = track.id in favorites,
                onFavorite = { repository.toggleFavorite(track.id) },
                sleepLabel = sleepTimerLabel(sleep),
                onClose = onClose,
                onCoverLongPress = { showDiagnostic = true },
                onDynamicError = { dynamicError = it },
                initialPlayerMenuOpen = initialPlayerMenuOpen,
                lyricOffsetMs = lyricOffsetMs,
                animateWaveform = animateWaveform,
                fontScale = fontScale,
                isDynamic = dynamicUri != null || forceDynamicCoverUi,
                initialBottomIconsVisible = initialBottomIconsVisible,
                mpeghDecoder = mpeghDecoder,
                mpeghPcmBits = mpeghPcmBits,
                versions = versions,
                onSwitchVersion = { version ->
                    // Replace current queue item with the chosen version,
                    // keep queue order and resume near the same position.
                    val queue = state.queue.toMutableList()
                    val index = state.currentIndex
                    if (index in queue.indices) {
                        queue[index] = version
                        val position = state.positionMs
                        player.playQueue(queue, index)
                        player.seekTo(position)
                    } else {
                        player.playQueue(listOf(version), 0)
                    }
                },
            )
        }
        if (showDiagnostic) {
            AlertDialog(
                onDismissRequest = { showDiagnostic = false },
                title = { Text("動態封面診斷") },
                text = {
                    Text(
                        diagnosticText +
                            (dynamicError?.let { "\n播放錯誤：$it" } ?: "\n播放錯誤：（無）")
                    )
                },
                dismissButton = {
                    TextButton(onClick = {
                        // Re-fetch even when the cached track has no path:
                        // the repository re-resolves name/relative path
                        // from the track uri before searching again.
                        diagnosticText = "重新抓取中…"
                        dynamicError = null
                        diagnosticRefreshTick++
                    }) { Text("重新抓取") }
                },
                confirmButton = {
                    TextButton(onClick = { showDiagnostic = false }) { Text("關閉") }
                },
            )
        }
    }
}

/**
 * Portrait player backdrop: the cover fills the whole screen (local
 * animated cover video first, static artwork beneath as fallback) and
 * melts into the control area through one bottom gradient. Controls
 * are drawn over the faded lower half; nothing else to maintain.
 */
@Composable
fun FullscreenCover(
    bitmap: Bitmap?,
    seed: String,
    coverColor: Color,
    dynamicUri: Uri?,
    dynamic: Boolean = false,
    onDynamicError: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        ArtworkView(bitmap, seed, Modifier.fillMaxSize(), corner = 0.dp, fitWhole = true)
        if (dynamicUri != null) {
            DynamicCoverBackground(dynamicUri, Modifier.fillMaxSize(), onError = onDynamicError)
        }
        // The fade starts late and melts into a deep cover tone, not
        // pure black: the lower half of the artwork (faces) stays
        // visible, and the control zone is tinted by the cover.
        // Dynamic cover fades a little earlier for readability over
        // moving video.
        val deepTone = darken(coverColor, 0.20f)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    // Eased multi-stop melt (mockup 56): alpha rises
                    // slowly at first, then settles — no visible band
                    // where the cover hands over to the control zone.
                    *(if (dynamic) arrayOf(
                        0f to Color.Black.copy(alpha = 0.30f),
                        0.14f to Color.Transparent,
                        0.52f to Color.Transparent,
                        0.62f to deepTone.copy(alpha = 0.10f),
                        0.70f to deepTone.copy(alpha = 0.28f),
                        0.77f to deepTone.copy(alpha = 0.52f),
                        0.84f to deepTone.copy(alpha = 0.74f),
                        0.91f to deepTone.copy(alpha = 0.90f),
                        0.96f to deepTone.copy(alpha = 0.97f),
                        1f to deepTone,
                    ) else arrayOf(
                        0f to Color.Black.copy(alpha = 0.22f),
                        0.16f to Color.Transparent,
                        0.56f to Color.Transparent,
                        0.66f to deepTone.copy(alpha = 0.08f),
                        0.74f to deepTone.copy(alpha = 0.24f),
                        0.81f to deepTone.copy(alpha = 0.48f),
                        0.87f to deepTone.copy(alpha = 0.70f),
                        0.93f to deepTone.copy(alpha = 0.88f),
                        0.97f to deepTone.copy(alpha = 0.96f),
                        1f to deepTone,
                    ))
                )
            )
        )
    }
}

/**
 * Landscape backdrop, ported from our own Mein online effect:
 * cover fills the left at full height, then melts through a wide
 * cover-colour gradient into the lyric side on the right. No hard
 * dividing line; the right side is a deep cover tone, not black.
 */
@Composable
private fun LandscapeCoverBlend(
    bitmap: Bitmap?,
    seed: String,
    coverColor: Color,
    dynamicUri: Uri? = null,
    onDynamicError: (String) -> Unit = {},
) {
    val deepTone = darken(coverColor, 0.30f)
    Box(Modifier.fillMaxSize().background(deepTone)) {
        // Blurred cover-colour extension under everything, so the
        // sharp cover's right edge melts into its own colours
        // instead of stepping onto a flat tone (hard seam).
        ArtworkView(bitmap, seed, Modifier.fillMaxSize(), corner = 0.dp, fitWhole = true)
        // Whole cover at full height on the left (square artwork:
        // side = height). Dynamic cover video over it, same box.
        Box(
            Modifier.align(Alignment.CenterStart)
                .fillMaxHeight()
                .aspectRatio(
                    if (bitmap != null && bitmap.height > 0) {
                        bitmap.width.toFloat() / bitmap.height
                    } else 1f
                )
        ) {
            ArtworkView(bitmap, seed, Modifier.fillMaxSize(), corner = 0.dp, placeholderBars = false)
        }
        // Animated cover actually plays on the left, whole and
        // uncropped by height; static cover stays beneath as the
        // colour extension / fallback.
        if (dynamicUri != null) {
            DynamicCoverBackground(
                dynamicUri, Modifier.fillMaxSize(),
                onError = onDynamicError, fitFullHeight = true,
            )
        }
        // Wide horizontal melt: clear over the cover subject, cover
        // tone taking over across the middle, solid deep tone under
        // the lyrics. Feathered stops only, never a seam.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.25f to Color.Transparent,
                    0.42f to darken(coverColor, 0.12f).copy(alpha = 0.45f),
                    0.58f to deepTone.copy(alpha = 0.85f),
                    0.75f to deepTone,
                    1f to deepTone,
                )
            )
        )
        // Gentle top/bottom vignette for lyric readability.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.18f),
                    0.25f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.28f),
                )
            )
        )
    }
}

@Composable
private fun PlayerTopBar(
    track: Track,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    actions: MeinActions,
    onClose: () -> Unit,
) {
    // No "正在播放" label (user); keep the same top spacing so the
    // cover / title-block positions do not shift.
    Spacer(Modifier.fillMaxWidth().statusBarsPadding().height(8.dp))
}

/** Single player menu entry (bottom ...): playlist / sleep / queue / spec. */
@Composable
fun PlayerMenuItems(track: Track, actions: MeinActions, onDismiss: () -> Unit) {
    val items = listOf(
        Triple(Icons.Filled.PlaylistAdd, "加入歌單") { actions.addToPlaylist(track) },
        Triple(Icons.Filled.Bedtime, "睡眠定時") { actions.showSleepTimer() },
        Triple(Icons.Filled.QueueMusic, "播放佇列") { actions.openQueue() },
        Triple(Icons.Filled.Info, "歌曲規格詳情") { actions.showSpec(track) },
    )
    Column(Modifier.padding(vertical = 6.dp)) {
        items.forEach { (icon, label, action) ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { onDismiss(); action() }
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = MeinColors.TextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(16.dp))
                Text(label, color = MeinColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun PlayerMenuDropdown(track: Track, actions: MeinActions, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        PlayerMenuItems(track, actions, onDismiss)
    }
}


/**
 * Long titles shrink to fit on one line (22sp down to 12.5sp, measured);
 * anything still too long scrolls as a marquee instead of truncating.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AutoShrinkTitle(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    baseSize: Float = 22f,
    minSize: Float = 12.5f,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxWidthPx = constraints.maxWidth
        val style = TextStyle(fontSize = baseSize.sp, fontWeight = FontWeight.Bold)
        val measured = remember(text, maxWidthPx) {
            measurer.measure(text, style, maxLines = 1, constraints = Constraints(maxWidth = Int.MAX_VALUE))
        }
        val scale = if (measured.size.width > maxWidthPx && measured.size.width > 0)
            maxWidthPx.toFloat() / measured.size.width else 1f
        val fitted = baseSize * scale
        if (fitted >= minSize) {
            Text(text, color = color, fontSize = fitted.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 10f)))
        } else {
            Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, softWrap = false,
                style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 10f)),
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PortraitLayout(
    track: Track,
    state: PlaybackUiState,
    bitmap: Bitmap?,
    spec: com.meinmusicplayer.model.AudioSpec?,
    dynamicUri: Uri?,
    lyrics: Lyrics?,
    coverColor: Color,
    player: PlayerController,
    actions: MeinActions,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    sleepLabel: String?,
    onClose: () -> Unit,
    onCoverLongPress: () -> Unit = {},
    onDynamicError: (String) -> Unit = {},
    initialPlayerMenuOpen: Boolean = false,
    lyricOffsetMs: Long = 0L,
    animateWaveform: Boolean = true,
    fontScale: Float = 1f,
    isDynamic: Boolean = false,
    initialBottomIconsVisible: Boolean = true,
    versions: List<Track> = emptyList(),
    onSwitchVersion: (Track) -> Unit = {},
    mpeghDecoder: String = "libmpegh",
    mpeghPcmBits: Int = 32,
) {
    val density = LocalDensity.current
    // Text adapts to cover colour: light cover -> dark text, dark
    // cover -> light text, always readable (user).
    val coverLuminance = 0.299f * coverColor.red + 0.587f * coverColor.green +
        0.114f * coverColor.blue
    val adaptiveText = if (coverLuminance > 0.55f) Color(0xFF141414) else Color.White
    val adaptiveShadow = if (coverLuminance > 0.55f)
        Shadow(Color.White.copy(alpha = 0.7f), Offset(0f, 1f), 8f)
    else Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 8f)
    // Adaptive layout: spacing / cover size / type scale follow the
    // screen. Short screens tighten up, tall screens breathe, wide
    // screens get larger side padding instead of stretching content.
    val configuration = LocalConfiguration.current
    val screenH = configuration.screenHeightDp
    val screenW = configuration.screenWidthDp
    val compactHeight = screenH < 720
    val sidePadding = when {
        screenW >= 600 -> 48.dp
        screenW >= 420 -> 28.dp
        else -> 24.dp
    }
    val gapLarge = if (compactHeight) 16.dp else 22.dp
    val gapMedium = if (compactHeight) 10.dp else 14.dp
    // Player-page lyrics follow the same size setting as the lyrics
    // page (A文 menu / settings slider), capped so two lines still fit.
    val lyricScale = fontScale.coerceIn(0.6f, 1.6f)
    val lyricFont = ((if (screenW >= 420) 22f else 21f) * lyricScale).sp
    val lyricSubFont = (18f * lyricScale).sp
    var chorusMessage by remember(track.id) { mutableStateOf<String?>(null) }
    var qualityPickerOpen by remember(track.id) { mutableStateOf(false) }
    // Bottom icon row auto-hides (dynamic cover especially); tapping
    // the cover brings it back for a few seconds. Height is reserved
    // either way so the layout never jumps.
    var bottomIconsVisible by remember(track.id) {
        mutableStateOf(initialBottomIconsVisible)
    }
    var bottomIconsShowTick by remember(track.id) { mutableStateOf(0) }
    LaunchedEffect(bottomIconsVisible, bottomIconsShowTick) {
        if (bottomIconsVisible) {
            delay(4000)
            bottomIconsVisible = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // The cover is the fullscreen backdrop (see FullscreenCover); this
    // column only reserves its visible area and carries the gestures:
    // swipe to change track, long-press for dynamic-cover diagnostics.
    // Dynamic cover: reserve a little less cover height so the lyric
    // lines land on the faded zone, not on moving artwork.
    // Cover reserve puts the title / singer / album block at the
    // black gradient line; lyrics sit below, just above the spectrum,
    // with the flexible spacer between title block and lyrics.
    // Mockup 55: cover reserve trimmed so the title block rises and
    // the flexible space is shared around lyrics / controls instead
    // of one blank band under the album name.
    val coverArea = maxHeight * when {
        compactHeight -> 0.42f
        isDynamic -> 0.45f
        else -> 0.47f
    }
    Column(
        Modifier.fillMaxSize().navigationBarsPadding()
            .padding(horizontal = sidePadding),
    ) {
        PlayerTopBar(track, isFavorite, onFavorite, actions, onClose)
        var dragTotal by remember(track.id) { mutableFloatStateOf(0f) }
        Box(
            Modifier.fillMaxWidth().height(coverArea)
                .combinedClickable(
                    onClick = {
                        bottomIconsVisible = true
                        bottomIconsShowTick++
                    },
                    onLongClick = onCoverLongPress,
                )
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
        )
        Spacer(Modifier.height(8.dp))
        // Title / singer / album sit lower, clear of the cover subject;
        // lyrics moved down to just above the spectrum (user layout).
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AutoShrinkTitle(
                        displayTitle(track),
                        color = adaptiveText,
                        modifier = Modifier.weight(1f, fill = false)
                            .clickable { actions.openAlbum(albumKeyOf(track)) },
                    )
                    if (spec?.isHiRes == true) {
                        Spacer(Modifier.width(8.dp))
                        BadgeChip("HR", MeinColors.Amber)
                    } else if (spec?.isHiFi == true) {
                        Spacer(Modifier.width(8.dp))
                        BadgeChip("HiFi", Color(0xFF7FE3C0))
                    }
                    if (spec?.isAtmos == true) {
                        Spacer(Modifier.width(8.dp))
                        BadgeChip("Dolby Atmos", MeinColors.AccentSoft)
                    }
                    if (spec?.is360RA == true) {
                        Spacer(Modifier.width(8.dp))
                        BadgeChip("360RA", Color(0xFF3EE6D8))
                    }
                }
                Spacer(Modifier.height(5.dp))
                MarqueeText(
                    displayArtist(track),
                    color = adaptiveText.copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    style = TextStyle(shadow = adaptiveShadow),
                    modifier = Modifier.clickable {
                        actions.openArtist(track.artist.trim().lowercase())
                    },
                )
                Spacer(Modifier.height(7.dp))
                MarqueeText(
                    displayAlbum(track),
                    color = adaptiveText.copy(alpha = 0.95f),
                    fontSize = 13.5.sp,
                    style = TextStyle(shadow = adaptiveShadow),
                    modifier = Modifier.clickable { actions.openAlbum(albumKeyOf(track)) },
                )
            }
            Box(
                Modifier.offset(y = 2.dp).size(36.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable { onFavorite() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏",
                    tint = if (isFavorite) Color(0xFFFF7A9C) else MeinColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box {
                var playerMenuOpen by remember { mutableStateOf(initialPlayerMenuOpen) }
                Box(
                    Modifier.offset(y = 2.dp).size(36.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { playerMenuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "播放選單",
                        tint = MeinColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                PlayerMenuDropdown(track, actions, playerMenuOpen) { playerMenuOpen = false }
            }
        }
        if (sleepLabel != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(MeinColors.SurfaceVariant)
                    .clickable { actions.showSleepTimer() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Bedtime, null, tint = MeinColors.TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(sleepLabel, color = MeinColors.Amber, style = MaterialTheme.typography.bodySmall)
            }
        }
        // Flexible space is split: part above the lyrics, part below
        // the spec/output capsules, so no single blank band remains.
        Spacer(Modifier.weight(0.30f)) // lower section down a little (user)
        // Centred two-line lyrics just above the spectrum: current bright, second
        // line dim. When the current line has a translation or
        // transliteration, that is the second line (one main line plus its
        // sub-line); otherwise the next lyric line shows.
        val displayPosition = rememberDisplayPosition(state.positionMs, state.isPlaying)
        val lyricIndex = lyrics?.lineIndexAt(displayPosition + lyricOffsetMs) ?: -1
        val currentLine = lyrics?.lines?.getOrNull(lyricIndex)
        val nextLine = lyrics?.lines?.getOrNull(lyricIndex + 1)
        val subLine = currentLine?.translation?.takeIf { it.isNotBlank() }
            ?: currentLine?.transliteration?.takeIf { it.isNotBlank() }
            ?: nextLine?.text
        Column(
            Modifier.fillMaxWidth().clickable { actions.openLyrics() }
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Lyric colour follows the cover: current line is the cover
            // hue lifted toward white, sub-line the same hue dimmer.
            val lyricShadow = Shadow(
                color = Color.Black.copy(alpha = 0.55f),
                offset = Offset(0f, 2f), blurRadius = 8f,
            )
            Text(
                currentLine?.let { TextConvert.toTraditional(it.text) } ?: " ",
                color = coverLyricColor(coverColor),
                fontSize = lyricFont,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = lyricShadow),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                subLine?.let { TextConvert.toTraditional(it) } ?: " ",
                color = coverLyricColor(coverColor, dim = true).copy(alpha = 0.85f),
                fontSize = lyricSubFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = lyricShadow),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        val chorusStartMs = remember(lyrics) {
            com.meinmusicplayer.meta.ChorusDetector.chorusStartMs(lyrics)
        }
        WaveformProgress(
            state, player, spec, chorusStartMs, coverColor, animateWaveform,
            onSpecClick = { qualityPickerOpen = true },
            onChorusClick = {
                if (chorusStartMs != null) {
                    chorusMessage = null
                    player.seekTo(chorusStartMs)
                } else {
                    chorusMessage = if (lyrics == null || lyrics.lines.isEmpty())
                        "沒有本地歌詞，無法偵測副歌"
                    else "這首歌的歌詞沒有重複段落，找不到副歌"
                }
            },
        )
        if (qualityPickerOpen) {
            AlertDialog(
                onDismissRequest = { qualityPickerOpen = false },
                title = { Text("選擇音質") },
                text = {
                    QualityPickerContent(
                        current = track,
                        versions = versions.ifEmpty { listOf(track) },
                    ) { version ->
                        qualityPickerOpen = false
                        if (version.id != track.id) onSwitchVersion(version)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { qualityPickerOpen = false }) {
                        Text("取消")
                    }
                },
            )
        }
        Spacer(Modifier.weight(0.70f))
        TransportControls(state, player, large = true)
        OutputCapsule(spec, mpeghDecoder, mpeghPcmBits)
        if (chorusMessage != null) {
            Text(
                chorusMessage!!,
                color = MeinColors.Amber,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(if (compactHeight) 2.dp else 3.dp))
        val bottomIconsAlpha by animateFloatAsState(
            if (bottomIconsVisible) 1f else 0f, label = "bottomIcons",
        )
        // Hidden icons collapse their height too: the lyric / spectrum /
        // control stack sinks to the bottom instead of leaving a blank
        // band where the icons were.
        val bottomIconsHeight by animateDpAsState(
            if (bottomIconsVisible) 44.dp else 0.dp, label = "bottomIconsHeight",
        )
        Row(
            Modifier.fillMaxWidth().height(bottomIconsHeight).alpha(bottomIconsAlpha),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.openLyrics, enabled = bottomIconsVisible) {
                Icon(Icons.Filled.Lyrics, contentDescription = "歌詞", tint = MeinColors.TextSecondary)
            }
            IconButton(onClick = actions.openQueue, enabled = bottomIconsVisible) {
                Icon(Icons.Filled.QueueMusic, contentDescription = "播放佇列", tint = MeinColors.TextSecondary)
            }
            IconButton(onClick = actions.showSleepTimer, enabled = bottomIconsVisible) {
                Icon(
                    Icons.Filled.Bedtime,
                    contentDescription = "睡眠定時",
                    tint = if (sleepLabel != null) MeinColors.Amber else MeinColors.TextSecondary,
                )
            }
        }
        // Bottom breathing room lifts the whole control stack up
        // (user annotation: 控制鍵整排上移).
        Spacer(Modifier.height(20.dp))
    }
    }
}

/**
 * Quality/version picker: every local file of the same song (same title +
 * artist) with its real spec; tapping one switches playback to that file.
 */
@Composable
fun QualityPickerContent(
    current: Track,
    versions: List<Track>,
    onPick: (Track) -> Unit,
) {
    Column {
        // Header text shares the cards' 14dp inner inset so left/right
        // margins line up.
        Text(
            "${displayTitle(current)} · ${displayArtist(current)}",
            color = MeinColors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "共 ${versions.size} 個版本，點選切換播放（保留目前進度）",
            color = MeinColors.TextTertiary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        Spacer(Modifier.height(10.dp))
        versions.forEach { version ->
            val isCurrent = version.id == current.id
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isCurrent) MeinColors.Amber.copy(alpha = 0.16f)
                        else Color.White.copy(alpha = 0.05f)
                    )
                    .clickable { onPick(version) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            version.spec?.label() ?: version.extension.uppercase(),
                            color = MeinColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (version.spec?.isHiRes == true) {
                            Spacer(Modifier.width(8.dp))
                            BadgeChip("Hi-Res", MeinColors.Amber)
                        } else if (version.spec?.isHiFi == true) {
                            Spacer(Modifier.width(8.dp))
                            BadgeChip("HiFi", Color(0xFF7FE3C0))
                        }
                        if (version.spec?.isAtmos == true) {
                            Spacer(Modifier.width(8.dp))
                            BadgeChip("Dolby Atmos", MeinColors.AccentSoft, large = true)
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        listOfNotNull(
                            displayAlbum(version).takeIf { it.isNotBlank() },
                            if (version.sizeBytes > 0)
                                Format.fileSize(version.sizeBytes) else null,
                        ).joinToString(" · "),
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isCurrent) {
                    Text(
                        "播放中",
                        color = MeinColors.Amber,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DuoLayout(
    track: Track,
    state: PlaybackUiState,
    bitmap: Bitmap?,
    spec: com.meinmusicplayer.model.AudioSpec?,
    dynamicUri: Uri?,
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
    onCoverLongPress: () -> Unit = {},
    onDynamicError: (String) -> Unit = {},
    onFontScale: (Float) -> Unit,
    lyricOffsetMs: Long = 0L,
) {
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            // Left: the cover itself is the LandscapeCoverBlend
            // backdrop; this half only carries the title block.
            Box(
                Modifier.fillMaxHeight().weight(0.92f)
                    .combinedClickable(onClick = {}, onLongClick = onCoverLongPress)
            ) {
                Column(
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 28.dp, end = 40.dp, bottom = 206.dp)
                ) {
                    MarqueeText(
                        displayTitle(track),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { actions.openAlbum(albumKeyOf(track)) },
                    )
                    Text(
                        displayArtist(track), color = MeinColors.AccentSoft, fontSize = 16.sp,
                        maxLines = 1,
                        modifier = Modifier.clickable {
                            actions.openArtist(track.artist.trim().lowercase())
                        },
                    )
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
                        isPlaying = state.isPlaying,
                        fontScale = fontScale,
                        accent = Color.White,
                        onSeek = { player.seekTo(it) },
                        onFontScale = onFontScale,
                        // Landscape: lyrics centred on the right side,
                        // pronunciation subline centred with them,
                        // current line bright, neighbours faded.
                        centerAlign = true,
                        lyricOffsetMs = lyricOffsetMs,
                        topSpacerDp = 24,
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
                    MarqueeText(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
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
                Box {
                    var playerMenuOpen by remember { mutableStateOf(false) }
                    IconButton(onClick = { playerMenuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "播放選單", tint = MeinColors.TextSecondary)
                    }
                    PlayerMenuDropdown(track, actions, playerMenuOpen) { playerMenuOpen = false }
                }
            }
            ProgressBlock(state, player, coverColor, compact = true)
            TransportControls(state, player, large = false)
        }
    }
}

/** Progress-strip seek maths, kept pure so it is unit-testable. */
internal fun seekFraction(x: Float, width: Float): Float =
    if (width <= 0f) 0f else (x / width).coerceIn(0f, 1f)

internal fun seekTargetMs(fraction: Float, durationMs: Long): Long =
    (fraction.coerceIn(0f, 1f) * durationMs.coerceAtLeast(0)).toLong()

/** Waveform-style seek bar with times and a centred spec capsule. */
@Composable
private fun WaveformProgress(
    state: PlaybackUiState,
    player: PlayerController,
    spec: com.meinmusicplayer.model.AudioSpec?,
    chorusStartMs: Long? = null,
    coverColor: Color = MeinColors.AccentSoft,
    animateWaveform: Boolean = true,
    onSpecClick: (() -> Unit)? = null,
    onChorusClick: (() -> Unit)? = null,
) {
    val duration = state.durationMs.coerceAtLeast(0)
    val fraction = if (duration > 0) {
        (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    } else 0f
    // Rhythm phase drives the bar bounce while playing; paused = still.
    // (Visual rhythm from playback time, not a flashing effect: smooth
    // sine motion, modest amplitude, cover-coloured.)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animateWaveform, state.isPlaying) {
        if (!animateWaveform || !state.isPlaying) return@LaunchedEffect
        var startMs = -1L
        while (true) {
            androidx.compose.runtime.withFrameMillis { frameMs ->
                if (startMs < 0) startMs = frameMs
                phase = ((frameMs - startMs) % 900L) / 900f *
                    (2 * Math.PI).toFloat()
            }
        }
    }
    val beat = if (state.isPlaying && animateWaveform) phase else 0f
    // Spectrum colour adapts to cover brightness so bars are always
    // visible: dark cover -> lift toward white, light cover -> deepen.
    val coverLum = 0.299f * coverColor.red + 0.587f * coverColor.green +
        0.114f * coverColor.blue
    val playedColor = if (coverLum > 0.55f) Color(
        red = coverColor.red * 0.45f,
        green = coverColor.green * 0.45f,
        blue = coverColor.blue * 0.45f,
    ) else Color(
        red = coverColor.red + (1f - coverColor.red) * 0.65f,
        green = coverColor.green + (1f - coverColor.green) * 0.65f,
        blue = coverColor.blue + (1f - coverColor.blue) * 0.65f,
    )
    val spectrumBase = if (coverLum > 0.55f) Color(
        red = coverColor.red * 0.65f,
        green = coverColor.green * 0.65f,
        blue = coverColor.blue * 0.65f,
    ) else Color(
        red = coverColor.red + (1f - coverColor.red) * 0.35f,
        green = coverColor.green + (1f - coverColor.green) * 0.35f,
        blue = coverColor.blue + (1f - coverColor.blue) * 0.35f,
    )
    // Tap the spectrum to switch style (columns <-> classic waveform);
    // tap the progress bar underneath to seek.
    var spectrumStyle by remember { mutableStateOf(true) }
    // Progress drag state: while dragging, the thumb and the time
    // label follow the finger; release seeks. Spectrum taps only
    // switch style and never intercept the progress strip below.
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var lastLiveSeekMs by remember { mutableStateOf(-1L) }
    val shownFraction = dragFraction ?: fraction
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(60.dp)
                .pointerInput(Unit) {
                    detectTapGestures { spectrumStyle = !spectrumStyle }
                }
        ) {
            val bars = 48
            val slot = size.width / bars
            val barWidth = slot * 0.64f
            val spectrumHeight = size.height - 4f
            val gradient = Brush.verticalGradient(
                listOf(playedColor, spectrumBase)
            )
            for (i in 0 until bars) {
                val seed = ((i * 2654435761L) % 1000) / 1000f
                val base = 0.30f + 0.70f * kotlin.math.abs(
                    kotlin.math.sin(i * 0.55f) * 0.6f + seed * 0.4f
                )
                val distance = kotlin.math.abs((i + 0.5f) / bars - shownFraction)
                val pulse = if (state.isPlaying && animateWaveform) {
                    val falloff = (1f - distance * 3f).coerceIn(0f, 1f)
                    1f + 0.30f * falloff *
                        kotlin.math.sin(beat * 2f - i * 0.45f)
                } else 1f
                val barHeight = spectrumHeight *
                    (base * pulse).coerceIn(0.10f, 1f)
                val played = (i + 0.5f) / bars <= shownFraction
                if (spectrumStyle) {
                    drawRoundRect(
                        brush = gradient,
                        topLeft = Offset(
                            i * slot + (slot - barWidth) / 2,
                            spectrumHeight - barHeight,
                        ),
                        size = androidx.compose.ui.geometry.Size(
                            barWidth, barHeight
                        ),
                        cornerRadius =
                            androidx.compose.ui.geometry.CornerRadius(
                                barWidth / 2, barWidth / 2
                            ),
                        alpha = if (played) 1f else 0.65f,
                    )
                } else {
                    drawLine(
                        brush = gradient,
                        start = Offset(
                            i * slot + slot / 2,
                            (spectrumHeight - barHeight) / 2,
                        ),
                        end = Offset(
                            i * slot + slot / 2,
                            (spectrumHeight + barHeight) / 2,
                        ),
                        strokeWidth = barWidth,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        alpha = if (played) 1f else 0.65f,
                    )
                }
            }
            // No chorus marker line on the spectrum (user: 不用標記);
            // the 副歌 capsule below remains the jump entry.
        }
        // Draggable progress strip: 28dp touch height (was a 16dp tap
        // zone inside the spectrum canvas, no drag at all).
        Box(
            Modifier.fillMaxWidth().height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        if (duration > 0) {
                            player.seekTo(
                                seekTargetMs(
                                    seekFraction(offset.x, size.width.toFloat()),
                                    duration,
                                )
                            )
                        }
                    }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragFraction =
                                seekFraction(offset.x, size.width.toFloat())
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val f = seekFraction(
                                change.position.x, size.width.toFloat()
                            )
                            dragFraction = f
                            // Live seek while dragging: drag to where
                            // it plays, not only on release.
                            if (duration > 0) {
                                val target = seekTargetMs(f, duration)
                                if (kotlin.math.abs(target - lastLiveSeekMs) >= 500) {
                                    lastLiveSeekMs = target
                                    player.seekTo(target)
                                }
                            }
                        },
                        onDragEnd = {
                            dragFraction?.let { f ->
                                if (duration > 0) {
                                    player.seekTo(seekTargetMs(f, duration))
                                }
                            }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val barY = size.height / 2
                drawLine(
                    color = coverColor.copy(alpha = 0.25f),
                    start = Offset(0f, barY),
                    end = Offset(size.width, barY),
                    strokeWidth = 5f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                if (shownFraction > 0f) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(coverColor, playedColor)
                        ),
                        start = Offset(0f, barY),
                        end = Offset(size.width * shownFraction, barY),
                        strokeWidth = 5f,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
                // Round knob so the drag position is unmistakable:
                // cover-colour ring + white core, grows while dragging.
                val knobX = (size.width * shownFraction)
                    .coerceIn(10.dp.toPx(), size.width - 10.dp.toPx())
                drawCircle(
                    color = Color.Black.copy(alpha = 0.35f),
                    radius = if (dragFraction != null) 10.dp.toPx() else 8.dp.toPx(),
                    center = Offset(knobX, barY + 2.dp.toPx()),
                )
                drawCircle(
                    color = playedColor,
                    radius = if (dragFraction != null) 10.dp.toPx() else 8.dp.toPx(),
                    center = Offset(knobX, barY),
                )
                drawCircle(
                    color = Color.White,
                    radius = if (dragFraction != null) 5.dp.toPx() else 4.dp.toPx(),
                    center = Offset(knobX, barY),
                )
            }
            if (dragFraction != null && duration > 0) {
                Text(
                    Format.duration(seekTargetMs(dragFraction!!, duration)),
                    color = MeinColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .offset(y = (-18).dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Format.duration(state.positionMs),
                color = MeinColors.TextSecondary,
                fontSize = 12.sp, maxLines = 1, softWrap = false,
            )
            Spacer(Modifier.weight(1f))
            // Spec capsule (tap: choose quality/version) with the chorus
            // entry right after it on the same row.
            if (spec != null) {
                if (spec.isItunesPurchase && spec.codec == "AAC") { // purchase tag AAC only; ALAC shows ADM mark only with [M] evidence
                    BadgeChip("iTunes 購買", MeinColors.TextSecondary)
                    Spacer(Modifier.width(4.dp))
                }
                if (spec.isAppleDigitalMaster) {
                    AppleDigitalMasterMark(Modifier.height(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                BadgeChip(
                    spec.label(), MeinColors.TextSecondary,
                    Modifier.clickable { onSpecClick?.invoke() },
                    large = true,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { onChorusClick?.invoke() }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.FastForward,
                    contentDescription = "跳轉副歌",
                    tint = MeinColors.TextSecondary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    "副歌",
                    color = MeinColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "-" + Format.duration((duration - state.positionMs).coerceAtLeast(0)),
                color = MeinColors.TextSecondary,
                fontSize = 12.sp, maxLines = 1, softWrap = false,
            )
        }
    }
}

/**
 * Output capsule below the transport controls:
 * "USB DAC輸出 32Bit 48kHz 1618Kbps" / 藍牙輸出 / Hi-Res輸出 / 系統輸出.
 * 360RA has no file bit depth; its output depth is the decoder's
 * (libmpegh native 24/32Bit, Fraunhofer 16Bit).
 */
@Composable
private fun OutputCapsule(
    spec: com.meinmusicplayer.model.AudioSpec?,
    mpeghDecoder: String,
    mpeghPcmBits: Int,
) {
    if (spec == null) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val kind = remember(spec) {
        com.meinmusicplayer.playback.DacOutput.outputKindLabel(context)
    }
    // Bluetooth: negotiated codec (AAC/LDAC/aptX/SBC...) in front of
    // Bit + kHz, no Kbps. The A2DP proxy connects asynchronously, so
    // poll briefly; unknown codec stays omitted, never guessed.
    var btCodec by remember(spec) { mutableStateOf<String?>(null) }
    val btPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(spec, kind) {
        if (!kind.startsWith("藍牙")) return@LaunchedEffect
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.BLUETOOTH_CONNECT,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            btPermissionLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
        repeat(10) {
            btCodec = com.meinmusicplayer.playback.DacOutput
                .bluetoothCodecLabel(context)
            if (btCodec != null) return@LaunchedEffect
            kotlinx.coroutines.delay(500)
        }
    }
    val rateText = spec.sampleRateHz?.let {
        if (it % 1000 == 0) "${it / 1000}kHz" else "${it / 1000.0}kHz"
    } ?: ""
    val outBits = spec.bitDepth ?: if (spec.is360RA) {
        if (mpeghDecoder == "fraunhofer") 16 else mpeghPcmBits
    } else 16 // AAC/E-AC-3 decode to PCM 16Bit stereo output
    val bitsText = outBits?.let { "${it}Bit " } ?: ""
    // Bluetooth capsule: Bit + kHz only, no Kbps (user).
    val kbpsText = if (kind.startsWith("藍牙")) ""
        else spec.bitrateKbps?.let { " ${it}Kbps" } ?: ""
    Row(
        Modifier.fillMaxWidth().padding(top = 7.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            if (kind.startsWith("藍牙") && btCodec != null)
                "$kind $btCodec $bitsText$rateText"
            else "$kind $bitsText$rateText$kbpsText",
            color = Color.White,
            fontSize = 11.sp, maxLines = 1,
            fontWeight = FontWeight.SemiBold,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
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
            Modifier.size(if (large) 56.dp else 50.dp)
                .clip(CircleShape)
                .background(MeinColors.TextPrimary)
                .clickable { player.togglePlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "暫停" else "播放",
                tint = MeinColors.Background,
                modifier = Modifier.size(if (large) 30.dp else 28.dp),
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

/** HSV helper for the slowly shifting random-gradient lyric colours. */
private fun hueColor(hue: Float, saturation: Float = 0.55f, value: Float = 1f): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val c = value * saturation
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = value - c
    val (r, g, b) = when {
        h < 60 -> Triple(c, x, 0f)
        h < 120 -> Triple(x, c, 0f)
        h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c)
        h < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LyricsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    artwork: ArtworkCache,
    actions: MeinActions? = null,
    onClose: () -> Unit,
    animateGradient: Boolean = true,
    initialLyricMenuExpanded: Boolean = false,
    initialControlsVisible: Boolean = true,
    animateTitleMarquee: Boolean = true,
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
    var showTransliteration by remember(track.id) { mutableStateOf(true) }
    var showTranslation by remember(track.id) { mutableStateOf(true) }
    var lyricMenuExpanded by remember(track.id) { mutableStateOf(initialLyricMenuExpanded) }
    // Bottom A文 button + progress auto-hide; tap the bottom strip to show.
    var controlsVisible by remember(track.id) { mutableStateOf(initialControlsVisible) }
    val controlsAlpha by animateFloatAsState(if (controlsVisible) 1f else 0f, label = "lyricControls")
    LaunchedEffect(controlsVisible, lyricMenuExpanded) {
        if (controlsVisible && !lyricMenuExpanded) {
            kotlinx.coroutines.delay(4000)
            controlsVisible = false
        }
    }
    // Salt Player-style setting, original implementation: blur non-current
    // lyric lines, default on (minSdk 31 = Android 12+).
    val blurNonCurrent by settings.lyricBlur.collectAsState()
    val lyricWeight by settings.lyricFontWeight.collectAsState()
    val lyricCenter by settings.lyricCenterAlign.collectAsState()
    val lyricStagger by settings.lyricStaggerScroll.collectAsState()
    // Lyric speed / time offset: per-track value wins over the global one.
    val lyricOffsets by settings.lyricOffsetsMs.collectAsState()
    val lyricOffsetMs = effectiveLyricOffsetMs(lyricOffsets, track.id)
    var offsetScopeGlobal by remember(track.id) {
        mutableStateOf(track.id !in lyricOffsets && LYRIC_OFFSET_GLOBAL_KEY in lyricOffsets)
    }
    val favorites by repository.favorites.collectAsState()
    val hasTransliteration = lyrics?.lines?.any { !it.transliteration.isNullOrBlank() } == true
    val hasTranslation = lyrics?.lines?.any { !it.translation.isNullOrBlank() } == true
    LaunchedEffect(track.id) {
        lyrics = runCatching { repository.lyricsFor(track) }.getOrNull()
        loaded = true
    }
    // Landscape animated cover: same per-track lookup as the player
    // page (square artwork in landscape), actually playing.
    val lyricsConfiguration = LocalConfiguration.current
    val lyricsPreferTall =
        lyricsConfiguration.screenHeightDp >= lyricsConfiguration.screenWidthDp
    var dynamicUri by remember(track.id) { mutableStateOf<Uri?>(null) }
    LaunchedEffect(track.id, lyricsPreferTall) {
        dynamicUri = runCatching {
            repository.dynamicCoverFor(track, lyricsPreferTall)
        }.getOrNull()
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
    // Random-feeling gradient: hue drifts continuously, seeded per track.
    val seedHue = remember(track.id) { (track.id.hashCode() % 360).toFloat() }
    // Hue drift is read in the draw phase only. Reading it in
    // composition recomposed the whole lyrics page every frame
    // (the main lyrics-page jank). Per-line colours use the seed hue.
    val driftState = if (animateGradient) {
        val transition = rememberInfiniteTransition(label = "lyricGradient")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(48000, easing = LinearEasing),
                repeatMode = AnimRepeatMode.Restart,
            ),
            label = "lyricHueDrift",
        )
    } else null
    val gradientHue = seedHue
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Landscape lyrics: same cover-blend effect as the player
        // (our Mein online design, rewritten compactly here) —
        // cover full-height left, cover-colour melt, lyrics centred
        // on the right with pronunciation sublines.
        val landscape = maxWidth >= 600.dp && maxWidth > maxHeight * 1.05f
        if (landscape) {
            LandscapeCoverBlend(
                bitmap, track.album + track.artist, coverColor,
                dynamicUri = dynamicUri,
            )
        } else {
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val hue = seedHue + (driftState?.value ?: 0f)
                    drawRect(
                        Brush.verticalGradient(
                            listOf(
                                hueColor(hue, saturation = 0.62f, value = 0.34f),
                                hueColor(hue + 70f, saturation = 0.58f, value = 0.20f),
                                MeinColors.Background,
                            )
                        )
                    )
                }
            )
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(start = if (landscape) maxWidth * 0.44f else 0.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Landscape already shows the cover full-height on
                // the left; no duplicate thumbnail in the header.
                if (!landscape) {
                    ArtworkView(
                        bitmap = bitmap,
                        seed = track.album,
                        modifier = Modifier.size(56.dp).clickable { onClose() },
                        corner = 10.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    // Long titles shrink to fit fully (marquee only if
                    // still too long) so the star / menu never clip them.
                    AutoShrinkTitle(
                        displayTitle(track),
                        color = MeinColors.TextPrimary,
                        baseSize = 19f,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { actions?.openAlbum(albumKeyOf(track)) },
                    )
                    Text(
                        displayArtist(track), color = MeinColors.TextSecondary, fontSize = 15.sp,
                        maxLines = 1, softWrap = false,
                        modifier = Modifier.basicMarquee(iterations = if (animateTitleMarquee) Int.MAX_VALUE else 0)
                            .clickable {
                            actions?.openArtist(track.artist.trim().lowercase())
                        },
                    )
                }
                IconButton(
                    onClick = { repository.toggleFavorite(track.id) },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        if (track.id in favorites) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = "收藏",
                        tint = MeinColors.TextPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                    Text("•••", color = MeinColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            val current = lyrics
            Box(Modifier.weight(1f).fillMaxWidth()) {
            if (current != null && current.lines.isNotEmpty()) {
                LyricsView(
                    lyrics = current,
                    positionMs = state.positionMs,
                    isPlaying = state.isPlaying,
                    fontScale = fontScale,
                    accent = accent,
                    onSeek = { player.seekTo(it) },
                    onFontScale = { settings.setLyricFontScale(it) },
                    showTransliteration = showTransliteration,
                    showTranslation = showTranslation,
                    blurNonCurrent = blurNonCurrent,
                    fontWeightValue = lyricWeight,
                    centerAlign = lyricCenter || landscape,
                    staggerScroll = lyricStagger,
                    lyricOffsetMs = lyricOffsetMs,
                    gradientHue = gradientHue,
                    topSpacerDp = if (landscape) 24 else 120,
                    modifier = Modifier.fillMaxSize().padding(horizontal = MeinDesign.ScreenPadding),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.Lyrics,
                        title = if (loaded) "沒有本地歌詞" else "載入歌詞中…",
                        detail = if (loaded)
                            "這首歌沒有內置歌詞，專輯資料夾裡也沒有同名的 .ttml 或 .lrc 檔案。"
                        else "正在讀取本地歌詞檔案。",
                    )
                }
            }
            if (controlsAlpha > 0.01f) {
                Column(
                    Modifier.alpha(controlsAlpha).align(Alignment.BottomStart)
                        .padding(start = 20.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (lyricMenuExpanded) {
                        // Opaque + raised above the lyrics: the old translucent
                        // panel let the current lyric line show through and
                        // read as if the text were drawn over the menu.
                        Column(
                            Modifier.width(312.dp)
                                .zIndex(10f)
                                .shadow(24.dp, RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color(0xFF1E1830))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(28.dp))
                                .padding(vertical = 10.dp),
                        ) {
                            LyricMenuRow(
                                icon = if (showTransliteration) Icons.Filled.VoiceOverOff else Icons.Filled.RecordVoiceOver,
                                label = if (showTransliteration) "隱藏發音" else "顯示發音",
                                enabled = hasTransliteration,
                            ) { showTransliteration = !showTransliteration }
                            LyricMenuRow(
                                icon = Icons.Filled.Translate,
                                label = if (showTranslation) "隱藏翻譯" else "顯示翻譯",
                                enabled = hasTranslation,
                            ) { showTranslation = !showTranslation }
                            LyricMenuRow(
                                icon = if (blurNonCurrent) Icons.Filled.BlurOff else Icons.Filled.BlurOn,
                                label = if (blurNonCurrent) "關閉模糊" else "開啟模糊",
                                enabled = true,
                            ) { settings.setLyricBlur(!blurNonCurrent) }
                            LyricMenuRow(
                                icon = Icons.Filled.FormatAlignCenter,
                                label = if (lyricCenter) "歌詞靠左對齊" else "歌詞置中對齊",
                                enabled = true,
                            ) { settings.setLyricCenterAlign(!lyricCenter) }
                            LyricMenuRow(
                                icon = Icons.Filled.Animation,
                                label = if (lyricStagger) "關閉交錯捲動" else "開啟交錯捲動",
                                enabled = true,
                            ) { settings.setLyricStaggerScroll(!lyricStagger) }
                            LyricWeightControls(
                                weight = lyricWeight,
                                onWeightChange = { settings.setLyricFontWeight(it) },
                            )
                            LyricFontSizeControls(
                                fontScale = fontScale,
                                onFontScaleChange = { settings.setLyricFontScale(it) },
                            )
                            LyricOffsetControls(
                                offsetMs = if (offsetScopeGlobal) {
                                    lyricOffsets[LYRIC_OFFSET_GLOBAL_KEY] ?: 0L
                                } else lyricOffsetMs,
                                scopeGlobal = offsetScopeGlobal,
                                onScopeChange = { offsetScopeGlobal = it },
                                onOffsetChange = { ms ->
                                    settings.setLyricOffsetMs(
                                        if (offsetScopeGlobal) LYRIC_OFFSET_GLOBAL_KEY else track.id,
                                        ms,
                                    )
                                },
                                onReset = {
                                    settings.setLyricOffsetMs(
                                        if (offsetScopeGlobal) LYRIC_OFFSET_GLOBAL_KEY else track.id,
                                        null,
                                    )
                                },
                            )
                        }
                    }
                    // Small refined glass pill, blends into the page
                    // instead of a big white circle.
                    Box(
                        Modifier.height(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF1E1830).copy(alpha = 0.82f))
                            .border(
                                1.dp, Color.White.copy(alpha = 0.20f),
                                RoundedCornerShape(999.dp),
                            )
                            .clickable { lyricMenuExpanded = !lyricMenuExpanded }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "A", color = MeinColors.AccentSoft,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "文", color = Color.White.copy(alpha = 0.92f),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            }
            // slim progress like the reference, times at both ends;
            // hidden together with the A文 button, tap bottom strip to show
            Box(Modifier.fillMaxWidth().height(44.dp).clickable { controlsVisible = !controlsVisible }) {
            if (controlsAlpha > 0.01f) {
            Column(Modifier.alpha(controlsAlpha).fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
                val fraction = if (state.durationMs > 0)
                    (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                Box(
                    Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(fraction).height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MeinColors.AccentSoft.copy(alpha = 0.90f))
                    )
                }
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(Format.duration(state.positionMs), color = MeinColors.TextSecondary.copy(alpha = 0.8f), fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text("-" + Format.duration((state.durationMs - state.positionMs).coerceAtLeast(0)), color = MeinColors.TextSecondary.copy(alpha = 0.8f), fontSize = 11.sp)
                }
            }
            }
            }
        }
    }
}

@Composable
private fun LyricMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = Color.White, fontSize = 18.sp)
    }
}

/** Format a lyric offset, e.g. +0.5 秒 / -1.2 秒 / 0.0 秒. */
internal fun formatLyricOffset(ms: Long): String {
    val sign = when {
        ms > 0 -> "+"
        ms < 0 -> "-"
        else -> ""
    }
    val absMs = kotlin.math.abs(ms)
    return "$sign${absMs / 1000}.${(absMs % 1000) / 100} 秒"
}

/**
 * Lyric font-size controls inside the A文 menu. Dragging applies live to
 * the lyrics behind the menu (no need to close it) and persists via
 * SettingsStore, same value the pinch gesture writes.
 */
@Composable
private fun LyricFontSizeControls(
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
) {
    val scale = fontScale.coerceIn(0.6f, 2.0f)
    Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(Color.White.copy(alpha = 0.18f))
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.FormatSize, contentDescription = null,
                tint = Color.White, modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text("歌詞字號", color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Text(
                "${(scale * 100).toInt()}%",
                color = MeinColors.AccentSoft, fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "A", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    onFontScaleChange((scale - 0.1f).coerceIn(0.6f, 2.0f))
                }.padding(horizontal = 6.dp, vertical = 8.dp),
            )
            Slider(
                value = scale,
                onValueChange = { onFontScaleChange(it) },
                valueRange = 0.6f..2.0f,
                steps = 27,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = MeinColors.AccentSoft,
                    inactiveTrackColor = Color.White.copy(alpha = 0.30f),
                ),
            )
            Text(
                "A", color = Color.White.copy(alpha = 0.85f), fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    onFontScaleChange((scale + 0.1f).coerceIn(0.6f, 2.0f))
                }.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

/** Lyric font-weight controls inside the A文 menu (300..900, live). */
@Composable
private fun LyricWeightControls(weight: Int, onWeightChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.FormatBold, contentDescription = null,
                tint = Color.White, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Text("字體粗細", color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Text("$weight", color = MeinColors.AccentSoft, fontSize = 17.sp,
                fontWeight = FontWeight.Bold)
        }
        Slider(
            value = weight.toFloat(),
            onValueChange = { onWeightChange((it / 100).toInt() * 100) },
            valueRange = 300f..900f, steps = 5,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MeinColors.AccentSoft,
                inactiveTrackColor = Color.White.copy(alpha = 0.30f),
            ),
        )
    }
}

/**
 * Lyric speed / time-offset controls inside the A文 menu.
 * Positive offset shows lyrics earlier, negative shows them later.
 * Remembered per track, or for all songs when the global scope is picked.
 */
@Composable
private fun LyricOffsetControls(
    offsetMs: Long,
    scopeGlobal: Boolean,
    onScopeChange: (Boolean) -> Unit,
    onOffsetChange: (Long) -> Unit,
    onReset: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(Color.White.copy(alpha = 0.18f))
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Speed, contentDescription = null,
                tint = Color.White, modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Text("歌詞速度", color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Text(
                formatLyricOffset(offsetMs),
                color = MeinColors.AccentSoft, fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                offsetMs > 0 -> "歌詞提前顯示"
                offsetMs < 0 -> "歌詞延後顯示"
                else -> "與原歌詞時間同步"
            },
            color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp,
        )
        Slider(
            value = offsetMs.toFloat(),
            onValueChange = { onOffsetChange((it / 100f).toLong() * 100L) },
            valueRange = -5000f..5000f,
            steps = 99,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MeinColors.AccentSoft,
                inactiveTrackColor = Color.White.copy(alpha = 0.30f),
            ),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(-500L to "-0.5", -100L to "-0.1", 100L to "+0.1", 500L to "+0.5")
                .forEach { (delta, label) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                onOffsetChange(
                                    (offsetMs + delta).coerceIn(-5_000L, 5_000L)
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(label, color = Color.White, fontSize = 14.sp)
                    }
                }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LyricToggleChip("這首歌", selected = !scopeGlobal) { onScopeChange(false) }
                LyricToggleChip("所有歌曲", selected = scopeGlobal) { onScopeChange(true) }
            }
            Text(
                "重設",
                color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp,
                modifier = Modifier.clickable { onReset() }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun LyricToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MeinColors.Accent.copy(alpha = 0.85f)
                else MeinColors.SurfaceVariant
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF0B1026) else MeinColors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun LyricsView(
    lyrics: Lyrics,
    positionMs: Long,
    isPlaying: Boolean = false,
    fontScale: Float,
    accent: Color,
    onSeek: (Long) -> Unit,
    onFontScale: (Float) -> Unit,
    showTransliteration: Boolean = true,
    showTranslation: Boolean = true,
    blurNonCurrent: Boolean = true,
    fontWeightValue: Int = 700,
    centerAlign: Boolean = false,
    staggerScroll: Boolean = true,
    lyricOffsetMs: Long = 0L,
    gradientHue: Float = 265f,
    // Landscape height is short: a small top spacer keeps the
    // current line near the vertical centre instead of the bottom.
    topSpacerDp: Int = 120,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val displayPosition = rememberDisplayPosition(positionMs, isPlaying)
    val currentIndex = lyrics.lineIndexAt(displayPosition + lyricOffsetMs)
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
        item { Spacer(Modifier.height(topSpacerDp.dp)) }
        itemsIndexed(lyrics.lines, key = { index, line -> "$index-${line.startMs}" }) { index, line ->
            val isCurrent = index == currentIndex
            // Constant layout size for every line; the current line
            // only scales visually (graphicsLayer), so line changes
            // no longer shift the whole list up/down (the jump).
            val baseSize = 24f * localScale
            // Current-line emphasis is a real font-size increase, not a
            // graphicsLayer scale: scaling a full-width column pushed
            // the enlarged text past the right screen edge (clipped
            // long English lines). Larger type re-wraps inside the
            // side margins, so it can never overflow.
            val sizeFactor by animateFloatAsState(
                if (isCurrent) 1.18f else 1f,
                animationSpec = tween(if (staggerScroll) 300 else 0),
                label = "lyricLineSize",
            )
            val lineSize = baseSize * sizeFactor
            // Blur radius animates instead of the blur modifier being
            // added/removed on line change: toggling a RenderEffect
            // layer on two large text columns at once flashed the
            // whole page colour (video evidence). Modifier stays in
            // the chain permanently; radius 0 = sharp current line.
            val blurRadius by animateFloatAsState(
                if (!isCurrent && blurNonCurrent) 2.5f else 0f,
                animationSpec = tween(300), label = "lyricBlur",
            )
            val lyricWeight = FontWeight(fontWeightValue.coerceIn(300, 900))
            val lyricAlign = if (centerAlign) TextAlign.Center else TextAlign.Start
            Column(
                Modifier.fillMaxWidth()
                    // No animateItem fade: items fading in during the
                    // line-change scroll read as a page-wide colour
                    // flicker. Stagger feel comes from the line-scale
                    // animation above.
                    .blur(blurRadius.dp)
                    .alpha(if (isCurrent || blurNonCurrent) 1f else 0.75f)
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { onSeek((line.startMs - lyricOffsetMs).coerceAtLeast(0L)) }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                if (line.words.isNotEmpty()) {
                    Text(
                        buildAnnotatedString {
                            line.words.forEach { word ->
                                val sung = displayPosition + lyricOffsetMs >= word.startMs
                                withStyle(
                                    SpanStyle(
                                        color = when {
                                            isCurrent && sung -> accent
                                            isCurrent -> MeinColors.TextPrimary
                                            else -> MeinColors.TextSecondary.copy(alpha = 0.55f)
                                        },
                                        fontWeight = if (isCurrent) lyricWeight else FontWeight.Normal,
                                    )
                                ) { append(TextConvert.toTraditional(word.text)) }
                            }
                        },
                        fontSize = lineSize.sp,
                        lineHeight = (lineSize * 1.35f).sp,
                        textAlign = lyricAlign,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    if (isCurrent) {
                        Text(
                            TextConvert.toTraditional(line.text),
                            style = TextStyle(
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        Color.White,
                                        hueColor(gradientHue + index * 37f + 95f, 0.30f, 1f),
                                    )
                                ),
                                fontSize = lineSize.sp,
                                lineHeight = (lineSize * 1.4f).sp,
                                fontWeight = lyricWeight,
                                textAlign = lyricAlign,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            TextConvert.toTraditional(line.text),
                            color = hueColor(gradientHue + index * 37f, 0.34f, 0.95f)
                                .copy(alpha = 0.82f),
                            fontSize = lineSize.sp,
                            lineHeight = (lineSize * 1.4f).sp,
                            fontWeight = FontWeight((fontWeightValue - 200).coerceIn(300, 900)),
                            textAlign = lyricAlign,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                line.transliteration?.takeIf { showTransliteration && it.isNotBlank() }?.let {
                    Text(
                        TextConvert.toTraditional(it),
                        color = if (isCurrent) Color.White.copy(alpha = 0.92f)
                        else MeinColors.TextSecondary,
                        fontSize = (baseSize * 0.60f).sp,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = lyricAlign,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                line.translation?.takeIf { showTranslation && it.isNotBlank() }?.let {
                    Text(
                        TextConvert.toTraditional(it),
                        color = if (isCurrent) Color.White.copy(alpha = 0.80f)
                        else MeinColors.TextSecondary,
                        fontSize = (baseSize * 0.64f).sp,
                        textAlign = lyricAlign,
                        modifier = Modifier.fillMaxWidth(),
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
    val state by remember(player) {
        player.state.map { it.copy(positionMs = 0L, durationMs = 0L) }
            .distinctUntilChanged()
    }.collectAsState(initial = PlaybackUiState())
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
