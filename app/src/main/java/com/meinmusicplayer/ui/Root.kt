package com.meinmusicplayer.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.withFrameMillis
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.LocalPlaylist
import com.meinmusicplayer.model.PlayerController
import com.meinmusicplayer.model.SettingsStore
import com.meinmusicplayer.model.effectiveLyricOffsetMs
import com.meinmusicplayer.model.SleepTimerMode
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTab(val label: String, val icon: ImageVector) {
    SONGS("歌曲", Icons.Filled.LibraryMusic),
    ALBUMS("專輯", Icons.Filled.Album),
    ARTISTS("歌手", Icons.Filled.Person),
    FOLDERS("資料夾", Icons.Filled.Folder),
    PLAYLISTS("歌單", Icons.Filled.QueueMusic),
    SETTINGS("設定", Icons.Filled.Settings),
}

private sealed interface Detail {
    data class Album(val key: String) : Detail
    data class Artist(val key: String) : Detail
    data class Folder(val key: String, val highlightId: String?) : Detail
    data class Playlist(val id: String) : Detail
}

private enum class Overlay { PLAYER, LYRICS, QUEUE, COVER_VISION }

data class MenuRequest(val track: Track, val queue: List<Track>, val index: Int)

@Composable
fun MeinPlayerRoot(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    animateCoverRotation: Boolean = true,
    initialMenuTrackIndex: Int = -1,
    initialDeleteConfirm: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val artwork = remember { ArtworkCache(repository) }
    val specs = remember { SpecCache(repository) }
    val snackbar = remember { SnackbarHostState() }

    val tracks by repository.tracks.collectAsState()
    val scan by repository.scanProgress.collectAsState()
    // Only the error message: collecting full playback state here would
    // recompose the whole library on every 250ms position tick.
    val playerError by remember(player) {
        player.state.map { it.errorMessage }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val favorites by repository.favorites.collectAsState()
    val playlists by repository.playlists.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val lastPlayedAt by repository.lastPlayedAt.collectAsState()
    val safLabel by settings.safFolderLabel.collectAsState()

    var loaded by remember { mutableStateOf(false) }
    var splashSkipped by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(MainTab.SONGS) }
    var navSelection by remember { mutableStateOf(0) } // 0 主頁 1 資料庫 2 設定
    val detailStack = remember { mutableStateListOf<Detail>() }
    val overlayStack = remember { mutableStateListOf<Overlay>() }
    // Album->player seamless cover: Root hosts one cover instance at
    // the album header bounds and grows it fullscreen (same dynamic
    // video, no restart, no black frame); closing shrinks it back.
    var albumCoverBounds by remember { mutableStateOf<Rect?>(null) }
    var albumCoverTrack by remember { mutableStateOf<Track?>(null) }
    var playerClosing by remember { mutableStateOf(false) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val currentTrack by remember(player) {
        player.state.map { it.current }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val portrait = configuration.screenHeightDp >= configuration.screenWidthDp
    val coverHostActive = portrait && detailStack.lastOrNull() is Detail.Album &&
        albumCoverBounds != null
    val playerOpen = overlayStack.lastOrNull() == Overlay.PLAYER
    val expandFraction by animateFloatAsState(
        targetValue = if (playerOpen && !playerClosing) 1f else 0f,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "coverExpand",
    )
    fun closePlayer() {
        if (coverHostActive && playerOpen) {
            playerClosing = true
            scope.launch {
                kotlinx.coroutines.delay(480)
                if (overlayStack.lastOrNull() == Overlay.PLAYER) {
                    overlayStack.removeAt(overlayStack.lastIndex)
                }
                playerClosing = false
            }
        } else if (overlayStack.isNotEmpty()) {
            overlayStack.removeAt(overlayStack.lastIndex)
        }
    }

    var menuRequest by remember {
        mutableStateOf<MenuRequest?>(
            if (initialMenuTrackIndex >= 0) {
                repository.tracks.value.getOrNull(initialMenuTrackIndex)?.let {
                    MenuRequest(it, repository.tracks.value, initialMenuTrackIndex)
                }
            } else null
        )
    }
    // Delete confirmation: "library" = remove from library only (file
    // stays), "file" = delete the local file itself.
    var deleteConfirm by remember {
        mutableStateOf<Pair<Track, String>?>(
            if (initialDeleteConfirm != null && initialMenuTrackIndex >= 0) {
                repository.tracks.value.getOrNull(initialMenuTrackIndex)
                    ?.let { it to initialDeleteConfirm }
            } else null
        )
    }
    var pendingConsentTrack by remember { mutableStateOf<Track?>(null) }
    val deleteConsentLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            val track = pendingConsentTrack
            pendingConsentTrack = null
            if (result.resultCode == android.app.Activity.RESULT_OK && track != null) {
                repository.removeFromLibrary(track.id)
                scope.launch { snackbar.showSnackbar("已刪除本地檔案") }
            }
        }
    var specTrack by remember { mutableStateOf<Track?>(null) }
    var analysisTrack by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var showSleep by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var deletePlaylistTarget by remember { mutableStateOf<LocalPlaylist?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        runCatching { repository.loadCached() }
        loaded = true
        // Permission already granted (remembered by the system): refresh
        // the library automatically, no manual scan needed.
        val granted = ContextCompat.checkSelfPermission(
            context,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) runCatching { repository.scanMediaStore(silent = true) }
    }
    // Auto-load: watch MediaStore audio/video; new files (songs or
    // dynamic-cover clips) refresh the library after a short debounce.
    DisposableEffect(Unit) {
        val observer = object : android.database.ContentObserver(
            android.os.Handler(android.os.Looper.getMainLooper())
        ) {
            private var pending: kotlinx.coroutines.Job? = null
            override fun onChange(selfChange: Boolean) {
                pending?.cancel()
                pending = scope.launch {
                    delay(2000)
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                        else Manifest.permission.READ_EXTERNAL_STORAGE,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) runCatching { repository.scanMediaStore(silent = true) }
                }
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    LaunchedEffect(playerError) {
        val message = playerError ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        player.clearError()
    }
    var scanWasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(scan.running, scan.finishedMessage) {
        if (scan.running) scanWasRunning = true
        else if (scanWasRunning) {
            scanWasRunning = false
            scan.finishedMessage?.let { snackbar.showSnackbar(it) }
        }
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    // READ_MEDIA_VIDEO too: dynamic-cover clips live in the Video
    // collection and are invisible without it (declared but previously
    // never requested, so same-folder animated covers never matched).
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[audioPermission] == true) {
            permissionDenied = false
            scope.launch { runCatching { repository.scanMediaStore() } }
        } else {
            permissionDenied = true
        }
    }
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val label = DocumentFile.fromTreeUri(context, uri)?.name ?: "已選資料夾"
            settings.setSafFolder(uri.toString(), label)
            scope.launch { runCatching { repository.scanSafFolder(uri) } }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val name = queryDisplayName(context, uri)
                            ?.removeSuffix(".m3u")?.removeSuffix(".m3u8")
                            ?.takeIf { it.isNotBlank() } ?: "匯入的歌單"
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() }
                            ?: error("讀不到檔案內容")
                        repository.importM3u(name, text)
                    }
                }
                result.onSuccess { playlist ->
                    snackbar.showSnackbar("已匯入歌單「${playlist.name}」，對應到 ${playlist.trackIds.size} 首本機歌曲")
                }.onFailure {
                    snackbar.showSnackbar("匯入失敗：${it.message ?: "無法讀取這個檔案"}")
                }
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = repository.exportM3u(pending.first)
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter()
                            ?.use { it.write(text) } ?: error("無法寫入")
                    }.isSuccess
                }
                snackbar.showSnackbar(if (ok) "已匯出歌單「${pending.second}」" else "匯出失敗，請再試一次")
            }
        }
    }

    val actions = remember {
        MeinActions(
            openAlbum = { overlayStack.clear(); detailStack.add(Detail.Album(it)) },
            openArtist = { overlayStack.clear(); detailStack.add(Detail.Artist(it)) },
            openFolder = { key, highlight -> detailStack.add(Detail.Folder(key, highlight)) },
            openPlaylist = { detailStack.add(Detail.Playlist(it)) },
            trackMenu = { track, queue, index -> menuRequest = MenuRequest(track, queue, index) },
            showSpec = { specTrack = it },
            addToPlaylist = { addToPlaylistTrack = it },
            showSleepTimer = { showSleep = true },
            scanMedia = {
                val granted = ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED &&
                    (Build.VERSION.SDK_INT < 33 ||
                        ContextCompat.checkSelfPermission(
                            context, Manifest.permission.READ_MEDIA_VIDEO
                        ) == PackageManager.PERMISSION_GRANTED)
                if (granted) {
                    scope.launch { runCatching { repository.scanMediaStore() } }
                } else {
                    permissionLauncher.launch(
                        if (Build.VERSION.SDK_INT >= 33) arrayOf(
                            Manifest.permission.READ_MEDIA_AUDIO,
                            Manifest.permission.READ_MEDIA_VIDEO,
                        ) else arrayOf(audioPermission)
                    )
                }
            },
            pickFolder = { folderLauncher.launch(null) },
            rescanFolder = {
                val uri = settings.safFolderUri()?.let { Uri.parse(it) }
                if (uri != null) {
                    scope.launch { runCatching { repository.scanSafFolder(uri) } }
                } else {
                    folderLauncher.launch(null)
                }
            },
            importM3u = { importLauncher.launch(arrayOf("*/*")) },
            exportPlaylist = { id, name ->
                pendingExport = id to name
                exportLauncher.launch(name.replace('/', '_').ifBlank { "歌單" } + ".m3u")
            },
            createPlaylist = { showCreatePlaylist = true },
            deletePlaylist = { deletePlaylistTarget = it },
            openPlayer = { if (overlayStack.lastOrNull() != Overlay.PLAYER) overlayStack.add(Overlay.PLAYER) },
            openLyrics = { if (overlayStack.lastOrNull() != Overlay.LYRICS) overlayStack.add(Overlay.LYRICS) },
            openQueue = { if (overlayStack.lastOrNull() != Overlay.QUEUE) overlayStack.add(Overlay.QUEUE) },
        )
    }

    BackHandler(enabled = overlayStack.isNotEmpty() || detailStack.isNotEmpty()) {
        if (overlayStack.lastOrNull() == Overlay.PLAYER) closePlayer()
        else if (overlayStack.isNotEmpty()) overlayStack.removeAt(overlayStack.lastIndex)
        else if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
    }

    val showWelcome = (loaded || splashSkipped) && tracks.isEmpty() && detailStack.isEmpty() && overlayStack.isEmpty()

    Box(
        Modifier.fillMaxSize().background(MeinColors.Background)
            .onGloballyPositioned { rootSize = it.size }
    ) {
        Scaffold(
            containerColor = MeinColors.Background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!showWelcome && overlayStack.isEmpty()) {
                    Column(Modifier.background(MeinColors.Background)) {
                        MiniPlayerHost(
                            player = player,
                            repository = repository,
                            settings = settings,
                            specs = specs,
                            artwork = artwork,
                            onOpen = actions.openPlayer,
                            onToggle = { player.togglePlayPause() },
                            onNext = { player.next() },
                            animateCoverRotation = animateCoverRotation,
                        )
                        if (detailStack.isEmpty()) {
                            // Capsule bottom navigation: 主頁 / 資料庫 / 設定.
                            Row(
                                Modifier.fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 28.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MeinColors.SurfaceVariant)
                                    .padding(5.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val navItems = listOf(
                                    Triple("主頁", Icons.Filled.Home, MainTab.SONGS),
                                    Triple("資料庫", Icons.Filled.LibraryMusic, MainTab.ALBUMS),
                                    Triple("設定", Icons.Filled.Settings, MainTab.SETTINGS),
                                )
                                navItems.forEachIndexed { index, (label, icon, target) ->
                                    val selected = navSelection == index
                                    Row(
                                        Modifier.clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (selected) MeinColors.Accent.copy(alpha = 0.85f)
                                                else Color.Transparent
                                            )
                                            .clickable {
                                                navSelection = index
                                                // 資料庫 keeps its sub-tab
                                                // (專輯/歌手/資料夾/歌單).
                                                tab = if (index == 1 &&
                                                    tab in listOf(
                                                        MainTab.ALBUMS, MainTab.ARTISTS,
                                                        MainTab.FOLDERS, MainTab.PLAYLISTS,
                                                    )
                                                ) tab else target
                                            }
                                            .padding(horizontal = 18.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = label,
                                            tint = if (selected) Color(0xFF0B1026)
                                            else MeinColors.TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        if (selected) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                label,
                                                color = Color(0xFF0B1026),
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.navigationBarsPadding().height(4.dp))
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding)
                    // Player fully open: hide the page underneath so it
                    // cannot show through the transparent cover areas
                    // as a ghost (settings/library overlap). Kept
                    // composed, just invisible; expand animation and
                    // closing keep it visible for the shrink-back.
                    .alpha(if (playerOpen && !playerClosing && expandFraction >= 0.99f) 0f else 1f)
            ) {
                when {
                    !loaded && !splashSkipped -> SplashScreen(onSkip = { splashSkipped = true })
                    showWelcome -> WelcomeScreen(
                        scanning = scan.running,
                        scanned = scan.scanned,
                        found = scan.found,
                        currentName = scan.currentName,
                        permissionDenied = permissionDenied,
                        safLabel = safLabel,
                        actions = actions,
                    )
                    detailStack.isNotEmpty() -> {
                        Column(Modifier.fillMaxSize().statusBarsPadding()) {
                            if (scan.running) ScanBanner(scan.scanned, scan.found, scan.currentName)
                            DetailContent(
                                detail = detailStack.last(),
                                tracks = tracks,
                                playlists = playlists,
                                repository = repository,
                                player = player,
                                artwork = artwork,
                                specs = specs,
                                actions = actions,
                                onBack = { detailStack.removeAt(detailStack.lastIndex) },
                                onCoverBounds = { rect, track ->
                                    albumCoverBounds = rect
                                    albumCoverTrack = track
                                },
                            )
                        }
                    }
                    else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        Row(
                            Modifier.fillMaxWidth().padding(
                                horizontal = MeinDesign.ScreenPadding, vertical = 10.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Mein Player",
                                color = MeinColors.TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Light,
                            )
                            Spacer(Modifier.weight(1f))
                            // Prominent scan entry on the home header.
                            Row(
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(MeinColors.Accent.copy(alpha = 0.9f))
                                    .clickable { actions.scanMedia() }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "掃描音樂",
                                    tint = Color(0xFF0B1026),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "掃描音樂",
                                    color = Color(0xFF0B1026),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(MeinColors.SurfaceVariant)
                                    .clickable {
                                        if (overlayStack.lastOrNull() != Overlay.COVER_VISION) {
                                            overlayStack.add(Overlay.COVER_VISION)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.BubbleChart,
                                    contentDescription = "封面視界",
                                    tint = MeinColors.AccentSoft,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "封面視界",
                                    color = MeinColors.TextPrimary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (scan.running) ScanBanner(scan.scanned, scan.found, scan.currentName)
                        if (navSelection == 1) {
                            // 資料庫頁內切換：專輯/歌手/資料夾/歌單（設定在導航欄）
                            Row(
                                Modifier.fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(
                                        horizontal = MeinDesign.ScreenPadding, vertical = 6.dp,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    MainTab.ALBUMS, MainTab.ARTISTS, MainTab.FOLDERS,
                                    MainTab.PLAYLISTS,
                                ).forEach { item ->
                                    val selected = tab == item
                                    Row(
                                        Modifier.clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (selected) MeinColors.Accent.copy(alpha = 0.85f)
                                                else MeinColors.SurfaceVariant
                                            )
                                            .clickable { tab = item }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            item.icon,
                                            contentDescription = item.label,
                                            tint = if (selected) Color(0xFF0B1026)
                                            else MeinColors.TextSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            item.label,
                                            color = if (selected) Color(0xFF0B1026)
                                            else MeinColors.TextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold
                                            else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            when (tab) {
                                MainTab.SONGS -> SongsScreen(repository, player, settings, artwork, specs, actions)
                                MainTab.ALBUMS -> AlbumsScreen(repository, player, artwork, specs, actions)
                                MainTab.ARTISTS -> ArtistsScreen(repository, artwork, actions)
                                MainTab.FOLDERS -> FoldersScreen(repository, actions)
                                MainTab.PLAYLISTS -> PlaylistsScreen(repository, player, artwork, actions)
                                MainTab.SETTINGS -> SettingsScreen(repository, player, settings, actions)
                            }
                        }
                    }
                }
            }
        }

        if (coverHostActive && rootSize != IntSize.Zero) {
            AlbumCoverHost(
                repository = repository,
                artwork = artwork,
                track = if (playerOpen) currentTrack ?: albumCoverTrack else albumCoverTrack,
                from = albumCoverBounds!!,
                fullWidth = rootSize.width.toFloat(),
                fullHeight = rootSize.height.toFloat(),
                fraction = expandFraction,
            )
        }

        when (overlayStack.lastOrNull()) {
            Overlay.PLAYER -> Box(
                Modifier.fillMaxSize()
                    // Opaque once fully open: a transparent player over
                    // the still-composed settings/library page showed
                    // that page through as a ghost. Only the expand
                    // animation itself is translucent.
                    .background(
                        if (!coverHostActive) MeinColors.Background
                        else Color.Transparent
                    )
                    .alpha(if (coverHostActive) expandFraction.coerceIn(0f, 1f) else 1f)
            ) {
                PlayerScreen(
                    repository, player, settings, artwork, specs, actions,
                    externalCover = coverHostActive,
                    onClose = { closePlayer() },
                )
            }
            Overlay.LYRICS -> LyricsScreen(
                repository, player, settings, artwork, actions,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
            )
            Overlay.QUEUE -> QueueScreen(
                repository, player, artwork, specs, actions,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
            )
            Overlay.COVER_VISION -> CoverVisionScreen(
                repository = repository,
                artwork = artwork,
                actions = actions,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
                onOpenQueue = {
                    overlayStack.removeAt(overlayStack.lastIndex)
                    overlayStack.add(Overlay.QUEUE)
                },
            )
            null -> Unit
        }
    }

    menuRequest?.let { request ->
        TrackMenuSheet(
            request = request,
            isFavorite = request.track.id in favorites,
            artwork = artwork,
            onDismiss = { menuRequest = null },
            onPlay = { player.playQueue(request.queue, request.index); menuRequest = null },
            onPlayNext = { player.playNext(request.track); menuRequest = null },
            onAddToQueue = { player.addToQueue(request.track); menuRequest = null },
            onAddToPlaylist = { addToPlaylistTrack = request.track; menuRequest = null },
            onFavorite = { repository.toggleFavorite(request.track.id); menuRequest = null },
            onSpec = { specTrack = request.track; menuRequest = null },
            onRemoveFromLibrary = {
                deleteConfirm = request.track to "library"; menuRequest = null
            },
            onDeleteFile = {
                deleteConfirm = request.track to "file"; menuRequest = null
            },
            onLocate = {
                menuRequest = null
                overlayStack.clear()
                detailStack.clear()
                navSelection = 1
                tab = MainTab.FOLDERS
                detailStack.add(Detail.Folder(folderKeyOf(request.track), request.track.id))
            },
        )
    }
    deleteConfirm?.let { (track, kind) ->
        val deleteFile = kind == "file"
        DeleteConfirmDialog(
            track = track,
            deleteFile = deleteFile,
            onDismiss = { deleteConfirm = null },
            onConfirm = {
                    deleteConfirm = null
                    if (!deleteFile) {
                        repository.removeFromLibrary(track.id)
                        scope.launch { snackbar.showSnackbar("已從曲庫移除，本地檔案還在") }
                    } else {
                        scope.launch {
                            when (val result = repository.deleteTrackFile(track)) {
                                is com.meinmusicplayer.model.TrackDeleteResult.Deleted ->
                                    snackbar.showSnackbar("已刪除本地檔案")
                                is com.meinmusicplayer.model.TrackDeleteResult.NeedsConsent -> {
                                    pendingConsentTrack = track
                                    deleteConsentLauncher.launch(
                                        androidx.activity.result.IntentSenderRequest
                                            .Builder(result.intentSender).build()
                                    )
                                }
                                is com.meinmusicplayer.model.TrackDeleteResult.Failed ->
                                    snackbar.showSnackbar(result.message)
                            }
                        }
                    }
            },
        )
    }
    specTrack?.let { track ->
        SpecDialog(
            track, specs, playCounts[track.id] ?: 0, lastPlayedAt[track.id],
            repository,
            onOpenAnalysis = { analysisTrack = track; specTrack = null },
        ) { specTrack = null }
    }
    analysisTrack?.let { track ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { analysisTrack = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            AudioAnalysisScreen(track, repository, onClose = { analysisTrack = null })
        }
    }
    addToPlaylistTrack?.let { track ->
        AddToPlaylistDialog(
            track = track,
            playlists = playlists,
            onDismiss = { addToPlaylistTrack = null },
            onPick = { playlist ->
                repository.addToPlaylist(playlist.id, track.id)
                addToPlaylistTrack = null
                scope.launch { snackbar.showSnackbar("已加入歌單「${playlist.name}」") }
            },
            onCreate = { name ->
                val playlist = repository.createPlaylist(name)
                repository.addToPlaylist(playlist.id, track.id)
                addToPlaylistTrack = null
                scope.launch { snackbar.showSnackbar("已建立歌單「${playlist.name}」並加入這首歌") }
            },
        )
    }
    if (showCreatePlaylist) {
        NameInputDialog(
            title = "建立本地歌單",
            confirmLabel = "建立",
            onDismiss = { showCreatePlaylist = false },
            onConfirm = { name ->
                repository.createPlaylist(name)
                showCreatePlaylist = false
            },
        )
    }
    deletePlaylistTarget?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deletePlaylistTarget = null },
            title = { Text("刪除歌單「${playlist.name}」？") },
            text = { Text("只會刪除這個歌單本身，歌曲檔案不會被刪除。") },
            confirmButton = {
                TextButton(onClick = {
                    repository.deletePlaylist(playlist.id)
                    detailStack.removeAll { it is Detail.Playlist && it.id == playlist.id }
                    deletePlaylistTarget = null
                }) { Text("刪除", color = MeinColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { deletePlaylistTarget = null }) { Text("取消") }
            },
        )
    }
    if (showSleep) {
        SleepTimerDialog(player) { showSleep = false }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

@Composable
private fun DetailContent(
    detail: Detail,
    tracks: List<Track>,
    playlists: List<LocalPlaylist>,
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onBack: () -> Unit,
    onCoverBounds: (Rect, Track?) -> Unit = { _, _ -> },
) {
    when (detail) {
        is Detail.Album -> {
            val album = remember(tracks, detail.key) {
                groupAlbums(tracks).firstOrNull { it.key == detail.key }
            }
            if (album == null) MissingDetail("找不到這張專輯", onBack)
            else AlbumDetailScreen(album, repository, player, artwork, specs, actions, onBack, onCoverBounds)
        }
        is Detail.Artist -> {
            val artist = remember(tracks, detail.key) {
                groupArtists(tracks).firstOrNull { it.key == detail.key }
            }
            if (artist == null) MissingDetail("找不到這位歌手", onBack)
            else ArtistDetailScreen(artist, repository, player, artwork, specs, actions, onBack)
        }
        is Detail.Folder -> {
            val folder = remember(tracks, detail.key) {
                groupFolders(tracks).firstOrNull { it.key == detail.key }
            }
            if (folder == null) MissingDetail("找不到這個資料夾", onBack)
            else FolderDetailScreen(
                folder, detail.highlightId, repository, player, artwork, specs, actions, onBack,
            )
        }
        is Detail.Playlist -> {
            val playlist = playlists.firstOrNull { it.id == detail.id }
            if (playlist == null) MissingDetail("找不到這個歌單", onBack)
            else PlaylistDetailScreen(playlist, repository, player, artwork, specs, actions, onBack)
        }
    }
}

@Composable
private fun MissingDetail(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title, null, onBack)
        EmptyState(
            icon = Icons.Filled.LibraryMusic,
            title = title,
            detail = "曲庫可能已經重新掃描，內容有所變動。返回上一頁再試一次。",
        )
    }
}


// ------------------------------------------------------------ splash

/**
 * Splash, finalised design: pure black space, a few stars, thin type
 * centred in the middle of the screen, and at the bottom the planet
 * limb with its rainbow aurora arc and small notes dancing on it.
 * Shown only while the cached library really loads; the rainbow line
 * is indeterminate while that real load runs, no fake delay. No extra
 * slogan lines.
 */
@Composable
fun SplashScreen(onSkip: () -> Unit, animate: Boolean = true) {
    var showSkip by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1200)
        showSkip = true
    }
    // animate=false renders one static frame (screenshot tests).
    val progress: Float
    val phase: Float
    if (animate) {
        val transition = rememberInfiniteTransition(label = "splash")
        val animatedProgress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "splash-progress-value",
        )
        val animatedPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "splash-notes-phase",
        )
        progress = animatedProgress
        phase = animatedPhase
    } else {
        progress = 0.4f
        phase = 1.2f
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        StarField(Modifier.fillMaxSize())
        PlanetArc(Modifier.fillMaxSize(), phase = phase, arcTopFraction = 0.67f)
        if (showSkip) {
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding()
                    .padding(20.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable { onSkip() }
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text("跳過", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.52f))
            // Big dancing title: rainbow flows across the letters and
            // each letter bounces on the beat in sequence.
            Row(verticalAlignment = Alignment.CenterVertically) {
                "Mein Player".forEachIndexed { index, ch ->
                    if (ch == ' ') {
                        Spacer(Modifier.width(16.dp))
                    } else {
                        val bounce = abs(sin(phase - index * 0.55f))
                        val fraction = index / 10f
                        val scaled = fraction * (MeinColors.Aurora.size - 1)
                        val ci = scaled.toInt().coerceAtMost(MeinColors.Aurora.size - 2)
                        Text(
                            ch.toString(),
                            color = lerp(
                                MeinColors.Aurora[ci], MeinColors.Aurora[ci + 1],
                                scaled - ci,
                            ),
                            fontSize = 54.sp,
                            fontWeight = FontWeight.Light,
                            modifier = Modifier.graphicsLayer {
                                translationY = -bounce * 22f
                                rotationZ = sin(phase - index * 0.55f) * 5f
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            // Slogan, larger, riding a gentle wave.
            Row(verticalAlignment = Alignment.CenterVertically) {
                "進入我的音樂世界".forEachIndexed { index, ch ->
                    Text(
                        ch.toString(),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                        modifier = Modifier
                            .padding(horizontal = 7.dp)
                            .graphicsLayer {
                                translationY = sin(phase * 0.8f - index * 0.6f) * 10f
                                rotationZ = sin(phase * 0.8f - index * 0.6f) * 4f
                            },
                    )
                }
            }
            Spacer(Modifier.weight(1.48f))
            // Rainbow progress line while the real load runs.
            BoxWithConstraints(
                Modifier.fillMaxWidth(0.62f).height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    Modifier.fillMaxWidth(0.45f).height(2.dp)
                        .offset(x = maxWidth * 0.55f * progress)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(MeinColors.Aurora))
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "v1.0.8",
                color = Color.White.copy(alpha = 0.45f),
                style = MaterialTheme.typography.bodySmall,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

private val FeatureIcons = listOf(
    Icons.Filled.GraphicEq,
    Icons.Filled.SmartDisplay,
    Icons.Filled.Lyrics,
    Icons.Filled.Splitscreen,
)

@Composable
private fun WelcomeScreen(
    scanning: Boolean,
    scanned: Int,
    found: Int,
    currentName: String,
    permissionDenied: Boolean,
    safLabel: String?,
    actions: MeinActions,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MeinDesign.ScreenPadding, vertical = 28.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(MeinDesign.CornerLarge))
                .background(Color.Black)
        ) {
            StarField(Modifier.fillMaxSize(), count = 18)
            PlanetArc(Modifier.fillMaxSize(), arcTopFraction = 0.42f)
        }
        Spacer(Modifier.height(18.dp))
        Text("Mein Player", color = MeinColors.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Light)
        Text("聽你想聽", color = MeinColors.AccentSoft, fontSize = 17.sp)
        Spacer(Modifier.height(22.dp))
        MeinFeatures.forEachIndexed { index, feature ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(MeinDesign.CornerSmall))
                        .background(MeinColors.SurfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        FeatureIcons.getOrElse(index) { Icons.Filled.GraphicEq },
                        contentDescription = null,
                        tint = MeinColors.AccentSoft,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(feature.title, color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(feature.detail, color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        if (scanning) {
            ScanProgressCard(scanned, found, currentName)
            Spacer(Modifier.height(16.dp))
        }
        Button(
            onClick = actions.scanMedia,
            enabled = !scanning,
            colors = ButtonDefaults.buttonColors(
                containerColor = MeinColors.Accent, contentColor = Color(0xFF0B1026),
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("掃描本地音樂", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = actions.pickFolder,
            enabled = !scanning,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MeinColors.AccentSoft)
            Spacer(Modifier.width(8.dp))
            Text("選擇資料夾", color = MeinColors.AccentSoft, fontSize = 16.sp)
        }
        if (safLabel != null) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = actions.rescanFolder,
                enabled = !scanning,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = MeinColors.Amber)
                Spacer(Modifier.width(8.dp))
                Text("重新掃描資料夾「$safLabel」", color = MeinColors.Amber)
            }
        }
        if (permissionDenied) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .background(MeinColors.Surface)
                    .padding(16.dp)
            ) {
                Text(
                    "你剛才沒有允許讀取本機音樂，所以 Mein Player 無法掃描整台裝置。你仍然可以改用「選擇資料夾」，只授權一個放音樂的資料夾；或到系統設定允許音樂權限後再掃描一次。",
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ScanProgressCard(scanned: Int, found: Int, currentName: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(MeinDesign.CornerMedium))
            .background(MeinColors.Surface)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = MeinColors.AccentSoft, modifier = Modifier.size(22.dp), strokeWidth = 3.dp)
            Spacer(Modifier.width(12.dp))
            Text("掃描中…已檢查 $scanned 個檔案，找到 $found 首", color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
        }
        if (currentName.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(currentName, color = MeinColors.TextTertiary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(color = MeinColors.AccentSoft, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ScanBanner(scanned: Int, found: Int, currentName: String) {
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp)
            .clip(RoundedCornerShape(MeinDesign.CornerMedium))
            .background(MeinColors.Surface)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            "掃描中…已檢查 $scanned 個檔案，找到 $found 首" +
                if (currentName.isNotBlank()) " · $currentName" else "",
            color = MeinColors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(color = MeinColors.AccentSoft, modifier = Modifier.fillMaxWidth())
    }
}

/** Collects playback state in isolation so position ticks stay local. */
@Composable
private fun MiniPlayerHost(
    player: PlayerController,
    repository: LibraryRepository,
    settings: SettingsStore,
    specs: SpecCache,
    artwork: ArtworkCache,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    animateCoverRotation: Boolean = true,
) {
    val playerState by player.state.collectAsState()
    val current = playerState.current ?: return
    var lyrics by remember(current.id) {
        mutableStateOf<com.meinmusicplayer.model.Lyrics?>(null)
    }
    LaunchedEffect(current.id) {
        lyrics = runCatching { repository.lyricsFor(current) }.getOrNull()
    }
    val lyricOffsets by settings.lyricOffsetsMs.collectAsState()
    val lyricLine = lyrics?.let {
        val offsetMs = effectiveLyricOffsetMs(lyricOffsets, current.id)
        it.lines.getOrNull(it.lineIndexAt(playerState.positionMs + offsetMs))?.text
    }
    MiniPlayer(
        track = current,
        isPlaying = playerState.isPlaying,
        positionMs = playerState.positionMs,
        durationMs = playerState.durationMs,
        lyricLine = lyricLine,
        spec = specs.spec(current),
        artwork = artwork,
        onOpen = onOpen,
        onToggle = onToggle,
        onNext = onNext,
        animateCoverRotation = animateCoverRotation,
    )
}

@Composable
private fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyricLine: String?,
    spec: com.meinmusicplayer.model.AudioSpec?,
    artwork: ArtworkCache,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    animateCoverRotation: Boolean = true,
) {
    val bitmap = artwork.bitmap(track, 256)
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MeinColors.SurfaceVariant)
            .clickable { onOpen() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Static cover: rotation read as flicker, removed.
            ArtworkView(bitmap, track.album + track.artist, Modifier.size(46.dp), corner = 999.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MarqueeText(
                        displayTitle(track),
                        color = MeinColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (spec?.isHiRes == true) {
                        Spacer(Modifier.width(6.dp))
                        BadgeChip("HR", MeinColors.Amber)
                    } else if (spec?.isHiFi == true) {
                        Spacer(Modifier.width(6.dp))
                        BadgeChip("HiFi", Color(0xFF7FE3C0))
                    }
                }
                Spacer(Modifier.height(4.dp))
                MarqueeText(
                    lyricLine?.let { com.meinmusicplayer.util.TextConvert.toTraditional(it) }
                        ?: displayArtist(track),
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(44.dp)) {
                Icon(
                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "暫停" else "播放",
                    tint = MeinColors.TextPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "下一首", tint = MeinColors.TextPrimary)
            }
        }
        if (durationMs > 0) {
            LinearProgressIndicator(
                progress = { (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                color = MeinColors.AccentSoft,
                trackColor = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(3.dp),
            )
            Spacer(Modifier.height(5.dp))
        }
    }
}

/** Confirmation for the two delete kinds: library-only vs local file. */
@Composable
fun DeleteConfirmDialog(
    track: Track,
    deleteFile: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        DeleteConfirmContent(track, deleteFile, onDismiss, onConfirm)
    }
}

@Composable
fun DeleteConfirmContent(
    track: Track,
    deleteFile: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1E1830))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .padding(24.dp),
        ) {
            Text(
                if (deleteFile) "刪除本地檔案？" else "僅從曲庫移除？",
                color = MeinColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (deleteFile)
                    "「${displayTitle(track)}」的檔案會從這台裝置刪除，無法復原。"
                else
                    "「${displayTitle(track)}」只會從 Mein Player 曲庫移除，本地檔案還在裝置上，重新掃描也不會回來。",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "取消", color = MeinColors.TextSecondary,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .clickable { onDismiss() }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (deleteFile) "刪除檔案" else "移除",
                    color = if (deleteFile) Color.White else Color(0xFF14092E),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (deleteFile) Color(0xFFB3261E) else MeinColors.Accent
                        )
                        .clickable { onConfirm() }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackMenuSheet(
    request: MenuRequest,
    isFavorite: Boolean,
    artwork: ArtworkCache,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onFavorite: () -> Unit,
    onSpec: () -> Unit,
    onLocate: () -> Unit,
    onRemoveFromLibrary: () -> Unit = {},
    onDeleteFile: () -> Unit = {},
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MeinColors.Surface) {
        TrackMenuContent(
            request, isFavorite, artwork, onPlay, onPlayNext, onAddToQueue,
            onAddToPlaylist, onFavorite, onSpec, onLocate,
            onRemoveFromLibrary, onDeleteFile,
        )
    }
}

@Composable
fun TrackMenuContent(
    request: MenuRequest,
    isFavorite: Boolean,
    artwork: ArtworkCache,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onFavorite: () -> Unit,
    onSpec: () -> Unit,
    onLocate: () -> Unit,
    onRemoveFromLibrary: () -> Unit = {},
    onDeleteFile: () -> Unit = {},
) {
    val track = request.track
    Column(
        Modifier.background(MeinColors.Surface)
            .navigationBarsPadding().padding(bottom = 16.dp)
    ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkView(artwork.bitmap(track, 256), track.album + track.artist, Modifier.size(52.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    MarqueeText(
                        "${displayArtist(track)} · ${displayAlbum(track)}",
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            MenuItem(Icons.Filled.PlayArrow, "播放", onPlay)
            MenuItem(Icons.Filled.SkipNext, "下一首播放", onPlayNext)
            MenuItem(Icons.Filled.QueueMusic, "加入佇列", onAddToQueue)
            MenuItem(Icons.Filled.PlaylistAdd, "加入歌單", onAddToPlaylist)
            MenuItem(
                if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (isFavorite) "取消收藏" else "收藏",
                onFavorite,
            )
            MenuItem(Icons.Filled.Info, "歌曲規格詳情", onSpec)
            MenuItem(Icons.Filled.LocationOn, "定位檔案", onLocate)
            MenuItem(Icons.Filled.PlaylistRemove, "僅從曲庫移除", onRemoveFromLibrary)
            MenuItem(
                Icons.Filled.DeleteForever, "刪除本地檔案", onDeleteFile,
                color = MeinColors.Error,
            )
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    color: Color = MeinColors.TextPrimary,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .padding(horizontal = MeinDesign.ScreenPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, contentDescription = null,
            tint = if (color == MeinColors.TextPrimary) MeinColors.AccentSoft else color,
        )
        Spacer(Modifier.width(16.dp))
        Text(label, color = color, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SpecDialog(
    track: Track,
    specs: SpecCache,
    playCount: Int,
    lastPlayedAtMs: Long? = null,
    repository: com.meinmusicplayer.model.LibraryRepository? = null,
    onOpenAnalysis: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var loading by remember(track.id) { mutableStateOf(true) }
    var spec by remember(track.id) { mutableStateOf(track.spec) }
    var tags by remember(track.id) {
        mutableStateOf<com.meinmusicplayer.meta.TrackTags?>(null)
    }
    var artworkInfo by remember(track.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(track.id) {
        spec = specs.ensure(track)
        loading = false
        tags = repository?.trackTagsFor(track)
        artworkInfo = repository?.artworkInfoFor(track)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("歌曲規格詳情") },
        text = {
            SpecDetailContent(
                track, spec, loading, playCount, lastPlayedAtMs, tags, artworkInfo,
                onOpenAnalysis,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        },
    )
}

@Composable
fun SpecDetailContent(
    track: Track,
    spec: com.meinmusicplayer.model.AudioSpec?,
    loading: Boolean,
    playCount: Int,
    lastPlayedAtMs: Long? = null,
    tags: com.meinmusicplayer.meta.TrackTags? = null,
    artworkInfo: String? = null,
    onOpenAnalysis: (() -> Unit)? = null,
) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.Bold)
                Text(displayArtist(track), color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MeinColors.AccentSoft)
                        Spacer(Modifier.width(10.dp))
                        Text("解析檔案規格中…", color = MeinColors.TextSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                QualityBadges(spec)
                Spacer(Modifier.height(10.dp))
                val s = spec
                // Real bitrate from actual file size / duration, never a
                // nominal tag value.
                val realKbps = if (track.sizeBytes > 0 && track.durationMs > 0)
                    (track.sizeBytes * 8.0 / (track.durationMs / 1000.0) / 1000.0).toInt()
                else s?.bitrateKbps
                SpecRow("編碼", s?.codec ?: "未知")
                SpecRow("容器", s?.container?.takeIf { it.isNotBlank() } ?: track.extension.uppercase().ifBlank { "未知" })
                SpecRow("位深", s?.bitDepth?.let { "$it Bit" } ?: "未知")
                SpecRow(
                    "取樣率",
                    s?.sampleRateHz?.let { hz ->
                        val khz = hz / 1000.0
                        val text = if (khz % 1.0 == 0.0) khz.toInt().toString() else khz.toString()
                        "$text kHz（$hz Hz）"
                    } ?: "未知",
                )
                SpecRow(
                    "聲道",
                    when (s?.channels) {
                        null -> "未知"
                        1 -> "1（單聲道）"
                        2 -> "2（立體聲）"
                        else -> "${s.channels} 聲道"
                    },
                )
                SpecRow("Bitrate", realKbps?.let { "$it kbps（真實值）" } ?: "未知")
                SpecRow("Hi-Fi", if (s == null) "未知" else if (s.isHiFi) "是" else "否")
                SpecRow("Hi-Res", if (s == null) "未知" else if (s.isHiRes) "是" else "否")
                SpecRow("Dolby Atmos", if (s == null) "未知" else if (s.isAtmos) "是" else "否")
                SpecRow("360 Reality Audio", if (s == null) "未知" else if (s.is360RA) "是（MPEG-H）" else "否")
                if (s?.is360RA == true) {
                    SpecRow("MPEG-H Profile Level", s.mpegHProfileLevel?.toString() ?: "未知")
                    SpecRow("參考聲道佈局代碼", s.mpegHChannelLayout?.toString() ?: "未知")
                    SpecRow("物件數", s.objectCount?.toString() ?: "未知（容器未提供）")
                }
                SpecRow("時長", Format.duration(track.durationMs))
                SpecRow("檔案大小", if (track.sizeBytes > 0) Format.fileSize(track.sizeBytes) else "未知")
                Spacer(Modifier.height(8.dp))
                Text("歌曲資訊", color = MeinColors.TextPrimary, fontWeight = FontWeight.Bold)
                SpecRow(
                    "完整路徑",
                    listOfNotNull(
                        track.relativePath?.takeIf { it.isNotBlank() }
                            ?: track.folder.takeIf { it.isNotBlank() },
                        track.fileName.takeIf { it.isNotBlank() },
                    ).joinToString("/").ifBlank { "未知" },
                )
                SpecRow("播放次數", "$playCount 次")
                SpecRow(
                    "最近一次播放",
                    lastPlayedAtMs?.let {
                        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.TAIWAN)
                            .format(java.util.Date(it))
                    } ?: "從未播放",
                )
                SpecRow("標題", displayTitle(track))
                SpecRow("曲目", if (track.trackNumber > 0) track.trackNumber.toString() else "未知")
                SpecRow("光碟", track.discNumber.toString())
                SpecRow(
                    "發行日期",
                    (tags?.releaseDate ?: track.releaseDate)?.let { d ->
                        val parts = d.split("-")
                        if (parts.size == 3) "${parts[0]}年${parts[1].toInt()}月${parts[2].toInt()}日" else d
                    } ?: track.year?.let { "${it}年" } ?: "未知",
                )
                SpecRow("內容類型", track.genre?.takeIf { it.isNotBlank() } ?: "未知")
                SpecRow("演出者", displayArtist(track))
                SpecRow("專輯", displayAlbum(track))
                SpecRow("專輯演出者", track.albumArtist?.takeIf { it.isNotBlank() } ?: "未知")
                SpecRow("作曲家", (tags?.composer ?: track.composer)?.takeIf { it.isNotBlank() } ?: "未知")
                SpecRow("專輯封面", artworkInfo ?: if (track.artworkUri != null) "已嵌入" else "未知")
                SpecRow("註解", (tags?.comment ?: track.comment)?.takeIf { it.isNotBlank() } ?: "無")
                if (onOpenAnalysis != null) {
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onOpenAnalysis,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MeinColors.Accent, contentColor = Color(0xFF0B1026),
                        ),
                    ) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("音訊分析")
                    }
                }
                if (!loading && s == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "無法從這個檔案解析出規格，因此顯示「未知」，不會用猜測填補。",
                        color = MeinColors.TextTertiary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = MeinColors.TextTertiary, modifier = Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
        Text(value, color = MeinColors.TextPrimary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Audio analysis panel: real local PCM decode measurement (peak/RMS/DC/
 * silence/correlation/balance/mid-side/bands/DR/clipping, cubic-interp
 * true peak, BS.1770 K-weighted LUFS, FFT spectrogram). Layout modelled
 * on publicly visible Poweramp-style analysis screens; original code.
 * When the device cannot decode the file, it says so honestly.
 */
@Composable
fun AudioAnalysisScreen(
    track: Track,
    repository: com.meinmusicplayer.model.LibraryRepository? = null,
    onClose: () -> Unit,
    scrollToBottom: Boolean = false,
) {
    val s = track.spec
    val realKbps = if (track.sizeBytes > 0 && track.durationMs > 0)
        (track.sizeBytes * 8.0 / (track.durationMs / 1000.0) / 1000.0).toInt() else s?.bitrateKbps
    var channelMode by remember { mutableStateOf(0) } // 0 全部 1 L 2 R
    var result by remember(track.id) {
        mutableStateOf<com.meinmusicplayer.meta.AudioAnalysisResult?>(null)
    }
    var analyzing by remember(track.id) { mutableStateOf(true) }
    LaunchedEffect(track.id) {
        result = repository?.analyzeAudio(track)
        analyzing = false
    }
    val scrollState = rememberScrollState()
    LaunchedEffect(scrollToBottom, analyzing) {
        if (scrollToBottom && !analyzing) scrollState.scrollTo(scrollState.maxValue)
    }
    fun fmt(v: Double?, digits: Int = 1, suffix: String = ""): String =
        v?.let { "%.${digits}f%s".format(it, suffix) } ?: "未知"
    fun timeAt(ms: Long): String = "%d:%04.1f".format(ms / 60000, (ms % 60000) / 1000.0)
    Column(
        Modifier.fillMaxSize().background(MeinColors.Background)
            .statusBarsPadding().navigationBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = MeinDesign.ScreenPadding, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("音訊分析", color = MeinColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                MarqueeText(
                    "${displayTitle(track)} · ${displayArtist(track)}",
                    color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onClose) { Text("關閉") }
        }
        Spacer(Modifier.height(8.dp))
        if (analyzing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MeinColors.AccentSoft)
                Spacer(Modifier.width(12.dp))
                Text("本機解碼分析中…（整首解碼測量，不聯網）", color = MeinColors.TextSecondary)
            }
            Spacer(Modifier.height(12.dp))
        }
        val r = result
        if (!analyzing && r == null) {
            Text(
                "內建解碼器（FFmpeg／MPEG-H）與系統解碼器都無法分析這個檔案，因此不顯示推測數值。",
                color = MeinColors.Amber, style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
        }
        SpecRow("編碼格式", listOfNotNull(s?.codec, if (s?.isLossless == true) "Hi-Fi" else null).joinToString(", ").ifBlank { "未知" })
        SpecRow("取樣率", (r?.sampleRateHz ?: s?.sampleRateHz)?.let { "$it Hz" } ?: "未知")
        SpecRow("奈奎斯特頻率", (r?.sampleRateHz ?: s?.sampleRateHz)?.let { "${it / 2} Hz" } ?: "未知")
        SpecRow("頻譜截止", r?.spectralCutoffHz?.let { "%.1f kHz".format(it / 1000) } ?: "未知")
        SpecRow("Bit 深度", s?.bitDepth?.let { "$it Bit" } ?: "未知")
        SpecRow(
            "解碼格式",
            when {
                r == null -> "未知"
                r?.decodeFormatLabel != null -> r.decodeFormatLabel
                s?.is360RA == true -> "PCM 16Bit 立體聲（MPEG-H 解碼渲染）"
                else -> "PCM float（FFmpeg 軟解／本機解碼）"
            },
        )
        SpecRow("Bit 率", realKbps?.let { "$it kbps（真實值）" } ?: "未知")
        SpecRow("通道數", (r?.channels ?: s?.channels)?.toString() ?: "未知")
        SpecRow("立體聲相關性", fmt(r?.correlation, 2))
        SpecRow(
            "平衡",
            r?.balanceDb?.let {
                when {
                    it > 0.05 -> "右 +%.2f dB".format(it)
                    it < -0.05 -> "左 +%.2f dB".format(-it)
                    else -> "置中"
                }
            } ?: "未知",
        )
        SpecRow("側/中", if (r?.sideDb != null && r.midDb != null)
            "側 %.1f dB / 中 %.1f dB".format(r.sideDb, r.midDb) else "未知")
        SpecRow("長度", Format.duration(track.durationMs))
        SpecRow("大小", if (track.sizeBytes > 0) Format.fileSize(track.sizeBytes) else "未知")
        SpecRow("取樣數", r?.let { "%,d".format(it.totalFrames) } ?: "未知")
        SpecRow("開頭靜音", r?.let { "%.2f 秒".format(it.headSilenceSec) } ?: "未知")
        SpecRow("結尾靜音", r?.let { "%.2f 秒".format(it.tailSilenceSec) } ?: "未知")
        SpecRow(
            "中間靜音",
            r?.let { if (it.longestMiddleSilenceSec < 0.5) "無" else "最長 %.2f 秒".format(it.longestMiddleSilenceSec) }
                ?: "未知",
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("全部", "L", "R").forEachIndexed { index, mode ->
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (channelMode == index) MeinColors.Accent.copy(alpha = 0.85f)
                            else MeinColors.SurfaceVariant
                        )
                        .clickable { channelMode = index }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(
                        mode,
                        color = if (channelMode == index) Color(0xFF0B1026) else MeinColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text("頻譜圖", color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(220.dp)) {
            Column(
                Modifier.width(44.dp).fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                val nyq = (r?.sampleRateHz ?: s?.sampleRateHz ?: 48000) / 2000
                listOf("${nyq}k", "${nyq / 2}k", "4k", "1k", "250", "40").forEach {
                    Text(it, color = MeinColors.TextTertiary, fontSize = 10.sp)
                }
            }
            Canvas(
                Modifier.weight(1f).fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0A18)),
            ) {
                if (r != null) {
                    val grid = r.spectrogramDb[channelMode]
                    val cw = size.width / r.spectrogramCols
                    val chh = size.height / r.spectrogramRows
                    for (x in 0 until r.spectrogramCols) {
                        for (y in 0 until r.spectrogramRows) {
                            val db = grid[x][y]
                            val energy = ((db + 90f) / 90f).coerceIn(0f, 1f)
                            val color = when {
                                energy > 0.85f -> Color(0xFFFFE082)
                                energy > 0.68f -> Color(0xFFFF7043)
                                energy > 0.50f -> Color(0xFFAB47BC)
                                energy > 0.32f -> Color(0xFF3949AB)
                                else -> Color(0xFF0D1230)
                            }
                            drawRect(
                                color = color,
                                topLeft = androidx.compose.ui.geometry.Offset(x * cw, y * chh),
                                size = androidx.compose.ui.geometry.Size(cw + 1f, chh + 1f),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier.width(34.dp).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("0dB", color = MeinColors.TextTertiary, fontSize = 10.sp)
                Box(
                    Modifier.width(12.dp).weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFFFE082), Color(0xFFFF7043),
                                    Color(0xFFAB47BC), Color(0xFF3949AB), Color(0xFF0D1230),
                                )
                            )
                        ),
                )
                Text("-90", color = MeinColors.TextTertiary, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        SpecRow("低音", fmt(r?.bassDb, 1, " dB"))
        SpecRow("中音", fmt(r?.midBandDb, 1, " dB"))
        SpecRow("高音", fmt(r?.trebleDb, 1, " dB"))
        SpecRow("次聲波", fmt(r?.subBassDb, 1, " dB"))
        SpecRow("峰值", r?.let { "%.2f dBFS（位於 %s）".format(it.peakDbfs, timeAt(it.peakAtMs)) } ?: "未知")
        SpecRow("真實峰值", r?.let { "%.2f dBTP（位於 %s）".format(it.truePeakDbtp, timeAt(it.truePeakAtMs)) } ?: "未知")
        SpecRow("DC 偏移", r?.let { "%.4f%%".format(it.dcOffsetPercent) } ?: "未知")
        SpecRow("RMS", fmt(r?.rmsDbfs, 1, " dBFS"))
        SpecRow("動態範圍 DR", r?.let { "DR%.0f".format(it.dynamicRangeDb) } ?: "未知")
        if (r != null) {
            val names = listOf("L", "R", "C", "LFE", "LS", "RS", "LB", "RB")
            for (c in r.channelPeakDb.indices) {
                SpecRow(
                    "${names.getOrElse(c) { "CH${c + 1}" }} 峰值 / RMS / 峰值因數 / DR",
                    "%.1f dB / %.1f dB / %.1f dB / DR%.0f".format(
                        r.channelPeakDb[c], r.channelRmsDb[c],
                        r.channelCrestDb[c], r.channelDrDb[c],
                    ),
                )
            }
        }
        SpecRow("響度", fmt(r?.integratedLufs, 1, " LUFS"))
        SpecRow("響度範圍", fmt(r?.loudnessRangeLu, 1, " LU"))
        SpecRow("PLR", fmt(r?.plrDb, 1, " dB"))
        SpecRow("最大瞬時響度", r?.maxMomentaryLufs?.let {
            "%.1f LUFS（位於 %s）".format(it, timeAt(r.maxMomentaryAtMs)) } ?: "未知")
        SpecRow("最大短期響度", r?.maxShortTermLufs?.let {
            "%.1f LUFS（位於 %s）".format(it, timeAt(r.maxShortTermAtMs)) } ?: "未知")
        SpecRow("建議曲目增益", r?.suggestedGainDb?.let {
            "%+.2f dB（目標 -14 LUFS）".format(it) } ?: "未知")
        SpecRow("標籤增益", "無標籤")
        SpecRow("峰值餘裕", r?.let { "%.2f dB".format(it.peakHeadroomDb) } ?: "未知")
        SpecRow("增益後峰值", if (r?.suggestedGainDb != null)
            "%.2f dBTP".format(r.truePeakDbtp + r.suggestedGainDb!!) else "未知")
        SpecRow("削波", r?.let {
            if (it.clippingSamples == 0L) "無" else "%,d 個取樣".format(it.clippingSamples)
        } ?: "未知")
        // Bottom clearance so the last rows scroll fully clear of the
        // mini-player / bottom navigation overlay.
        Spacer(Modifier.height(160.dp))
    }
}

@Composable
private fun AddToPlaylistDialog(
    track: Track,
    playlists: List<LocalPlaylist>,
    onDismiss: () -> Unit,
    onPick: (LocalPlaylist) -> Unit,
    onCreate: (String) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("加入歌單") },
        text = {
            Column {
                Text(
                    "把「${displayTitle(track)}」加入：",
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(10.dp))
                if (playlists.isEmpty()) {
                    Text("還沒有歌單，先在下方建立一個。", color = MeinColors.TextTertiary)
                } else {
                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(MeinDesign.CornerSmall))
                                    .clickable { onPick(playlist) }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.QueueMusic, contentDescription = null, tint = MeinColors.AccentSoft)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    MarqueeText(playlist.name, color = MeinColors.TextPrimary)
                                    Text("${playlist.trackIds.size} 首", color = MeinColors.TextTertiary, style = MaterialTheme.typography.bodySmall)
                                }
                                if (track.id in playlist.trackIds) {
                                    Icon(Icons.Filled.Check, contentDescription = "已在歌單中", tint = MeinColors.Amber)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("新歌單名稱") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = { if (newName.isNotBlank()) onCreate(newName.trim()) },
                        enabled = newName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = MeinColors.Accent, contentColor = Color(0xFF0B1026)),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("建立並加入")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun NameInputDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("歌單名稱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun SleepTimerDialog(
    player: PlayerController,
    onDismiss: () -> Unit,
) {
    val sleep by player.sleepTimer.collectAsState()
    val label = sleepTimerLabel(sleep)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bedtime, contentDescription = null, tint = MeinColors.Amber)
                Spacer(Modifier.width(10.dp))
                Text("睡眠定時")
            }
        },
        text = {
            Column {
                Text(
                    label?.let { "目前設定：$it" } ?: "時間到後會自動暫停播放，只在本機計時。",
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                listOf(15, 30, 45, 60).forEach { minutes ->
                    SleepOption("$minutes 分鐘後停止", sleep.mode == SleepTimerMode.MINUTES) {
                        player.setSleepTimerMinutes(minutes)
                        onDismiss()
                    }
                }
                SleepOption("播完本曲後停止", sleep.mode == SleepTimerMode.END_OF_TRACK) {
                    player.setSleepTimerEndOfTrack()
                    onDismiss()
                }
                if (sleep.mode != SleepTimerMode.OFF) {
                    SleepOption("取消睡眠定時", false) {
                        player.cancelSleepTimer()
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        },
    )
}

@Composable
private fun SleepOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(MeinDesign.CornerSmall))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MeinColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = "目前設定", tint = MeinColors.Amber)
        }
    }
}

/**
 * The one cover instance shared by the album header and the player:
 * sits exactly over the album cover, then grows to fullscreen with
 * [fraction]. Same bitmap and same dynamic-cover video throughout,
 * so expanding/collapsing never restarts, jumps, or flashes black.
 */
@Composable
private fun AlbumCoverHost(
    repository: LibraryRepository,
    artwork: ArtworkCache,
    track: Track?,
    from: Rect,
    fullWidth: Float,
    fullHeight: Float,
    fraction: Float,
) {
    if (track == null) return
    // Scrolled fully away and not expanding: nothing to draw.
    if (fraction <= 0f && (from.bottom < 0f || from.top > fullHeight)) return
    val density = LocalDensity.current
    val bitmap = artwork.bitmap(track, 1200)
    val coverColor = rememberCoverColor(bitmap)
    var dynamicUri by remember(track.id) { mutableStateOf<Uri?>(null) }
    LaunchedEffect(track.id) {
        dynamicUri = runCatching { repository.dynamicCoverFor(track, preferTall = true) }
            .getOrNull()
    }
    fun lerp(a: Float, b: Float) = a + (b - a) * fraction
    val left = lerp(from.left, 0f)
    val top = lerp(from.top, 0f)
    val width = lerp(from.width, fullWidth)
    val height = lerp(from.height, fullHeight)
    val corner = with(density) { (MeinDesign.CornerLarge * (1f - fraction)) }
    Box(
        Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(
                width = with(density) { width.toDp() },
                height = with(density) { height.toDp() },
            )
            .clip(RoundedCornerShape(corner))
            .background(MeinColors.Background)
    ) {
        FullscreenCover(
            bitmap = bitmap,
            seed = track.album + track.artist,
            coverColor = coverColor,
            dynamicUri = dynamicUri,
            dynamic = dynamicUri != null,
            onDynamicError = {},
        )
    }
}
