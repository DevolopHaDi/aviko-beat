package com.avikobeat.app.sound

import com.avikobeat.app.mood.AudioAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

// What the sound of a song is like, measured on the phone from a few short
// pieces of the song itself (1.5.8, Myket mixes). Offline, plain Kotlin
// arithmetic, no native code and no model: about 30 s of mono 11025 Hz
// samples per song, well under a second of work on a Galaxy A04.
data class SoundProfile(
    // Beats per minute (60..180) and how clear the beat is (0..1).
    val bpm: Float,
    val beatClarity: Float,
    // Mean loudness in dBFS (about -40 quiet, -8 loud).
    val loudnessDb: Float,
    // Loud parts minus quiet parts in dB (95th - 10th percentile of 46 ms frames).
    val dynamicDb: Float,
    // Spectral centroid in Hz: where the "middle" of the sound is.
    val centroidHz: Float,
    // 0..1 share of the sound above 2 kHz.
    val brightness: Float,
    // Note starts per second.
    val onsetRate: Float,
    // -1 minor-sounding .. 1 major-sounding.
    val majorness: Float,
    // Pitch class of the best key, 0 = C .. 11 = B (major and minor share it).
    val key: Int,
) {
    // 0..1: how energetic it sounds (loud, busy, bright, fast).
    val energy: Float get() = SoundScore.energy(this)
    // 0..1: a rough "happy vs sad" from mode, brightness and tempo.
    val valence: Float get() = SoundScore.valence(this)
    // 0..1: a steady, clear beat in the dance range.
    val danceability: Float get() = SoundScore.danceability(this)
}

object SoundScore {
    private fun ramp(v: Float, lo: Float, hi: Float) = ((v - lo) / (hi - lo)).coerceIn(0f, 1f)

    fun energy(p: SoundProfile): Float {
        val loud = ramp(p.loudnessDb, -32f, -9f)
        val busy = ramp(p.onsetRate, 0.8f, 5.5f)
        val bright = ramp(p.centroidHz, 900f, 2600f)
        val fast = ramp(p.bpm, 70f, 150f)
        val tight = 1f - ramp(p.dynamicDb, 8f, 30f) // compressed, always loud
        return (0.34f * loud + 0.26f * busy + 0.16f * bright + 0.14f * fast + 0.10f * tight).coerceIn(0f, 1f)
    }

    fun valence(p: SoundProfile): Float {
        val mode = (p.majorness + 1f) / 2f
        val bright = ramp(p.centroidHz, 900f, 2400f)
        val tempo = ramp(p.bpm, 70f, 135f)
        return (0.5f * mode + 0.25f * bright + 0.25f * tempo).coerceIn(0f, 1f)
    }

    fun danceability(p: SoundProfile): Float {
        val inRange = exp(-0.5 * (log2(p.bpm.coerceAtLeast(1f) / 118.0) / 0.22).let { it * it }).toFloat()
        return (0.55f * p.beatClarity + 0.45f * inRange).coerceIn(0f, 1f)
    }
}

object SoundAnalysis {
    const val RATE = AudioAnalysis.RATE
    private const val FRAME = 512 // 46 ms
    private const val FFT = 1024
    private const val ENV_HOP = 128

    // Several pieces of one song -> one profile (medians, so one odd piece
    // such as a quiet intro does not decide). null when there is too little sound.
    fun analyze(pieces: List<FloatArray>, rate: Int = RATE): SoundProfile? {
        val ps = pieces.filter { it.size >= rate * 3 }.mapNotNull { piece(it, rate) }
        if (ps.isEmpty()) return null
        fun med(f: (SoundProfile) -> Float): Float {
            val v = ps.map(f).sorted()
            return if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2f
        }
        // The key and tempo of the clearest piece.
        val clear = ps.maxBy { it.beatClarity }
        return SoundProfile(
            bpm = clear.bpm,
            beatClarity = med { it.beatClarity },
            loudnessDb = med { it.loudnessDb },
            dynamicDb = med { it.dynamicDb },
            centroidHz = med { it.centroidHz },
            brightness = med { it.brightness },
            onsetRate = med { it.onsetRate },
            majorness = med { it.majorness },
            key = ps.groupingBy { it.key }.eachCount().maxBy { it.value }.key,
        )
    }

