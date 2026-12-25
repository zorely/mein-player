package com.meinmusicplayer.playback

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 360RA decoding via Ittiam libmpegh (BSD-3-Clause-Clear), coexisting
 * with the Fraunhofer decoder. Native output depth is 24/32-bit per
 * settings; samples are handed to the sink as float32 (exact for
 * 24-bit) so the existing AudioFx/DAC float path applies.
 * Stereo rendering (CICP 2); binaural needs BRIR data we do not ship.
 */
object LibMpeghLibrary {
    val isAvailable: Boolean by lazy {
        runCatching { System.loadLibrary("meinmpegh") }.isSuccess
    }
}

class LibMpeghDecoderException(message: String, cause: Throwable? = null) :
    DecoderException(message, cause)

class LibMpeghDecoder(
    private val format: Format,
    private val pcmBits: Int,
    numInputBuffers: Int,
    numOutputBuffers: Int,
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, LibMpeghDecoderException>(
    @Suppress("UNCHECKED_CAST")
    (arrayOfNulls<DecoderInputBuffer>(numInputBuffers) as Array<DecoderInputBuffer>),
    @Suppress("UNCHECKED_CAST")
    (arrayOfNulls<SimpleDecoderOutputBuffer>(numOutputBuffers) as Array<SimpleDecoderOutputBuffer>),
) {
    private var handle: Long = 0
    private val nativeLock = Any()
    @Volatile private var released = false
    private val tmpOutput: ByteBuffer =
        ByteBuffer.allocateDirect(3072 * 2 * 8 * 4).order(ByteOrder.nativeOrder())

    var outChannels: Int = 2
        private set
    var outSampleRate: Int = format.sampleRate.takeIf { it > 0 } ?: 48000
        private set

    init {
        if (!LibMpeghLibrary.isAvailable) {
            throw LibMpeghDecoderException("libmpegh native library unavailable")
        }
        createNative()
        setInitialInputBufferSize(
            if (format.maxInputSize != Format.NO_VALUE) format.maxInputSize else 2048 * 6
        )
    }

    private fun createNative() {
        val raw = format.sampleMimeType == MimeTypes.AUDIO_MPEGH_MHA1
        val config = if (raw) format.initializationData.firstOrNull() else null
        handle = nativeCreate(pcmBits, raw, config)
        if (handle == 0L) throw LibMpeghDecoderException("libmpegh create failed")
    }

    override fun getName(): String = "libmpegh-ittiam"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable): LibMpeghDecoderException =
        LibMpeghDecoderException("Unexpected libmpegh decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): LibMpeghDecoderException? = synchronized(nativeLock) {
        if (released) return@synchronized LibMpeghDecoderException("libmpegh decoder released")
        decodeLocked(inputBuffer, outputBuffer, reset)
    }

    private fun decodeLocked(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): LibMpeghDecoderException? {
        if (reset) {
            // Ittiam decoder has no flush; recreate (seek / track change).
            if (handle != 0L) nativeDestroy(handle)
            handle = 0
            runCatching { createNative() }.onFailure {
                return LibMpeghDecoderException("libmpegh reset failed", it)
            }
        }
        val input = inputBuffer.data ?: run {
            outputBuffer.shouldBeSkipped = true
            return null
        }
        tmpOutput.clear()
        // Direct-buffer address ignores position: hand native a slice
        // starting at the current position, length = remaining.
        val view = if (input.position() == 0) input else input.duplicate().slice()
        val written = nativeDecode(
            handle, view, view.remaining(), tmpOutput, tmpOutput.capacity(),
        ).coerceAtMost(tmpOutput.capacity())
        if (written < 0) return LibMpeghDecoderException("libmpegh decode failed")
        val rate = nativeSampleRate(handle)
        val channels = nativeChannels(handle)
        if (rate > 0) outSampleRate = rate
        if (channels > 0) outChannels = channels
        if (written == 0) {
            outputBuffer.shouldBeSkipped = true
            return null
        }
        outputBuffer.clear()
        val data = outputBuffer.init(inputBuffer.timeUs, written)
        tmpOutput.limit(written)
        data.put(tmpOutput)
        data.rewind()
        return null
    }

    override fun release() {
        // Serialize with decode(): never destroy the native context
        // while another thread is inside nativeDecode (use-after-free).
        synchronized(nativeLock) {
            if (released) return
            released = true
            if (handle != 0L) {
                nativeDestroy(handle)
                handle = 0
            }
        }
        super.release()
    }

    private external fun nativeCreate(pcmBits: Int, raw: Boolean, config: ByteArray?): Long
    private external fun nativeDecode(
        handle: Long, input: ByteBuffer?, inputLen: Int,
        output: ByteBuffer, outputCapacity: Int,
    ): Int
    private external fun nativeSampleRate(handle: Long): Int
    private external fun nativeChannels(handle: Long): Int
    private external fun nativeDestroy(handle: Long)
}

class LibMpeghAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
    private val pcmBits: Int,
) : DecoderAudioRenderer<LibMpeghDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "LibMpeghAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (!LibMpeghLibrary.isAvailable) return C.FORMAT_UNSUPPORTED_TYPE
        return if (format.sampleMimeType == MimeTypes.AUDIO_MPEGH_MHM1 ||
            format.sampleMimeType == MimeTypes.AUDIO_MPEGH_MHA1
        ) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE
    }

    override fun canReuseDecoder(
        decoderName: String,
        oldFormat: Format,
        newFormat: Format,
    ): DecoderReuseEvaluation {
        if (oldFormat.sampleMimeType == newFormat.sampleMimeType &&
            newFormat.sampleMimeType == MimeTypes.AUDIO_MPEGH_MHM1
        ) {
            return DecoderReuseEvaluation(
                decoderName, oldFormat, newFormat,
                DecoderReuseEvaluation.REUSE_RESULT_YES_WITHOUT_RECONFIGURATION, 0,
            )
        }
        return super.canReuseDecoder(decoderName, oldFormat, newFormat)
    }

    override fun createDecoder(
        format: Format,
        cryptoConfig: CryptoConfig?,
    ): LibMpeghDecoder = LibMpeghDecoder(format, pcmBits, NUM_BUFFERS, NUM_BUFFERS)

    override fun getOutputFormat(decoder: LibMpeghDecoder): Format =
        Format.Builder()
            .setChannelCount(decoder.outChannels)
            .setSampleRate(decoder.outSampleRate)
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .build()

    private companion object {
        const val NUM_BUFFERS = 16
    }
}
