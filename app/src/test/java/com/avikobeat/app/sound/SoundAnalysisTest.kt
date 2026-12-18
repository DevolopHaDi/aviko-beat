package com.avikobeat.app.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

// The on-device sound measures (1.5.8, Myket mixes) on made-up signals whose
// answer is known: a click track at a set tempo, loud and quiet sines,
// bright and dark tones, major and minor chords, silence.
class SoundAnalysisTest {
    private val rate = SoundAnalysis.RATE

    private fun clicks(bpm: Double, seconds: Int = 10, amp: Double = 0.6, seed: Long = 1): FloatArray {
        val x = FloatArray(rate * seconds)
        val period = rate * 60.0 / bpm
        val rnd = Random(seed)
        var t = 0.0
        while (t.toInt() < x.size - 300) {
            val i = t.toInt()
            for (j in 0 until 300) x[i + j] += (rnd.nextGaussian() * amp * exp(-j / 50.0)).toFloat()
            t += period
        }
        return x
    }

    private fun sine(freq: Double, amp: Double, seconds: Int = 10) =
        FloatArray(rate * seconds) { (amp * sin(2 * PI * freq * it / rate)).toFloat() }

    private fun chords(vararg chords: DoubleArray, seconds: Int = 12): FloatArray {
        val x = FloatArray(rate * seconds)
        for (n in x.indices) {
            val c = chords[(n / (rate * 2)) % chords.size]
            var v = 0.0
            for (f in c) v += sin(2 * PI * f * n / rate)
            x[n] = (v / c.size * 0.5).toFloat()
        }
        return x
    }

    @Test fun clickTrackAt120Bpm() {
        val (bpm, clarity) = SoundAnalysis.tempo(clicks(120.0))
        assertEquals(120f, bpm, 120f * 0.04f)
        assertTrue("a click track has a clear beat: $clarity", clarity > 0.3f)
    }

    @Test fun otherTemposAreFoundToo() {
        for (want in listOf(80.0, 96.0, 140.0, 165.0)) {
            val (bpm, _) = SoundAnalysis.tempo(clicks(want, seconds = 12))
            assertEquals("tempo $want", want.toFloat(), bpm, want.toFloat() * 0.05f)
        }
    }

    @Test fun clickTrackOnsetsPerSecond() {
        // 120 bpm = 2 clicks a second.
        assertEquals(2f, SoundAnalysis.onsetRate(clicks(120.0)), 0.3f)
        assertEquals(4f, SoundAnalysis.onsetRate(clicks(240.0)), 0.5f)
    }

    @Test fun steadyToneHasNoClearBeat() {
        val (_, clarity) = SoundAnalysis.tempo(sine(440.0, 0.5))
        assertTrue("a steady tone has no beat: $clarity", clarity < 0.2f)
    }

    @Test fun loudAndQuietSines() {
        val loud = SoundAnalysis.piece(sine(440.0, 0.5))!!
        val quiet = SoundAnalysis.piece(sine(440.0, 0.02))!!
        // 20 log10(0.5 / 0.02) = 28 dB apart.
        assertEquals(28f, loud.loudnessDb - quiet.loudnessDb, 0.5f)
        assertEquals(-9f, loud.loudnessDb, 0.5f) // RMS of a 0.5 sine
        assertTrue("loud sounds more energetic", loud.energy > quiet.energy + 0.25f)
        assertTrue("a steady sine has little dynamic range", loud.dynamicDb < 2f)
    }

    @Test fun dynamicRangeOfLoudThenQuiet() {
        val x = sine(440.0, 0.5, 10)
        for (i in x.size / 2 until x.size) x[i] *= 0.05f // second half 26 dB quieter
        assertEquals(26f, SoundAnalysis.dynamicRange(x), 2f)
    }

    @Test fun brightAndDarkTones() {
        val bright = SoundAnalysis.piece(sine(3000.0, 0.3))!!
        val dark = SoundAnalysis.piece(sine(200.0, 0.3))!!
        assertEquals(3000f, bright.centroidHz, 150f)
        assertEquals(200f, dark.centroidHz, 60f)
        assertTrue(bright.brightness > 0.9f)
        assertTrue(dark.brightness < 0.05f)
    }

