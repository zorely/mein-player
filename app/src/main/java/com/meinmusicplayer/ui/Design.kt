package com.meinmusicplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meinmusicplayer.model.AlbumGroup
import com.meinmusicplayer.model.ArtistGroup
import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.FolderGroup
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.Format
import com.meinmusicplayer.util.TextConvert
import kotlin.math.abs

/**
 * Mein Player unified design language: cover-driven deep immersive dark,
 * one corner/spacing scale, one row/badge/header vocabulary reused on
 * every screen so library, player, lyrics and queue feel like one product.
 */
object MeinDesign {
    val ScreenPadding = 20.dp
    val SectionGap = 24.dp
    val ItemGap = 12.dp
    val CornerLarge = 20.dp
    val CornerMedium = 14.dp
    val CornerSmall = 10.dp
    val RowHeight = 68.dp
    val ThumbSize = 52.dp
}

/** The seven product pillars, shown on first launch and in About. */
data class MeinFeature(val title: String, val detail: String)

val MeinFeatures: List<MeinFeature> = listOf(
    MeinFeature("純本地零聯網", "不宣告網路權限；音樂、封面與歌詞只讀裝置內的檔案。"),
    MeinFeature("真規格音質標示", "依檔案本身解析編碼、位深與取樣率，誠實標示 Hi-Res、Dolby Atmos 與保真壓縮。"),
    MeinFeature("本地動態封面", "專輯旁有本地影片檔時，播放頁以靜音循環作背景。"),
    MeinFeature("TTML／LRC／內置歌詞", "支援逐字高亮、翻譯與發音副行，雙指縮放字體大小。"),
    MeinFeature("Duo 自適應", "橫屏與平板自動切換為封面加歌詞的雙欄版面。"),
    MeinFeature("台灣正體與歌手英文名同步", "介面與標籤以台灣正體顯示，歌手名同步呈現英文名。"),
    MeinFeature("手動掃描曲庫", "絕不自動掃描；由你決定何時掃描本機音樂或選定的資料夾。"),
)

// ---------------------------------------------------------------- caches

/** UI-side artwork cache: small thumbs and large covers cached separately. */
@Stable
class ArtworkCache(private val repository: LibraryRepository) {
    private val cache = mutableStateMapOf<String, Bitmap?>()
    private val requested = mutableSetOf<String>()

    private fun key(track: Track, maxSizePx: Int) =
        track.id + "#" + if (maxSizePx <= 320) "s" else "l"

    @Composable
    fun bitmap(track: Track?, maxSizePx: Int = 256): Bitmap? {
        if (track == null) return null
        val k = key(track, maxSizePx)
        LaunchedEffect(k) {
            if (k !in requested) {
                requested += k
                cache[k] = runCatching { repository.artworkFor(track, maxSizePx) }.getOrNull()
            }
        }
        return cache[k]
    }
}

/** UI-side spec cache; only visible / opened tracks are ever parsed. */
@Stable
class SpecCache(private val repository: LibraryRepository) {
    private val cache = mutableStateMapOf<String, AudioSpec?>()
    private val requested = mutableSetOf<String>()

    suspend fun ensure(track: Track): AudioSpec? {
        track.spec?.let { return it }
        if (track.id in cache) return cache[track.id]
        if (!requested.add(track.id)) return cache[track.id]
        val spec = runCatching { repository.specFor(track) }.getOrNull()
        cache[track.id] = spec
        return spec
    }

    @Composable
    fun spec(track: Track?): AudioSpec? {
        if (track == null) return null
        track.spec?.let { return it }
        LaunchedEffect(track.id) { ensure(track) }
        return cache[track.id]
    }
}

// ---------------------------------------------------------------- grouping

fun albumKeyOf(track: Track): String =
    (track.albumArtist ?: track.artist).trim().lowercase() + "|" +
        track.album.trim().lowercase()

fun folderKeyOf(track: Track): String = track.folder.ifBlank { "未知資料夾" }

