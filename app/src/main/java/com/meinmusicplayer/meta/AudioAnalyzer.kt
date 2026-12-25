package com.meinmusicplayer.meta

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Result of a real local PCM decode analysis. All values measured. */
data class AudioAnalysisResult(
    val sampleRateHz: Int,
    val channels: Int,
    val totalFrames: Long,
    val peakDbfs: Double,
    val peakAtMs: Long,
    val truePeakDbtp: Double,
    val truePeakAtMs: Long,
    val rmsDbfs: Double,
    val dcOffsetPercent: Double,
    val dynamicRangeDb: Double,
    val channelPeakDb: List<Double>,
    val channelRmsDb: List<Double>,
    val channelCrestDb: List<Double>,
    val channelDrDb: List<Double>,
    val correlation: Double?,
    val balanceDb: Double?,          // positive = right louder
    val midDb: Double?,
    val sideDb: Double?,
    val headSilenceSec: Double,
    val tailSilenceSec: Double,
    val longestMiddleSilenceSec: Double,
    val clippingSamples: Long,
    val subBassDb: Double?,
    val bassDb: Double?,
    val midBandDb: Double?,
    val trebleDb: Double?,
    val spectralCutoffHz: Double?,
    val integratedLufs: Double?,
    val loudnessRangeLu: Double?,
    val maxMomentaryLufs: Double?,
    val maxMomentaryAtMs: Long,
    val maxShortTermLufs: Double?,
    val maxShortTermAtMs: Long,
    /** Spectrogram dB grids [mode][col][row], mode 0=all 1=L 2=R, row0=top(high). */
    val spectrogramDb: List<Array<FloatArray>>,
    val spectrogramCols: Int,
    val spectrogramRows: Int,
    /** Actual decoder output label, e.g. libmpegh 24Bit; null = generic. */
    val decodeFormatLabel: String? = null,
) {
    val plrDb: Double? get() = integratedLufs?.let { truePeakDbtp - it }
    /** Suggested gain to reach -14 LUFS. */
    val suggestedGainDb: Double? get() = integratedLufs?.let { -14.0 - it }
    val peakHeadroomDb: Double get() = -truePeakDbtp
}

/**
 * Streaming PCM analyzer: feed interleaved float samples in [-1,1].
 * Computes peak/RMS/DC/silence/clipping/correlation/balance/mid-side,
 * FFT band energies + spectrogram, K-weighted loudness (BS.1770 gating),
 * and a 4x cubic-interpolated true-peak estimate. Original code.
 */
