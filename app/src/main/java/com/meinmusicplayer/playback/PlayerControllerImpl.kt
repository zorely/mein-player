package com.meinmusicplayer.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.meinmusicplayer.model.PlaybackUiState
import com.meinmusicplayer.model.PlayerController
import com.meinmusicplayer.model.RepeatMode
import com.meinmusicplayer.model.SleepTimerMode
import com.meinmusicplayer.model.SleepTimerState
import com.meinmusicplayer.model.Track
import com.meinmusicplayer.util.ArtistName
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * UI-facing playback control backed by a Media3 [MediaController] connected
 * to [PlaybackService]. The queue's [Track] objects are kept in a local map
 * keyed by mediaId (= track.id) so controller state can be mapped back to
 * library tracks.
 *
 * [onTrackStarted] is invoked once per track start (including repeat-one
 * replays, excluding pause/resume) so the app can record play history
 * without this class depending on the repository.
 *
 * Playback errors are surfaced as [PlaybackUiState.errorMessage] and never
 * auto-skip to the next track.
 */
class PlayerControllerImpl(
    context: Context,
    private val onTrackStarted: ((Track) -> Unit)? = null,
) : PlayerController {

    private val appContext: Context = context.applicationContext

    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sleepJob: Job? = null

    /** mediaId -> Track for every track ever queued in this session. */
    private val tracksById = LinkedHashMap<String, Track>()

    /** Optimistic queue mirror, used before the controller connects. */
    private var queueMirror: List<Track> = emptyList()
    private var mirrorIndex: Int = -1

    /** Operations requested before the controller connected. */
    private val pendingOps = ArrayDeque<(MediaController) -> Unit>()

    private var errorMessage: String? = null

    /** Track id waiting to be reported via [onTrackStarted] once playing. */
    private var pendingStartedId: String? = null

    // Shuffle / repeat survive restarts: restored here for the UI and
    // applied to the player as soon as the controller connects.
    private val playbackPrefs =
        appContext.getSharedPreferences(PLAYBACK_PREFS, Context.MODE_PRIVATE)
    private val restoredShuffle = playbackPrefs.getBoolean(KEY_SHUFFLE, false)
    private val restoredRepeat = when (playbackPrefs.getString(KEY_REPEAT, null)) {
        "ALL" -> RepeatMode.ALL
        "ONE" -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }

    private val _state = MutableStateFlow(
        PlaybackUiState(shuffle = restoredShuffle, repeat = restoredRepeat)
    )
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    override val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private var lastWidgetKey: String? = null
    private var lastPersistMs: Long = 0L
    private var restoredLastQueue: Boolean = false

    /** Persist queue + index + position so reopening shows last song. */
    private fun persistPlaybackState() {
        val st = _state.value
        if (st.queue.isEmpty() || st.currentIndex < 0) return
        playbackPrefs.edit()
            .putString(KEY_QUEUE_IDS, st.queue.joinToString("\n") { it.id })
            .putInt(KEY_QUEUE_INDEX, st.currentIndex)
            .putLong(KEY_POSITION, st.positionMs)
            .apply()
    }

    /** Restore last queue/position (paused) once library tracks load. */
    fun restoreLastQueue(libraryTracks: List<Track>) {
        if (restoredLastQueue || libraryTracks.isEmpty()) return
        if (_state.value.queue.isNotEmpty()) { restoredLastQueue = true; return }
        val ids = playbackPrefs.getString(KEY_QUEUE_IDS, null)
            ?.split("\n")?.filter { it.isNotBlank() } ?: return
        val byId = libraryTracks.associateBy { it.id }
        val queue = ids.mapNotNull { byId[it] }
        if (queue.isEmpty()) return
        restoredLastQueue = true
        val savedIndex = playbackPrefs.getInt(KEY_QUEUE_INDEX, 0)
        val index = savedIndex.coerceIn(0, queue.lastIndex)
        val position = playbackPrefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L)
        queue.forEach { tracksById[it.id] = it }
        queueMirror = queue; mirrorIndex = index
        _state.value = _state.value.copy(
            queue = queue, currentIndex = index, isPlaying = false,
            positionMs = position, durationMs = queue[index].durationMs,
        )
        withController { mediaController ->
            if (mediaController.mediaItemCount == 0) {
                mediaController.setMediaItems(queue.map(::toMediaItem), index, position)
                mediaController.prepare()
                mediaController.pause()
                syncFromController()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Sleep timer "end of track": a natural transition means the
            // previous track finished; pause at the start of the next one
            // instead of playing on. Repeat-one replays count as finishing.
            if (_sleepTimer.value.mode == SleepTimerMode.END_OF_TRACK &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                cancelSleepTimerInternal()
                controller?.let {
                    it.pause()
                    it.seekTo(0L)
                }
            }
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                pendingStartedId = mediaItem?.mediaId
            }
            syncFromController()
            maybeReportTrackStarted()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromController()
            if (isPlaying) maybeReportTrackStarted()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED &&
                _sleepTimer.value.mode == SleepTimerMode.END_OF_TRACK
            ) {
                // Last track finished; playback already stopped.
                cancelSleepTimerInternal()
            }
            syncFromController()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            playbackPrefs.edit().putBoolean(KEY_SHUFFLE, shuffleModeEnabled).apply()
            syncFromController()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            playbackPrefs.edit().putString(
                KEY_REPEAT,
                when (repeatMode) {
                    Player.REPEAT_MODE_ALL -> "ALL"
                    Player.REPEAT_MODE_ONE -> "ONE"
                    else -> "OFF"
                },
            ).apply()
            syncFromController()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = syncFromController()

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) =
            syncFromController()

        override fun onPlayerError(error: PlaybackException) {
            // No auto-skip: stay on the failing track and tell the user.
            errorMessage = describeError(error)
            syncFromController()
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    override fun connect() {
        if (controller != null || controllerFuture != null) return
        if (!scope.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future: ListenableFuture<MediaController> =
            MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected == null) {
                    controllerFuture = null
                    return@addListener
                }
                controller = connected
                connected.addListener(listener)
                // Restore persisted shuffle/repeat before any queued ops
                // (a queued playShuffled setShuffle(true) still wins).
                connected.shuffleModeEnabled = restoredShuffle
                connected.repeatMode = when (restoredRepeat) {
                    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                }
                while (pendingOps.isNotEmpty()) {
                    pendingOps.removeFirst()(connected)
                }
                syncFromController()
                startPositionTicker()
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    override fun release() {
        positionJob?.cancel()
        positionJob = null
        sleepJob?.cancel()
        sleepJob = null
        controller?.removeListener(listener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        pendingOps.clear()
        scope.coroutineContext[Job]?.cancel()
    }

    private fun withController(op: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) {
            op(connected)
        } else {
            pendingOps.addLast(op)
            connect()
        }
    }

    // ------------------------------------------------------------------
    // Transport
    // ------------------------------------------------------------------

    override fun playQueue(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        tracks.forEach { tracksById[it.id] = it }
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        queueMirror = tracks
        mirrorIndex = index
        errorMessage = null
        pendingStartedId = tracks[index].id
        _state.value = _state.value.copy(
            queue = tracks,
            currentIndex = index,
            isPlaying = true,
            positionMs = 0L,
            durationMs = tracks[index].durationMs,
            errorMessage = null,
        )
        publishWidgetState()
        withController { mediaController ->
            mediaController.setMediaItems(tracks.map(::toMediaItem), index, 0L)
            mediaController.prepare()
            mediaController.play()
            syncFromController()
        }
    }

    override fun togglePlayPause() {
        withController { mediaController ->
            when {
                mediaController.isPlaying -> mediaController.pause()
                mediaController.playerError != null ||
                    mediaController.playbackState == Player.STATE_IDLE -> {
                    // Retry the current item after an error / idle state.
                    errorMessage = null
                    if (mediaController.mediaItemCount > 0) {
                        mediaController.prepare()
                        mediaController.play()
                    }
                }
                mediaController.playbackState == Player.STATE_ENDED -> {
                    mediaController.seekTo(0L)
                    mediaController.play()
                }
                else -> mediaController.play()
            }
            syncFromController()
        }
    }

    override fun next() = withController {
        it.seekToNextMediaItem()
        syncFromController()
    }

    override fun previous() = withController { mediaController ->
        if (mediaController.currentPosition > PREVIOUS_RESTART_THRESHOLD_MS) {
            mediaController.seekTo(0L)
        } else {
            mediaController.seekToPreviousMediaItem()
        }
        syncFromController()
    }

    override fun seekTo(positionMs: Long) = withController {
        it.seekTo(positionMs.coerceAtLeast(0L))
        syncFromController()
    }

    override fun setShuffle(enabled: Boolean) {
        playbackPrefs.edit().putBoolean(KEY_SHUFFLE, enabled).apply()
        _state.value = _state.value.copy(shuffle = enabled)
        withController {
            it.shuffleModeEnabled = enabled
            syncFromController()
        }
    }

    override fun cycleRepeat() = withController { mediaController ->
        mediaController.repeatMode = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncFromController()
    }

    override fun clearError() {
        errorMessage = null
        _state.value = _state.value.copy(errorMessage = null)
    }

    // ------------------------------------------------------------------
    // Queue operations
    // ------------------------------------------------------------------

    override fun playNext(track: Track) {
        tracksById[track.id] = track
        if (queueMirror.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        val insertIndex = (currentIndex() + 1).coerceIn(0, queueMirror.size)
        queueMirror = queueMirror.toMutableList().apply { add(insertIndex, track) }
        publishQueueMirror()
        withController { mediaController ->
            val index = (mediaController.currentMediaItemIndex + 1)
                .coerceIn(0, mediaController.mediaItemCount)
            mediaController.addMediaItem(index, toMediaItem(track))
            syncFromController()
        }
    }

    override fun addToQueue(track: Track) {
        tracksById[track.id] = track
        if (queueMirror.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        queueMirror = queueMirror + track
        publishQueueMirror()
        withController { mediaController ->
            mediaController.addMediaItem(toMediaItem(track))
            syncFromController()
        }
    }

    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in queueMirror.indices || toIndex !in queueMirror.indices) return
        if (fromIndex == toIndex) return
        queueMirror = queueMirror.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        if (mirrorIndex == fromIndex) {
            mirrorIndex = toIndex
        } else if (fromIndex < mirrorIndex && toIndex >= mirrorIndex) {
            mirrorIndex--
        } else if (fromIndex > mirrorIndex && toIndex <= mirrorIndex) {
            mirrorIndex++
        }
        publishQueueMirror()
        withController { mediaController ->
            if (fromIndex in 0 until mediaController.mediaItemCount &&
                toIndex in 0 until mediaController.mediaItemCount
            ) {
                mediaController.moveMediaItem(fromIndex, toIndex)
            }
            syncFromController()
        }
    }

    override fun removeQueueItem(index: Int) {
        if (index !in queueMirror.indices) return
        queueMirror = queueMirror.toMutableList().apply { removeAt(index) }
        if (index < mirrorIndex) mirrorIndex--
        if (mirrorIndex >= queueMirror.size) mirrorIndex = queueMirror.lastIndex
        publishQueueMirror()
        withController { mediaController ->
            if (index in 0 until mediaController.mediaItemCount) {
                mediaController.removeMediaItem(index)
            }
            syncFromController()
        }
    }

    private fun currentIndex(): Int =
        controller?.currentMediaItemIndex?.takeIf { it >= 0 } ?: mirrorIndex

    private fun publishQueueMirror() {
        _state.value = _state.value.copy(
            queue = queueMirror,
            currentIndex = mirrorIndex.coerceIn(-1, queueMirror.lastIndex),
        )
    }

    // ------------------------------------------------------------------
    // Sleep timer (pause only, never skips)
    // ------------------------------------------------------------------

    override fun setSleepTimerMinutes(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        _sleepTimer.value = SleepTimerState(SleepTimerMode.MINUTES, endsAt)
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            _sleepTimer.value = SleepTimerState()
            syncFromController()
        }
    }

    override fun setSleepTimerEndOfTrack() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimer.value = SleepTimerState(SleepTimerMode.END_OF_TRACK, 0L)
    }

    override fun cancelSleepTimer() = cancelSleepTimerInternal()

    private fun cancelSleepTimerInternal() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepTimer.value = SleepTimerState()
    }

    // ------------------------------------------------------------------
    // State synchronisation
    // ------------------------------------------------------------------

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                val mediaController = controller
                if (mediaController == null) {
                    delay(POSITION_TICK_MS)
                    continue
                }
                val position = mediaController.currentPosition.coerceAtLeast(0L)
                val duration = mediaController.duration
                    .takeIf { it != C.TIME_UNSET && it > 0 }
                    ?: _state.value.current?.durationMs ?: 0L
                if (position != _state.value.positionMs ||
                    duration != _state.value.durationMs ||
                    mediaController.isPlaying != _state.value.isPlaying
                ) {
                    _state.value = _state.value.copy(
                        positionMs = position,
                        durationMs = duration,
                        isPlaying = mediaController.isPlaying,
                    )
                    publishWidgetState()
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastPersistMs > 2000L) {
                        lastPersistMs = nowMs; persistPlaybackState()
                    }
                }
                // 50ms while playing so lyrics track playback closely
                // (250ms tick made lyrics lag up to a quarter second).
                delay(if (mediaController.isPlaying) PLAYING_TICK_MS else POSITION_TICK_MS)
            }
        }
    }

    private fun syncFromController() {
        val mediaController = controller ?: return
        val queue = ArrayList<Track>(mediaController.mediaItemCount)
        for (i in 0 until mediaController.mediaItemCount) {
            val item = mediaController.getMediaItemAt(i)
            queue += tracksById[item.mediaId] ?: placeholderTrack(item)
        }
        if (queue.isNotEmpty()) {
            queueMirror = queue
            mirrorIndex = mediaController.currentMediaItemIndex
        }
        val current = queue.getOrNull(mediaController.currentMediaItemIndex)
        val duration = mediaController.duration
            .takeIf { it != C.TIME_UNSET && it > 0 }
            ?: current?.durationMs ?: 0L
        _state.value = PlaybackUiState(
            queue = queue,
            currentIndex = if (queue.isEmpty()) -1 else mediaController.currentMediaItemIndex,
            isPlaying = mediaController.isPlaying,
            positionMs = mediaController.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            shuffle = mediaController.shuffleModeEnabled,
            repeat = when (mediaController.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            errorMessage = errorMessage,
        )
        publishWidgetState()
        persistPlaybackState()
    }

    private fun placeholderTrack(item: MediaItem): Track {
        val metadata = item.mediaMetadata
        return Track(
            id = item.mediaId,
            uri = item.localConfiguration?.uri?.toString() ?: "",
            title = metadata.title?.toString() ?: "",
            artist = metadata.artist?.toString() ?: "",
            album = metadata.albumTitle?.toString() ?: "",
            artworkUri = metadata.artworkUri?.toString(),
        )
    }

    private fun maybeReportTrackStarted() {
        val mediaController = controller ?: return
        if (!mediaController.isPlaying) return
        val currentId = mediaController.currentMediaItem?.mediaId ?: return
        if (pendingStartedId != currentId) return
        pendingStartedId = null
        tracksById[currentId]?.let { track ->
            runCatching { onTrackStarted?.invoke(track) }
        }
    }

    private fun describeError(error: PlaybackException): String {
        val base = when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            -> if (_state.value.current?.spec?.is360RA == true)
                "MPEG-H（360RA）解碼失敗，無法播放這首歌"
            else "此格式在這台裝置上無法播放"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "找不到這個檔案，可能已被移動或刪除"
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                "沒有讀取這個檔案的權限"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            -> "這個檔案的格式無法辨識或已損壞"
            else -> "播放發生錯誤"
        }
        val detail = error.cause?.message?.takeIf { it.isNotBlank() }
            ?: error.message?.takeIf { it.isNotBlank() }
        return if (detail != null) "$base（$detail）" else base
    }

    private fun toMediaItem(track: Track): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(ArtistName.format(track.artist, track.artistEn))
            .setAlbumTitle(track.album)
            .apply {
                track.artworkUri?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(metadata)
            .build()
    }

    /** Widget snapshot: SharedPreferences + in-app broadcast on change. */
    private fun publishWidgetState() {
        val current = _state.value.current
        val isPlaying = _state.value.isPlaying
        val key = "${current?.id}|${current?.title}|${current?.artist}|$isPlaying"
        if (key == lastWidgetKey) return
        lastWidgetKey = key
        appContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("title", current?.title ?: "")
            .putString("artist", current?.let {
                ArtistName.format(it.artist, it.artistEn)
            } ?: "")
            .putBoolean("isPlaying", isPlaying)
            .putString("trackId", current?.id ?: "")
            .apply()
        appContext.sendBroadcast(
            Intent(WIDGET_UPDATE_ACTION).setPackage(appContext.packageName)
        )
    }

    private companion object {
        const val POSITION_TICK_MS = 250L
        const val PLAYING_TICK_MS = 50L
        const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        const val WIDGET_PREFS = "widget_state"
        const val PLAYBACK_PREFS = "playback_state"
        const val KEY_SHUFFLE = "shuffle"
        const val KEY_QUEUE_IDS = "queue_ids"
        const val KEY_QUEUE_INDEX = "queue_index"
        const val KEY_POSITION = "position_ms"
        const val KEY_REPEAT = "repeat"
        const val WIDGET_UPDATE_ACTION = "com.meinmusicplayer.WIDGET_UPDATE"
    }
}