fun groupAlbums(tracks: List<Track>): List<AlbumGroup> =
    tracks.groupBy { albumKeyOf(it) }.map { (key, list) ->
        val sorted = list.sortedWith(
            compareBy<Track> { it.discNumber }
                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
        val first = sorted.first()
        AlbumGroup(
            key = key,
            title = first.album.ifBlank { "未知專輯" },
            artist = first.albumArtist?.takeIf { it.isNotBlank() } ?: first.artist,
            artistEn = sorted.firstNotNullOfOrNull { it.artistEn },
            tracks = sorted,
            year = sorted.mapNotNull { it.year }.minOrNull(),
        )
    }.sortedBy { it.title.lowercase() }

fun groupArtists(tracks: List<Track>): List<ArtistGroup> =
    tracks.groupBy { it.artist.trim().lowercase() }.map { (key, list) ->
        ArtistGroup(
            key = key,
            name = list.first().artist.ifBlank { "未知歌手" },
            nameEn = list.firstNotNullOfOrNull { it.artistEn },
            tracks = list.sortedWith(
                compareBy<Track> { it.album.lowercase() }
                    .thenBy { it.discNumber }
                    .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            ),
            albumCount = list.map { it.album.trim().lowercase() }.distinct().size,
        )
    }.sortedBy { it.name.lowercase() }

fun groupFolders(tracks: List<Track>): List<FolderGroup> =
    tracks.groupBy { folderKeyOf(it) }.map { (key, list) ->
        FolderGroup(
            key = key,
            name = key.substringAfterLast('/').ifBlank { key },
            tracks = list.sortedBy { it.fileName.lowercase().ifBlank { it.title.lowercase() } },
        )
    }.sortedBy { it.key.lowercase() }

// ---------------------------------------------------------------- text helpers

fun displayTitle(track: Track): String =
    TextConvert.toTraditional(track.title.ifBlank { track.fileName.ifBlank { "未知歌曲" } })

fun displayAlbum(track: Track): String =
    TextConvert.toTraditional(track.album.ifBlank { "未知專輯" })

fun displayArtist(track: Track): String =
    ArtistName.format(track.artist.ifBlank { "未知歌手" }, track.artistEn)

fun totalDurationText(ms: Long): String {
    val minutes = ms / 60000
    return if (minutes >= 60) "${minutes / 60} 小時 ${minutes % 60} 分鐘" else "$minutes 分鐘"
}

// ---------------------------------------------------------------- components

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(top = MeinDesign.SectionGap, bottom = MeinDesign.ItemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MeinColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
fun BadgeChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Honest quality badges: only what the parsed spec actually proves. */
@Composable
fun QualityBadges(spec: AudioSpec?, modifier: Modifier = Modifier, showCodec: Boolean = true) {
    if (spec == null) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (spec.isHiRes) BadgeChip("Hi-Res", MeinColors.Amber)
        if (spec.isAtmos) BadgeChip("Dolby Atmos", MeinColors.AccentSoft)
        if (spec.isAppleLossless) BadgeChip("保真壓縮", Color(0xFF7FE3C0))
        else if (spec.isLossless && !spec.isHiRes) BadgeChip("無損", Color(0xFF7FE3C0))
        if (showCodec) {
            Text(
                spec.label(),
                color = MeinColors.TextTertiary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val PlaceholderPalettes = listOf(
    listOf(Color(0xFF2B3A8F), Color(0xFF7A4FA3)),
    listOf(Color(0xFF0F4C5C), Color(0xFF2A9D8F)),
    listOf(Color(0xFF6D2E46), Color(0xFFC86B4A)),
    listOf(Color(0xFF22333B), Color(0xFF5E503F)),
    listOf(Color(0xFF3A2E6B), Color(0xFF2E7FA8)),
    listOf(Color(0xFF4A2C6D), Color(0xFFB04A7A)),
)

/** Original generated placeholder: seeded gradient + waveform bars. */
@Composable
fun ArtworkView(
    bitmap: Bitmap?,
    seed: String,
    modifier: Modifier = Modifier,
    corner: androidx.compose.ui.unit.Dp = MeinDesign.CornerSmall,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MeinColors.SurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            val palette = PlaceholderPalettes[abs(seed.hashCode()) % PlaceholderPalettes.size]
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(palette)))
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                val bars = 9
                val gap = size.width / (bars * 2f)
                val rnd = kotlin.random.Random(seed.hashCode())
                for (i in 0 until bars) {
                    val h = size.height * (0.25f + rnd.nextFloat() * 0.55f)
                    val x = gap + i * gap * 2f
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f),
                        start = Offset(x, (size.height - h) / 2f),
                        end = Offset(x, (size.height + h) / 2f),
                        strokeWidth = gap * 0.9f,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
            }
            Icon(
                Icons.Filled.GraphicEq,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MeinColors.SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MeinColors.AccentSoft, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MeinColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MeinColors.TextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

/**
 * The one song row used by songs / album / artist / folder / playlist /
 * queue / recent / favorites, so long-press and badges behave identically.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    track: Track,
    artwork: ArtworkCache,
    specs: SpecCache,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isFavorite: Boolean = false,
    playCount: Int = 0,
    highlighted: Boolean = false,
    leadingNumber: Int? = null,
    subtitleOverride: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFavoriteClick: (() -> Unit)? = null,
) {
    val bitmap = artwork.bitmap(track, 256)
    val spec = specs.spec(track)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MeinDesign.CornerMedium))
            .background(
                when {
                    highlighted -> MeinColors.Amber.copy(alpha = 0.18f)
                    isCurrent -> MeinColors.Accent.copy(alpha = 0.14f)
                    else -> Color.Transparent
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingNumber != null) {
            Text(
                leadingNumber.toString(),
                color = if (isCurrent) MeinColors.AccentSoft else MeinColors.TextTertiary,
                fontSize = 13.sp,
                modifier = Modifier.width(30.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        } else {
            ArtworkView(bitmap, track.album + track.artist, Modifier.size(MeinDesign.ThumbSize))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = if (isPlaying) "播放中" else "目前歌曲",
                        tint = MeinColors.AccentSoft,
                        modifier = Modifier.size(16.dp).padding(end = 2.dp),
                    )
                }
                Text(
                    displayTitle(track),
                    color = if (isCurrent) MeinColors.AccentSoft else MeinColors.TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                subtitleOverride ?: displayArtist(track),
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QualityBadges(spec)
                if (playCount > 0) {
                    Text("播放 $playCount 次", color = MeinColors.TextTertiary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        Text(
            Format.duration(track.durationMs),
            color = MeinColors.TextTertiary,
            style = MaterialTheme.typography.bodySmall,
        )
        if (onFavoriteClick != null) {
            IconButton(onClick = onFavoriteClick, modifier = Modifier.size(38.dp)) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏",
                    tint = if (isFavorite) Color(0xFFFF7A9C) else MeinColors.TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (trailing != null) trailing()
        else if (onLongClick != null) {
            IconButton(onClick = onLongClick, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "歌曲選單",
                    tint = MeinColors.TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Navigation / dialog actions hosted by Root, shared by every screen. */
@Stable
class MeinActions(
    val openAlbum: (String) -> Unit,
    val openArtist: (String) -> Unit,
    val openFolder: (String, String?) -> Unit,
    val openPlaylist: (String) -> Unit,
    val trackMenu: (Track, List<Track>, Int) -> Unit,
    val showSpec: (Track) -> Unit,
    val addToPlaylist: (Track) -> Unit,
    val showSleepTimer: () -> Unit,
    val scanMedia: () -> Unit,
    val pickFolder: () -> Unit,
    val rescanFolder: () -> Unit,
    val importM3u: () -> Unit,
    val exportPlaylist: (String, String) -> Unit,
    val createPlaylist: () -> Unit,
    val deletePlaylist: (com.meinmusicplayer.model.LocalPlaylist) -> Unit,
    val openPlayer: () -> Unit,
    val openLyrics: () -> Unit,
    val openQueue: () -> Unit,
)
