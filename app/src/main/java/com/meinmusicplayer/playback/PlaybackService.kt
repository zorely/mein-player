package com.meinmusicplayer.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.decoder.mpegh.MpeghAudioRenderer
import androidx.media3.decoder.mpegh.MpeghLibrary
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.meinmusicplayer.MainActivity

/**
 * Background playback service for Mein Player (Media3 MediaSession).
 *
 * Decoder policy:
 * - ALAC is always software-decoded by the bundled FFmpeg renderer
 *   (org.jellyfin.media3:media3-ffmpeg-decoder, class
 *   androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer, verified against
 *   the AAR). Some platform ALAC decoders claim support but produce silence
 *   or errors, so the platform codec is hidden for audio/alac only; every
 *   other format keeps the platform decoder first (battery, and E-AC-3
 *   Atmos handling where the device supports it), with the FFmpeg renderer
 *   as the fallback for formats the device cannot decode (AC-3/E-AC-3 on
 *   many phones, AIFF, ...).
 * - FLAC uses the platform decoder when available and falls back to the
 *   FFmpeg renderer when the device has none; float output is enabled so
 *   24-bit material is not truncated by the sink where supported.
 * - A decoding error never skips to the next track: ExoPlayer stops on the
 *   failing item and the error is surfaced to the UI via the controller.
 * - Gapless: consecutive items live in one ExoPlayer timeline, so same-format
 *   transitions are gapless by default. No crossfade is applied.
 *
 * Local files only; this service performs no network access.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()
        // The service is started by the UI connecting on cold start; a
        // failure here must never crash the whole app. If player/session
        // creation fails, onGetSession returns null and the controller
        // connection fails gracefully while the UI stays up.
        runCatching { createPlayerAndSession() }
            .onFailure { android.util.Log.e("MeinPlayer", "PlaybackService init failed", it) }
    }

    private var audioSink: DefaultAudioSink? = null
    private var deviceCallback: android.media.AudioDeviceCallback? = null

    private fun createPlayerAndSession() {
        AudioFxSettings.load(this)

        val exoPlayer = ExoPlayer.Builder(this, AlacSoftDecodeRenderersFactory(this) { audioSink = it })
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player = exoPlayer

        exoPlayer.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val rate = tracks.groups.firstOrNull { it.isSelected }
                    ?.getTrackFormat(0)?.sampleRate ?: 0
                DacOutput.apply(this@PlaybackService, audioSink, rate)
            }

            override fun onPlayerError(error: PlaybackException) {
                // Record the real error code/cause for Settings diagnostics
                // (the toast alone said only "Unexpected runtime error").
                runCatching {
                    java.io.File(filesDir, "playback-error.txt").writeText(
                        "播放錯誤\n時間：${java.util.Date()}\n" +
                            "錯誤碼：${error.errorCodeName} (${error.errorCode})\n" +
                            "訊息：${error.message}\n原因：${error.cause}\n" +
                            android.util.Log.getStackTraceString(error)
                    )
                }
                // Deliberately do nothing here: no automatic skip, no retry
                // loop. The controller shows a Traditional Chinese message
                // and the user decides what to play next.
            }
        })

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .build()

        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val cb = object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    DacOutput.apply(this@PlaybackService, audioSink, 0)
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    DacOutput.apply(this@PlaybackService, audioSink, 0)
                }
            }
            deviceCallback = cb
            am.registerAudioDeviceCallback(cb, android.os.Handler(mainLooper))
            DacOutput.apply(this, audioSink, 0)
        }

        // Media-style notification with transport controls; headset / media
        // button events are routed through the session by Media3.
        runCatching {
            setMediaNotificationProvider(
                DefaultMediaNotificationProvider.Builder(this)
                    .setNotificationId(NOTIFICATION_ID)
                    .setChannelId(NOTIFICATION_CHANNEL_ID)
                    .build()
            )
        }.onFailure {
            android.util.Log.e("MeinPlayer", "Notification provider failed", it)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exoPlayer = player
        if (exoPlayer == null || !exoPlayer.playWhenReady ||
            exoPlayer.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            deviceCallback?.let { am.unregisterAudioDeviceCallback(it) }
        }

        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    private companion object {
        const val NOTIFICATION_ID = 1001
        const val NOTIFICATION_CHANNEL_ID = "mein_local_playback"
    }
}

/**
 * DefaultRenderersFactory with extension renderers enabled (which loads the
 * FFmpeg audio renderer reflectively) plus two guarantees:
 * 1. the platform ALAC decoder is hidden, forcing FFmpeg for ALAC;
 * 2. an [FfmpegAudioRenderer] is present even if reflective loading failed.
 */
private class AlacSoftDecodeRenderersFactory(
    context: Context,
    private val onSink: (DefaultAudioSink) -> Unit,
) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
        // Float output path so 24-bit sources (FLAC/ALAC) are not truncated
        // to 16-bit by the sink where the decoder + device allow it. Actual
        // output depth still depends on the decoder and hardware; the spec
        // shown in the UI always comes from the file, never from output.
        setEnableAudioFloatOutput(true)
        setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            if (mimeType == MimeTypes.AUDIO_ALAC || mimeType == MimeTypes.AUDIO_AAC) {
                // Hide platform ALAC/AAC: MediaCodecAudioRenderer then
                // reports them unsupported and the FFmpeg renderer takes
                // them. Platform AAC on the user's device dies with an
                // unspecified "Unexpected runtime error" on iTunes AAC
                // (v1.0.23 screenshot); FFmpeg AAC is the proven path,
                // same as ALAC.
                emptyList()
            } else {
                MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType, requiresSecureDecoder, requiresTunnelingDecoder
                )
            }
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(
                arrayOf(VolumeBalanceProcessor(), VinylProcessor())
            )
            .build()
        onSink(sink)
        return sink
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        // MPEG-H (360RA): two coexisting software decoders, Fraunhofer
        // (Media3 decoder_mpegh) and Ittiam libmpegh (native 24/32-bit).
        // Settings choose which is tried first; the other stays as
        // fallback. Default (and "auto") is libmpegh at native 32-bit
        // (user: 原生輸入多少輸出多少); Fraunhofer only first when
        // explicitly chosen. Failure to load either must not crash.
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val choice = prefs.getString("mpegh_decoder", "libmpegh") ?: "libmpegh"
        val pcmBits = if (prefs.getInt("mpegh_pcm_bits", 32) == 24) 24 else 32
        val fraunhofer = if (runCatching { MpeghLibrary.isAvailable() }.getOrDefault(false)) {
            runCatching { MpeghAudioRenderer(eventHandler, eventListener, audioSink) }.getOrNull()
        } else null
        val libmpegh = if (LibMpeghLibrary.isAvailable) {
            runCatching {
                LibMpeghAudioRenderer(eventHandler, eventListener, audioSink, pcmBits)
            }.getOrNull()
        } else null
        val ordered = if (choice == "fraunhofer") {
            listOfNotNull(fraunhofer, libmpegh)
        } else {
            listOfNotNull(libmpegh, fraunhofer)
        }
        out.addAll(0, ordered)
        val hasFfmpeg = out.any { it is FfmpegAudioRenderer }
        if (!hasFfmpeg && runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)) {
            // Optional software decoder: a native load failure must not
            // crash the service; platform decoders still play most formats.
            runCatching { out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink)) }
        }
    }
}
