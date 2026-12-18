package com.avikobeat.app.mood

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

// Decodes a short excerpt of a song (from about a third in, where the
// chorus usually is) to mono samples at AudioAnalysis.RATE, with the
// phone's own decoders.
object PcmDecoder {
    fun excerpt(context: Context, uri: Uri, seconds: Int = 30, durationMs: Long = 0, startMs: Long? = null): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val total = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else durationMs * 1000
            val startUs = startMs?.let { it * 1000 } ?: if (total > seconds * 2_000_000L) total / 3 else 0L
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            codec = MediaCodec.createDecoderByType(mime).apply { configure(format, null, null, 0); start() }
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            val want = AudioAnalysis.RATE * seconds
            val out = FloatArray(want)
            var n = 0
            var pos = 0.0 // position in input frames, for the resampling
            var acc = 0f
            var accN = 0
            var inFrames = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var guard = 0
            while (n < want && guard++ < 20_000) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    val buf = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val bytesPerFrame = channels * (if (floatPcm) 4 else 2)
                    val frames = info.size / bytesPerFrame
                    val step = rate.toDouble() / AudioAnalysis.RATE
                    for (fr in 0 until frames) {
                        var sum = 0f
                        for (c in 0 until channels) sum += if (floatPcm) buf.float else buf.short / 32768f
                        // Each output sample is the mean of the input frames since
                        // the last one (a box filter): cheap, and it keeps the high
                        // end from folding down into the band the measures read.
                        acc += sum / channels
                        accN++
                        if (inFrames + fr >= pos && n < want) {
                            out[n++] = acc / accN
                            acc = 0f
                            accN = 0
                            pos += step
                        }
                    }
                    inFrames += frames
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return if (n >= AudioAnalysis.RATE * 3) out.copyOf(n) else null
        } catch (_: Exception) {
            return null
        } catch (_: OutOfMemoryError) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex.release() }
        }
    }
}