    fun piece(x: FloatArray, rate: Int = RATE): SoundProfile? {
        if (x.size < rate * 3) return null
        val loud = AudioAnalysis.loudness(x)
        if (loud < -70f) return null // silence
        val (bpm, clarity) = tempo(x, rate)
        val (centroid, bright, major, key) = spectrum(x, rate)
        return SoundProfile(
            bpm = bpm, beatClarity = clarity, loudnessDb = loud, dynamicDb = dynamicRange(x),
            centroidHz = centroid, brightness = bright, onsetRate = onsetRate(x, rate),
            majorness = major, key = key,
        )
    }

    // 95th minus 10th percentile of 46 ms frame loudness, silent frames left out.
    fun dynamicRange(x: FloatArray): Float {
        val n = x.size / FRAME
        if (n < 8) return 0f
        val db = FloatArray(n)
        for (i in 0 until n) {
            var s = 0.0
            for (j in i * FRAME until (i + 1) * FRAME) s += x[j] * x[j]
            db[i] = (10 * log10(s / FRAME + 1e-12)).toFloat()
        }
        val v = db.filter { it > -70f }.sorted()
        if (v.size < 8) return 0f
        return (v[(v.size * 0.95).toInt().coerceAtMost(v.size - 1)] - v[(v.size * 0.10).toInt()]).coerceAtLeast(0f)
    }

    // Onset strength: rises of high-passed short-frame energy (dB).
    private fun onsetEnvelope(x: FloatArray): FloatArray {
        val n = x.size / ENV_HOP
        val e = FloatArray(n)
        var prev = 0f
        for (i in 0 until n) {
            var s = 0.0
            for (j in i * ENV_HOP until (i + 1) * ENV_HOP) {
                val v = x[j] - prev
                prev = x[j]
                s += v * v
            }
            e[i] = (10 * log10(s / ENV_HOP + 1e-10)).toFloat()
        }
        val onset = FloatArray(n)
        for (i in 1 until n) onset[i] = max(0f, e[i] - e[i - 1])
        return onset
    }

    // Peaks of the onset strength over a moving threshold, per second.
    fun onsetRate(x: FloatArray, rate: Int = RATE): Float {
        val o = onsetEnvelope(x)
        if (o.size < 16) return 0f
        val fps = rate.toFloat() / ENV_HOP
        val w = (fps * 0.25f).roundToInt().coerceAtLeast(2) // 250 ms window
        var count = 0
        var last = -1000
        val minGap = (fps * 0.07f).roundToInt().coerceAtLeast(1) // 70 ms
        for (i in 1 until o.size - 1) {
            if (o[i] < 3f) continue // under 3 dB rise: not a note start
            if (o[i] < o[i - 1] || o[i] < o[i + 1]) continue
            var sum = 0f
            var k = 0
            for (j in maxOf(0, i - w)..minOf(o.size - 1, i + w)) { sum += o[j]; k++ }
            if (o[i] < 1.5f * sum / k) continue
            if (i - last < minGap) continue
            last = i
            count++
        }
        return count / (x.size.toFloat() / rate)
    }

