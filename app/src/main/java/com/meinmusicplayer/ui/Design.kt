package com.meinmusicplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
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
import com.meinmusicplayer.model.PlayerController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.Format
import com.meinmusicplayer.util.TextConvert
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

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

/** Feature list shown on first launch and in About. */
data class MeinFeature(val title: String, val detail: String)

val MeinFeatures: List<MeinFeature> = listOf(
    MeinFeature("真規格音質標示", "依檔案本身解析編碼、位深與取樣率，誠實標示 Hi-Res、HiFi、Dolby Atmos 與 360RA。"),
    MeinFeature("本地動態封面", "專輯旁有本地影片檔時，播放頁封面會動起來。"),
    MeinFeature("TTML／LRC／內置歌詞", "支援逐字高亮，發音與翻譯副行可開關，雙指縮放字體大小。"),
    MeinFeature("自適應版面", "橫屏與平板自動切換為封面加歌詞的雙欄版面。"),
)

// ---------------------------------------------------------------- caches

/**
 * Current track id + playing flag only. Library screens must not collect
 * the full playback state: its position ticks 4x/second and would
 * recompose (and re-sort) the whole list on every tick.
 */
@Composable
fun rememberCurrentPlayback(player: PlayerController): Pair<String?, Boolean> {
    val flow = remember(player) {
        player.state.map { it.current?.id to it.isPlaying }.distinctUntilChanged()
    }
    val value by flow.collectAsState(initial = null to false)
    return value
}

/** UI-side artwork cache: small thumbs and large covers cached separately. */
@Stable
class ArtworkCache(private val repository: LibraryRepository) {
    private val cache = mutableStateMapOf<String, Bitmap?>()
    private val requested = mutableSetOf<String>()
    private val insertionOrder = ArrayDeque<String>()

    private fun key(track: Track, maxSizePx: Int) =
        track.id + "#" + if (maxSizePx <= 320) "s" else "l"

    @Composable
    fun bitmap(track: Track?, maxSizePx: Int = 256): Bitmap? {
        if (track == null) return null
        val k = key(track, maxSizePx)
        LaunchedEffect(k) {
            if (k !in requested) {
                requested += k
                insertionOrder.addLast(k)
                // Bound retained bitmaps per bucket; the repository LRU
                // + disk cache make re-loading an evicted cover cheap.
                // Large covers are ~1200px (~6MB each): retaining hundreds
                // in this UI map defeated the repository LRU and could
                // OOM-kill the process during playback (no crash log).
                val bucketCap = if (k.endsWith("#l")) MAX_LARGE else MAX_SMALL
                while (insertionOrder.count { it.endsWith(k.takeLast(2)) } > bucketCap) {
                    val evicted = insertionOrder.first { it.endsWith(k.takeLast(2)) }
                    insertionOrder.remove(evicted)
                    cache.remove(evicted)
                    requested.remove(evicted)
                }
                cache[k] = runCatching { repository.artworkFor(track, maxSizePx) }.getOrNull()
            }
        }
        return cache[k]
    }

    private companion object {
        const val MAX_SMALL = 240
        const val MAX_LARGE = 24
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
            // Only tracks by the album artist itself may supply the
            // English name; guest tracks must not leak theirs.
            artistEn = sorted.firstNotNullOfOrNull {
                if (it.artist.trim().equals(
                        first.albumArtist?.takeIf { a -> a.isNotBlank() } ?: first.artist,
                        ignoreCase = true,
                    )
                ) it.artistEn else null
            },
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
fun BadgeChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .background(color.copy(alpha = 0.22f))
            .padding(
                horizontal = if (large) 9.dp else 8.dp,
                vertical = if (large) 4.dp else 3.dp,
            )
    ) {
        Text(
            text, color = color,
            fontSize = if (large) 11.sp else 10.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
    }
}

/**
 * Single-line text that scrolls as a marquee only when it overflows its
 * available width (basicMarquee is a no-op when the text fits), so long
 * song/album/artist names are never truncated with an ellipsis.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarqueeText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    fontWeight: FontWeight? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
) {
    Text(
        text, color = color, style = style, fontWeight = fontWeight,
        fontSize = fontSize, textAlign = textAlign,
        maxLines = 1, softWrap = false,
        modifier = modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 4000, repeatDelayMillis = 4000),
    )
}


/** User-supplied Apple Digital Master mark (embedded, no network). */
@Composable
fun AppleDigitalMasterMark(modifier: Modifier = Modifier) {
    val bitmap = remember {
        val bytes = android.util.Base64.decode(ADM_ICON_BASE64, android.util.Base64.DEFAULT)
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Apple Digital Master",
            modifier = modifier.clip(RoundedCornerShape(3.dp)),
            contentScale = ContentScale.FillHeight,
        )
    }
}

private const val ADM_ICON_BASE64 =
        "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"

