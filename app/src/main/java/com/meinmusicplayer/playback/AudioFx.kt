package com.meinmusicplayer.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Persisted output / effects settings, shared by the settings UI and the
 * playback service. Same SharedPreferences file as SettingsStoreImpl.
 *
 * Bit-perfect wins over effects: when bit-perfect is on, the vinyl and
 * volume-balance processors pass audio through untouched.
 */
object AudioFxSettings {
    @Volatile var dacExclusive: Boolean = false
    @Volatile var bitPerfect: Boolean = false
    @Volatile var followSampleRate: Boolean = true
    @Volatile var vinylEnabled: Boolean = false
    @Volatile var vinylIntensity: Float = 0.5f
    @Volatile var balanceEnabled: Boolean = false

    fun load(context: Context) {
        val p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        dacExclusive = p.getBoolean("dac_exclusive", false)
        bitPerfect = p.getBoolean("dac_bit_perfect", false)
        followSampleRate = p.getBoolean("dac_follow_rate", true)
        vinylEnabled = p.getBoolean("vinyl_enabled", false)
        vinylIntensity = p.getFloat("vinyl_intensity", 0.5f).coerceIn(0f, 1f)
        balanceEnabled = p.getBoolean("balance_enabled", false)
    }

    fun save(context: Context) {
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("dac_exclusive", dacExclusive)
            .putBoolean("dac_bit_perfect", bitPerfect)
            .putBoolean("dac_follow_rate", followSampleRate)
            .putBoolean("vinyl_enabled", vinylEnabled)
            .putFloat("vinyl_intensity", vinylIntensity)
            .putBoolean("balance_enabled", balanceEnabled)
            .apply()
    }

    val fxActive: Boolean get() = !bitPerfect && (vinylEnabled || balanceEnabled)
}

/**
 * Shared PCM16 / float processing base. Always reports active for PCM so
 * toggling effects mid-playback takes effect without rebuilding the sink;
 * when no effect is on (or bit-perfect is on) samples pass through exactly.
 */
abstract class PcmFxProcessor : BaseAudioProcessor() {
    override fun isActive(): Boolean =
        inputAudioFormat != androidx.media3.common.audio.AudioProcessor.AudioFormat.NOT_SET &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val out = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        if (!AudioFxSettings.fxActive) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val frames = remaining / inputAudioFormat.bytesPerFrame
        val samples = FloatArray(frames * channels)
        val src = inputBuffer.order(ByteOrder.nativeOrder())
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            src.asFloatBuffer().get(samples)
        } else {
            val shorts = ShortArray(samples.size)
            src.asShortBuffer().get(shorts)
            for (i in shorts.indices) samples[i] = shorts[i] / 32768f
        }
        inputBuffer.position(inputBuffer.limit())
        process(samples, channels, inputAudioFormat.sampleRate)
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            out.asFloatBuffer().put(samples)
            out.position(remaining)
        } else {
            val shorts = ShortArray(samples.size)
            for (i in samples.indices) {
                shorts[i] = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            out.asShortBuffer().put(shorts)
            out.position(remaining)
        }
        out.flip()
    }

    protected abstract fun process(samples: FloatArray, channels: Int, sampleRate: Int)
}

/**
 * Vinyl mode (original implementation of the concept): warm one-pole
 * low-pass, narrowed stereo image, surface hiss and random crackle pops.
 * Intensity 0..1 scales hiss/crackle and the warmth.
 */
class VinylProcessor : PcmFxProcessor() {
    private val random = Random(0x4D45494E)
    private var lpState = FloatArray(8)
    private var popRemaining = 0
    private var popAmp = 0f

    override fun onFlush() { lpState = FloatArray(8); popRemaining = 0 }
    override fun onReset() { onFlush() }

    override fun process(samples: FloatArray, channels: Int, sampleRate: Int) {
        if (!AudioFxSettings.vinylEnabled) return
        applyVinyl(samples, channels, sampleRate, AudioFxSettings.vinylIntensity)
    }

    fun applyVinyl(samples: FloatArray, channels: Int, sampleRate: Int, intensity: Float) {
        // One-pole low-pass; cutoff drops as intensity rises (~16k -> ~9k).
        val cutoff = 16000.0 - 7000.0 * intensity
        val alpha = (1.0 - kotlin.math.exp(-2.0 * Math.PI * cutoff / sampleRate)).toFloat()
        val hiss = 0.0012f * intensity
        val frames = samples.size / channels
        for (f in 0 until frames) {
            // Random crackle pop start (a few per second at full intensity).
            if (popRemaining == 0 && random.nextFloat() < intensity * 0.00008f) {
                popRemaining = 20 + random.nextInt(120)
                popAmp = (0.05f + random.nextFloat() * 0.25f) * intensity *
                    if (random.nextBoolean()) 1f else -1f
            }
            var noise = (random.nextFloat() * 2f - 1f) * hiss
            if (popRemaining > 0) {
                noise += popAmp * (popRemaining / 140f).coerceAtMost(1f) *
                    (random.nextFloat() * 0.6f + 0.4f)
                popRemaining--
            }
            if (channels >= 2) {
                val l = samples[f * channels]
                val r = samples[f * channels + 1]
                val mid = (l + r) * 0.5f
                val side = (l - r) * 0.5f * (1f - 0.25f * intensity)
                samples[f * channels] = mid + side
                samples[f * channels + 1] = mid - side
            }
            for (c in 0 until channels) {
                val i = f * channels + c
                lpState[c] += alpha * (samples[i] - lpState[c])
                samples[i] = (lpState[c] + noise).coerceIn(-1f, 1f)
            }
        }
    }
}

/**
 * Volume balance: slow dynamic loudness normalizer. Measures short-term
 * RMS and eases gain toward a target level (clamped), with soft limiting
 * so boosted quiet passages do not clip hard.
 */
class VolumeBalanceProcessor : PcmFxProcessor() {
    @Volatile var currentGain: Float = 1f
        private set

    override fun onFlush() { currentGain = 1f }
    override fun onReset() { currentGain = 1f }

    override fun process(samples: FloatArray, channels: Int, sampleRate: Int) {
        if (!AudioFxSettings.balanceEnabled) return
        applyBalance(samples)
    }

    fun applyBalance(samples: FloatArray) {
        if (samples.isEmpty()) return
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s
        val rms = sqrt(sum / samples.size).toFloat()
        if (rms > 0.003f) {
            val targetGain = (TARGET_RMS / rms).coerceIn(MIN_GAIN, MAX_GAIN)
            // Ease toward target; fast enough across tracks, slow within one.
            currentGain += (targetGain - currentGain) * 0.02f
        }
        val g = currentGain
        for (i in samples.indices) {
            val v = samples[i] * g
            samples[i] = when {
                v > 0.95f -> 0.95f + (v - 0.95f) * 0.2f
                v < -0.95f -> -0.95f + (v + 0.95f) * 0.2f
                else -> v
            }.coerceIn(-1f, 1f)
        }
    }

    companion object {
        const val TARGET_RMS = 0.16f
        const val MIN_GAIN = 0.4f
        const val MAX_GAIN = 2.5f
    }
}

fun rmsOf(samples: FloatArray): Float {
    if (samples.isEmpty()) return 0f
    var sum = 0.0
    for (s in samples) sum += s.toDouble() * s
    return sqrt(sum / samples.size).toFloat()
}

fun peakOf(samples: FloatArray): Float = samples.maxOfOrNull { abs(it) } ?: 0f