    // (bpm, clarity 0..1): autocorrelation of the onset strength, 60..180 bpm,
    // a mild preference for 90..140; clarity is how far the best peak stands
    // out from the rest.
    fun tempo(x: FloatArray, rate: Int = RATE): Pair<Float, Float> {
        val onset = onsetEnvelope(x)
        if (onset.size < 64) return 0f to 0f
        val mean = onset.average().toFloat()
        // How much the sound actually rises at note starts: a steady tone
        // has a tiny, regular ripple that correlates well but is no beat.
        var sq = 0.0
        for (v in onset) sq += (v - mean) * (v - mean)
        val strength = ((sqrt(sq / onset.size) - 0.3) / 1.2).coerceIn(0.0, 1.0)
        for (i in onset.indices) onset[i] -= mean
        val fps = rate.toFloat() / ENV_HOP
        val minLag = (fps * 60f / 180f).roundToInt()
        val maxLag = (fps * 60f / 60f).roundToInt().coerceAtMost(onset.size / 2)
        if (maxLag <= minLag + 2) return 0f to 0f
        val ac = DoubleArray(maxLag + 2)
        var zero = 0.0
        for (v in onset) zero += v * v
        zero /= onset.size
        for (lag in minLag..maxLag + 1) {
            var s = 0.0
            for (i in 0 until onset.size - lag) s += onset[i] * onset[i + lag]
            ac[lag] = s / (onset.size - lag)
        }
        var bestLag = 0
        var best = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            val bpm = 60.0 * fps / lag
            val w = exp(-0.5 * (log2(bpm / 120.0) / 1.0).let { it * it })
            // A peak that its half lag (double tempo) also supports is the beat.
            val v = (ac[lag] + 0.5 * (if (lag * 2 <= maxLag) ac[lag * 2] else 0.0)) * w
            if (v > best) { best = v; bestLag = lag }
        }
        if (bestLag == 0 || ac[bestLag] <= 0 || zero <= 0) return 0f to 0f
        val a = ac[bestLag - 1]; val b = ac[bestLag]; val c = ac[bestLag + 1]
        val den = a - 2 * b + c
        val shift = if (den != 0.0) (0.5 * (a - c) / den).coerceIn(-0.5, 0.5) else 0.0
        val bpm = (60.0 * fps / (bestLag + shift)).toFloat()
        val clarity = (ac[bestLag] / zero * strength).toFloat().coerceIn(0f, 1f)
        return bpm to clarity
    }

    private data class Spec(val centroid: Float, val brightness: Float, val majorness: Float, val key: Int)

    private fun spectrum(x: FloatArray, rate: Int): Spec {
        val window = FloatArray(FFT) { (0.5 - 0.5 * cos(2 * PI * it / (FFT - 1))).toFloat() }
        val re = DoubleArray(FFT)
        val im = DoubleArray(FFT)
        val chroma = DoubleArray(12)
        val binHz = rate.toDouble() / FFT
        val pitchClass = IntArray(FFT / 2) { k ->
            val f = k * binHz
            if (f < 80 || f > 2000) -1 else (((12 * log2(f / 440.0)).roundToInt() + 9) % 12 + 12) % 12
        }
        var weighted = 0.0
        var mag = 0.0
        var high = 0.0
        var all = 0.0
        var pos = 0
        // Every other frame is enough for averages (half the work).
        while (pos + FFT <= x.size) {
            for (i in 0 until FFT) { re[i] = (x[pos + i] * window[i]).toDouble(); im[i] = 0.0 }
            AudioAnalysis.fft(re, im)
            for (k in 1 until FFT / 2) {
                val p = re[k] * re[k] + im[k] * im[k]
                val m = sqrt(p)
                val f = k * binHz
                weighted += f * m
                mag += m
                all += p
                if (f >= 2000) high += p
                val pc = pitchClass[k]
                if (pc >= 0) chroma[pc] += m
            }
            pos += FFT * 2
        }
        val centroid = if (mag > 0) (weighted / mag).toFloat() else 0f
        val bright = if (all > 0) (high / all * 6.0).coerceIn(0.0, 1.0).toFloat() else 0f
        val major = AudioAnalysis.majorness(chroma)
        val key = chroma.indices.maxByOrNull { chroma[it] } ?: 0
        return Spec(centroid, bright, major, key)
    }

    // Where in a song to listen: three pieces at 20 %, 45 % and 70 %, each
    // PIECE_SECONDS long (shorter songs: fewer pieces).
    const val PIECE_SECONDS = 10

    fun pieceStarts(durationMs: Long): List<Long> {
        val d = durationMs
        if (d <= 0) return listOf(0L)
        if (d < PIECE_SECONDS * 2_000L) return listOf(0L)
        return listOf(0.20, 0.45, 0.70).map { (d * it).toLong() }.filter { it + PIECE_SECONDS * 1000L <= d }.ifEmpty { listOf(0L) }
    }

    // A distance between two songs' sound for smooth orders and the radio.
    fun distance(a: SoundProfile, b: SoundProfile): Float {
        val bpmA = a.bpm.coerceAtLeast(1f)
        val bpmB = b.bpm.coerceAtLeast(1f)
        // Half and double tempo are close (a 70 bpm ballad next to 140).
        val t = minOf(abs(log2(bpmA / bpmB)), abs(log2(bpmA / bpmB) - 1f), abs(log2(bpmA / bpmB) + 1f)) / 0.5f
        val e = (a.energy - b.energy) / 0.25f
        val v = (a.valence - b.valence) / 0.35f
        val c = (a.centroidHz - b.centroidHz) / 900f
        val l = (a.loudnessDb - b.loudnessDb) / 8f
        return sqrt(t * t + 1.6f * e * e + v * v + 0.5f * c * c + 0.4f * l * l)
    }
}
