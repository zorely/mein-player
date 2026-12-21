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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.meinmusicplayer.model.SleepTimerMode
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.Format
import kotlinx.coroutines.Dispatchers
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

private enum class Overlay { PLAYER, LYRICS, QUEUE }

private data class MenuRequest(val track: Track, val queue: List<Track>, val index: Int)

@Composable
fun MeinPlayerRoot(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val artwork = remember { ArtworkCache(repository) }
    val specs = remember { SpecCache(repository) }
    val snackbar = remember { SnackbarHostState() }

    val tracks by repository.tracks.collectAsState()
    val scan by repository.scanProgress.collectAsState()
    val playerState by player.state.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val playlists by repository.playlists.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val safLabel by settings.safFolderLabel.collectAsState()

    var loaded by remember { mutableStateOf(false) }
    var splashSkipped by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(MainTab.SONGS) }
    val detailStack = remember { mutableStateListOf<Detail>() }
    val overlayStack = remember { mutableStateListOf<Overlay>() }

    var menuRequest by remember { mutableStateOf<MenuRequest?>(null) }
    var specTrack by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var showSleep by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var deletePlaylistTarget by remember { mutableStateOf<LocalPlaylist?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        runCatching { repository.loadCached() }
        loaded = true
    }
    LaunchedEffect(playerState.errorMessage) {
        val message = playerState.errorMessage ?: return@LaunchedEffect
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
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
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
            openAlbum = { detailStack.add(Detail.Album(it)) },
            openArtist = { detailStack.add(Detail.Artist(it)) },
            openFolder = { key, highlight -> detailStack.add(Detail.Folder(key, highlight)) },
            openPlaylist = { detailStack.add(Detail.Playlist(it)) },
            trackMenu = { track, queue, index -> menuRequest = MenuRequest(track, queue, index) },
            showSpec = { specTrack = it },
            addToPlaylist = { addToPlaylistTrack = it },
            showSleepTimer = { showSleep = true },
            scanMedia = {
                val granted = ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) {
                    scope.launch { runCatching { repository.scanMediaStore() } }
                } else {
                    permissionLauncher.launch(audioPermission)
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
        if (overlayStack.isNotEmpty()) overlayStack.removeAt(overlayStack.lastIndex)
        else if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
    }

    val showWelcome = (loaded || splashSkipped) && tracks.isEmpty() && detailStack.isEmpty() && overlayStack.isEmpty()

    Box(Modifier.fillMaxSize().background(MeinColors.Background)) {
        Scaffold(
            containerColor = MeinColors.Background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!showWelcome && overlayStack.isEmpty()) {
                    Column(Modifier.background(MeinColors.Background)) {
                        playerState.current?.let { current ->
                            MiniPlayer(
                                track = current,
                                isPlaying = playerState.isPlaying,
                                positionMs = playerState.positionMs,
                                durationMs = playerState.durationMs,
                                isFavorite = current.id in favorites,
                                artwork = artwork,
                                onOpen = actions.openPlayer,
                                onToggle = { player.togglePlayPause() },
                                onNext = { player.next() },
                                onFavorite = { repository.toggleFavorite(current.id) },
                            )
                        }
                        if (detailStack.isEmpty()) {
                            NavigationBar(containerColor = MeinColors.Surface) {
                                MainTab.entries.forEach { item ->
                                    NavigationBarItem(
                                        selected = tab == item,
                                        onClick = { tab = item },
                                        icon = { Icon(item.icon, contentDescription = item.label) },
                                        label = { Text(item.label, fontSize = 11.sp) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MeinColors.AccentSoft,
                                            selectedTextColor = MeinColors.AccentSoft,
                                            unselectedIconColor = MeinColors.TextTertiary,
                                            unselectedTextColor = MeinColors.TextTertiary,
                                            indicatorColor = MeinColors.SurfaceVariant,
                                        ),
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.navigationBarsPadding().height(4.dp))
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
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
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(10.dp))
                            BadgeChip("純本地", MeinColors.Amber)
                        }
                        if (scan.running) ScanBanner(scan.scanned, scan.found, scan.currentName)
                        Box(Modifier.weight(1f)) {
                            when (tab) {
                                MainTab.SONGS -> SongsScreen(repository, player, artwork, specs, actions)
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

        when (overlayStack.lastOrNull()) {
            Overlay.PLAYER -> PlayerScreen(
                repository, player, settings, artwork, specs, actions,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
            )
            Overlay.LYRICS -> LyricsScreen(
                repository, player, settings, artwork,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
            )
            Overlay.QUEUE -> QueueScreen(
                repository, player, artwork, specs, actions,
                onClose = { overlayStack.removeAt(overlayStack.lastIndex) },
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
            onLocate = {
                menuRequest = null
                overlayStack.clear()
                detailStack.clear()
                tab = MainTab.FOLDERS
                detailStack.add(Detail.Folder(folderKeyOf(request.track), request.track.id))
            },
        )
    }
    specTrack?.let { track ->
        SpecDialog(track, specs, playCounts[track.id] ?: 0) { specTrack = null }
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
) {
    when (detail) {
        is Detail.Album -> {
            val album = remember(tracks, detail.key) {
                groupAlbums(tracks).firstOrNull { it.key == detail.key }
            }
            if (album == null) MissingDetail("找不到這張專輯", onBack)
            else AlbumDetailScreen(album, repository, player, artwork, specs, actions, onBack)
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

private val RainbowColors = listOf(
    Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFFF9F871),
    Color(0xFF6EE7A0), Color(0xFF4FC3F7), Color(0xFFB388FF),
)

/**
 * Family-style splash, drawn from scratch: deep purple gradient, faint
 * stars, gold-rimmed rounded icon with a rainbow note. Shown only while
 * the cached library really loads; no fake delay.
 */
@Composable
private fun SplashScreen(onSkip: () -> Unit) {
    var showSkip by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1200)
        showSkip = true
    }
    val transition = rememberInfiniteTransition(label = "splash-progress")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "splash-progress-value",
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(Color(0xFF1B0F3B), Color(0xFF2A1458), Color(0xFF12082B))
            )
        )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val rnd = kotlin.random.Random(20261221)
            repeat(90) {
                val x = rnd.nextFloat() * size.width
                val y = rnd.nextFloat() * size.height
                val r = 1f + rnd.nextFloat() * 2.2f
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f + rnd.nextFloat() * 0.35f),
                    radius = r,
                    center = Offset(x, y),
                )
            }
        }
        if (showSkip) {
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding()
                    .padding(20.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.14f))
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
            Spacer(Modifier.weight(1f))
            // Mein Player icon: rainbow M-wave ribbon (me in music).
            Image(
                painter = painterResource(com.meinmusicplayer.R.drawable.mein_player_icon),
                contentDescription = "Mein Player",
                modifier = Modifier.size(168.dp).clip(RoundedCornerShape(38.dp)),
            )
            Spacer(Modifier.height(34.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "M",
                    style = TextStyle(
                        brush = Brush.linearGradient(RainbowColors),
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                    ),
                )
                Text(
                    "ein Player",
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "進入我的音樂世界",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 16.sp,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.weight(1f))
            // Rainbow progress: indeterminate while the real load runs.
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    Modifier.fillMaxWidth(0.42f).height(5.dp)
                        .offset(x = maxWidth * 0.58f * progress)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(RainbowColors))
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "v1.0.0",
                color = Color.White.copy(alpha = 0.55f),
                style = MaterialTheme.typography.bodySmall,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

private val FeatureIcons = listOf(
    Icons.Filled.WifiOff,
    Icons.Filled.GraphicEq,
    Icons.Filled.SmartDisplay,
    Icons.Filled.Lyrics,
    Icons.Filled.Splitscreen,
    Icons.Filled.Translate,
    Icons.Filled.Search,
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
            Modifier.size(76.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(MeinColors.Accent, Color(0xFF7A4FA3)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("Mein Player", color = MeinColors.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("你的音樂，只在你的裝置上。", color = MeinColors.AccentSoft, fontSize = 17.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "純本地音樂播放器：不連網、不需帳號、不自動掃描。先掃描一次本機音樂，或選擇一個資料夾，就能開始聽。",
            color = MeinColors.TextSecondary,
        )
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
        Spacer(Modifier.height(20.dp))
        Text(
            "掃描只會讀取音樂標籤與檔案資訊建立曲庫，不會上傳任何資料。",
            color = MeinColors.TextTertiary,
            style = MaterialTheme.typography.bodySmall,
        )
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

@Composable
private fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isFavorite: Boolean,
    artwork: ArtworkCache,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onFavorite: () -> Unit,
) {
    val bitmap = artwork.bitmap(track, 256)
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(MeinDesign.CornerLarge))
            .background(MeinColors.SurfaceVariant)
            .clickable { onOpen() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkView(bitmap, track.album + track.artist, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(displayArtist(track), color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onFavorite, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏",
                    tint = if (isFavorite) Color(0xFFFF7A9C) else MeinColors.TextTertiary,
                    modifier = Modifier.size(21.dp),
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
                modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackMenuSheet(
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
) {
    val track = request.track
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MeinColors.Surface) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkView(artwork.bitmap(track, 256), track.album + track.artist, Modifier.size(52.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(displayTitle(track), color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${displayArtist(track)} · ${displayAlbum(track)}",
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }
            .padding(horizontal = MeinDesign.ScreenPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MeinColors.AccentSoft)
        Spacer(Modifier.width(16.dp))
        Text(label, color = MeinColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SpecDialog(
    track: Track,
    specs: SpecCache,
    playCount: Int,
    onDismiss: () -> Unit,
) {
    var loading by remember(track.id) { mutableStateOf(true) }
    var spec by remember(track.id) { mutableStateOf(track.spec) }
    LaunchedEffect(track.id) {
        spec = specs.ensure(track)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("歌曲規格詳情") },
        text = {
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
                SpecRow("編碼", s?.codec ?: "未知")
                SpecRow("容器", s?.container?.takeIf { it.isNotBlank() } ?: track.extension.uppercase().ifBlank { "未知" })
                SpecRow("位深", s?.bitDepth?.let { "$it 位元" } ?: "未知")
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
                SpecRow("位元率", s?.bitrateKbps?.let { "$it kbps" } ?: "未知")
                SpecRow("無損", if (s == null) "未知" else if (s.isLossless) "是" else "否")
                SpecRow("Hi-Res", if (s == null) "未知" else if (s.isHiRes) "是" else "否")
                SpecRow("Dolby Atmos", if (s == null) "未知" else if (s.isAtmos) "是" else "否")
                SpecRow("保真壓縮", if (s == null) "未知" else if (s.isAppleLossless) "是" else "否")
                SpecRow("時長", Format.duration(track.durationMs))
                SpecRow("檔案大小", if (track.sizeBytes > 0) Format.fileSize(track.sizeBytes) else "未知")
                SpecRow("播放次數", "$playCount 次")
                SpecRow("專輯", displayAlbum(track))
                SpecRow("年份", track.year?.toString() ?: "未知")
                SpecRow(
                    "路徑",
                    listOfNotNull(
                        track.relativePath?.takeIf { it.isNotBlank() }
                            ?: track.folder.takeIf { it.isNotBlank() },
                        track.fileName.takeIf { it.isNotBlank() },
                    ).joinToString("/").ifBlank { "未知" },
                )
                if (!loading && s == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "無法從這個檔案解析出規格，因此顯示「未知」，不會用猜測填補。",
                        color = MeinColors.TextTertiary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        },
    )
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = MeinColors.TextTertiary, modifier = Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
        Text(value, color = MeinColors.TextPrimary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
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
                                    Text(playlist.name, color = MeinColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
