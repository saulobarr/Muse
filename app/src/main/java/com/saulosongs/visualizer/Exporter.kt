package com.saulosongs.visualizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.*
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * Offline MP4 export: decode audio to PCM, FFT per frame, render the same
 * SceneRenderer to a Bitmap, H.264 via MediaCodec (NV12), AAC track copied
 * from the source when it is AAC (most mp3/m4a exports should use m4a input;
 * otherwise video exports silent and the UI warns).
 */
object Exporter {
    data class Pcm(val samples: FloatArray, val sampleRate: Int)

    fun decodePcm(ctx: Context, uri: Uri): Pcm {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var track = -1; var format: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; format = f; break }
        }
        require(track >= 0 && format != null) { "Sem faixa de áudio" }
        ex.selectTrack(track)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0); codec.start()
        val sr = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val ch = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val out = ArrayList<Float>(sr * 60)
        val info = MediaCodec.BufferInfo(); var inputDone = false; var outputDone = false
        while (!outputDone) {
            if (!inputDone) {
                val idx = codec.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val buf = codec.getInputBuffer(idx)!!
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) { codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                    else { codec.queueInputBuffer(idx, 0, size, ex.sampleTime, 0); ex.advance() }
                }
            }
            val oidx = codec.dequeueOutputBuffer(info, 10_000)
            if (oidx >= 0) {
                val buf = codec.getOutputBuffer(oidx)!!
                buf.position(info.offset); buf.limit(info.offset + info.size)
                val shorts = buf.asShortBuffer()
                var i = 0
                while (i < shorts.remaining()) {
                    var sum = 0f
                    for (cch in 0 until ch) { if (i + cch < shorts.remaining()) sum += shorts.get(i + cch) / 32768f }
                    out.add(sum / ch); i += ch
                }
                codec.releaseOutputBuffer(oidx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        codec.stop(); codec.release(); ex.release()
        return Pcm(out.toFloatArray(), sr)
    }

    private fun bitmapToNv12(bmp: Bitmap, out: ByteArray) {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        var yIdx = 0; var uvIdx = w * h
        for (y in 0 until h) for (x in 0 until w) {
            val p = px[y * w + x]
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val yy = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
            out[yIdx++] = yy.coerceIn(0, 255).toByte()
            if (y % 2 == 0 && x % 2 == 0) {
                val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                out[uvIdx++] = u.coerceIn(0, 255).toByte(); out[uvIdx++] = v.coerceIn(0, 255).toByte()
            }
        }
    }

    fun export(ctx: Context, uri: Uri, renderer: SceneRenderer, title: String,
               width: Int, height: Int, onProgress: (Int) -> Unit): File {
        val pcm = decodePcm(ctx, uri)
        val fps = 30; val durationSec = pcm.samples.size.toFloat() / pcm.sampleRate
        val frames = (durationSec * fps).toInt()
        val outFile = File(ctx.cacheDir, "saulo_visualizer_${System.currentTimeMillis()}.mp4")
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)
            setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); encoder.start()

        // Optional AAC copy track
        val ex = MediaExtractor(); ex.setDataSource(ctx, uri, null)
        var aTrack = -1; var aFormat: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC) { aTrack = i; aFormat = f; break }
        }
        var muxAudio = -1; var muxVideo = -1; var muxStarted = false
        val info = MediaCodec.BufferInfo()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val nv12 = ByteArray(width * height * 3 / 2)
        var prevBass = 0f; var kick = 0f
        val win = 2048; val window = FloatArray(win)

        fun drain(end: Boolean) {
            while (true) {
                val idx = encoder.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxVideo = muxer.addTrack(encoder.outputFormat)
                    if (aFormat != null) { muxAudio = muxer.addTrack(aFormat); ex.selectTrack(aTrack) }
                    muxer.start(); muxStarted = true
                } else if (idx >= 0) {
                    val buf = encoder.getOutputBuffer(idx)!!
                    if (info.size > 0 && muxStarted) { buf.position(info.offset); buf.limit(info.offset + info.size); muxer.writeSampleData(muxVideo, buf, info) }
                    encoder.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else break
            }
        }

        for (frame in 0 until frames) {
            val t = frame.toFloat() / fps
            val center = (t * pcm.sampleRate).toInt()
            for (i in 0 until win) {
                val s = center - win / 2 + i
                val hann = 0.5f - 0.5f * cos(2f * PI.toFloat() * i / win)
                window[i] = (if (s in pcm.samples.indices) pcm.samples[s] else 0f) * hann
            }
            val bars = Fft.bars(Fft.magnitudes(window), pcm.sampleRate)
            val bass = bars.take(8).average().toFloat()
            kick = max(kick * 0.82f, if (bass - prevBass > 0.10f) min(1f, (bass - prevBass) * 4f) else 0f)
            prevBass = bass
            renderer.draw(canvas, width, height, t, bars, bass, kick, title)
            bitmapToNv12(bmp, nv12)
            val inIdx = encoder.dequeueInputBuffer(100_000)
            if (inIdx >= 0) {
                val buf = encoder.getInputBuffer(inIdx)!!; buf.clear(); buf.put(nv12)
                encoder.queueInputBuffer(inIdx, 0, nv12.size, (t * 1_000_000).toLong(), 0)
            }
            drain(false)
            if (frame % 15 == 0) onProgress((frame * 100 / max(1, frames)))
        }
        val inIdx = encoder.dequeueInputBuffer(100_000)
        if (inIdx >= 0) encoder.queueInputBuffer(inIdx, 0, 0, (durationSec * 1_000_000).toLong(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        drain(true)

        if (muxStarted && muxAudio >= 0) {
            val buf = ByteBuffer.allocate(512 * 1024); val ai = MediaCodec.BufferInfo()
            while (true) {
                val size = ex.readSampleData(buf, 0); if (size < 0) break
                ai.offset = 0; ai.size = size; ai.presentationTimeUs = ex.sampleTime
                ai.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                muxer.writeSampleData(muxAudio, buf, ai); ex.advance()
            }
        }
        encoder.stop(); encoder.release(); ex.release()
        if (muxStarted) muxer.stop(); muxer.release(); bmp.recycle()
        onProgress(100)
        return outFile
    }
}