/** Honest quality badges: only what the parsed spec actually proves. */
@Composable
fun QualityBadges(spec: AudioSpec?, modifier: Modifier = Modifier, showCodec: Boolean = true) {
    if (spec == null) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (spec.isHiRes) BadgeChip("Hi-Res", MeinColors.Amber)
        else if (spec.isHiFi) BadgeChip("HiFi", Color(0xFF7FE3C0))
        if (spec.isAtmos) BadgeChip("Dolby Atmos", MeinColors.AccentSoft)
        if (spec.isItunesPurchase && spec.codec == "AAC") BadgeChip("iTunes 購買", MeinColors.TextSecondary)
        if (spec.isAppleDigitalMaster) {
            // User-supplied Apple Digital Master mark; only with [M]
            // evidence, never inferred from purchase alone.
            AppleDigitalMasterMark(Modifier.height(16.dp))
        }
        if (spec.is360RA) BadgeChip("360RA", Color(0xFF3EE6D8))
        if (showCodec) {
            if (spec.isLossless) {
                // Lossless: one capsule carrying the full spec.
                BadgeChip(spec.label(), MeinColors.TextSecondary)
            } else {
                // Lossy: codec capsule (AAC/MP3/Opus...) + spec text beside
                // it. E-AC-3 shows no codec word, only e.g. 48kHz 768kbps.
                if (spec.codec != "E-AC-3") {
                    BadgeChip(spec.codec, MeinColors.TextSecondary)
                }
                val detail = spec.detailLabel()
                if (detail.isNotEmpty()) {
                    Text(
                        detail,
                        color = MeinColors.TextTertiary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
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

/**
 * Feather the bottom edge into whatever is beneath (the blurred
 * cover-colour extension): alpha fades over the last stretch so the
 * square cover / dynamic video has no hard horizontal seam line.
 */
fun Modifier.featherBottom(fadeStart: Float = 0.68f): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            // Long eased melt (Apple-style, no seam): alpha eases out
            // over the last stretch instead of a short linear fade.
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    fadeStart to Color.Black,
                    fadeStart + (1f - fadeStart) * 0.45f to Color.Black.copy(alpha = 0.72f),
                    fadeStart + (1f - fadeStart) * 0.75f to Color.Black.copy(alpha = 0.38f),
                    fadeStart + (1f - fadeStart) * 0.92f to Color.Black.copy(alpha = 0.14f),
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

/** Original generated placeholder: seeded gradient + waveform bars. */
@Composable
fun ArtworkView(
    bitmap: Bitmap?,
    seed: String,
    modifier: Modifier = Modifier,
    corner: androidx.compose.ui.unit.Dp = MeinDesign.CornerSmall,
    // Fullscreen static cover: show the WHOLE artwork uncropped
    // (ContentScale.Crop was zooming square covers and cutting the
    // sides). Blank area is filled by the cover's own colours:
    // same image cropped + heavily blurred underneath.
    fitWhole: Boolean = false,
    // Placeholder spectrum bars are for small thumbnails only; at
    // fullscreen they flash as giant columns on track change while
    // the next cover loads.
    placeholderBars: Boolean = !fitWhole,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(MeinColors.SurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            if (fitWhole) {
                // Colour extension backdrop.
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().blur(64.dp),
                    contentScale = ContentScale.Crop,
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to Color.Black.copy(alpha = 0.10f),
                    1f to Color.Black.copy(alpha = 0.35f),
                )))
                // Whole cover, top-aligned, never cropped; bottom
                // edge feathered into the colour extension (no seam).
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .featherBottom(0.68f)
                        .aspectRatio(
                            bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
                        ),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        } else {
            val palette = PlaceholderPalettes[abs(seed.hashCode()) % PlaceholderPalettes.size]
            val barHeights = remember(seed) {
                val rnd = kotlin.random.Random(seed.hashCode())
                List(9) { 0.25f + rnd.nextFloat() * 0.55f }
            }
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(palette)))
            if (placeholderBars) androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                val bars = 9
                val gap = size.width / (bars * 2f)
                for (i in 0 until bars) {
                    val h = size.height * barHeights[i]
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
            if (placeholderBars) Icon(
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
    showQuality: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFavoriteClick: (() -> Unit)? = null,
) {
    val bitmap = artwork.bitmap(track, 256)
    // List Kbps is the real average (file size / duration), never a
    // cached theoretical PCM value (ALAC 2304/4608 in v1.0.23 list).
    val spec = specs.spec(track)?.let { s ->
        if (track.sizeBytes > 0 && track.durationMs > 0) s.copy(
            bitrateKbps = (track.sizeBytes * 8.0 / (track.durationMs / 1000.0) / 1000.0)
                .toInt().takeIf { it > 0 } ?: s.bitrateKbps
        ) else s
    }
    val titleText = remember(track.id, track.title, track.fileName) { displayTitle(track) }
    val artistText = remember(track.id, track.artist, track.artistEn, subtitleOverride) {
        subtitleOverride ?: displayArtist(track)
    }
    val durationText = remember(track.durationMs) { Format.duration(track.durationMs) }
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
                MarqueeText(
                    titleText,
                    color = if (isCurrent) MeinColors.AccentSoft else MeinColors.TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            MarqueeText(
                artistText,
                color = MeinColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            if (showQuality || playCount > 0) Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showQuality) QualityBadges(spec)
                if (playCount > 0) {
                    Text("播放 $playCount 次", color = MeinColors.TextTertiary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        Text(
            durationText,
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

// ------------------------------------------------------- planet aurora arc

private fun auroraColorAt(fraction: Float): Color {
    val colors = MeinColors.Aurora
    val scaled = fraction.coerceIn(0f, 1f) * (colors.size - 1)
    val index = scaled.toInt().coerceAtMost(colors.size - 2)
    return lerp(colors[index], colors[index + 1], scaled - index)
}

/**
 * The Mein Player signature: a planet limb at the bottom of the screen
 * with a rainbow aurora arc (cyan -> violet -> magenta -> gold) and a
 * few small glowing notes dancing on the arc. [phase] drives the dance
 * (radians); pass a fixed value for a still arc. [arcTopFraction] is
 * where the arc crest sits, as a fraction of the canvas height.
 */
@Composable
fun PlanetArc(
    modifier: Modifier = Modifier,
    phase: Float = 0f,
    arcTopFraction: Float = 0.72f,
    notes: Boolean = true,
    alpha: Float = 1f,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val radius = w * 1.15f
        val center = Offset(w / 2f, h * arcTopFraction + radius)
        // Planet body: deep violet fading into black space.
        drawCircle(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF2A1152), Color(0xFF12082B), Color.Black),
                startY = center.y - radius,
                endY = h,
            ),
            radius = radius,
            center = center,
            alpha = alpha,
        )
        // Aurora arc with a soft glow, drawn as layered strokes.
        val arcBrush = Brush.horizontalGradient(MeinColors.Aurora)
        listOf(26f to 0.05f, 14f to 0.10f, 6f to 0.22f, 2.2f to 0.95f).forEach { (width, a) ->
            drawArc(
                brush = arcBrush,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = width, cap = StrokeCap.Round),
                alpha = a * alpha,
            )
        }
        if (!notes) return@Canvas
        // Five small notes dancing on the arc, coloured like the aurora
        // beneath them, gently bobbing and swaying out of phase.
        val fractions = listOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f)
        fractions.forEachIndexed { i, fraction ->
            val x = w * fraction
            val dx = x - center.x
            val arcY = center.y - sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
            val bob = sin(phase + i * 1.3f) * h * 0.008f
            val sway = sin(phase * 0.7f + i * 1.7f) * 9f
            val noteH = h * 0.055f
            val color = auroraColorAt(fraction)
            withTransform({
                translate(x, arcY - noteH * 0.55f + bob)
                rotate(sway, Offset(0f, 0f))
            }) {
                // Glow pass, then the note itself.
                listOf(1.55f to 0.13f, 1f to 0.95f).forEach { (scale, a) ->
                    val headW = noteH * 0.34f * scale
                    val headH = noteH * 0.24f * scale
                    withTransform({ rotate(-18f, Offset(0f, 0f)) }) {
                        drawOval(
                            color = color,
                            topLeft = Offset(-headW / 2f, -headH / 2f),
                            size = androidx.compose.ui.geometry.Size(headW, headH),
                            alpha = a * alpha,
                        )
                    }
                    val stemX = headW * 0.42f
                    drawLine(
                        color = color,
                        start = Offset(stemX, -noteH * 0.04f),
                        end = Offset(stemX, -noteH * scale),
                        strokeWidth = noteH * 0.055f * scale,
                        cap = StrokeCap.Round,
                        alpha = a * alpha,
                    )
                    val flag = Path().apply {
                        moveTo(stemX, -noteH * scale)
                        quadraticBezierTo(
                            stemX + noteH * 0.30f * scale, -noteH * 0.88f * scale,
                            stemX + noteH * 0.26f * scale, -noteH * 0.58f * scale,
                        )
                        quadraticBezierTo(
                            stemX + noteH * 0.12f * scale, -noteH * 0.74f * scale,
                            stemX, -noteH * 0.72f * scale,
                        )
                        close()
                    }
                    drawPath(flag, color = color, alpha = a * alpha)
                }
            }
        }
    }
}

/** A few faint stars, deterministic so the sky never flickers. */
@Composable
fun StarField(modifier: Modifier = Modifier, count: Int = 42) {
    Canvas(modifier) {
        val rnd = kotlin.random.Random(20261221)
        repeat(count) {
            val x = rnd.nextFloat() * size.width
            val y = rnd.nextFloat() * size.height * 0.85f
            val r = 0.8f + rnd.nextFloat() * 1.8f
            drawCircle(
                color = Color.White.copy(alpha = 0.08f + rnd.nextFloat() * 0.30f),
                radius = r,
                center = Offset(x, y),
            )
        }
    }
}
