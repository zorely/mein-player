package com.meinmusicplayer.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.meinmusicplayer.meta.ByteSource
import com.meinmusicplayer.meta.EmbeddedArtwork
import com.meinmusicplayer.meta.EmbeddedLyrics
import com.meinmusicplayer.meta.LyricsParser
import com.meinmusicplayer.meta.SpecParser
import com.meinmusicplayer.meta.TagExtractor
import com.meinmusicplayer.meta.TrackTags
import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.LocalPlaylist
import com.meinmusicplayer.model.Lyrics
import com.meinmusicplayer.model.ScanProgress
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.TextConvert
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Local library for Mein Player. Manual scan only: constructing this class or
 * calling [loadCached] never triggers a scan. Everything is stored in the
 * app's private files directory as JSON written by [JsonLite]; nothing is
 * ever sent anywhere (the app holds no INTERNET permission).
 *
 * Merge strategy when scanning:
 * - A MediaStore scan replaces the previous MediaStore-sourced set, and a
 *   SAF scan replaces the previous set from the same SAF tree; tracks from
 *   the other source are kept.
 * - The same physical file found through both sources (same file name and
 *   size) is de-duplicated in favour of the SAF entry, because it carries
 *   the parent folder uri needed to find sidecar lyrics / dynamic covers.
 * - Cached [AudioSpec] values survive rescans (matched by uri, then by
 *   file name + size).
 */
class LibraryRepositoryImpl(context: Context) : LibraryRepository {

    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistMutex = Mutex()
    private var persistLibraryJob: Job? = null

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    override val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _scanProgress = MutableStateFlow(ScanProgress())
    override val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    override val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _playCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val playCounts: StateFlow<Map<String, Int>> = _playCounts.asStateFlow()

    private val _recentIds = MutableStateFlow<List<String>>(emptyList())
    override val recentIds: StateFlow<List<String>> = _recentIds.asStateFlow()

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    override val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    private val libraryFile: File get() = File(appContext.filesDir, LIBRARY_FILE)
    private val personalFile: File get() = File(appContext.filesDir, PERSONAL_FILE)

    // ------------------------------------------------------------------
    // Cache load (no scanning, ever)
    // ------------------------------------------------------------------

