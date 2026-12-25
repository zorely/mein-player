package com.meinmusicplayer.ui

import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meinmusicplayer.model.AlbumGroup
import com.meinmusicplayer.model.ArtistGroup
import com.meinmusicplayer.model.FolderGroup
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.LocalPlaylist
import com.meinmusicplayer.model.PlayerController
import com.meinmusicplayer.model.SettingsStore
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.Format
import com.meinmusicplayer.util.TextConvert
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------ shared bits

@Composable
fun DetailTopBar(title: String, subtitle: String? = null, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = MeinColors.TextPrimary)
        }
        Column(Modifier.weight(1f)) {
            MarqueeText(title, color = MeinColors.TextPrimary, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                MarqueeText(subtitle, color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun PlayAllRow(
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onPlayAll,
            colors = ButtonDefaults.buttonColors(
                containerColor = MeinColors.Accent,
                contentColor = Color(0xFF0B1026),
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.weight(1f).height(48.dp),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("全部播放", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onShuffle,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.weight(1f).height(48.dp),
        ) {
            Icon(Icons.Filled.Shuffle, contentDescription = null, tint = MeinColors.AccentSoft)
            Spacer(Modifier.width(6.dp))
            Text("隨機播放", color = MeinColors.AccentSoft)
        }
    }
}

private fun playShuffled(player: PlayerController, tracks: List<Track>) {
    if (tracks.isEmpty()) return
    player.setShuffle(true)
    player.playQueue(tracks, tracks.indices.random())
}

// ------------------------------------------------------------ songs

enum class SongFilter { ALL, FAVORITES, RECENT }
enum class SongSort(val label: String) {
    NAME("曲目名稱"),
    FILE_NAME("檔名"),
    ALBUM_ARTIST("專輯藝術家"),
    ARTIST("藝術家"),
    YEAR("年代"),
    SIZE("大小"),
    DURATION("時長"),
    ADDED("添加日期"),
    MODIFIED("修改時間"),
    PLAY_COUNT("播放次數"),
}

/**
 * Pure song sorting (unit-tested). Ascending base order per key (unknown
 * year/size/duration last); the remembered descending toggle reverses it.
 * Added/modified/play-count default to newest/most-played first, so the
 * descending toggle flips them back. [keepInputOrder] preserves recent-
 * playback order for the default name sort.
 */
fun sortTracks(
    tracks: List<Track>,
    sort: SongSort,
    descending: Boolean,
    playCounts: Map<String, Int> = emptyMap(),
    keepInputOrder: Boolean = false,
): List<Track> {
    // Ascending base order per key (null years last); the remembered
    // descending toggle reverses it. Added-date / play-count default
    // to newest / most-played first, so descending flips them back.
    val ascending = when {
        keepInputOrder && sort == SongSort.NAME -> tracks
        sort == SongSort.NAME ->
            tracks.sortedBy { displayTitle(it).lowercase() }
        sort == SongSort.ALBUM_ARTIST -> tracks.sortedWith(
            compareBy<Track> {
                (it.albumArtist?.takeIf { a -> a.isNotBlank() } ?: it.artist).lowercase()
            }.thenBy { displayAlbum(it).lowercase() }
                .thenBy { it.discNumber }.thenBy { it.trackNumber }
        )
        sort == SongSort.ARTIST -> tracks.sortedWith(
            compareBy<Track> { it.artist.lowercase() }
                .thenBy { displayTitle(it).lowercase() }
        )
        sort == SongSort.YEAR -> tracks.sortedWith(
            compareBy<Track> { it.year == null }
                .thenBy { it.year ?: Int.MAX_VALUE }
                .thenBy { displayTitle(it).lowercase() }
        )
        sort == SongSort.FILE_NAME -> tracks.sortedWith(
            compareBy<Track> { it.fileName.isBlank() }
                .thenBy { it.fileName.lowercase() }
                .thenBy { displayTitle(it).lowercase() }
        )
        sort == SongSort.SIZE -> tracks.sortedWith(
            compareBy<Track> { it.sizeBytes <= 0L }
                .thenBy { it.sizeBytes }
                .thenBy { displayTitle(it).lowercase() }
        )
        sort == SongSort.DURATION -> tracks.sortedWith(
            compareBy<Track> { it.durationMs <= 0L }
                .thenBy { it.durationMs }
                .thenBy { displayTitle(it).lowercase() }
        )
        sort == SongSort.ADDED ->
            tracks.sortedByDescending { it.addedAtEpochMs }
        sort == SongSort.MODIFIED ->
            tracks.sortedByDescending { it.modifiedAtEpochMs }
        else -> tracks.sortedByDescending { playCounts[it.id] ?: 0 }
    }
    return if (descending) ascending.reversed() else ascending
}

@Composable
fun SongsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    initialSortMenuOpen: Boolean = false,
) {
    val tracks by repository.tracks.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val recentIds by repository.recentIds.collectAsState()
    val (currentId, isPlaying) = rememberCurrentPlayback(player)

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SongFilter.ALL) }
    // Sort choice is persisted; no need to re-pick it every launch.
    val sortName by settings.songSortName.collectAsState()
    val sort = SongSort.entries.firstOrNull { it.name == sortName } ?: SongSort.NAME
    val sortDescending by settings.songSortDescending.collectAsState()
    var sortMenu by remember { mutableStateOf(initialSortMenuOpen) }
    var highlightId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val byId = remember(tracks) { tracks.associateBy { it.id } }
    // Filtering/sorting 939 tracks must not rerun on unrelated recompositions.
    val visible = remember(tracks, favorites, recentIds, query, filter, sort, sortDescending, playCounts) {
        val base = when (filter) {
            SongFilter.ALL -> tracks
            SongFilter.FAVORITES -> tracks.filter { it.id in favorites }
            SongFilter.RECENT -> recentIds.mapNotNull { byId[it] }
        }
        val searched = if (query.isBlank()) base else {
            val q = query.trim().lowercase()
            base.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    (it.artistEn?.lowercase()?.contains(q) == true) ||
                    it.album.lowercase().contains(q) ||
                    displayTitle(it).lowercase().contains(q)
            }
        }
        sortTracks(searched, sort, sortDescending, playCounts, filter == SongFilter.RECENT)
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MeinColors.SurfaceVariant)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = MeinColors.TextTertiary)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("搜尋歌曲、歌手或專輯", color = MeinColors.TextTertiary)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = MeinColors.TextPrimary),
                    cursorBrush = SolidColor(MeinColors.AccentSoft),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = MeinDesign.ScreenPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter == SongFilter.ALL,
                onClick = { filter = SongFilter.ALL },
                label = { Text("全部 ${tracks.size}") },
                leadingIcon = { Icon(Icons.Filled.LibraryMusic, null, Modifier.size(16.dp)) },
            )
            FilterChip(
                selected = filter == SongFilter.FAVORITES,
                onClick = { filter = SongFilter.FAVORITES },
                label = { Text("收藏 ${favorites.size}") },
                leadingIcon = { Icon(Icons.Filled.Favorite, null, Modifier.size(16.dp)) },
            )
            FilterChip(
                selected = filter == SongFilter.RECENT,
                onClick = { filter = SongFilter.RECENT },
                label = { Text("最近播放") },
                leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(16.dp)) },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { sortMenu = !sortMenu }) {
                Icon(
                    Icons.Filled.Sort, contentDescription = "排序方式",
                    tint = if (sortMenu) MeinColors.AccentSoft else MeinColors.TextSecondary,
                )
            }
            val current = currentId?.let { byId[it] }
            if (current != null && visible.any { it.id == current.id }) {
                IconButton(onClick = {
                    val index = visible.indexOfFirst { it.id == current.id }
                    highlightId = current.id
                    scope.launch {
                        runCatching { listState.animateScrollToItem(index) }
                        delay(1600)
                        if (highlightId == current.id) highlightId = null
                    }
                }) {
                    Icon(Icons.Filled.GpsFixed, contentDescription = "定位到目前歌曲", tint = MeinColors.AccentSoft)
                }
            }
        }
        if (visible.isEmpty()) {
            EmptyState(
                icon = when (filter) {
                    SongFilter.FAVORITES -> Icons.Filled.Favorite
                    SongFilter.RECENT -> Icons.Filled.History
                    SongFilter.ALL -> Icons.Filled.MusicNote
                },
                title = when {
                    query.isNotBlank() -> "找不到符合的歌曲"
                    filter == SongFilter.FAVORITES -> "還沒有收藏"
                    filter == SongFilter.RECENT -> "還沒有播放紀錄"
                    else -> "曲庫是空的"
                },
                detail = when {
                    query.isNotBlank() -> "換個關鍵字試試；搜尋只在本機曲庫內進行。"
                    filter == SongFilter.FAVORITES -> "點按歌曲旁的愛心，或長按歌曲選「收藏」，喜歡的歌就會出現在這裡。"
                    filter == SongFilter.RECENT -> "播放過的歌曲會依最近播放順序出現在這裡。"
                    else -> "到設定頁掃描本地音樂，或選擇一個資料夾。"
                },
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                itemsIndexed(visible, key = { _, track -> track.id }, contentType = { _, _ -> "song" }) { index, track ->
                    SongRow(
                        track = track,
                        artwork = artwork,
                        specs = specs,
                        isCurrent = track.id == currentId,
                        isPlaying = isPlaying,
                        isFavorite = track.id in favorites,
                        playCount = playCounts[track.id] ?: 0,
                        highlighted = track.id == highlightId,
                        onClick = { player.playQueue(visible, index) },
                        onLongClick = { actions.trackMenu(track, visible, index) },
                        onFavoriteClick = { repository.toggleFavorite(track.id) },
                    )
                }
            }
        }
    }
    if (sortMenu) {
        // Custom opaque sort menu (remembered choice marked with a check).
        Box(
            Modifier.fillMaxSize().zIndex(10f)
                .clickable { sortMenu = false }
        )
        Column(
            Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                .padding(top = 112.dp, end = MeinDesign.ScreenPadding)
                .zIndex(11f)
                .width(232.dp)
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1E1830))
                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                .padding(vertical = 8.dp),
        ) {
            Text(
                "排序方式（會記住）",
                color = MeinColors.TextTertiary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
            SongSort.entries.forEach { option ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            settings.setSongSortName(option.name)
                            sortMenu = false
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "依${option.label}排序",
                        color = if (sort == option) MeinColors.AccentSoft
                        else MeinColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (sort == option) {
                        Icon(
                            Icons.Filled.Check, contentDescription = "目前排序",
                            tint = MeinColors.AccentSoft, modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
                    .height(1.dp).background(Color.White.copy(alpha = 0.14f))
            )
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        settings.setSongSortDescending(!sortDescending)
                    }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "降序排序",
                    color = if (sortDescending) MeinColors.AccentSoft
                    else MeinColors.TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                if (sortDescending) {
                    Icon(
                        Icons.Filled.Check, contentDescription = "降序開啟",
                        tint = MeinColors.AccentSoft, modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    }
}

// ------------------------------------------------------------ albums

@Composable
fun AlbumsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
) {
    val tracks by repository.tracks.collectAsState()
    val albums = remember(tracks) { groupAlbums(tracks) }
    if (albums.isEmpty()) {
        EmptyState(Icons.Filled.Album, "還沒有專輯", "掃描本地音樂後，專輯會依標籤自動整理在這裡。")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(MeinDesign.ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.key }, contentType = { "album" }) { album ->
            AlbumCard(album, artwork, specs) { actions.openAlbum(album.key) }
        }
    }
}

@Composable
private fun AlbumCard(
    album: AlbumGroup,
    artwork: ArtworkCache,
    specs: SpecCache,
    onClick: () -> Unit,
) {
    val bitmap = artwork.bitmap(album.tracks.firstOrNull(), 512)
    // Peek at the first track's spec so quality summary is honest but cheap.
    val firstSpec = specs.spec(album.tracks.firstOrNull())
    Column(Modifier.clickable { onClick() }) {
        ArtworkView(
            bitmap,
            album.title + album.artist,
            Modifier.fillMaxWidth().aspectRatio(1f),
            corner = MeinDesign.CornerMedium,
        )
        Spacer(Modifier.height(8.dp))
        MarqueeText(
            TextConvert.toTraditional(album.title),
            color = MeinColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        MarqueeText(
            ArtistName.format(album.artist, album.artistEn),
            color = MeinColors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("${album.tracks.size} 首", color = MeinColors.TextTertiary, fontSize = 11.sp)
            if (album.hasHiRes || firstSpec?.isHiRes == true) BadgeChip("Hi-Res", MeinColors.Amber)
            if (album.tracks.any { it.spec?.isHiFi == true && it.spec?.isHiRes != true }) BadgeChip("HiFi", Color(0xFF7FE3C0))
            if (album.hasAtmos || firstSpec?.isAtmos == true) BadgeChip("Dolby Atmos", MeinColors.AccentSoft)
            if (album.has360RA || firstSpec?.is360RA == true) BadgeChip("360RA", Color(0xFF3EE6D8))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumDetailScreen(
    album: AlbumGroup,
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onBack: () -> Unit,
    // Root hosts the expanding cover over this header box; it needs
    // the cover's root bounds to grow the same instance fullscreen.
    onCoverBounds: (Rect, Track?) -> Unit = { _, _ -> },
) {
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val (currentId, isPlaying) = rememberCurrentPlayback(player)
    // Entering an album completes the real spec for every visible track.
    LaunchedEffect(album.key) {
        album.tracks.forEach { track -> launch { specs.ensure(track) } }
    }
    val bitmap = artwork.bitmap(album.tracks.firstOrNull(), 1200)
    val coverColor = rememberCoverColor(bitmap)
    val albumSpecs = album.tracks.map { specs.spec(it) }
    val qualityLabels = album.tracks.mapNotNull { track ->
        specs.spec(track)?.let { s ->
            // Real Kbps, never cached theoretical PCM value.
            if (track.sizeBytes > 0 && track.durationMs > 0) s.copy(
                bitrateKbps = (track.sizeBytes * 8.0 / (track.durationMs / 1000.0) / 1000.0)
                    .toInt().takeIf { it > 0 } ?: s.bitrateKbps
            ) else s
        }?.label()
    }.distinct()
    val discs = album.tracks.groupBy { it.discNumber }.toSortedMap()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(coverColor.copy(alpha = 0.45f), MeinColors.Background)
                        )
                    )
                    .padding(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp)
            ) {
                DetailTopBar("專輯", null, onBack)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ArtworkView(
                        bitmap,
                        album.title + album.artist,
                        Modifier.size(240.dp)
                            .onGloballyPositioned {
                                onCoverBounds(it.boundsInRoot(), album.tracks.firstOrNull())
                            }
                            .clickable {
                                // Tap cover: play this album (or keep
                                // the current track) and expand into
                                // the player, cover growing in place.
                                if (album.tracks.none { it.id == currentId }) {
                                    player.playQueue(album.tracks, 0)
                                }
                                actions.openPlayer()
                            },
                        corner = MeinDesign.CornerLarge,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    TextConvert.toTraditional(album.title),
                    color = MeinColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    ArtistName.format(album.artist, album.artistEn),
                    color = MeinColors.AccentSoft,
                    fontSize = 16.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    listOfNotNull(
                        album.year?.toString(),
                        "${album.tracks.size} 首",
                        totalDurationText(album.durationMs),
                    ).joinToString(" · "),
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                // Every quality actually present, nothing invented.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (albumSpecs.any { it?.isHiRes == true }) BadgeChip("Hi-Res", MeinColors.Amber)
                    if (albumSpecs.any { it?.isHiFi == true && it.isHiRes != true }) BadgeChip("HiFi", Color(0xFF7FE3C0))
                    if (albumSpecs.any { it?.isAtmos == true }) BadgeChip("Dolby Atmos", MeinColors.AccentSoft)
                    if (albumSpecs.any { it?.is360RA == true }) BadgeChip("360RA", Color(0xFF3EE6D8))
                    qualityLabels.forEach { label -> BadgeChip(label, MeinColors.TextSecondary) }
                }
                Spacer(Modifier.height(16.dp))
                PlayAllRow(
                    onPlayAll = { player.playQueue(album.tracks, 0) },
                    onShuffle = { playShuffled(player, album.tracks) },
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        discs.forEach { (disc, discTracks) ->
            if (discs.size > 1) {
                item(key = "disc-$disc") {
                    Text(
                        "碟 $disc",
                        color = MeinColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = MeinDesign.ScreenPadding, vertical = 10.dp),
                    )
                }
            }
            items(discTracks, key = { it.id }, contentType = { "song" }) { track ->
                val index = album.tracks.indexOf(track)
                Box(Modifier.padding(horizontal = 10.dp)) {
                    SongRow(
                        track = track,
                        artwork = artwork,
                        specs = specs,
                        isCurrent = track.id == currentId,
                        isPlaying = isPlaying,
                        isFavorite = track.id in favorites,
                        playCount = playCounts[track.id] ?: 0,
                        leadingNumber = if (track.trackNumber > 0) track.trackNumber else index + 1,
                        subtitleOverride = displayArtist(track),
                        showQuality = false,
                        onClick = { player.playQueue(album.tracks, index) },
                        onLongClick = { actions.trackMenu(track, album.tracks, index) },
                        onFavoriteClick = { repository.toggleFavorite(track.id) },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

// ------------------------------------------------------------ artists

@Composable
fun ArtistsScreen(
    repository: LibraryRepository,
    artwork: ArtworkCache,
    actions: MeinActions,
) {
    val tracks by repository.tracks.collectAsState()
    val artists = remember(tracks) { groupArtists(tracks) }
    if (artists.isEmpty()) {
        EmptyState(Icons.Filled.Person, "還沒有歌手", "掃描本地音樂後，歌手會依標籤整理在這裡。")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        items(artists, key = { it.key }, contentType = { "artist" }) { artist ->
            val bitmap = artwork.bitmap(artist.tracks.firstOrNull(), 256)
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { actions.openArtist(artist.key) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkView(bitmap, artist.name, Modifier.size(MeinDesign.ThumbSize), corner = 999.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(
                        ArtistName.format(artist.name, artist.nameEn),
                        color = MeinColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "${artist.albumCount} 張專輯 · ${artist.tracks.size} 首",
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MeinColors.TextTertiary)
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artist: ArtistGroup,
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onBack: () -> Unit,
) {
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val (currentId, isPlaying) = rememberCurrentPlayback(player)
    val albums = remember(artist.key, artist.tracks) { groupAlbums(artist.tracks) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = MeinDesign.ScreenPadding)) {
                DetailTopBar(ArtistName.format(artist.name, artist.nameEn), "${artist.albumCount} 張專輯 · ${artist.tracks.size} 首", onBack)
                Spacer(Modifier.height(8.dp))
                PlayAllRow(
                    onPlayAll = { player.playQueue(artist.tracks, 0) },
                    onShuffle = { playShuffled(player, artist.tracks) },
                )
                SectionHeader("專輯")
            }
        }
        items(albums, key = { it.key }, contentType = { "album" }) { album ->
            val bitmap = artwork.bitmap(album.tracks.firstOrNull(), 256)
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { actions.openAlbum(album.key) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkView(bitmap, album.title, Modifier.size(MeinDesign.ThumbSize))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(TextConvert.toTraditional(album.title), color = MeinColors.TextPrimary)
                    Text(
                        listOfNotNull(album.year?.toString(), "${album.tracks.size} 首").joinToString(" · "),
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MeinColors.TextTertiary)
            }
        }
        item {
            Box(Modifier.padding(horizontal = MeinDesign.ScreenPadding)) {
                SectionHeader("全部歌曲")
            }
        }
        itemsIndexed(artist.tracks, key = { _, track -> track.id }, contentType = { _, _ -> "song" }) { index, track ->
            Box(Modifier.padding(horizontal = 10.dp)) {
                SongRow(
                    track = track,
                    artwork = artwork,
                    specs = specs,
                    isCurrent = track.id == currentId,
                    isPlaying = isPlaying,
                    isFavorite = track.id in favorites,
                    playCount = playCounts[track.id] ?: 0,
                    subtitleOverride = displayAlbum(track),
                    onClick = { player.playQueue(artist.tracks, index) },
                    onLongClick = { actions.trackMenu(track, artist.tracks, index) },
                    onFavoriteClick = { repository.toggleFavorite(track.id) },
                )
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

// ------------------------------------------------------------ folders

@Composable
fun FoldersScreen(
    repository: LibraryRepository,
    actions: MeinActions,
) {
    val tracks by repository.tracks.collectAsState()
    val folders = remember(tracks) { groupFolders(tracks) }
    if (folders.isEmpty()) {
        EmptyState(Icons.Filled.Folder, "還沒有資料夾", "掃描本地音樂或選擇資料夾後，歌曲會依所在資料夾整理。")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        items(folders, key = { it.key }, contentType = { "folder" }) { folder ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { actions.openFolder(folder.key, null) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(MeinDesign.ThumbSize).clip(RoundedCornerShape(MeinDesign.CornerSmall))
                        .background(MeinColors.SurfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MeinColors.Amber)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(folder.name, color = MeinColors.TextPrimary)
                    Text(
                        "${folder.tracks.size} 首 · ${folder.key}",
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MeinColors.TextTertiary)
            }
        }
    }
}

@Composable
fun FolderDetailScreen(
    folder: FolderGroup,
    highlightId: String?,
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onBack: () -> Unit,
) {
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val (currentId, isPlaying) = rememberCurrentPlayback(player)
    val listState = rememberLazyListState()
    LaunchedEffect(highlightId, folder.key) {
        val index = folder.tracks.indexOfFirst { it.id == highlightId }
        if (index >= 0) runCatching { listState.scrollToItem(index + 1) }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = MeinDesign.ScreenPadding)) {
                DetailTopBar(folder.name, folder.key, onBack)
                Spacer(Modifier.height(8.dp))
                PlayAllRow(
                    onPlayAll = { player.playQueue(folder.tracks, 0) },
                    onShuffle = { playShuffled(player, folder.tracks) },
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        itemsIndexed(folder.tracks, key = { _, track -> track.id }, contentType = { _, _ -> "song" }) { index, track ->
            Box(Modifier.padding(horizontal = 10.dp)) {
                SongRow(
                    track = track,
                    artwork = artwork,
                    specs = specs,
                    isCurrent = track.id == currentId,
                    isPlaying = isPlaying,
                    isFavorite = track.id in favorites,
                    playCount = playCounts[track.id] ?: 0,
                    highlighted = track.id == highlightId,
                    subtitleOverride = track.fileName.ifBlank { displayArtist(track) },
                    onClick = { player.playQueue(folder.tracks, index) },
                    onLongClick = { actions.trackMenu(track, folder.tracks, index) },
                    onFavoriteClick = { repository.toggleFavorite(track.id) },
                )
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

// ------------------------------------------------------------ playlists

@Composable
fun PlaylistsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    actions: MeinActions,
) {
    val playlists by repository.playlists.collectAsState()
    val tracks by repository.tracks.collectAsState()
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = actions.createPlaylist,
                    colors = ButtonDefaults.buttonColors(containerColor = MeinColors.Accent, contentColor = Color(0xFF0B1026)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("建立歌單", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = actions.importM3u,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, tint = MeinColors.AccentSoft)
                    Spacer(Modifier.width(6.dp))
                    Text("匯入 .m3u", color = MeinColors.AccentSoft)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "歌單只存在這台裝置上；匯入的 .m3u 會依檔名與路徑對應到本機曲庫。",
                color = MeinColors.TextTertiary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (playlists.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.QueueMusic,
                    title = "還沒有歌單",
                    detail = "建立一個本地歌單，或匯入 .m3u 檔案；長按任何歌曲也能加入歌單。",
                )
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            val playlistTracks = playlist.trackIds.mapNotNull { byId[it] }
            var menuOpen by remember(playlist.id) { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(MeinDesign.CornerMedium))
                    .clickable { actions.openPlaylist(playlist.id) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkView(
                    artwork.bitmap(playlistTracks.firstOrNull(), 256),
                    playlist.name,
                    Modifier.size(MeinDesign.ThumbSize),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    MarqueeText(
                        TextConvert.toTraditional(playlist.name),
                        color = MeinColors.TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "${playlistTracks.size} 首",
                        color = MeinColors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(
                    onClick = { if (playlistTracks.isNotEmpty()) player.playQueue(playlistTracks, 0) },
                    enabled = playlistTracks.isNotEmpty(),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "播放歌單", tint = MeinColors.AccentSoft)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "歌單選單", tint = MeinColors.TextTertiary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("匯出 .m3u") },
                            leadingIcon = { Icon(Icons.Filled.Download, null) },
                            onClick = { menuOpen = false; actions.exportPlaylist(playlist.id, playlist.name) },
                        )
                        DropdownMenuItem(
                            text = { Text("刪除歌單") },
                            leadingIcon = { Icon(Icons.Filled.Delete, null) },
                            onClick = { menuOpen = false; actions.deletePlaylist(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: LocalPlaylist,
    repository: LibraryRepository,
    player: PlayerController,
    artwork: ArtworkCache,
    specs: SpecCache,
    actions: MeinActions,
    onBack: () -> Unit,
) {
    val tracks by repository.tracks.collectAsState()
    val favorites by repository.favorites.collectAsState()
    val playCounts by repository.playCounts.collectAsState()
    val (currentId, isPlaying) = rememberCurrentPlayback(player)
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    val playlistTracks = playlist.trackIds.mapNotNull { byId[it] }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = MeinDesign.ScreenPadding)) {
                DetailTopBar(
                    TextConvert.toTraditional(playlist.name),
                    "${playlistTracks.size} 首 · 本地歌單",
                    onBack,
                )
                Spacer(Modifier.height(8.dp))
                PlayAllRow(
                    onPlayAll = { if (playlistTracks.isNotEmpty()) player.playQueue(playlistTracks, 0) },
                    onShuffle = { playShuffled(player, playlistTracks) },
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { actions.exportPlaylist(playlist.id, playlist.name) },
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = MeinColors.AccentSoft)
                    Spacer(Modifier.width(6.dp))
                    Text("匯出 .m3u", color = MeinColors.AccentSoft)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (playlistTracks.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Filled.PlaylistPlay,
                    title = "歌單是空的",
                    detail = "長按任何歌曲，選「加入歌單」，就能把歌加進來。",
                )
            }
        }
        itemsIndexed(playlistTracks, key = { _, track -> track.id }, contentType = { _, _ -> "song" }) { index, track ->
            Box(Modifier.padding(horizontal = 10.dp)) {
                SongRow(
                    track = track,
                    artwork = artwork,
                    specs = specs,
                    isCurrent = track.id == currentId,
                    isPlaying = isPlaying,
                    isFavorite = track.id in favorites,
                    playCount = playCounts[track.id] ?: 0,
                    onClick = { player.playQueue(playlistTracks, index) },
                    onLongClick = { actions.trackMenu(track, playlistTracks, index) },
                    onFavoriteClick = { repository.toggleFavorite(track.id) },
                    trailing = {
                        IconButton(
                            onClick = { repository.removeFromPlaylist(playlist.id, track.id) },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                Icons.Filled.RemoveCircleOutline,
                                contentDescription = "從歌單移除",
                                tint = MeinColors.TextTertiary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

// ------------------------------------------------------------ settings

@Composable
fun SettingsScreen(
    repository: LibraryRepository,
    player: PlayerController,
    settings: SettingsStore,
    actions: MeinActions,
) {
    val tracks by repository.tracks.collectAsState()
    val fontScale by settings.lyricFontScale.collectAsState()
    val safLabel by settings.safFolderLabel.collectAsState()
    val sleep by player.sleepTimer.collectAsState()
    val albums = remember(tracks) { groupAlbums(tracks).size }
    val artists = remember(tracks) { groupArtists(tracks).size }
    var sliderValue by remember(fontScale) { mutableStateOf(fontScale) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = MeinDesign.ScreenPadding, vertical = 8.dp),
    ) {
        item {
            SectionHeader("曲庫")
            Text(
                "${tracks.size} 首歌曲 · $albums 張專輯 · $artists 位歌手",
                color = MeinColors.TextSecondary,
            )
            Spacer(Modifier.height(16.dp))
            // Prominent scan button (requests audio + video permission).
            Button(
                onClick = actions.scanMedia,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MeinColors.Accent, contentColor = Color(0xFF0B1026),
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("掃描音樂", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(12.dp))
            SettingsAction(
                icon = Icons.Filled.FolderOpen,
                title = "選擇資料夾",
                detail = "用系統檔案選擇器挑一個資料夾，只掃描該資料夾內的音樂。",
                onClick = actions.pickFolder,
            )
            if (safLabel != null) {
                SettingsAction(
                    icon = Icons.Filled.Folder,
                    title = "重新掃描資料夾「$safLabel」",
                    detail = "再次掃描上次選擇的資料夾，更新曲庫。",
                    onClick = actions.rescanFolder,
                )
            }
        }
        item {
            SectionHeader("顯示")
            HideStatusBarRow(settings)
        }
        item {
            SectionHeader("歌詞")
            Text("歌詞字體大小", color = MeinColors.TextPrimary)
            Text(
                "也可以在歌詞頁雙指縮放調整，設定會記住。",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { settings.setLyricFontScale(sliderValue) },
                valueRange = 0.7f..2.2f,
            )
            Text(
                "歌詞預覽 Lyric preview",
                color = MeinColors.TextPrimary,
                fontSize = (20f * sliderValue).sp,
            )
        }
        item {
            SectionHeader("播放")
            SettingsAction(
                icon = Icons.Filled.Bedtime,
                title = "睡眠定時",
                detail = sleepTimerLabel(sleep) ?: "15／30／45／60 分鐘，或播完本曲後停止。",
                onClick = actions.showSleepTimer,
            )
        }
        item {
            SectionHeader("診斷")
            CrashLogSection()
        }
        item {
            SectionHeader("360RA 解碼")
            MpeghDecoderSection(settings)
        }
        item {
            SectionHeader("輸出")
            DacOutputSection()
        }
        item {
            SectionHeader("音效")
            AudioFxSection()
        }
        item {
            SectionHeader("關於 Mein Player")
            Text(
                "Mein Player 1.0.9",
                color = MeinColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "com.meinmusicplayer · 1.0.9",
                color = MeinColors.TextTertiary,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(16.dp))
            MeinFeatures.forEach { feature ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(MeinColors.Amber)
                            .align(Alignment.CenterVertically)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(feature.title, color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(feature.detail, color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "支援格式",
                color = MeinColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "保證支援：FLAC、ALAC、WAV、AIFF、AAC、MP3、OGG、Opus、AC-3、E-AC-3。",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "盡力支援：APE、WavPack、WMA、DTS、DSD——能否播放與解析規格視檔案與裝置解碼能力而定，不保證每一檔都成功。",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** 隱藏通知欄：全 App 沉浸，重新啟動後生效。 */
@Composable
fun HideStatusBarRow(settings: SettingsStore) {
    val hide by settings.hideStatusBar.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("隱藏通知欄", color = MeinColors.TextPrimary)
            Text(
                "需要重新啟動應用程式",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        androidx.compose.material3.Switch(
            checked = hide,
            onCheckedChange = { settings.setHideStatusBar(it) },
        )
    }
}

/** 360RA decoder choice: Fraunhofer and Ittiam libmpegh coexist. */
@Composable
fun MpeghDecoderSection(settings: SettingsStore) {
    val decoder by settings.mpeghDecoder.collectAsState()
    val pcmBits by settings.mpeghPcmBits.collectAsState()
    val binaural by settings.mpeghBinaural.collectAsState()
    Text("解碼器（兩套並存，可切換／備援）", color = MeinColors.TextPrimary)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("auto" to "自動", "fraunhofer" to "Fraunhofer", "libmpegh" to "libmpegh")
            .forEach { (value, label) ->
                FilterChip(
                    selected = decoder == value,
                    onClick = { settings.setMpeghDecoder(value) },
                    label = { Text(label) },
                )
            }
    }
    Spacer(Modifier.height(12.dp))
    Text("libmpegh 原生輸出位深", color = MeinColors.TextPrimary)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(24, 32).forEach { bits ->
            FilterChip(
                selected = pcmBits == bits,
                onClick = { settings.setMpeghPcmBits(bits) },
                label = { Text("${bits}Bit") },
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("雙耳渲染（Binaural）", color = MeinColors.TextPrimary)
            Text("需 BRIR 資料才啟用，目前 libmpegh 走立體聲渲染；切換解碼器於下次播放生效。",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.Switch(checked = binaural, onCheckedChange = { settings.setMpeghBinaural(it) })
    }
}

/**
 * USB DAC output: real device detection via AudioManager, routing and
 * Android 14+ bit-perfect mixer attributes via DacOutput. Toggles persist
 * in AudioFxSettings and take effect on the next track/device change.
 */
@Composable
fun DacOutputSection() {
    val context = LocalContext.current
    var devices by remember { mutableStateOf(com.meinmusicplayer.playback.DacOutput.devices(context)) }
    var exclusive by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.dacExclusive) }
    var bitPerfect by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.bitPerfect) }
    var followRate by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.followSampleRate) }
    DisposableEffect(context) {
        com.meinmusicplayer.playback.AudioFxSettings.load(context)
        exclusive = com.meinmusicplayer.playback.AudioFxSettings.dacExclusive
        bitPerfect = com.meinmusicplayer.playback.AudioFxSettings.bitPerfect
        followRate = com.meinmusicplayer.playback.AudioFxSettings.followSampleRate
        devices = com.meinmusicplayer.playback.DacOutput.devices(context)
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE)
            as? android.media.AudioManager
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) {
                devices = com.meinmusicplayer.playback.DacOutput.devices(context)
            }
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>?) {
                devices = com.meinmusicplayer.playback.DacOutput.devices(context)
            }
        }
        am?.registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { am?.unregisterAudioDeviceCallback(cb) }
    }
    fun persist() {
        com.meinmusicplayer.playback.AudioFxSettings.dacExclusive = exclusive
        com.meinmusicplayer.playback.AudioFxSettings.bitPerfect = bitPerfect
        com.meinmusicplayer.playback.AudioFxSettings.followSampleRate = followRate
        com.meinmusicplayer.playback.AudioFxSettings.save(context)
        if (!bitPerfect) com.meinmusicplayer.playback.DacOutput.clearBitPerfect(context)
    }
    val dac = devices.firstOrNull { it.isUsb }
    var usbInfo by remember {
        mutableStateOf(com.meinmusicplayer.playback.UsbDac.info(context))
    }
    DisposableEffect(context) {
        usbInfo = com.meinmusicplayer.playback.UsbDac.info(context)
        val unregister = com.meinmusicplayer.playback.UsbDac
            .registerPermissionReceiver(context) { _, _ ->
                usbInfo = com.meinmusicplayer.playback.UsbDac.info(context)
                devices = com.meinmusicplayer.playback.DacOutput.devices(context)
            }
        onDispose { unregister() }
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(MeinDesign.CornerLarge))
            .background(MeinColors.SurfaceVariant.copy(alpha = 0.55f))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    dac?.name ?: "未偵測到 USB DAC",
                    color = MeinColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    dac?.let { "USB 連接 · ${it.typeLabel}" }
                        ?: "插上 USB DAC 後會自動偵測",
                    color = MeinColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            BadgeChip(if (dac != null) "已連接" else "未連接",
                if (dac != null) Color(0xFF7FE3C0) else MeinColors.TextTertiary)
        }
        if (dac != null) {
            Spacer(Modifier.height(14.dp))
            if (dac.sampleRates.isNotEmpty()) {
                DacInfoRow("支援取樣率",
                    dac.sampleRates.sorted().joinToString(" / ") {
                        if (it % 1000 == 0) "${it / 1000} kHz"
                        else "%.1f kHz".format(it / 1000f)
                    })
            }
            if (dac.encodings.isNotEmpty()) {
                DacInfoRow("支援編碼", dac.encodings.joinToString(" / ") {
                    com.meinmusicplayer.playback.DacOutput.encodingLabel(it)
                })
            }
            if (dac.channelCounts.isNotEmpty()) {
                DacInfoRow("聲道", dac.channelCounts.sorted().joinToString(" / ") { "$it" })
            }
        }
        usbInfo?.let { info ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (info.hasPermission) "USB 權限：已授權"
                    else "USB 權限：未授權",
                    color = if (info.hasPermission) Color(0xFF7FE3C0)
                    else MeinColors.Amber,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                if (!info.hasPermission) {
                    Text(
                        "授權 USB DAC",
                        color = MeinColors.AccentSoft,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MeinColors.Accent.copy(alpha = 0.18f))
                            .clickable {
                                com.meinmusicplayer.playback.UsbDac
                                    .requestPermission(context)
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        if (com.meinmusicplayer.playback.DacOutput.lastStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(com.meinmusicplayer.playback.DacOutput.lastStatus,
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        DacToggleRow(
            title = "USB DAC 獨占輸出",
            detail = "播放固定路由到 DAC。直通 UAC 繞過系統混音尚未實作。",
            checked = exclusive,
        ) { exclusive = it; persist() }
        DacToggleRow(
            title = "位元完美（Bit-perfect）",
            detail = "Android 14+ 且 DAC 有宣告時啟用；開啟時黑膠與音量平衡自動停用。",
            checked = bitPerfect,
        ) { bitPerfect = it; persist() }
        DacToggleRow(
            title = "取樣率跟隨檔案",
            detail = "切歌時依檔案取樣率選擇 DAC 混音格式。",
            checked = followRate,
        ) { followRate = it; persist() }
    }
}

/** Vinyl mode + volume balance toggles (original DSP, see AudioFx.kt). */
@Composable
fun AudioFxSection() {
    val context = LocalContext.current
    var vinyl by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.vinylEnabled) }
    var intensity by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.vinylIntensity) }
    var balance by remember { mutableStateOf(com.meinmusicplayer.playback.AudioFxSettings.balanceEnabled) }
    DisposableEffect(context) {
        com.meinmusicplayer.playback.AudioFxSettings.load(context)
        vinyl = com.meinmusicplayer.playback.AudioFxSettings.vinylEnabled
        intensity = com.meinmusicplayer.playback.AudioFxSettings.vinylIntensity
        balance = com.meinmusicplayer.playback.AudioFxSettings.balanceEnabled
        onDispose { }
    }
    fun persist() {
        com.meinmusicplayer.playback.AudioFxSettings.vinylEnabled = vinyl
        com.meinmusicplayer.playback.AudioFxSettings.vinylIntensity = intensity
        com.meinmusicplayer.playback.AudioFxSettings.balanceEnabled = balance
        com.meinmusicplayer.playback.AudioFxSettings.save(context)
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(MeinDesign.CornerLarge))
            .background(MeinColors.SurfaceVariant.copy(alpha = 0.55f))
            .padding(18.dp),
    ) {
        DacToggleRow(
            title = "黑膠模式",
            detail = "溫暖高頻、唱片底噪與炒豆聲、聲場收窄。",
            checked = vinyl,
        ) { vinyl = it; persist() }
        if (vinyl) {
            Text("黑膠強度 ${(intensity * 100).toInt()}%",
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall)
            Slider(
                value = intensity,
                onValueChange = { intensity = it },
                onValueChangeFinished = { persist() },
                valueRange = 0f..1f,
            )
        }
        DacToggleRow(
            title = "音量平衡",
            detail = "自動拉近不同歌曲的音量，減少切歌忽大忽小。",
            checked = balance,
        ) { balance = it; persist() }
    }
}

@Composable
private fun DacInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label, color = MeinColors.TextTertiary,
            modifier = Modifier.width(96.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            value, color = MeinColors.TextPrimary,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun DacToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(
                detail, color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.width(12.dp))
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

/**
 * Crash diagnostics, always visible in Settings. Shows the archived
 * crash text (the cold-start page no longer deletes it) plus the
 * system's historical exit reason, which is the only record when a
 * native codec crash or a low-memory kill bypasses the exception
 * handler. [initialOpen] is for screenshot mockups.
 */
@Composable
fun CrashLogSection(initialOpen: Boolean = false) {
    val context = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }
    val crashText = remember(refreshTick) {
        com.meinmusicplayer.CrashLog.readAny(context)
    }
    val exitInfo = remember(refreshTick) {
        com.meinmusicplayer.CrashLog.lastExitInfo(context)
    }
    var open by remember { mutableStateOf(initialOpen) }
    val summary = when {
        crashText != null -> "有閃退紀錄，點按查看全文，可複製傳給開發者。"
        exitInfo != null -> "沒有例外紀錄；系統有上次程序結束原因，點按查看。"
        else -> "目前沒有閃退紀錄。"
    }
    SettingsAction(
        icon = Icons.Filled.History,
        title = "上次閃退紀錄",
        detail = summary,
        onClick = { open = true },
    )
    if (open) {
        val body = listOfNotNull(crashText, exitInfo)
            .joinToString("\n\n")
            .ifBlank { "目前沒有閃退紀錄，也沒有系統結束原因。" }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("上次閃退紀錄") },
            text = {
                Text(
                    body,
                    fontSize = 12.sp,
                    modifier = Modifier.heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            dismissButton = {
                if (crashText != null) {
                    TextButton(onClick = {
                        com.meinmusicplayer.CrashLog.clear(context)
                        refreshTick++
                        open = false
                    }) { Text("清除紀錄") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val clipboard = context.getSystemService(
                            android.content.Context.CLIPBOARD_SERVICE
                        ) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                "Mein Player 閃退紀錄", body,
                            )
                        )
                    }
                    open = false
                }) { Text("複製") }
            },
        )
    }
}

@Composable
private fun SettingsAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(MeinDesign.CornerMedium))
            .background(MeinColors.Surface)
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MeinColors.AccentSoft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MeinColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(detail, color = MeinColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MeinColors.TextTertiary)
    }
    Spacer(Modifier.height(10.dp))
}
