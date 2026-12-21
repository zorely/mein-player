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

        val exoPlayer = ExoPlayer.Builder(this, AlacSoftDecodeRenderersFactory(this))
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
            override fun onPlayerError(error: PlaybackException) {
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

        // Media-style notification with transport controls; headset / media
        // button events are routed through the session by Media3.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setNotificationId(NOTIFICATION_ID)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .build()
        )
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
private class AlacSoftDecodeRenderersFactory(context: Context) :
    DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
        // Float output path so 24-bit sources (FLAC/ALAC) are not truncated
        // to 16-bit by the sink where the decoder + device allow it. Actual
        // output depth still depends on the decoder and hardware; the spec
        // shown in the UI always comes from the file, never from output.
        setEnableAudioFloatOutput(true)
        setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            if (mimeType == MimeTypes.AUDIO_ALAC) {
                // Hide platform ALAC: MediaCodecAudioRenderer then reports
                // ALAC as unsupported and the FFmpeg renderer takes it.
                emptyList()
            } else {
                MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType, requiresSecureDecoder, requiresTunnelingDecoder
                )
            }
        }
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
        val hasFfmpeg = out.any { it is FfmpegAudioRenderer }
        if (!hasFfmpeg && runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)) {
            out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
        }
    }
}