class AudioAnalyzer(
    private val sampleRateHz: Int,
    private val channels: Int,
    private val expectedFrames: Long = 0L,
) {
    private val ch = channels.coerceIn(1, 8)
    private var frames = 0L
    private val peak = DoubleArray(ch)
    private val peakAt = LongArray(ch)
    private val sumSq = DoubleArray(ch)
    private val sum = DoubleArray(ch)
    private var sumLR = 0.0
    private var midSq = 0.0
    private var sideSq = 0.0
    private var clipping = 0L
    private var truePeak = 0.0
    private var truePeakAt = 0L
    private val prev = Array(ch) { DoubleArray(3) } // last samples for interp
    private var prevCount = 0

    // Silence tracking (threshold -60 dBFS on max channel).
    private val silenceThreshold = 0.001
    private var firstLoudFrame = -1L
    private var lastLoudFrame = -1L
    private var currentSilenceStart = -1L
    private var longestMiddleSilence = 0L

    // Block RMS (50ms) per channel for DR estimate.
    private val blockFrames = max(1, sampleRateHz / 20)
    private val blockSumSq = DoubleArray(ch)
    private var blockCount = 0
    private val blockRmsDb = Array(ch) { ArrayList<Double>() }

    // FFT accumulation.
    private val fftSize = 4096
    private val fftBufL = FloatArray(fftSize)
    private val fftBufR = FloatArray(fftSize)
    private var fftFill = 0
    private var framesSinceFft = 0
    private val fftHop = max(fftSize, sampleRateHz / 12) // ~12 FFTs/sec
    private val spectrumSum = DoubleArray(fftSize / 2)
    private var spectrumCount = 0L
    // Spectrogram sampling density: 192 time columns x 64 log-freq rows
    // (was 96x48; finer grid closer to reference analysis panels).
    val specCols = 192
    val specRows = 64
    private val specGrids = Array(3) { Array(specCols) { FloatArray(specRows) { -120f } } }

    // K-weighting filters per channel (shelf + highpass), BS.1770.
    private val shelf = Array(ch) { Biquad.shelf(sampleRateHz) }
    private val hp = Array(ch) { Biquad.highPass(sampleRateHz) }
    // 100ms sub-block mean-square of K-weighted sum for gating windows.
    private val subBlockFrames = max(1, sampleRateHz / 10)
    private var subSumSq = 0.0
    private var subCount = 0
    private val subBlockMs = ArrayList<Double>() // mean square per 100ms

    fun feed(interleaved: FloatArray, frameCount: Int) {
        var idx = 0
        for (f in 0 until frameCount) {
            var frameMax = 0.0
            var l = 0.0
            var r = 0.0
            for (c in 0 until ch) {
                val v = interleaved[idx++].toDouble().coerceIn(-1.5, 1.5)
                if (c == 0) l = v
                if (c == 1) r = v
                val a = abs(v)
                if (a > frameMax) frameMax = a
                if (a > peak[c]) { peak[c] = a; peakAt[c] = frames }
                sumSq[c] += v * v
                sum[c] += v
                blockSumSq[c] += v * v
                if (a >= 0.999) clipping++
                // True peak: cubic interpolation between prev[1] and prev[2]
                // once we have 4 points (prev0,prev1,prev2,current).
                if (prevCount >= 3) {
                    val p0 = prev[c][0]; val p1 = prev[c][1]; val p2 = prev[c][2]; val p3 = v
                    for (t in doubleArrayOf(0.25, 0.5, 0.75)) {
                        val interp = catmullRom(p0, p1, p2, p3, t)
                        val ia = abs(interp)
                        if (ia > truePeak) { truePeak = ia; truePeakAt = frames - 1 }
                    }
                }
                prev[c][0] = prev[c][1]; prev[c][1] = prev[c][2]; prev[c][2] = v
                // K-weighted loudness.
                val k = hp[c].process(shelf[c].process(v))
                subSumSq += channelWeight(c) * k * k
            }
            if (prevCount < 3) prevCount++
            if (ch >= 2) {
                sumLR += l * r
                val mid = (l + r) / 2; val side = (l - r) / 2
                midSq += mid * mid; sideSq += side * side
            }
            // Silence.
            if (frameMax >= silenceThreshold) {
                if (firstLoudFrame < 0) firstLoudFrame = frames
                if (currentSilenceStart >= 0 && firstLoudFrame >= 0 &&
                    currentSilenceStart > firstLoudFrame
                ) {
                    longestMiddleSilence = max(longestMiddleSilence, frames - currentSilenceStart)
                }
                currentSilenceStart = -1
                lastLoudFrame = frames
            } else if (currentSilenceStart < 0) {
                currentSilenceStart = frames
            }
            // FFT buffer (L/R or mono duplicated).
            if (fftFill < fftSize) {
                fftBufL[fftFill] = l.toFloat()
                fftBufR[fftFill] = (if (ch >= 2) r else l).toFloat()
                fftFill++
            }
            framesSinceFft++
            if (fftFill >= fftSize && framesSinceFft >= fftHop) {
                runFft()
                fftFill = 0
                framesSinceFft = 0
            }
            frames++
            blockCount++
            if (blockCount >= blockFrames) {
                for (c in 0 until ch) {
                    val ms = blockSumSq[c] / blockCount
                    if (ms > 0) blockRmsDb[c].add(10 * log10(ms))
                    blockSumSq[c] = 0.0
                }
                blockCount = 0
            }
            subCount++
            if (subCount >= subBlockFrames) {
                subBlockMs.add(subSumSq / subCount)
                subSumSq = 0.0; subCount = 0
            }
        }
    }

    private fun channelWeight(c: Int): Double = when (c) {
        0, 1, 2 -> 1.0
        3 -> 0.0 // LFE excluded
        else -> 1.41 // surrounds +1.5dB
    }

    private fun catmullRom(p0: Double, p1: Double, p2: Double, p3: Double, t: Double): Double {
        val t2 = t * t; val t3 = t2 * t
        return 0.5 * ((2 * p1) + (-p0 + p2) * t +
            (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 +
            (-p0 + 3 * p1 - 3 * p2 + p3) * t3)
    }

    private fun runFft() {
        val magL = fftMagnitudes(fftBufL)
        val magR = if (ch >= 2) fftMagnitudes(fftBufR) else magL
        spectrumCount++
        val col = if (expectedFrames > 0) {
            ((frames.toDouble() / expectedFrames) * specCols).toInt().coerceIn(0, specCols - 1)
        } else {
            (spectrumCount % specCols).toInt()
        }
        for (bin in 1 until fftSize / 2) {
            val m = (magL[bin] + magR[bin]) / 2
            spectrumSum[bin] += m * m
        }
        // Map bins to log-frequency rows for the three grids.
        val nyquist = sampleRateHz / 2.0
        for (row in 0 until specRows) {
            // row 0 = top = high freq; log scale 40Hz..nyquist
            val fracTop = 1.0 - row.toDouble() / specRows
            val fracBot = 1.0 - (row + 1).toDouble() / specRows
            val fTop = 40.0 * (nyquist / 40.0).pow(fracTop)
            val fBot = 40.0 * (nyquist / 40.0).pow(fracBot)
            val binTop = min(fftSize / 2 - 1, max(1, (fTop / sampleRateHz * fftSize).toInt()))
            val binBot = max(1, (fBot / sampleRateHz * fftSize).toInt())
            var bestAll = 0.0; var bestL = 0.0; var bestR = 0.0
            for (bin in binBot..binTop) {
                bestL = max(bestL, magL[bin]); bestR = max(bestR, magR[bin])
                bestAll = max(bestAll, (magL[bin] + magR[bin]) / 2)
            }
            fun toDb(m: Double): Float =
                if (m <= 0) -120f else (20 * log10(m / (fftSize / 2.0))).toFloat()
            specGrids[0][col][row] = max(specGrids[0][col][row], toDb(bestAll))
            specGrids[1][col][row] = max(specGrids[1][col][row], toDb(bestL))
            specGrids[2][col][row] = max(specGrids[2][col][row], toDb(bestR))
        }
    }

    private fun fftMagnitudes(input: FloatArray): DoubleArray {
        val n = fftSize
        val re = DoubleArray(n); val im = DoubleArray(n)
        for (i in 0 until n) {
            val window = 0.5 - 0.5 * cos(2 * PI * i / (n - 1)) // Hann
            re[i] = input[i] * window
        }
        // Iterative Cooley-Tukey.
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cwr = 1.0; var cwi = 0.0
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cwr - im[i + k + len / 2] * cwi
                    val vi = re[i + k + len / 2] * cwi + im[i + k + len / 2] * cwr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nwr = cwr * wr - cwi * wi
                    cwi = cwr * wi + cwi * wr; cwr = nwr
                }
                i += len
            }
            len = len shl 1
        }
        return DoubleArray(n / 2) { sqrt(re[it] * re[it] + im[it] * im[it]) }
    }

    fun finish(): AudioAnalysisResult? {
        if (frames == 0L) return null
        if (subCount > 0) { subBlockMs.add(subSumSq / subCount); subSumSq = 0.0; subCount = 0 }
        fun db(v: Double): Double = if (v <= 0) -120.0 else 20 * log10(v)
        val overallPeak = peak.max()
        val peakCh = peak.indices.maxByOrNull { peak[it] } ?: 0
        val totalMs = (0 until ch).sumOf { sumSq[it] } / (frames * ch)
        val chPeakDb = (0 until ch).map { db(peak[it]) }
        val chRmsDb = (0 until ch).map { 10 * log10(max(sumSq[it] / frames, 1e-12)) }
        val chCrest = (0 until ch).map { chPeakDb[it] - chRmsDb[it] }
        fun drOf(list: List<Double>, peakDb: Double): Double {
            if (list.isEmpty()) return 0.0
            val sorted = list.sortedDescending()
            val top = sorted.take(max(1, sorted.size / 5)) // loudest 20%
            // DR-meter style: peak minus RMS of loudest blocks (approx).
            val meanMs = top.map { 10.0.pow(it / 10) }.average()
            return peakDb - 10 * log10(meanMs)
        }
        val chDr = (0 until ch).map { drOf(blockRmsDb[it], chPeakDb[it]) }
        val correlation = if (ch >= 2 && sumSq[0] > 0 && sumSq[1] > 0)
            (sumLR / sqrt(sumSq[0] * sumSq[1])).coerceIn(-1.0, 1.0) else null
        val balance = if (ch >= 2) chRmsDb[1] - chRmsDb[0] else null
        // Bands from accumulated spectrum.
        var sub: Double? = null; var bass: Double? = null
        var midB: Double? = null; var treb: Double? = null; var cutoff: Double? = null
        if (spectrumCount > 0) {
            fun bandDb(f1: Double, f2: Double): Double? {
                val b1 = max(1, (f1 / sampleRateHz * fftSize).toInt())
                val b2 = min(fftSize / 2 - 1, (f2 / sampleRateHz * fftSize).toInt())
                if (b2 < b1) return null
                var e = 0.0
                for (b in b1..b2) e += spectrumSum[b] / spectrumCount
                val norm = (fftSize / 2.0) * (fftSize / 2.0)
                return 10 * log10(max(e / norm, 1e-12))
            }
            sub = bandDb(10.0, 60.0); bass = bandDb(60.0, 250.0)
            midB = bandDb(250.0, 4000.0); treb = bandDb(4000.0, sampleRateHz / 2.0)
            var maxBinEnergy = 0.0
            for (b in 1 until fftSize / 2) maxBinEnergy = max(maxBinEnergy, spectrumSum[b])
            val threshold = maxBinEnergy * 1e-6 // -60 dB
            var highest = 0
            for (b in 1 until fftSize / 2) if (spectrumSum[b] >= threshold) highest = b
            if (highest > 0) cutoff = highest.toDouble() * sampleRateHz / fftSize
        }
        // Loudness: 400ms blocks (4 sub-blocks, hop 100ms), BS.1770 gating.
        fun loudnessOf(ms: Double): Double = -0.691 + 10 * log10(max(ms, 1e-12))
        val momentary = ArrayList<Double>()
        if (subBlockMs.size >= 4) {
            for (i in 0..subBlockMs.size - 4) {
                momentary.add((subBlockMs[i] + subBlockMs[i + 1] + subBlockMs[i + 2] + subBlockMs[i + 3]) / 4)
            }
        } else if (subBlockMs.isNotEmpty()) {
            momentary.add(subBlockMs.average())
        }
        var integrated: Double? = null
        var maxMomentary: Double? = null; var maxMomentaryAt = 0L
        if (momentary.isNotEmpty()) {
            val absGated = momentary.filter { loudnessOf(it) > -70.0 }
            if (absGated.isNotEmpty()) {
                val ungated = loudnessOf(absGated.average())
                val rel = absGated.filter { loudnessOf(it) > ungated - 10.0 }
                if (rel.isNotEmpty()) integrated = loudnessOf(rel.average())
            }
            val idx = momentary.indices.maxByOrNull { momentary[it] } ?: 0
            maxMomentary = loudnessOf(momentary[idx]); maxMomentaryAt = idx * 100L
        }
        // Short-term 3s (30 sub-blocks), hop 100ms; LRA percentiles.
        var maxShort: Double? = null; var maxShortAt = 0L; var lra: Double? = null
        if (subBlockMs.size >= 30) {
            val shortTerm = ArrayList<Double>()
            var window = (0 until 30).sumOf { subBlockMs[it] }
            shortTerm.add(window / 30)
            for (i in 30 until subBlockMs.size) {
                window += subBlockMs[i] - subBlockMs[i - 30]
                shortTerm.add(window / 30)
            }
            val idx = shortTerm.indices.maxByOrNull { shortTerm[it] } ?: 0
            maxShort = loudnessOf(shortTerm[idx]); maxShortAt = idx * 100L
            val gated = shortTerm.map { loudnessOf(it) }.filter { it > -70.0 }.sorted()
            if (gated.size >= 10) {
                val relThreshold = (integrated ?: gated.average()) - 20.0
                val rel = gated.filter { it > relThreshold }
                if (rel.size >= 10) {
                    fun pct(p: Double) = rel[min(rel.lastIndex, (p * rel.size).toInt())]
                    lra = pct(0.95) - pct(0.10)
                }
            }
        }
        val head = if (firstLoudFrame < 0) frames.toDouble() / sampleRateHz
            else firstLoudFrame.toDouble() / sampleRateHz
        val tail = if (lastLoudFrame < 0) 0.0
            else (frames - 1 - lastLoudFrame).toDouble() / sampleRateHz
        return AudioAnalysisResult(
            sampleRateHz = sampleRateHz,
            channels = ch,
            totalFrames = frames,
            peakDbfs = db(overallPeak),
            peakAtMs = peakAt[peakCh] * 1000 / sampleRateHz,
            truePeakDbtp = db(max(truePeak, overallPeak)),
            truePeakAtMs = truePeakAt * 1000 / sampleRateHz,
            rmsDbfs = 10 * log10(max(totalMs, 1e-12)),
            dcOffsetPercent = (0 until ch).sumOf { sum[it] } / (frames * ch) * 100,
            dynamicRangeDb = chDr.average(),
            channelPeakDb = chPeakDb,
            channelRmsDb = chRmsDb,
            channelCrestDb = chCrest,
            channelDrDb = chDr,
            correlation = correlation,
            balanceDb = balance,
            midDb = if (ch >= 2) 10 * log10(max(midSq / frames, 1e-12)) else null,
            sideDb = if (ch >= 2) 10 * log10(max(sideSq / frames, 1e-12)) else null,
            headSilenceSec = head,
            tailSilenceSec = tail,
            longestMiddleSilenceSec = longestMiddleSilence.toDouble() / sampleRateHz,
            clippingSamples = clipping,
            subBassDb = sub, bassDb = bass, midBandDb = midB, trebleDb = treb,
            spectralCutoffHz = cutoff,
            integratedLufs = integrated,
            loudnessRangeLu = lra,
            maxMomentaryLufs = maxMomentary,
            maxMomentaryAtMs = maxMomentaryAt,
            maxShortTermLufs = maxShort,
            maxShortTermAtMs = maxShortAt,
            spectrogramDb = specGrids.map { it },
            spectrogramCols = specCols,
            spectrogramRows = specRows,
        )
    }

    private class Biquad(
        private val b0: Double, private val b1: Double, private val b2: Double,
        private val a1: Double, private val a2: Double,
    ) {
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
        companion object {
            // BS.1770 K-weighting stage 1: high shelf (RBJ cookbook form
            // with the standard f0/G/Q parameters).
            fun shelf(sampleRate: Int): Biquad {
                val f0 = 1681.974450955533; val g = 3.999843853973347; val q = 0.7071752369554196
                val k = kotlin.math.tan(PI * f0 / sampleRate)
                val vh = 10.0.pow(g / 20.0)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1 + k / q + k * k
                return Biquad(
                    (vh + vb * k / q + k * k) / a0,
                    2 * (k * k - vh) / a0,
                    (vh - vb * k / q + k * k) / a0,
                    2 * (k * k - 1) / a0,
                    (1 - k / q + k * k) / a0,
                )
            }
            // Stage 2: high-pass.
            fun highPass(sampleRate: Int): Biquad {
                val f0 = 38.13547087602444; val q = 0.5003270373238773
                val k = kotlin.math.tan(PI * f0 / sampleRate)
                val a0 = 1 + k / q + k * k
                return Biquad(
                    1.0 / a0, -2.0 / a0, 1.0 / a0,
                    2 * (k * k - 1) / a0,
                    (1 - k / q + k * k) / a0,
                )
            }
        }
    }
}