    @Test fun majorAndMinorChords() {
        val cMajor = doubleArrayOf(261.63, 329.63, 392.0)
        val fMajor = doubleArrayOf(349.23, 440.0, 523.25)
        val gMajor = doubleArrayOf(392.0, 493.88, 587.33)
        val aMinor = doubleArrayOf(220.0, 261.63, 329.63)
        val dMinor = doubleArrayOf(293.66, 349.23, 440.0)
        val eMinor = doubleArrayOf(329.63, 392.0, 493.88)
        val major = SoundAnalysis.piece(chords(cMajor, fMajor, gMajor, cMajor))!!
        val minor = SoundAnalysis.piece(chords(aMinor, dMinor, eMinor, aMinor))!!
        assertTrue("major ${major.majorness} > minor ${minor.majorness}", major.majorness > minor.majorness)
        assertTrue(major.majorness > 0f)
        assertTrue(minor.majorness < 0f)
        assertTrue("happier", major.valence > minor.valence)
    }

    @Test fun silenceAndTooShortGiveNothing() {
        assertNull(SoundAnalysis.piece(FloatArray(rate * 10)))
        assertNull(SoundAnalysis.piece(sine(440.0, 0.5, 2)))
        assertNull(SoundAnalysis.analyze(emptyList()))
        assertNull(SoundAnalysis.analyze(listOf(FloatArray(rate * 10))))
    }

    @Test fun piecesAreCombinedByMedian() {
        // A quiet intro piece does not decide: two loud click pieces win.
        fun song(seed: Long) = clicks(120.0, amp = 0.6, seed = seed).also { x -> val b = sine(110.0, 0.3); for (i in x.indices) x[i] += b[i] }
        val p = SoundAnalysis.analyze(listOf(song(1), sine(440.0, 0.01), song(2)))
        assertNotNull(p)
        assertEquals(120f, p!!.bpm, 5f)
        assertTrue(p.loudnessDb > -25f)
    }

    @Test fun energeticBeatVersusSoftTone() {
        val drums = clicks(128.0, amp = 0.9)
        // A bright hi-hat between the beats and a loud bass and synth under them.
        val hats = clicks(256.0, amp = 0.25, seed = 7)
        val bass = sine(110.0, 0.35)
        val synth = sine(1760.0, 0.12)
        for (i in drums.indices) drums[i] += hats[i] + bass[i] + synth[i]
        val loudBeat = SoundAnalysis.piece(drums)!!
        val soft = SoundAnalysis.piece(sine(220.0, 0.03))!!
        assertTrue("$loudBeat", loudBeat.energy > 0.5f)
        assertTrue("$soft", soft.energy < 0.3f)
        assertTrue(loudBeat.danceability > soft.danceability)
    }

    @Test fun piecesComeFromInsideTheSong() {
        assertEquals(listOf(0L), SoundAnalysis.pieceStarts(0))
        assertEquals(listOf(0L), SoundAnalysis.pieceStarts(15_000))
        val starts = SoundAnalysis.pieceStarts(200_000)
        assertEquals(listOf(40_000L, 90_000L, 140_000L), starts)
        starts.forEach { assertTrue(it + SoundAnalysis.PIECE_SECONDS * 1000 <= 200_000) }
    }

    @Test fun halfAndDoubleTempoAreClose() {
        val base = SoundProfile(70f, 0.5f, -14f, 12f, 1500f, 0.3f, 2f, 0.2f, 0)
        val dbl = base.copy(bpm = 140f)
        val other = base.copy(bpm = 100f)
        assertTrue(SoundAnalysis.distance(base, dbl) < SoundAnalysis.distance(base, other))
        assertEquals(0f, SoundAnalysis.distance(base, base), 1e-6f)
        assertTrue(abs(SoundAnalysis.distance(base, other) - SoundAnalysis.distance(other, base)) < 1e-5f)
    }
}
