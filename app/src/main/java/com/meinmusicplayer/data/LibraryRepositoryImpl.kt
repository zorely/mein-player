package com.meinmusicplayer.data

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.meinmusicplayer.meta.AudioAnalysisResult
import com.meinmusicplayer.meta.AudioAnalyzer
import com.meinmusicplayer.meta.ByteSource
import com.meinmusicplayer.meta.EmbeddedArtwork
import com.meinmusicplayer.meta.EmbeddedLyrics
import com.meinmusicplayer.meta.LyricsParser
import com.meinmusicplayer.meta.MpeghDemux
import com.meinmusicplayer.meta.readCapped
import com.meinmusicplayer.meta.SpecParser
import com.meinmusicplayer.meta.TagExtractor
import com.meinmusicplayer.meta.TrackTags
import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.LocalPlaylist
import com.meinmusicplayer.model.Lyrics
import com.meinmusicplayer.model.ScanProgress
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.model.TrackDeleteResult
import com.meinmusicplayer.util.ArtistName
import com.meinmusicplayer.util.TextConvert
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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

    private val _lastPlayedAt = MutableStateFlow<Map<String, Long>>(emptyMap())
    override val lastPlayedAt: StateFlow<Map<String, Long>> = _lastPlayedAt.asStateFlow()

    private val _recentIds = MutableStateFlow<List<String>>(emptyList())
    override val recentIds: StateFlow<List<String>> = _recentIds.asStateFlow()

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    override val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    /** Tracks removed from the library (file kept); excluded from scans. */
    private val _hiddenIds = MutableStateFlow<Set<String>>(emptySet())

    // Artwork/spec loading gates: a fast scroll must not open hundreds of
    // files at once (that was the main scroll-jank source with 939 tracks).
    private val artworkSemaphore = Semaphore(4)
    private val specSemaphore = Semaphore(3)
    private val artworkMemory: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(8192)
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val specMemory = ConcurrentHashMap<String, AudioSpec>()
    private val pendingSpecUpdates = ConcurrentHashMap<String, AudioSpec>()
    // E-AC-3 specs cached before JOC detection covered mp4a/dec3 may
    // wrongly say isAtmos=false forever; reparse those once per session.
    private val atmosRechecked = ConcurrentHashMap.newKeySet<String>()
    private var specFlushJob: Job? = null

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
                    _tracks.value = normalizeArtistEn(list.mapNotNull { it.asJsonObject()?.let(::trackFromJson) })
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
                        _lastPlayedAt.value = root["lastPlayedAt"].asJsonObject().orEmpty()
                            .mapNotNull { (k, v) ->
                                val n = (v as? Number)?.toLong() ?: return@mapNotNull null
                                k to n
                            }.toMap()
                        _recentIds.value = root["recentIds"].asJsonList().orEmpty()
                            .mapNotNull { it as? String }.take(RECENT_LIMIT)
                        _playlists.value = root["playlists"].asJsonList().orEmpty()
                            .mapNotNull { it.asJsonObject()?.let(::playlistFromJson) }
                        _hiddenIds.value = root["hiddenIds"].asJsonList().orEmpty()
                            .mapNotNull { it as? String }.toSet()
                        if (_hiddenIds.value.isNotEmpty()) {
                            _tracks.value = _tracks.value.filter { it.id !in _hiddenIds.value }
                        }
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
        val lastPlayed = _lastPlayedAt.value
        val recent = _recentIds.value
        val playlists = _playlists.value
        val hiddenIds = _hiddenIds.value
        scope.launch {
            persistMutex.withLock {
                runCatching {
                    val root = mapOf(
                        "version" to 1L,
                        "favorites" to favorites.toList(),
                        "playCounts" to counts.mapValues { it.value.toLong() },
                        "lastPlayedAt" to lastPlayed,
                        "recentIds" to recent,
                        "playlists" to playlists.map(::playlistToJson),
                        "hiddenIds" to hiddenIds.toList(),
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
        "composer" to track.composer,
        "comment" to track.comment,
        "releaseDate" to track.releaseDate,
        "spec" to track.spec?.let(::specToJson),
        "artworkUri" to track.artworkUri,
        "parentUri" to track.parentUri,
        "relativePath" to track.relativePath,
        "addedAtEpochMs" to track.addedAtEpochMs,
        "modifiedAtEpochMs" to track.modifiedAtEpochMs,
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
            composer = map.jsonString("composer"),
            comment = map.jsonString("comment"),
            releaseDate = map.jsonString("releaseDate"),
            spec = map["spec"].asJsonObject()?.let(::specFromJson),
            artworkUri = map.jsonString("artworkUri"),
            parentUri = map.jsonString("parentUri"),
            relativePath = map.jsonString("relativePath"),
            addedAtEpochMs = map.jsonLong("addedAtEpochMs") ?: 0L,
            modifiedAtEpochMs = map.jsonLong("modifiedAtEpochMs") ?: 0L,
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
        "is360RA" to spec.is360RA,
        "mpegHProfileLevel" to spec.mpegHProfileLevel?.toLong(),
        "mpegHChannelLayout" to spec.mpegHChannelLayout?.toLong(),
        "objectCount" to spec.objectCount?.toLong(),
        "isItunesPurchase" to spec.isItunesPurchase,
        "isAppleDigitalMaster" to spec.isAppleDigitalMaster,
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
        is360RA = map.jsonBoolean("is360RA") ?: false,
        mpegHProfileLevel = map.jsonInt("mpegHProfileLevel"),
        mpegHChannelLayout = map.jsonInt("mpegHChannelLayout"),
        objectCount = map.jsonInt("objectCount"),
        isItunesPurchase = map.jsonBoolean("isItunesPurchase") ?: false,
        isAppleDigitalMaster = map.jsonBoolean("isAppleDigitalMaster") ?: false,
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

    override fun removeFromLibrary(trackId: String) {
        _hiddenIds.value = _hiddenIds.value + trackId
        _tracks.value = _tracks.value.filter { it.id != trackId }
        _favorites.value = _favorites.value - trackId
        _recentIds.value = _recentIds.value.filter { it != trackId }
        _playlists.value = _playlists.value.map {
            it.copy(trackIds = it.trackIds.filter { id -> id != trackId })
        }
        persistPersonalAsync()
        schedulePersistLibrary()
    }

    override suspend fun deleteTrackFile(track: Track): TrackDeleteResult =
        withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
                ?: return@withContext TrackDeleteResult.Failed("檔案路徑無效")
            try {
                val deleted = when (uri.scheme) {
                    "file" -> uri.path?.let { File(it).delete() } ?: false
                    else -> {
                        val rows = appContext.contentResolver.delete(uri, null, null)
                        if (rows > 0) true
                        else if (track.parentUri != null) {
                            // SAF document: needs write grant on the tree.
                            DocumentsContract.deleteDocument(appContext.contentResolver, uri)
                        } else false
                    }
                }
                if (deleted) {
                    removeFromLibrary(track.id)
                    TrackDeleteResult.Deleted
                } else {
                    TrackDeleteResult.Failed("系統不允許刪除這個檔案")
                }
            } catch (e: android.app.RecoverableSecurityException) {
                // Android 10: user consent via the exception's action.
                TrackDeleteResult.NeedsConsent(e.userAction.actionIntent.intentSender)
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= 30 && uri.scheme == "content") {
                    // Android 11+: ask the system for delete consent.
                    val sender = MediaStore.createDeleteRequest(
                        appContext.contentResolver, listOf(uri)
                    ).intentSender
                    TrackDeleteResult.NeedsConsent(sender)
                } else {
                    TrackDeleteResult.Failed("沒有刪除這個檔案的權限")
                }
            } catch (e: Exception) {
                TrackDeleteResult.Failed(e.message ?: "刪除失敗")
            }
        }

    override fun recordPlay(trackId: String) {
        _playCounts.value = _playCounts.value.toMutableMap().apply {
            this[trackId] = (this[trackId] ?: 0) + 1
        }
        _lastPlayedAt.value = _lastPlayedAt.value + (trackId to System.currentTimeMillis())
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

    override suspend fun scanMediaStore(silent: Boolean) {
        if (_scanProgress.value.running) return
        _scanProgress.value = ScanProgress(running = true)
        try {
            val fresh = withContext(Dispatchers.IO) { queryMediaStoreAudio() }
            _tracks.value = normalizeArtistEn(mergeAfterMediaStoreScan(fresh))
            persistLibraryNow()
            _scanProgress.value = ScanProgress(
                scanned = fresh.size,
                found = fresh.size,
                running = false,
                finishedMessage = if (silent) null else "掃描完成，共找到 ${fresh.size} 首",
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
            _tracks.value = normalizeArtistEn(mergeAfterSafScan(treeUri, fresh))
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
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        // minSdk 31 (Android 12): RELATIVE_PATH and the API-30 columns
        // below are always available.
        projection += MediaStore.MediaColumns.RELATIVE_PATH
        projection += "album_artist"
        projection += "disc_number"
        projection += "genre"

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
            val dateModifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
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
                // MediaStore often drops the English artist name that the
                // file tags carry (ALAC/M4A included). Supplement from the
                // file itself when the artist name is CJK and no English
                // name came from MediaStore.
                val extension = fileName.substringAfterLast('.', "").lowercase()
                if (artistEn == null && extension in TAG_EXTENSIONS &&
                    artist.any { it.code in 0x4E00..0x9FFF }
                ) {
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
                    modifiedAtEpochMs = (if (dateModifiedCol >= 0) {
                        cursor.getLong(dateModifiedCol)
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
        run {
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
            MediaStore.MediaColumns.DATE_MODIFIED,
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
                val modifiedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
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
                        modifiedAtEpochMs = (if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L) * 1000L,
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
                        modifiedAtEpochMs = runCatching { child.lastModified() }.getOrDefault(0L),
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
        modifiedAtEpochMs: Long = 0L,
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
            composer = tags?.composer?.let { TextConvert.toTraditional(it) },
            comment = tags?.comment?.let { TextConvert.toTraditional(it) },
            releaseDate = tags?.releaseDate,
            artworkUri = null,
            parentUri = parentUri,
            relativePath = relativePath,
            addedAtEpochMs = addedAtEpochMs,
            modifiedAtEpochMs = modifiedAtEpochMs,
        )
    }

    /**
     * If any track of an artist carries an English name, every track of
     * that artist shows it, so list/album/player/notification agree.
     */
    private fun normalizeArtistEn(tracks: List<Track>): List<Track> {
        val enByArtist = HashMap<String, String>()
        for (track in tracks) {
            val en = track.artistEn?.takeIf { it.isNotBlank() } ?: continue
            // Key by the track artist ONLY. Keying by albumArtist too
            // leaked another singer's English name onto the album
            // artist (陳慧琳 shown as "Sum Mei & Siu Yee").
            enByArtist.putIfAbsent(track.artist.trim().lowercase(), en)
        }
        if (enByArtist.isEmpty()) return tracks
        return tracks.map { track ->
            if (!track.artistEn.isNullOrBlank()) track
            else enByArtist[track.artist.trim().lowercase()]
                ?.let { track.copy(artistEn = it) } ?: track
        }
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
        return (mediaTracks + safTracks).filter { it.id !in _hiddenIds.value }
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
        return (keptDeduped + freshWithSpecs).filter { it.id !in _hiddenIds.value }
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
        val cached = track.spec ?: specMemory[track.id]
            ?: _tracks.value.firstOrNull { it.id == track.id }?.spec
        if (cached != null) {
            val staleAtmos = cached.codec == "E-AC-3" && !cached.isAtmos &&
                atmosRechecked.add(track.id)
            if (!staleAtmos) {
                specMemory[track.id] = cached
                return cached
            }
            specMemory.remove(track.id)
        }
        // Bounded concurrency + memory cache. Crucially, completing one
        // spec no longer rewrites the whole track list (that recomposed
        // and re-sorted the library for every visible row); updates are
        // batched and flushed once.
        val spec = specSemaphore.withPermit {
            specMemory[track.id]?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                runCatching {
                    openByteSource(Uri.parse(track.uri)) { source ->
                        SpecParser.parse(source, track.extension, track.mimeType)
                    }
                }.getOrNull()
            }
        } ?: return null
        specMemory[track.id] = spec
        pendingSpecUpdates[track.id] = spec
        scheduleSpecFlush()
        return spec
    }

    private fun scheduleSpecFlush() {
        specFlushJob?.cancel()
        specFlushJob = scope.launch {
            delay(SPEC_FLUSH_MS)
            if (pendingSpecUpdates.isEmpty()) return@launch
            val updates = HashMap(pendingSpecUpdates)
            pendingSpecUpdates.keys.removeAll(updates.keys)
            var changed = false
            val merged = _tracks.value.map { track ->
                val spec = updates[track.id]
                if (spec != null && track.spec != spec) {
                    changed = true
                    track.copy(spec = spec)
                } else {
                    track
                }
            }
            if (changed) {
                _tracks.value = merged
                persistLibraryNow()
            }
        }
    }

    override suspend fun artworkFor(track: Track, maxSizePx: Int): Bitmap? {
        val target = maxSizePx.coerceAtLeast(64)
        val bucket = if (target <= 320) "s" else "l"
        val key = track.id + "#" + bucket
        artworkMemory.get(key)?.let { return it }
        return artworkSemaphore.withPermit {
            artworkMemory.get(key)?.let { return@withPermit it }
            val bitmap = withContext(Dispatchers.IO) { loadArtwork(track, target, key) }
            if (bitmap != null) artworkMemory.put(key, bitmap)
            bitmap
        }
    }

    /**
     * Cover loading, cheapest first: disk thumbnail cache, then the
     * system MediaStore thumbnail for list sizes, then embedded artwork
     * parsed from the file (large sizes / SAF files), retriever, album
     * art uri. Decoded results are written back to the disk cache so a
     * cold start scrolls without re-opening every audio file.
     */
    private fun loadArtwork(track: Track, target: Int, key: String): Bitmap? {
        val diskFile = artworkDiskFile(key)
        if (diskFile.isFile) {
            decodeSampledFile(diskFile, target)?.let { return it }
        }
        var bitmap: Bitmap? = null
        if (target <= 512) {
            bitmap = runCatching {
                appContext.contentResolver.loadThumbnail(
                    Uri.parse(track.uri), Size(target, target), null,
                )
            }.getOrNull()
        }
        if (bitmap == null) {
            bitmap = runCatching {
                openByteSource(Uri.parse(track.uri)) { source ->
                    EmbeddedArtwork.extract(source, track.extension)
                }
            }.getOrNull()?.let { decodeSampled(it, target) }
        }
        if (bitmap == null) {
            bitmap = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, Uri.parse(track.uri))
                    retriever.embeddedPicture
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()?.let { decodeSampled(it, target) }
        }
        if (bitmap == null) {
            bitmap = track.artworkUri?.let { artworkUri ->
                runCatching {
                    appContext.contentResolver.openInputStream(Uri.parse(artworkUri))
                        ?.use { it.readBytes() }
                }.getOrNull()?.let { decodeSampled(it, target) }
            }
        }
        if (bitmap != null) writeArtworkDiskCache(diskFile, bitmap)
        return bitmap
    }

    private fun artworkDiskFile(key: String): File {
        val dir = File(appContext.cacheDir, "artwork-v103")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.jpg")
    }

    private fun writeArtworkDiskCache(file: File, bitmap: Bitmap) {
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            pruneArtworkDiskCache(file.parentFile)
        }
    }

    private fun pruneArtworkDiskCache(dir: File?) {
        if (dir == null) return
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= ARTWORK_DISK_LIMIT_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= ARTWORK_DISK_LIMIT_BYTES) break
            total -= file.length()
            file.delete()
        }
    }

    private fun decodeSampledFile(file: File, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (
            bounds.outWidth / (sampleSize * 2) >= maxSizePx &&
            bounds.outHeight / (sampleSize * 2) >= maxSizePx
        ) {
            sampleSize *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        )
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

    private data class DynamicCoverSearch(
        val chosen: Sibling?,
        val reason: String,
        val siblingCount: Int,
        val videoNames: List<String>,
        val searchedPaths: List<String>,
    )

    private fun searchDynamicCover(rawTrack: Track, preferTall: Boolean = false): DynamicCoverSearch {
        val track = resolvedTrack(rawTrack)
        val searched = ArrayList<String>()
        // Same folder first; album parent folder as fallback (animated
        // artwork sometimes sits one level above the disc folder).
        val siblingSets = ArrayList<List<Sibling>>()
        siblingSets += listSiblings(track)
        searched += track.relativePath ?: track.parentUri ?: "(無路徑資訊)"
        val parentPath = track.relativePath?.trim('/')?.substringBeforeLast('/', "")
            ?.takeIf { it.isNotEmpty() && it != track.relativePath?.trim('/') }
        if (parentPath != null) {
            siblingSets += listMediaStoreSiblings(parentPath)
            searched += parentPath
        }
        var siblingCount = 0
        val allVideos = ArrayList<Sibling>()
        for (siblings in siblingSets) {
            siblingCount += siblings.size
            val videos = siblings.filter {
                it.name != track.fileName && it.extension in VIDEO_EXTENSIONS
            }
            allVideos += videos
            if (videos.isEmpty()) continue
            val knownNames = setOf(
                track.album, track.title,
                track.fileName.substringBeforeLast('.'),
            ).flatMap {
                listOf(it.lowercase(), TextConvert.toTraditional(it).lowercase())
            }.toSet()
            val named = videos.filter { sibling ->
                dynamicCoverPriority(sibling.baseName, preferTall) != null ||
                    sibling.baseName.lowercase() in knownNames ||
                    TextConvert.toTraditional(sibling.baseName).lowercase() in knownNames
            }
            when {
                named.isNotEmpty() -> {
                    val chosen = named.minByOrNull { sibling ->
                        dynamicCoverPriority(sibling.baseName, preferTall) ?: DYNAMIC_ALBUM_NAME_PRIORITY
                    }
                    return DynamicCoverSearch(chosen, "命名命中", siblingCount,
                        allVideos.map { it.name }, searched)
                }
                // One lone video beside the album tracks is the animated
                // cover in practice; several means music videos, skip.
                videos.size == 1 -> return DynamicCoverSearch(
                    videos.first(), "同資料夾唯一影片", siblingCount,
                    allVideos.map { it.name }, searched)
                else -> return DynamicCoverSearch(
                    null, "同資料夾有多支影片且命名未命中，避免誤播 MV",
                    siblingCount, allVideos.map { it.name }, searched)
            }
        }
        val reason = when {
            siblingCount == 0 -> "同資料夾查不到任何檔案（權限或路徑問題）"
            allVideos.isEmpty() -> "同資料夾沒有 mp4/mov/webm/m4v 影片"
            else -> "未命中"
        }
        return DynamicCoverSearch(null, reason, siblingCount,
            allVideos.map { it.name }, searched)
    }

    override suspend fun dynamicCoverFor(track: Track, preferTall: Boolean): Uri? =
        withContext(Dispatchers.IO) { searchDynamicCover(track, preferTall).chosen?.uri }

    override suspend fun dynamicCoverDiagnostic(rawTrack: Track): String =
        withContext(Dispatchers.IO) {
            val track = resolvedTrack(rawTrack)
            val result = searchDynamicCover(track, preferTall = false)
            val tallResult = searchDynamicCover(track, preferTall = true)
            val videoPermission = if (Build.VERSION.SDK_INT >= 33) {
                val granted = appContext.checkSelfPermission(
                    android.Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) "已授權" else "未授權（查不到影片）"
            } else "舊版儲存權限"
            buildString {
                appendLine("歌曲：${track.title}")
                appendLine("檔案：${track.fileName}")
                appendLine("資料夾：${track.relativePath ?: track.parentUri ?: "未知"}")
                appendLine("影片權限 READ_MEDIA_VIDEO：$videoPermission")
                appendLine("搜尋路徑：${result.searchedPaths.joinToString("、")}")
                appendLine("同資料夾檔案數：${result.siblingCount}")
                appendLine("找到的影片：${result.videoNames.ifEmpty { listOf("（無）") }.joinToString("、")}")
                appendLine("選用（方形）：${result.chosen?.name ?: "（無）"}")
                appendLine("選用（直式）：${tallResult.chosen?.name ?: "（無）"}")
                append("結果：${result.reason}")
            }
        }

    /**
     * Animated-cover name score (lower wins). Apple-style sidecars are
     * exactly square_animated_artwork / tall_animated_artwork; the old
     * prefix-only rule missed those (animated is not at the start), and
     * with two videos present the search gave up entirely.
     */
    private fun dynamicCoverPriority(baseName: String, preferTall: Boolean = false): Int? {
        val lower = baseName.lowercase()
        val preferred = if (preferTall) "tall_animated_artwork" else "square_animated_artwork"
        val other = if (preferTall) "square_animated_artwork" else "tall_animated_artwork"
        return when {
            lower == preferred -> 0
            lower == other -> 1
            lower.contains("animated_artwork") -> 2
            lower.contains("animated") || lower.contains("動態封面") -> 3
            lower.contains("motion") -> 4
            lower == "cover" || lower == "artwork" || lower == "front" ||
                lower == "albumart" || lower == "封面" -> 5
            lower.startsWith("cover") || lower.startsWith("artwork") ||
                lower.startsWith("opening") || lower.startsWith("loop") ||
                lower.startsWith("dynamic") || lower.startsWith("封面") -> 6
            else -> null
        }
    }

    // Parsed-lyrics cache: player page and lyrics page both ask, and
    // every track change used to re-query MediaStore siblings, re-read
    // and re-parse the sidecar (slow lyric display). Empty = no lyrics.
    private val lyricsCache = java.util.concurrent.ConcurrentHashMap<String, Lyrics>()

    override suspend fun lyricsFor(track: Track): Lyrics? {
        lyricsCache[track.id]?.let { return it.takeIf { l -> l.lines.isNotEmpty() } }
        val result = withContext(Dispatchers.IO) {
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
        if (lyricsCache.size > 128) lyricsCache.clear()
        lyricsCache[track.id] = result ?: Lyrics(emptyList(), "")
        return result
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

    /**
     * Older cached tracks may lack fileName/relativePath/parentUri
     * (diagnostic showed empty file + unknown folder), which made the
     * dynamic-cover search give up with no path at all. Re-resolve
     * name + relative path live from the track uri (and, failing
     * that, by display name in the Files collection) so a manual
     * re-fetch can still find same-folder artwork.
     */
    private fun resolvedTrack(track: Track): Track {
        if (track.fileName.isNotBlank() &&
            (!track.relativePath.isNullOrBlank() || !track.parentUri.isNullOrBlank())
        ) return track
        var name = track.fileName
        var relative = track.relativePath?.takeIf { it.isNotBlank() }
        val resolver = appContext.contentResolver
        runCatching {
            resolver.query(
                Uri.parse(track.uri),
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                ),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    if (name.isBlank()) {
                        name = cursor.getString(0) ?: name
                    }
                    if (relative.isNullOrBlank()) {
                        relative = cursor.getString(1)?.takeIf { it.isNotBlank() }
                    }
                }
            }
        }
        if (relative.isNullOrBlank() && name.isNotBlank()) {
            runCatching {
                resolver.query(
                    MediaStore.Files.getContentUri("external"),
                    arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                    arrayOf(name), null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        relative = cursor.getString(0)?.takeIf { it.isNotBlank() }
                    }
                }
            }
        }
        if (relative.isNullOrBlank() && track.folder.isNotBlank()) {
            relative = track.folder
        }
        if (name == track.fileName && relative == track.relativePath) return track
        return track.copy(fileName = name, relativePath = relative)
    }

    // ---- Sibling listing (sidecars / dynamic covers) ----

    private data class Sibling(val name: String, val uri: Uri) {
        val baseName: String get() = name.substringBeforeLast('.')
        val extension: String get() = name.substringAfterLast('.', "").lowercase()
    }

    private fun listSiblings(rawTrack: Track): List<Sibling> {
        val track = resolvedTrack(rawTrack)
        // SAF tracks know their parent folder document uri.
        track.parentUri?.let { parent ->
            return listSafSiblings(Uri.parse(parent))
        }
        // MediaStore tracks: same RELATIVE_PATH in the Files collection.
        val relativePath = track.relativePath ?: return emptyList()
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
        val result = ArrayList<Sibling>()
        val seenNames = HashSet<String>()
        // Files covers sidecars; Video covers animated-cover clips that
        // MediaStore indexes as video rather than generic files.
        val collections = listOf(
            MediaStore.Files.getContentUri("external"),
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        )
        for (collection in collections) {
            runCatching {
                resolver.query(
                    collection,
                    arrayOf(
                        MediaStore.MediaColumns._ID,
                        MediaStore.MediaColumns.DISPLAY_NAME,
                    ),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?)",
                    arrayOf(relativePath.trim('/'), relativePath.trim('/') + "/"),
                    null,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(
                        MediaStore.MediaColumns.DISPLAY_NAME
                    )
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol) ?: continue
                        if (!seenNames.add(name.lowercase())) continue
                        val uri = ContentUris.withAppendedId(
                            collection, cursor.getLong(idCol)
                        )
                        result += Sibling(name, uri)
                    }
                }
            }
        }
        return result
    }


    override suspend fun trackTagsFor(track: Track): TrackTags? =
        withContext(Dispatchers.IO) { readTags(Uri.parse(track.uri), track.extension) }

    override suspend fun artworkInfoFor(track: Track): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = openByteSource(Uri.parse(track.uri)) { source ->
                EmbeddedArtwork.extract(source, track.extension)
            } ?: run {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, Uri.parse(track.uri))
                    retriever.embeddedPicture
                } finally {
                    runCatching { retriever.release() }
                }
            } ?: return@runCatching null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val format = when {
                bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "JPEG"
                bytes.size > 4 && bytes[1] == 'P'.code.toByte() -> "PNG"
                bytes.size > 4 && bytes[0] == 'R'.code.toByte() -> "WebP"
                else -> opts.outMimeType?.substringAfter('/')?.uppercase() ?: "圖片"
            }
            if (opts.outWidth > 0) {
                "${opts.outWidth}x${opts.outHeight} $format 已嵌入專輯封面 (${bytes.size} 位元組)"
            } else {
                "$format 已嵌入專輯封面 (${bytes.size} 位元組)"
            }
        }.getOrNull()
    }

    /**
     * Decode the whole file locally and measure it. Prefers the built-in
     * FFmpeg software decoder (same path playback uses for ALAC, whose
     * platform decoder is unreliable/absent); falls back to MediaCodec for
     * codecs FFmpeg does not cover; MPEG-H/360RA uses the bundled
     * decoders (libmpegh 24/32-bit or Fraunhofer, per settings). Returns null
     * (honestly) only when neither can decode the file.
     */
    override suspend fun analyzeAudio(track: Track): AudioAnalysisResult? =
        withContext(Dispatchers.IO) {
            // MPEG-H/360RA: neither FFmpeg nor the platform codec can
            // decode it. Analysis follows the same decoder setting as
            // playback: libmpegh (native 24/32-bit) when chosen, else
            // Fraunhofer; the other decoder stays as fallback.
            if (track.spec?.is360RA == true) {
                val prefs = appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
                val choice = prefs.getString("mpegh_decoder", "libmpegh") ?: "libmpegh"
                val pcmBits = if (prefs.getInt("mpegh_pcm_bits", 32) == 24) 24 else 32
                val libFirst = choice != "fraunhofer"
                // No silent fallback: if the chosen decoder fails, the
                // result label must say so and why.
                var firstError: String? = null
                val primary = runCatching { decodeAndAnalyzeMpegh(track, libFirst, pcmBits) }
                    .onFailure { firstError = it.message ?: it.javaClass.simpleName }
                    .getOrNull()
                if (primary == null && firstError == null) {
                    firstError = if (libFirst) {
                        if (!com.meinmusicplayer.playback.LibMpeghLibrary.isAvailable)
                            "libmpegh 原生庫未載入" else "libmpegh 未解出取樣"
                    } else "Fraunhofer 未解出取樣"
                }
                primary ?: runCatching { decodeAndAnalyzeMpegh(track, !libFirst, pcmBits) }
                    .getOrNull()?.let { fallback ->
                        val chosen = if (libFirst) "libmpegh" else "Fraunhofer"
                        fallback.copy(
                            decodeFormatLabel =
                                (fallback.decodeFormatLabel ?: "") +
                                    "（備援：$chosen 分析失敗" +
                                    (firstError?.let { "，$it" } ?: "") + "）",
                        )
                    }
                    ?: runCatching { decodeAndAnalyzeFfmpeg(track) }.getOrNull()
                    ?: runCatching { decodeAndAnalyze(track) }.getOrNull()
            } else {
                runCatching { decodeAndAnalyzeFfmpeg(track) }.getOrNull()
                    ?: runCatching { decodeAndAnalyze(track) }.getOrNull()
            }
        }

    /**
     * MPEG-H (360RA) analysis: demux the mha1/mhm1 sample table locally
     * and decode every sample (stereo render like playback), feeding the
     * PCM into the same analyzer as every other format. libmpegh keeps
     * its native 24/32-bit depth (handed over as float32, exact for
     * 24-bit); Fraunhofer outputs 16-bit PCM.
     */
    private fun decodeAndAnalyzeMpegh(
        track: Track,
        useLibMpegh: Boolean,
        pcmBits: Int,
    ): AudioAnalysisResult? {
        if (useLibMpegh) {
            if (!com.meinmusicplayer.playback.LibMpeghLibrary.isAvailable) return null
        } else if (!runCatching {
                androidx.media3.decoder.mpegh.MpeghLibrary.isAvailable()
            }.getOrDefault(false)
        ) return null
        return openByteSource(Uri.parse(track.uri)) { source ->
            val mpegh = MpeghDemux.parse(source) ?: return@openByteSource null
            val mime = if (mpegh.sampleEntryType == "mha1") {
                androidx.media3.common.MimeTypes.AUDIO_MPEGH_MHA1
            } else {
                androidx.media3.common.MimeTypes.AUDIO_MPEGH_MHM1
            }
            val format = androidx.media3.common.Format.Builder()
                .setSampleMimeType(mime)
                .setChannelCount(2)
                .setSampleRate(if (mpegh.sampleRateHz > 0) mpegh.sampleRateHz else 48000)
                .setInitializationData(
                    mpegh.mhaConfig?.let { listOf(it) } ?: emptyList()
                )
                .build()
            val libDecoder = if (useLibMpegh) runCatching {
                com.meinmusicplayer.playback.LibMpeghDecoder(format, pcmBits, 16, 16)
            }.getOrNull() ?: return@openByteSource null else null
            val fraunhoferDecoder = if (useLibMpegh) null else
                androidx.media3.decoder.mpegh.MpeghDecoder(format, 16, 16)
            try {
                var analyzer: AudioAnalyzer? = null
                var sampleIndex = 0
                var inputDone = false
                var outputDone = false
                val deadline = System.currentTimeMillis() + 10 * 60 * 1000L
                while (!outputDone && System.currentTimeMillis() < deadline) {
                    var progressed = false
                    if (!inputDone) {
                        // Branch on the chosen decoder, not on null:
                        // dequeue returns null when buffers are exhausted,
                        // and an Elvis chain would fall into the null
                        // other decoder (the analysis NPE).
                        val input = if (libDecoder != null) {
                            libDecoder.dequeueInputBuffer()
                        } else {
                            fraunhoferDecoder!!.dequeueInputBuffer()
                        }
                        if (input != null) {
                            progressed = true
                            val eos = sampleIndex >= mpegh.samples.size
                            if (eos) {
                                input.clear()
                                input.addFlag(
                                    androidx.media3.common.C.BUFFER_FLAG_END_OF_STREAM
                                )
                            } else {
                                val (offset, size) = mpegh.samples[sampleIndex]
                                val bytes = source.readCapped(offset, size.toLong())
                                input.ensureSpaceForWrite(bytes.size)
                                val buffer = input.data!!
                                buffer.clear()
                                buffer.put(bytes)
                                buffer.flip()
                                input.timeUs = if (track.durationMs > 0 &&
                                    mpegh.samples.isNotEmpty()
                                ) {
                                    track.durationMs * 1000L * sampleIndex /
                                        mpegh.samples.size
                                } else 0L
                                sampleIndex++
                            }
                            if (libDecoder != null) libDecoder.queueInputBuffer(input)
                            else fraunhoferDecoder!!.queueInputBuffer(input)
                            if (eos) inputDone = true
                        }
                    }
                    val output = if (libDecoder != null) {
                        libDecoder.dequeueOutputBuffer()
                    } else {
                        fraunhoferDecoder!!.dequeueOutputBuffer()
                    }
                    if (output != null) {
                        progressed = true
                        if (output.isEndOfStream) {
                            outputDone = true
                        } else if (!output.shouldBeSkipped) {
                            val sampleRate = libDecoder?.outSampleRate
                                ?: fraunhoferDecoder!!.sampleRate
                            val channels = (libDecoder?.outChannels
                                ?: fraunhoferDecoder!!.channelCount).coerceAtLeast(1)
                            if (analyzer == null && sampleRate > 0) {
                                val expected = if (track.durationMs > 0) {
                                    sampleRate.toLong() * track.durationMs / 1000
                                } else 0L
                                analyzer = AudioAnalyzer(sampleRate, channels, expected)
                            }
                            val buffer = output.data
                            if (analyzer != null && buffer != null &&
                                buffer.remaining() > 0
                            ) {
                                val samples = if (libDecoder != null) {
                                    // libmpegh hands over float32 samples
                                    // converted from native 24/32-bit PCM.
                                    val fb = buffer.asFloatBuffer()
                                    FloatArray(fb.remaining()).also { fb.get(it) }
                                } else {
                                    // MpeghDecoder outputs 16-bit PCM.
                                    val sb = buffer.asShortBuffer()
                                    FloatArray(sb.remaining()) { sb.get(it) / 32768f }
                                }
                                val frames = samples.size / channels
                                if (frames > 0) analyzer.feed(samples, frames)
                            }
                        }
                        output.release()
                    }
                    if (!progressed) Thread.sleep(2)
                }
                analyzer?.finish()?.copy(
                    decodeFormatLabel = if (useLibMpegh)
                        "PCM ${pcmBits}Bit 立體聲（libmpegh 解碼渲染）"
                    else "PCM 16Bit 立體聲（Fraunhofer 解碼渲染）"
                )
            } finally {
                runCatching { libDecoder?.release() }
                runCatching { fraunhoferDecoder?.release() }
            }
        }
    }

    /**
     * FFmpeg software decode via media3's FfmpegAudioDecoder. The class is
     * package-private in the pinned media3-ffmpeg-decoder 1.5.0+1, so it is
     * instantiated reflectively; any failure returns null and the caller
     * falls back to MediaCodec.
     */
    private fun decodeAndAnalyzeFfmpeg(track: Track): AudioAnalysisResult? {
        if (!runCatching {
                androidx.media3.decoder.ffmpeg.FfmpegLibrary.isAvailable()
            }.getOrDefault(false)
        ) return null
        val extractor = MediaExtractor()
        var decoder: Any? = null
        try {
            extractor.setDataSource(appContext, Uri.parse(track.uri), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { trackIndex = i; format = f; break }
            }
            if (trackIndex < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            if (!androidx.media3.decoder.ffmpeg.FfmpegLibrary.supportsFormat(mime)) {
                return null
            }
            extractor.selectTrack(trackIndex)
            val csd = (0 until 4).mapNotNull { i ->
                val key = "csd-$i"
                if (format.containsKey(key)) {
                    format.getByteBuffer(key)?.let { buf ->
                        ByteArray(buf.remaining()).also { buf.duplicate().get(it) }
                    }
                } else null
            }
            val media3Format = androidx.media3.common.Format.Builder()
                .setSampleMimeType(mime)
                .setChannelCount(
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
                )
                .setSampleRate(
                    if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                        format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 48000
                )
                .setInitializationData(csd)
                .build()
            val decoderClass = Class.forName(
                "androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder"
            )
            val ctor = decoderClass.getDeclaredConstructor(
                androidx.media3.common.Format::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
            ctor.isAccessible = true
            // Float output so 24-bit sources keep their depth in analysis.
            decoder = ctor.newInstance(media3Format, 16, 16, 1 shl 20, true)
            val dequeueInput = decoderClass.getMethod("dequeueInputBuffer")
            val queueInput = decoderClass.getMethod(
                "queueInputBuffer",
                androidx.media3.decoder.DecoderInputBuffer::class.java,
            )
            val dequeueOutput = decoderClass.getMethod("dequeueOutputBuffer")
            val getSampleRate = decoderClass.getMethod("getSampleRate")
            val getChannelCount = decoderClass.getMethod("getChannelCount")
            val getEncoding = decoderClass.getMethod("getEncoding")
            val padding = androidx.media3.decoder.ffmpeg.FfmpegLibrary
                .getInputBufferPaddingSize()

            var analyzer: AudioAnalyzer? = null
            var inputDone = false
            var outputDone = false
            val deadline = System.currentTimeMillis() + 10 * 60 * 1000L
            while (!outputDone && System.currentTimeMillis() < deadline) {
                var progressed = false
                if (!inputDone) {
                    val input = dequeueInput.invoke(decoder)
                        as? androidx.media3.decoder.DecoderInputBuffer
                    if (input != null) {
                        progressed = true
                        val sampleSize = extractor.sampleSize
                        if (sampleSize < 0) {
                            input.clear()
                            input.addFlag(
                                androidx.media3.common.C.BUFFER_FLAG_END_OF_STREAM
                            )
                            queueInput.invoke(decoder, input)
                            inputDone = true
                        } else {
                            input.ensureSpaceForWrite(
                                sampleSize.toInt() + padding
                            )
                            val buffer = input.data!!
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                input.clear()
                                input.addFlag(
                                    androidx.media3.common.C.BUFFER_FLAG_END_OF_STREAM
                                )
                                queueInput.invoke(decoder, input)
                                inputDone = true
                            } else {
                                // Zero the FFmpeg padding area past the data.
                                buffer.position(size)
                                buffer.limit(size + padding)
                                while (buffer.hasRemaining()) buffer.put(0)
                                buffer.position(0)
                                buffer.limit(size)
                                input.timeUs = extractor.sampleTime
                                queueInput.invoke(decoder, input)
                                extractor.advance()
                            }
                        }
                    }
                }
                val output = dequeueOutput.invoke(decoder)
                    as? androidx.media3.decoder.SimpleDecoderOutputBuffer
                if (output != null) {
                    progressed = true
                    if (output.isEndOfStream) {
                        outputDone = true
                    } else {
                        val sampleRate = getSampleRate.invoke(decoder) as Int
                        val channels = (getChannelCount.invoke(decoder) as Int)
                            .coerceAtLeast(1)
                        val encoding = getEncoding.invoke(decoder) as Int
                        if (analyzer == null && sampleRate > 0) {
                            val expected = if (track.durationMs > 0) {
                                sampleRate.toLong() * track.durationMs / 1000
                            } else 0L
                            analyzer = AudioAnalyzer(sampleRate, channels, expected)
                        }
                        val buffer = output.data
                        if (analyzer != null && buffer != null && buffer.remaining() > 0) {
                            val samples = when (encoding) {
                                AudioFormat.ENCODING_PCM_FLOAT -> {
                                    val fb = buffer.order(
                                        java.nio.ByteOrder.LITTLE_ENDIAN
                                    ).asFloatBuffer()
                                    FloatArray(fb.remaining()).also { fb.get(it) }
                                }
                                AudioFormat.ENCODING_PCM_32BIT -> {
                                    val ib = buffer.order(
                                        java.nio.ByteOrder.LITTLE_ENDIAN
                                    ).asIntBuffer()
                                    FloatArray(ib.remaining()) {
                                        ib.get(it) / 2147483648f
                                    }
                                }
                                AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                    val count = buffer.remaining() / 3
                                    FloatArray(count) { i ->
                                        val o = buffer.position() + i * 3
                                        val v = (buffer.get(o).toInt() and 0xFF) or
                                            ((buffer.get(o + 1).toInt() and 0xFF) shl 8) or
                                            (buffer.get(o + 2).toInt() shl 16)
                                        v / 8388608f
                                    }
                                }
                                else -> { // 16-bit little endian
                                    val sb = buffer.order(
                                        java.nio.ByteOrder.LITTLE_ENDIAN
                                    ).asShortBuffer()
                                    FloatArray(sb.remaining()).also { out ->
                                        for (i in out.indices) {
                                            out[i] = sb.get(i) / 32768f
                                        }
                                    }
                                }
                            }
                            val frames = samples.size / channels
                            if (frames > 0) analyzer.feed(samples, frames)
                        }
                    }
                    output.release()
                }
                if (!progressed) Thread.sleep(2)
            }
            return analyzer?.finish()
        } finally {
            runCatching {
                decoder?.javaClass?.getMethod("release")?.invoke(decoder)
            }
            runCatching { extractor.release() }
        }
    }

    private fun decodeAndAnalyze(track: Track): AudioAnalysisResult? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(appContext, Uri.parse(track.uri), null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { trackIndex = i; format = f; break }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            // Ask for float PCM where supported; fall back to 16-bit.
            val outFormat = MediaFormat.createAudioFormat(
                mime,
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
            )
            runCatching {
                outFormat.setInteger(
                    MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT,
                )
            }
            // Copy codec-specific data so the decoder can initialise.
            for (i in 0 until 4) {
                val key = "csd-$i"
                if (format.containsKey(key)) {
                    format.getByteBuffer(key)?.let { outFormat.setByteBuffer(key, it) }
                }
            }
            codec.configure(outFormat, null, null, 0)
            codec.start()
            var analyzer: AudioAnalyzer? = null
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = System.currentTimeMillis() + 10 * 60 * 1000L
            while (!outputDone && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        val size = if (buffer == null) -1 else extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex >= 0 -> {
                        val outFormatNow = codec.outputFormat
                        val sampleRate = outFormatNow.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val channels = outFormatNow.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        val encoding = if (outFormatNow.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFormatNow.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else {
                            AudioFormat.ENCODING_PCM_16BIT
                        }
                        if (analyzer == null) {
                            val expected = if (track.durationMs > 0) {
                                sampleRate.toLong() * track.durationMs / 1000
                            } else 0L
                            analyzer = AudioAnalyzer(sampleRate, channels, expected)
                        }
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val samples = when (encoding) {
                                AudioFormat.ENCODING_PCM_FLOAT -> {
                                    val fb = buffer.asFloatBuffer()
                                    FloatArray(fb.remaining()).also { fb.get(it) }
                                }
                                AudioFormat.ENCODING_PCM_8BIT -> {
                                    val arr = ByteArray(buffer.remaining())
                                    buffer.get(arr)
                                    FloatArray(arr.size) { ((arr[it].toInt() and 0xFF) - 128) / 128f }
                                }
                                else -> { // 16-bit little endian
                                    val sb = buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)
                                        .asShortBuffer()
                                    FloatArray(sb.remaining()).also { out ->
                                        for (i in out.indices) out[i] = sb.get(i) / 32768f
                                    }
                                }
                            }
                            val frames = samples.size / channels.coerceAtLeast(1)
                            if (frames > 0) analyzer.feed(samples, frames)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                }
            }
            return analyzer?.finish()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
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
        const val SPEC_FLUSH_MS = 2_500L
        const val ARTWORK_DISK_LIMIT_BYTES = 80L * 1024 * 1024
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

        val VIDEO_EXTENSIONS = setOf("mp4", "mov", "webm", "m4v")

        /** Formats whose tags TagExtractor can read for artistEn. */
        val TAG_EXTENSIONS = setOf(
            "flac", "m4a", "mp4", "mp3", "ogg", "oga", "opus", "wav", "aiff", "aif",
        )
    }
}