    override suspend fun loadCached() {
        withContext(Dispatchers.IO) {
            runCatching {
                if (libraryFile.isFile) {
                    val root = JsonLite.parse(libraryFile.readText(Charsets.UTF_8)).asJsonObject()
                    val list = root?.get("tracks").asJsonList().orEmpty()
                    _tracks.value = list.mapNotNull { it.asJsonObject()?.let(::trackFromJson) }
                }
            }
            runCatching {
                if (personalFile.isFile) {
                    val root = JsonLite.parse(personalFile.readText(Charsets.UTF_8)).asJsonObject()
                    if (root != null) {
                        _favorites.value = root["favorites"].asJsonList().orEmpty()
                            .mapNotNull { it as? String }.toSet()
                        _playCounts.value = root["playCounts"].asJsonObject().orEmpty()
                            .mapNotNull { (k, v) ->
                                val n = (v as? Number)?.toInt() ?: return@mapNotNull null
                                k to n
                            }.toMap()
                        _recentIds.value = root["recentIds"].asJsonList().orEmpty()
                            .mapNotNull { it as? String }.take(RECENT_LIMIT)
                        _playlists.value = root["playlists"].asJsonList().orEmpty()
                            .mapNotNull { it.asJsonObject()?.let(::playlistFromJson) }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Persistence
    // ------------------------------------------------------------------

    private fun schedulePersistLibrary() {
        persistLibraryJob?.cancel()
        persistLibraryJob = scope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            persistLibraryNow()
        }
    }

    private suspend fun persistLibraryNow() {
        val snapshot = _tracks.value
        persistMutex.withLock {
            runCatching {
                val root = mapOf(
                    "version" to 1L,
                    "tracks" to snapshot.map(::trackToJson),
                )
                writeAtomically(libraryFile, JsonLite.stringify(root))
            }
        }
    }

    private fun persistPersonalAsync() {
        val favorites = _favorites.value
        val counts = _playCounts.value
        val recent = _recentIds.value
        val playlists = _playlists.value
        scope.launch {
            persistMutex.withLock {
                runCatching {
                    val root = mapOf(
                        "version" to 1L,
                        "favorites" to favorites.toList(),
                        "playCounts" to counts.mapValues { it.value.toLong() },
                        "recentIds" to recent,
                        "playlists" to playlists.map(::playlistToJson),
                    )
                    writeAtomically(personalFile, JsonLite.stringify(root))
                }
            }
        }
    }

    private fun writeAtomically(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun trackToJson(track: Track): Map<String, Any?> = mapOf(
        "id" to track.id,
        "uri" to track.uri,
        "title" to track.title,
        "artist" to track.artist,
        "artistEn" to track.artistEn,
        "album" to track.album,
        "albumArtist" to track.albumArtist,
        "trackNumber" to track.trackNumber.toLong(),
        "discNumber" to track.discNumber.toLong(),
        "durationMs" to track.durationMs,
        "folder" to track.folder,
        "fileName" to track.fileName,
        "sizeBytes" to track.sizeBytes,
        "mimeType" to track.mimeType,
        "year" to track.year?.toLong(),
        "genre" to track.genre,
        "spec" to track.spec?.let(::specToJson),
        "artworkUri" to track.artworkUri,
        "parentUri" to track.parentUri,
        "relativePath" to track.relativePath,
        "addedAtEpochMs" to track.addedAtEpochMs,
    )

    private fun trackFromJson(map: Map<String, Any?>): Track? {
        val uri = map.jsonString("uri") ?: return null
        return Track(
            id = map.jsonString("id") ?: uri,
            uri = uri,
            title = map.jsonString("title") ?: "",
            artist = map.jsonString("artist") ?: "",
            artistEn = map.jsonString("artistEn"),
            album = map.jsonString("album") ?: "",
            albumArtist = map.jsonString("albumArtist"),
            trackNumber = map.jsonInt("trackNumber") ?: 0,
            discNumber = map.jsonInt("discNumber") ?: 1,
            durationMs = map.jsonLong("durationMs") ?: 0L,
            folder = map.jsonString("folder") ?: "",
            fileName = map.jsonString("fileName") ?: "",
            sizeBytes = map.jsonLong("sizeBytes") ?: 0L,
            mimeType = map.jsonString("mimeType"),
            year = map.jsonInt("year"),
            genre = map.jsonString("genre"),
            spec = map["spec"].asJsonObject()?.let(::specFromJson),
            artworkUri = map.jsonString("artworkUri"),
            parentUri = map.jsonString("parentUri"),
            relativePath = map.jsonString("relativePath"),
            addedAtEpochMs = map.jsonLong("addedAtEpochMs") ?: 0L,
        )
    }

    private fun specToJson(spec: AudioSpec): Map<String, Any?> = mapOf(
        "codec" to spec.codec,
        "container" to spec.container,
        "sampleRateHz" to spec.sampleRateHz?.toLong(),
        "bitDepth" to spec.bitDepth?.toLong(),
        "channels" to spec.channels?.toLong(),
        "bitrateKbps" to spec.bitrateKbps?.toLong(),
        "isLossless" to spec.isLossless,
        "isAtmos" to spec.isAtmos,
        "isAppleLossless" to spec.isAppleLossless,
    )

    private fun specFromJson(map: Map<String, Any?>): AudioSpec = AudioSpec(
        codec = map.jsonString("codec") ?: "",
        container = map.jsonString("container") ?: "",
        sampleRateHz = map.jsonInt("sampleRateHz"),
        bitDepth = map.jsonInt("bitDepth"),
        channels = map.jsonInt("channels"),
        bitrateKbps = map.jsonInt("bitrateKbps"),
        isLossless = map.jsonBoolean("isLossless") ?: false,
        isAtmos = map.jsonBoolean("isAtmos") ?: false,
        isAppleLossless = map.jsonBoolean("isAppleLossless") ?: false,
    )

    private fun playlistToJson(playlist: LocalPlaylist): Map<String, Any?> = mapOf(
        "id" to playlist.id,
        "name" to playlist.name,
        "trackIds" to playlist.trackIds,
        "createdAtEpochMs" to playlist.createdAtEpochMs,
    )

    private fun playlistFromJson(map: Map<String, Any?>): LocalPlaylist? {
        val id = map.jsonString("id") ?: return null
        return LocalPlaylist(
            id = id,
            name = map.jsonString("name") ?: "未命名歌單",
            trackIds = map["trackIds"].asJsonList().orEmpty().mapNotNull { it as? String },
            createdAtEpochMs = map.jsonLong("createdAtEpochMs") ?: 0L,
        )
    }

    // ------------------------------------------------------------------
    // Personal data: favorites / history / playlists (all on-device)
    // ------------------------------------------------------------------

    override fun toggleFavorite(trackId: String) {
        _favorites.value = if (trackId in _favorites.value) {
            _favorites.value - trackId
        } else {
            _favorites.value + trackId
        }
        persistPersonalAsync()
    }

    override fun recordPlay(trackId: String) {
        _playCounts.value = _playCounts.value.toMutableMap().apply {
            this[trackId] = (this[trackId] ?: 0) + 1
        }
        _recentIds.value = (listOf(trackId) + _recentIds.value.filter { it != trackId })
            .take(RECENT_LIMIT)
        persistPersonalAsync()
    }

    override fun createPlaylist(name: String): LocalPlaylist {
        val playlist = LocalPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "未命名歌單" },
            trackIds = emptyList(),
            createdAtEpochMs = System.currentTimeMillis(),
        )
        _playlists.value = _playlists.value + playlist
        persistPersonalAsync()
        return playlist
    }

    override fun deletePlaylist(playlistId: String) {
        _playlists.value = _playlists.value.filter { it.id != playlistId }
        persistPersonalAsync()
    }

    override fun addToPlaylist(playlistId: String, trackId: String) {
        _playlists.value = _playlists.value.map { playlist ->
            // De-duplicated on manual add so a double tap cannot add twice;
            // imported .m3u playlists may still contain repeats.
            if (playlist.id == playlistId && trackId !in playlist.trackIds) {
                playlist.copy(trackIds = playlist.trackIds + trackId)
            } else {
                playlist
            }
        }
        persistPersonalAsync()
    }

    override fun removeFromPlaylist(playlistId: String, trackId: String) {
        _playlists.value = _playlists.value.map { playlist ->
            if (playlist.id == playlistId) {
                val index = playlist.trackIds.indexOf(trackId)
                if (index >= 0) {
                    playlist.copy(
                        trackIds = playlist.trackIds.toMutableList().apply { removeAt(index) }
                    )
                } else {
                    playlist
                }
            } else {
                playlist
            }
        }
        persistPersonalAsync()
    }

    override fun importM3u(name: String, text: String): LocalPlaylist {
        val library = _tracks.value
        // Match keys, most specific first: relative path + file name,
        // display folder + file name, then bare file name.
        val byPath = HashMap<String, Track>()
        val byFileName = HashMap<String, Track>()
        for (track in library) {
            val fileName = track.fileName.lowercase()
            if (fileName.isEmpty()) continue
            byFileName.putIfAbsent(fileName, track)
            val relative = track.relativePath?.trim('/')?.lowercase()
            if (!relative.isNullOrEmpty()) byPath["$relative/$fileName"] = track
            val folder = track.folder.trim('/').lowercase()
            if (folder.isNotEmpty()) byPath.putIfAbsent("$folder/$fileName", track)
        }

        val matchedIds = ArrayList<String>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim().trim('\uFEFF')
            if (line.isEmpty() || line.startsWith("#")) continue
            // Entries may be plain paths, Windows paths or file:// uris.
            val entry = line.replace('\\', '/')
                .removePrefix("file://")
                .substringBefore('?')
                .trim('/')
                .lowercase()
            if (entry.isEmpty()) continue
            val baseName = entry.substringAfterLast('/')
            val match = byPath[entry]
                ?: byPath.entries.firstOrNull { (key, _) ->
                    entry.endsWith("/$key") || key.endsWith("/$entry")
                }?.value
                ?: byFileName[baseName]
            // Unmatched entries are skipped; the playlist keeps the rest
            // in file order, including repeats.
            if (match != null) matchedIds += match.id
        }

        val playlist = LocalPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "匯入的歌單" },
            trackIds = matchedIds,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        _playlists.value = _playlists.value + playlist
        persistPersonalAsync()
        return playlist
    }

    override fun exportM3u(playlistId: String): String {
        val playlist = _playlists.value.firstOrNull { it.id == playlistId } ?: return "#EXTM3U\n"
        val byId = _tracks.value.associateBy { it.id }
        val sb = StringBuilder("#EXTM3U\n")
        for (trackId in playlist.trackIds) {
            val track = byId[trackId] ?: continue
            val seconds = (track.durationMs / 1000).toInt()
            val artist = ArtistName.format(track.artist, track.artistEn)
            sb.append("#EXTINF:").append(seconds).append(',')
                .append(artist).append(" - ").append(track.title).append('\n')
            val relative = track.relativePath?.trim('/')
            val path = when {
                !relative.isNullOrEmpty() -> "$relative/${track.fileName}"
                track.folder.isNotEmpty() -> "${track.folder.trim('/')}/${track.fileName}"
                else -> track.fileName
            }
            sb.append(path).append('\n')
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------
    // Scanning (user-triggered only)
    // ------------------------------------------------------------------

    override suspend fun scanMediaStore() {
        if (_scanProgress.value.running) return
        _scanProgress.value = ScanProgress(running = true)
        try {
            val fresh = withContext(Dispatchers.IO) { queryMediaStoreAudio() }
            _tracks.value = mergeAfterMediaStoreScan(fresh)
            persistLibraryNow()
            _scanProgress.value = ScanProgress(
                scanned = fresh.size,
                found = fresh.size,
                running = false,
                finishedMessage = "掃描完成，共找到 ${fresh.size} 首",
            )
        } catch (e: SecurityException) {
            _scanProgress.value = ScanProgress(
                running = false,
                finishedMessage = "沒有讀取音樂檔案的權限，請先授權後再掃描",
            )
        } catch (e: Throwable) {
            _scanProgress.value = ScanProgress(
                running = false,
                finishedMessage = "掃描失敗：${e.message ?: "未知錯誤"}",
            )
        }
    }

    override suspend fun scanSafFolder(treeUri: Uri) {
        if (_scanProgress.value.running) return
        _scanProgress.value = ScanProgress(running = true)
        try {
            val fresh = withContext(Dispatchers.IO) { walkSafTree(treeUri) }
            _tracks.value = mergeAfterSafScan(treeUri, fresh)
            persistLibraryNow()
            _scanProgress.value = ScanProgress(
                scanned = fresh.size,
                found = fresh.size,
                running = false,
                finishedMessage = "資料夾掃描完成，共找到 ${fresh.size} 首",
            )
        } catch (e: SecurityException) {
            _scanProgress.value = ScanProgress(
                running = false,
                finishedMessage = "沒有讀取這個資料夾的權限，請重新選擇資料夾",
            )
        } catch (e: Throwable) {
            _scanProgress.value = ScanProgress(
                running = false,
                finishedMessage = "掃描失敗：${e.message ?: "未知錯誤"}",
            )
        }
    }

    private fun reportProgress(scanned: Int, found: Int, currentName: String) {
        _scanProgress.value = ScanProgress(
            scanned = scanned,
            found = found,
            currentName = currentName,
            running = true,
        )
    }

    /**
     * Query MediaStore.Audio with no IS_MUSIC restriction, keeping rows whose
     * mime type or extension is a known audio format (ALAC/AC-3 included).
     * A supplementary Files query picks up extensions MediaStore often does
     * not index as audio (.ac3/.eac3/.aiff/.aif).
     */
    private fun queryMediaStoreAudio(): List<Track> {
        val resolver = appContext.contentResolver
        val result = ArrayList<Track>()
        val seenSecondaryKeys = HashSet<String>()

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            projection += MediaStore.Audio.Media.DATA
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Columns added in API 30; querying them on older systems throws.
            projection += "album_artist"
            projection += "disc_number"
            projection += "genre"
        }

        var scanned = 0
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection.toTypedArray(),
            null,
            null,
            null,
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val relativeCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            @Suppress("DEPRECATION")
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val albumArtistCol = cursor.getColumnIndex("album_artist")
            val discCol = cursor.getColumnIndex("disc_number")
            val genreCol = cursor.getColumnIndex("genre")

            while (cursor.moveToNext()) {
                scanned++
                val fileName = cursor.stringOrNull(nameCol) ?: continue
                val mime = cursor.stringOrNull(mimeCol)
                if (!isAudioFile(fileName, mime)) continue

                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                )
                val relativePath = cursor.stringOrNull(relativeCol)
                val folder = when {
                    !relativePath.isNullOrBlank() -> relativePath.trim('/')
                    dataCol >= 0 -> cursor.stringOrNull(dataCol)
                        ?.substringBeforeLast('/', "")?.substringAfterLast('/')
                        ?.takeIf { it.isNotEmpty() } ?: "內部儲存空間"
                    else -> "內部儲存空間"
                }
                val (trackNumber, discFromTrack) = parseTrackColumn(
                    if (trackCol >= 0) cursor.getInt(trackCol) else 0
                )
                val discNumber = (if (discCol >= 0) cursor.getInt(discCol) else 0)
                    .takeIf { it > 0 } ?: discFromTrack
                val rawArtist = cursor.stringOrNull(artistCol).cleanUnknown()
                var (artist, artistEn) = ArtistName.split(rawArtist ?: "未知歌手", null)
                // FLAC: MediaStore often drops the English artist name that
                // Vorbis comments carry. Supplement from the file itself,
                // scoped to FLAC so a full-library scan stays fast.
                val extension = fileName.substringAfterLast('.', "").lowercase()
                if (artistEn == null && extension == "flac") {
                    val tags = readTags(uri, extension)
                    if (tags != null) {
                        val split = ArtistName.split(
                            tags.artist ?: artist, tags.artistEn
                        )
                        artist = split.first
                        artistEn = split.second
                    }
                }
                val albumArtistRaw = cursor.stringOrNull(albumArtistCol).cleanUnknown()
                val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L

                val track = Track(
                    id = uri.toString(),
                    uri = uri.toString(),
                    title = TextConvert.toTraditional(
                        cursor.stringOrNull(titleCol)?.takeIf { it.isNotBlank() }
                            ?: fileName.substringBeforeLast('.')
                    ),
                    artist = artist,
                    artistEn = artistEn,
                    album = TextConvert.toTraditional(
                        cursor.stringOrNull(albumCol).cleanUnknown() ?: "未知專輯"
                    ),
                    albumArtist = albumArtistRaw?.let { ArtistName.split(it, null).first },
                    trackNumber = trackNumber,
                    discNumber = discNumber,
                    durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                    folder = folder,
                    fileName = fileName,
                    sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                    mimeType = mime,
                    year = (if (yearCol >= 0) cursor.getInt(yearCol) else 0)
                        .takeIf { it > 0 },
                    genre = cursor.stringOrNull(genreCol)?.let { TextConvert.toTraditional(it) },
                    artworkUri = if (albumId > 0) {
                        ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                    } else {
                        null
                    },
                    parentUri = null,
                    relativePath = relativePath,
                    addedAtEpochMs = (if (dateAddedCol >= 0) {
                        cursor.getLong(dateAddedCol)
                    } else {
                        0L
                    }) * 1000L,
                )
                result += track
                seenSecondaryKeys += secondaryKey(track)
                if (scanned % PROGRESS_EVERY == 0) {
                    reportProgress(scanned, result.size, fileName)
                }
            }
        }
        reportProgress(scanned, result.size, "")

        // Supplement: extensions MediaStore may index outside Audio.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val extras = queryFilesForExtensions(EXTRA_EXTENSIONS)
            for (track in extras) {
                if (secondaryKey(track) !in seenSecondaryKeys) {
                    result += track
                    seenSecondaryKeys += secondaryKey(track)
                }
            }
        }
        return result
    }

    /** Files-collection lookup for [extensions]; metadata via retriever. */
    private fun queryFilesForExtensions(extensions: Set<String>): List<Track> {
        val resolver = appContext.contentResolver
        val filesUri = MediaStore.Files.getContentUri("external")
        val selection = extensions.joinToString(" OR ") {
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        }
        val args = extensions.map { "%.$it" }.toTypedArray()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val result = ArrayList<Track>()
        runCatching {
            resolver.query(filesUri, projection, selection, args, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val relativeCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    val fileName = cursor.stringOrNull(nameCol) ?: continue
                    if (fileName.substringAfterLast('.', "").lowercase() !in extensions) continue
                    val uri = ContentUris.withAppendedId(filesUri, cursor.getLong(idCol))
                    val relativePath = cursor.stringOrNull(relativeCol)
                    val meta = readRetrieverMetadata(uri)
                    result += buildTrackFromMetadata(
                        tags = readTags(uri, fileName.substringAfterLast('.', "").lowercase()),
                        uri = uri,
                        fileName = fileName,
                        mime = cursor.stringOrNull(mimeCol),
                        sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                        folder = relativePath?.trim('/')?.takeIf { it.isNotEmpty() }
                            ?: "內部儲存空間",
                        parentUri = null,
                        relativePath = relativePath,
                        addedAtEpochMs = (if (dateCol >= 0) cursor.getLong(dateCol) else 0L) * 1000L,
                        meta = meta,
                    )
                }
            }
        }
        return result
    }

    /** Recursive SAF tree walk; metadata from MediaMetadataRetriever. */
    private fun walkSafTree(treeUri: Uri): List<Track> {
        val root = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: throw IllegalStateException("無法開啟選擇的資料夾")
        val rootName = root.name ?: "選擇的資料夾"
        val result = ArrayList<Track>()
        var scanned = 0

        // Iterative DFS carrying the display path relative to the tree root.
        val stack = ArrayDeque<Pair<DocumentFile, String>>()
        stack.addLast(root to rootName)
        while (stack.isNotEmpty()) {
            val (dir, displayPath) = stack.removeLast()
            val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
            for (child in children) {
                val name = child.name ?: continue
                if (child.isDirectory) {
                    stack.addLast(child to "$displayPath/$name")
                } else if (child.isFile) {
                    scanned++
                    val mime = child.type
                    if (!isAudioFile(name, mime)) continue
                    val meta = readRetrieverMetadata(child.uri)
                    result += buildTrackFromMetadata(
                        tags = readTags(child.uri, name.substringAfterLast('.', "").lowercase()),
                        uri = child.uri,
                        fileName = name,
                        mime = mime,
                        sizeBytes = runCatching { child.length() }.getOrDefault(0L),
                        folder = displayPath,
                        parentUri = dir.uri.toString(),
                        relativePath = null,
                        addedAtEpochMs = runCatching { child.lastModified() }.getOrDefault(0L),
                        meta = meta,
                    )
                    if (scanned % PROGRESS_EVERY == 0) {
                        reportProgress(scanned, result.size, name)
                    }
                }
            }
        }
        reportProgress(scanned, result.size, "")
        return result
    }

    private data class RetrieverMetadata(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val durationMs: Long = 0L,
        val trackNumber: Int = 0,
        val discNumber: Int = 1,
        val year: Int? = null,
        val genre: String? = null,
    )

    private fun readRetrieverMetadata(uri: Uri): RetrieverMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            fun extract(key: Int): String? =
                runCatching { retriever.extractMetadata(key) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            val (trackNumber, discFromTrack) = parseTrackText(
                extract(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            )
            val discNumber = extract(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
                ?: discFromTrack
            RetrieverMetadata(
                title = extract(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = extract(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = extract(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = extract(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                durationMs = extract(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L,
                trackNumber = trackNumber,
                discNumber = discNumber,
                year = extract(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    ?.take(4)?.toIntOrNull()?.takeIf { it > 0 },
                genre = extract(MediaMetadataRetriever.METADATA_KEY_GENRE),
            )
        } catch (t: Throwable) {
            RetrieverMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Tags parsed from the file itself (Vorbis comment / ID3 / ilst). */
    private fun readTags(uri: Uri, extension: String): TrackTags? =
        runCatching {
            openByteSource(uri) { source -> TagExtractor.extract(source, extension) }
        }.getOrNull()

    private fun buildTrackFromMetadata(
        tags: TrackTags? = null,
        uri: Uri,
        fileName: String,
        mime: String?,
        sizeBytes: Long,
        folder: String,
        parentUri: String?,
        relativePath: String?,
        addedAtEpochMs: Long,
        meta: RetrieverMetadata,
    ): Track {
        // File tags first (FLAC Vorbis comments in particular), platform
        // retriever as fallback for anything the tags do not carry.
        val (artist, artistEn) = ArtistName.split(
            tags?.artist ?: meta.artist ?: "未知歌手", tags?.artistEn
        )
        return Track(
            id = uri.toString(),
            uri = uri.toString(),
            title = TextConvert.toTraditional(
                tags?.title ?: meta.title ?: fileName.substringBeforeLast('.')
            ),
            artist = artist,
            artistEn = artistEn,
            album = TextConvert.toTraditional(tags?.album ?: meta.album ?: "未知專輯"),
            albumArtist = (tags?.albumArtist ?: meta.albumArtist)
                ?.let { ArtistName.split(it, null).first },
            trackNumber = tags?.trackNumber ?: meta.trackNumber,
            discNumber = tags?.discNumber ?: meta.discNumber,
            durationMs = meta.durationMs,
            folder = folder,
            fileName = fileName,
            sizeBytes = sizeBytes,
            mimeType = mime,
            year = tags?.year ?: meta.year,
            genre = (tags?.genre ?: meta.genre)?.let { TextConvert.toTraditional(it) },
            artworkUri = null,
            parentUri = parentUri,
            relativePath = relativePath,
            addedAtEpochMs = addedAtEpochMs,
        )
    }

    // ---- Merge helpers ----

    private fun secondaryKey(track: Track): String =
        "${track.fileName.lowercase()}|${track.sizeBytes}"

    /** Re-attach cached specs from [previous] onto [fresh] tracks. */
    private fun carryOverSpecs(fresh: List<Track>, previous: List<Track>): List<Track> {
        if (previous.isEmpty()) return fresh
        val specById = previous.filter { it.spec != null }.associate { it.id to it.spec }
        val specByKey = previous.filter { it.spec != null }
            .associate { secondaryKey(it) to it.spec }
        return fresh.map { track ->
            if (track.spec != null) {
                track
            } else {
                val spec = specById[track.id] ?: specByKey[secondaryKey(track)]
                if (spec != null) track.copy(spec = spec) else track
            }
        }
    }

    private fun mergeAfterMediaStoreScan(fresh: List<Track>): List<Track> {
        val previous = _tracks.value
        val safTracks = previous.filter { it.parentUri != null }
        val safKeys = safTracks.map { secondaryKey(it) }.toSet()
        // SAF entry wins for the same physical file (it knows its folder).
        val mediaTracks = carryOverSpecs(
            fresh.filter { secondaryKey(it) !in safKeys },
            previous,
        )
        return mediaTracks + safTracks
    }

    private fun mergeAfterSafScan(treeUri: Uri, fresh: List<Track>): List<Track> {
        val previous = _tracks.value
        val scannedTreeId = treeIdOf(treeUri.toString())
        val kept = previous.filter { track ->
            // Drop stale entries from the tree just rescanned; keep
            // MediaStore tracks and tracks from other SAF trees.
            track.parentUri == null || treeIdOf(track.parentUri) != scannedTreeId
        }
        val freshWithSpecs = carryOverSpecs(fresh, previous)
        val freshKeys = freshWithSpecs.map { secondaryKey(it) }.toSet()
        val freshIds = freshWithSpecs.map { it.id }.toSet()
        val keptDeduped = kept.filter {
            it.id !in freshIds && secondaryKey(it) !in freshKeys
        }
        return keptDeduped + freshWithSpecs
    }

    /** Tree document id embedded in a SAF uri, for same-tree detection. */
    private fun treeIdOf(uriString: String?): String? {
        if (uriString == null) return null
        return runCatching {
            val segments = Uri.parse(uriString).pathSegments
            val index = segments.indexOf("tree")
            if (index >= 0 && index + 1 < segments.size) segments[index + 1] else null
        }.getOrNull()
    }

    private fun isAudioFile(fileName: String, mime: String?): Boolean {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (extension in AUDIO_EXTENSIONS) return true
        val normalizedMime = mime?.lowercase()?.substringBefore(';')?.trim() ?: return false
        return normalizedMime in AUDIO_MIME_TYPES
    }

    /** MediaStore TRACK may encode disc * 1000 + track. */
    private fun parseTrackColumn(raw: Int): Pair<Int, Int> = when {
        raw >= 1000 -> (raw % 1000) to (raw / 1000)
        raw > 0 -> raw to 1
        else -> 0 to 1
    }

    /** Retriever track text like "3", "3/12" or "1-03". */
    private fun parseTrackText(raw: String?): Pair<Int, Int> {
        if (raw.isNullOrBlank()) return 0 to 1
        val cleaned = raw.trim()
        val dashParts = cleaned.split('-')
        if (dashParts.size == 2) {
            val disc = dashParts[0].trim().toIntOrNull()
            val track = dashParts[1].substringBefore('/').trim().toIntOrNull()
            if (disc != null && track != null) return track to disc.coerceAtLeast(1)
        }
        val value = cleaned.substringBefore('/').trim().toIntOrNull() ?: return 0 to 1
        return parseTrackColumn(value)
    }

    private fun String?.cleanUnknown(): String? =
        this?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }

    private fun android.database.Cursor.stringOrNull(column: Int): String? =
        if (column >= 0 && !isNull(column)) getString(column) else null

    // ------------------------------------------------------------------
    // Spec / artwork / dynamic cover / lyrics (all local sources)
    // ------------------------------------------------------------------

    override suspend fun specFor(track: Track): AudioSpec? {
        track.spec?.let { return it }
        _tracks.value.firstOrNull { it.id == track.id }?.spec?.let { return it }
        val spec = withContext(Dispatchers.IO) {
            runCatching {
                openByteSource(Uri.parse(track.uri)) { source ->
                    SpecParser.parse(source, track.extension, track.mimeType)
                }
            }.getOrNull()
        } ?: return null
        _tracks.value = _tracks.value.map {
            if (it.id == track.id) it.copy(spec = spec) else it
        }
        schedulePersistLibrary()
        return spec
    }

    override suspend fun artworkFor(track: Track, maxSizePx: Int): Bitmap? {
        val target = maxSizePx.coerceAtLeast(64)
        return withContext(Dispatchers.IO) {
            // 1) Embedded artwork parsed from the file itself (largest source).
            runCatching {
                openByteSource(Uri.parse(track.uri)) { source ->
                    EmbeddedArtwork.extract(source, track.extension)
                }
            }.getOrNull()?.let { bytes ->
                decodeSampled(bytes, target)?.let { return@withContext it }
            }
            // 2) Platform retriever embedded picture.
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, Uri.parse(track.uri))
                    retriever.embeddedPicture
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()?.let { bytes ->
                decodeSampled(bytes, target)?.let { return@withContext it }
            }
            // 3) MediaStore album art uri, if known.
            track.artworkUri?.let { artworkUri ->
                runCatching {
                    appContext.contentResolver.openInputStream(Uri.parse(artworkUri))
                        ?.use { it.readBytes() }
                }.getOrNull()?.let { bytes ->
                    decodeSampled(bytes, target)?.let { return@withContext it }
                }
            }
            null
        }
    }

    /**
     * Decode [bytes] keeping as much resolution as possible: power-of-two
     * sampling down to just above [maxSizePx], then a high-quality scale to
     * fit. Small images are returned untouched (never upscaled / blurred).
     */
    private fun decodeSampled(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (
            bounds.outWidth / (sampleSize * 2) >= maxSizePx &&
            bounds.outHeight / (sampleSize * 2) >= maxSizePx
        ) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        if (longest <= maxSizePx) return decoded
        val scale = maxSizePx.toFloat() / longest
        val width = (decoded.width * scale).toInt().coerceAtLeast(1)
        val height = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    override suspend fun dynamicCoverFor(track: Track): Uri? {
        return withContext(Dispatchers.IO) {
            val siblings = listSiblings(track)
            if (siblings.isEmpty()) return@withContext null
            val albumNames = setOf(
                track.album.lowercase(),
                TextConvert.toTraditional(track.album).lowercase(),
            )
            val candidates = siblings.filter { sibling ->
                sibling.name != track.fileName &&
                    sibling.extension in VIDEO_EXTENSIONS &&
                    (dynamicCoverPriority(sibling.baseName) != null ||
                        sibling.baseName.lowercase() in albumNames ||
                        TextConvert.toTraditional(sibling.baseName).lowercase() in albumNames)
            }
            candidates.minByOrNull { sibling ->
                dynamicCoverPriority(sibling.baseName) ?: DYNAMIC_ALBUM_NAME_PRIORITY
            }?.uri
        }
    }

    /** cover.* first, then opening.*, then artwork.*; null if not a cover. */
    private fun dynamicCoverPriority(baseName: String): Int? {
        val lower = baseName.lowercase()
        val prefixes = listOf("cover", "opening", "artwork")
        for ((index, prefix) in prefixes.withIndex()) {
            if (lower == prefix) return index
            if (lower.startsWith(prefix)) {
                val next = lower[prefix.length]
                // "cover-art", "cover 1", "cover_2" yes; "coverage" no.
                if (!next.isLetter()) return index
            }
        }
        return null
    }

    override suspend fun lyricsFor(track: Track): Lyrics? {
        return withContext(Dispatchers.IO) {
            val siblings = listSiblings(track)
            val baseName = track.fileName.substringBeforeLast('.')
            // Sidecar priority: .ttml, then .lrc, then embedded lyrics.
            for (extension in listOf("ttml", "lrc")) {
                val sidecar = siblings.firstOrNull { sibling ->
                    sibling.extension == extension &&
                        (sibling.baseName.equals(baseName, ignoreCase = true) ||
                            TextConvert.toTraditional(sibling.baseName)
                                .equals(TextConvert.toTraditional(baseName), ignoreCase = true))
                } ?: continue
                val text = readTextFile(sidecar.uri) ?: continue
                val parsed = runCatching {
                    if (extension == "ttml") {
                        LyricsParser.parseTtml(text)
                    } else {
                        LyricsParser.parseLrc(text)
                    }
                }.getOrNull()
                if (parsed != null && parsed.lines.isNotEmpty()) return@withContext parsed
            }
            runCatching {
                openByteSource(Uri.parse(track.uri)) { source ->
                    EmbeddedLyrics.extract(source, track.extension)
                }
            }.getOrNull()?.takeIf { it.lines.isNotEmpty() }
        }
    }

    /** Read a local text file: UTF-8 first, then UTF-16 / Big5 fallbacks. */
    private fun readTextFile(uri: Uri): String? {
        val bytes = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        // Byte order marks.
        when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() ->
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                return String(bytes, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                return String(bytes, Charsets.UTF_16BE)
        }
        decodeStrict(bytes, Charsets.UTF_8)?.let { return it }
        // UTF-16 without BOM: NUL bytes on one side of most pairs.
        if (looksLikeUtf16(bytes)) {
            val charset = if (bytes.getOrNull(1) == 0.toByte()) {
                Charsets.UTF_16LE
            } else {
                Charsets.UTF_16BE
            }
            decodeStrict(bytes, charset)?.let { return it }
        }
        decodeStrict(bytes, Charset.forName("Big5"))?.let { return it }
        // Last resort: lossy UTF-8 so something readable still shows.
        return String(bytes, Charsets.UTF_8)
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (t: Throwable) {
        null
    }

    private fun looksLikeUtf16(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val sample = minOf(bytes.size, 512)
        var evenNul = 0
        var oddNul = 0
        var pairs = 0
        var i = 0
        while (i + 1 < sample) {
            if (bytes[i] == 0.toByte()) evenNul++
            if (bytes[i + 1] == 0.toByte()) oddNul++
            pairs++
            i += 2
        }
        return pairs > 0 && (evenNul > pairs / 2 || oddNul > pairs / 2)
    }

    // ---- Sibling listing (sidecars / dynamic covers) ----

    private data class Sibling(val name: String, val uri: Uri) {
        val baseName: String get() = name.substringBeforeLast('.')
        val extension: String get() = name.substringAfterLast('.', "").lowercase()
    }

    private fun listSiblings(track: Track): List<Sibling> {
        // SAF tracks know their parent folder document uri.
        track.parentUri?.let { parent ->
            return listSafSiblings(Uri.parse(parent))
        }
        // MediaStore tracks: same RELATIVE_PATH in the Files collection.
        val relativePath = track.relativePath ?: return emptyList()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        return listMediaStoreSiblings(relativePath)
    }

    private fun listSafSiblings(parentUri: Uri): List<Sibling> {
        val resolver = appContext.contentResolver
        val result = ArrayList<Sibling>()
        runCatching {
            val parentDocumentId = DocumentsContract.getDocumentId(parentUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                parentUri, parentDocumentId
            )
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID
                )
                val nameCol = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                )
                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(
                        parentUri, documentId
                    )
                    result += Sibling(name, uri)
                }
            }
        }
        return result
    }

    private fun listMediaStoreSiblings(relativePath: String): List<Sibling> {
        val resolver = appContext.contentResolver
        val filesUri = MediaStore.Files.getContentUri("external")
        val result = ArrayList<Sibling>()
        runCatching {
            resolver.query(
                filesUri,
                arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                ),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relativePath),
                null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val uri = ContentUris.withAppendedId(filesUri, cursor.getLong(idCol))
                    result += Sibling(name, uri)
                }
            }
        }
        return result
    }

    // ---- ByteSource over a content uri ----

    private fun <T> openByteSource(uri: Uri, block: (ByteSource) -> T): T? {
        val descriptor: ParcelFileDescriptor =
            appContext.contentResolver.openFileDescriptor(uri, "r") ?: return null
        return descriptor.use { pfd ->
            // Positional FileChannel reads over the provider's fd; local
            // MediaStore / SAF files are seekable in practice.
            val channel = java.io.FileInputStream(pfd.fileDescriptor).channel
            block(FileChannelByteSource(channel, pfd.statSize))
        }
    }

    private class FileChannelByteSource(
        private val channel: FileChannel,
        private val statSize: Long,
    ) : ByteSource {
        override val size: Long
            get() = runCatching { channel.size() }.getOrNull()
                ?.takeIf { it > 0 } ?: statSize.coerceAtLeast(0L)

        @Synchronized
        override fun read(offset: Long, length: Int): ByteArray {
            if (length <= 0 || offset < 0) return ByteArray(0)
            val buffer = ByteBuffer.allocate(length)
            var position = offset
            while (buffer.hasRemaining()) {
                val read = runCatching { channel.read(buffer, position) }.getOrDefault(-1)
                if (read <= 0) break
                position += read
            }
            val bytes = ByteArray(buffer.position())
            buffer.flip()
            buffer.get(bytes)
            return bytes
        }
    }

    private companion object {
        const val LIBRARY_FILE = "library.json"
        const val PERSONAL_FILE = "personal.json"
        const val RECENT_LIMIT = 100
        const val PROGRESS_EVERY = 50
        const val PERSIST_DEBOUNCE_MS = 2_000L
        const val DYNAMIC_ALBUM_NAME_PRIORITY = 10

        val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")

        // Must formats (FLAC/ALAC/WAV/AIFF/AAC/MP3/Ogg Vorbis/Opus/AC-3/
        // E-AC-3) plus best-effort Should formats (APE/WavPack/WMA/DTS/
        // DSD .dsf/.dff). SACD ISO, DRM and streaming are not supported.
        val AUDIO_EXTENSIONS = setOf(
            "flac", "m4a", "mp4", "wav", "aiff", "aif", "aac", "mp3",
            "ogg", "oga", "opus", "ac3", "eac3",
            "ape", "wv", "wma", "dts", "dsf", "dff",
        )

        /**
         * Extensions MediaStore often does not index in the Audio
         * collection; supplemented from the Files collection by name.
         * (.mp4/.m4a/.aac/.mp3 stay Audio-only so music videos in Files
         * are not mistaken for tracks.)
         */
        val EXTRA_EXTENSIONS = setOf(
            "flac", "ac3", "eac3", "aiff", "aif",
            "ape", "wv", "wma", "dts", "dsf", "dff",
        )

        val AUDIO_MIME_TYPES = setOf(
            "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac", "audio/mp4a-latm",
            "audio/alac", "audio/x-alac", "audio/flac", "audio/x-flac",
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave",
            "audio/aiff", "audio/x-aiff", "audio/mpeg", "audio/mp3",
            "audio/ogg", "audio/opus", "audio/ac3", "audio/eac3",
            "audio/vnd.dolby.dd-raw", "audio/vnd.dolby.ec3",
            "audio/x-ape", "audio/ape", "audio/x-wavpack", "audio/wavpack",
            "audio/x-ms-wma", "audio/wma", "audio/vnd.dts", "audio/dts",
            "audio/x-dsf", "audio/dsf", "audio/x-dff", "audio/dff",
        )

        val VIDEO_EXTENSIONS = setOf("mp4", "mov", "webm")
    }
}
