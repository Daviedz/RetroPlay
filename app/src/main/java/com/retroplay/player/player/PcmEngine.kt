package com.retroplay.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * RetroPlay's own player for a USB DAC. Two uses:
 *  - bit-perfect ([bitPerfect] = true), described below;
 *  - processed ([bitPerfect] = false): the same decoder, but float samples through RetroPlay's own equalizer ([FirEq])
 *    and balance into a float AudioTrack at the song's rate, for high-rate songs in "original sample rate" mode
 *    (Android's EQ effect makes those stutter on some phones). Android's mixer still applies the phone volume.
 *
 * Bit-perfect player for a USB DAC: MediaExtractor + MediaCodec decode the file, the samples are put into the DAC's
 * integer format WITHOUT any change of value (16/24-bit sources fit exactly in 24/32-bit words), and an AudioTrack at the
 * file's own sample rate sends them to the DAC (the framework's bit-perfect mixer passes them through untouched).
 * No volume, balance or equalizer is applied here: those would change the samples.
 *
 * One instance plays one file; [release] it before the next one.
 */
class PcmEngine(
    private val ctx: Context,
    private val attrs: AudioAttributes,
    private val uri: Uri,
    private val device: AudioDeviceInfo,
    private val outFormat: AudioFormat,        // the DAC mode exactly as offered (rate, encoding, channel mask)
    val bitPerfect: Boolean,
    private val onPrepared: () -> Unit,
    private val onCompletion: () -> Unit,
    private val onError: (String) -> Unit,
    private val onVis: (fft: ByteArray, wave: ByteArray) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile private var quit = false
    @Volatile private var playing = false
    @Volatile private var baseMs = 0L          // position of the first frame written after the last start / seek
    private val seekReq = AtomicLong(-1)
    @Volatile var durationMs = 0L; private set
    @Volatile var prepared = false; private set

    private val outRate = outFormat.sampleRate
    private val outEncoding = if (bitPerfect) outFormat.encoding else AudioFormat.ENCODING_PCM_FLOAT
    private val eq: FirEq? = if (bitPerfect) null else FirEq(outRate)

    /** Processed mode only: the equalizer curve and the balance gains. */
    fun setEq(on: Boolean, preampDb: Float, curve: (Float) -> Float) { eq?.setSpec(on, preampDb, curve) }
    fun setGains(left: Float, right: Float) { eq?.let { it.gainL = left; it.gainR = right } }
    private val outBytes = when (outEncoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 2
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        else -> 4                               // PCM_32BIT, PCM_FLOAT
    }

    val positionMs: Long
        get() {
            val t = track ?: return 0
            if (!prepared) return 0
            return try { baseMs + (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL) * 1000L / outRate } catch (_: Exception) { baseMs }
        }

    /** Opens the file and the DAC on a worker thread; [onPrepared] runs on the main thread. */
    fun prepare() {
        thread = Thread({ run() }, "RetroPlayPcm").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun play() {
        playing = true
        try { track?.play() } catch (_: Exception) {}
    }

    fun pause() {
        playing = false
        try { track?.pause() } catch (_: Exception) {}
    }

    fun seekTo(ms: Long) { seekReq.set(ms.coerceAtLeast(0)) }

    fun release() {
        quit = true
        playing = false
        thread?.let { try { it.join(1500) } catch (_: InterruptedException) {} }
        thread = null
        try { track?.pause(); track?.flush() } catch (_: Exception) {}
        try { track?.release() } catch (_: Exception) {}
        try { codec?.stop() } catch (_: Exception) {}
        try { codec?.release() } catch (_: Exception) {}
        try { extractor?.release() } catch (_: Exception) {}
        track = null; codec = null; extractor = null
    }

    // ---------------------------------------------------------------- worker

    private fun run() {
        try {
            open()
        } catch (e: Throwable) {
            UsbAudio.note("bit-perfect open failed", e)
            if (!quit) main.post { onError("USB DAC: can't open (${e.message ?: e.javaClass.simpleName})") }
            return
        }
        prepared = true
        main.post { if (!quit) onPrepared() }
        try {
            loop()
        } catch (e: Throwable) {
            UsbAudio.note("bit-perfect playback failed", e)
            if (!quit) main.post { onError("USB DAC playback error") }
        }
    }

    private var inEnc = AudioFormat.ENCODING_PCM_16BIT    // the decoder's output encoding
    private val inFormatFloat get() = inEnc == AudioFormat.ENCODING_PCM_FLOAT
    private var raw = false
    /** For the fidelity page: the decoder used and whether it gives float samples. */
    @Volatile var decoderName: String? = null; private set
    val decodedEncoding: Int get() = inEnc
    val routedDevice: AudioDeviceInfo? get() = try { track?.routedDevice } catch (_: Exception) { null }
    private var inChannels = 2

    private fun open() {
        val ex = MediaExtractor().also { extractor = it }
        ex.setDataSource(ctx, uri, null)
        var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { ex.selectTrack(i); fmt = f; break }
        }
        fmt ?: error("no audio track")
        durationMs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) / 1000 else 0
        inChannels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        // ask the decoder for float: holds a 24-bit sample exactly; decoders that can't, give 16-bit.
        // Raw PCM (Android's FLAC / WAV extractors): the "decoder" only passes the extractor's samples on in the
        // extractor's own format (24-bit FLAC = 32-bit integers), so never ask it for another one.
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        raw = mime == MediaFormat.MIMETYPE_AUDIO_RAW
        val rawEnc = encOf(fmt)
        if (!raw && outEncoding != AudioFormat.ENCODING_PCM_16BIT) fmt.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
        val c = MediaCodec.createDecoderByType(mime).also { codec = it }
        decoderName = try { c.name } catch (_: Exception) { null }
        c.configure(fmt, null, null, 0)
        c.start()
        inEnc = if (raw) rawEnc else encOf(c.outputFormat)

        // the track must match the DAC mode exactly (including how its 2 channels are described) to be bit-perfect
        // (processed mode: a float track at the song's rate; Android's mixer runs at that rate too, see UsbAudio)
        val af = if (bitPerfect) outFormat else AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(outRate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val min = AudioTrack.getMinBufferSize(outRate, AudioFormat.CHANNEL_OUT_STEREO, outEncoding).coerceAtLeast(4096)
        val t = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(af)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(min * 2, outRate / (if (bitPerfect) 4 else 2) * 2 * outBytes))   // ~250 / 500 ms
            .build()
        if (t.state != AudioTrack.STATE_INITIALIZED) { t.release(); error("DAC refused ${outRate} Hz") }
        t.setPreferredDevice(device)
        track = t
        UsbAudio.note("${if (bitPerfect) "bit-perfect" else "own engine + EQ"} open: ${outRate} Hz ${UsbAudio.encodingName(outEncoding)}, decoder ${UsbAudio.encodingName(inEnc)}${if (raw) " (raw PCM)" else ""}, ch $inChannels")
    }

    private var outBuf: ByteBuffer = ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
    private var skipFrames = 0L
    private var framesWritten = 0L

    private fun loop() {
        val c = codec!!
        val ex = extractor!!
        val t = track!!
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var completed = false
        while (!quit) {
            val req = seekReq.getAndSet(-1)
            if (req >= 0) {
                try { t.pause(); t.flush() } catch (_: Exception) {}
                c.flush()
                eq?.reset()
                ex.seekTo(req * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val at = (ex.sampleTime.takeIf { it >= 0 } ?: (req * 1000)) / 1000
                skipFrames = ((req - at).coerceAtLeast(0) * outRate / 1000)
                baseMs = req
                framesWritten = 0
                inputDone = false; outputDone = false; completed = false
                if (playing) t.play()
                continue
            }
            if (outputDone) {
                // all decoded: wait until the DAC has played the last frame, then report the end once
                val head = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                if (!completed && playing && head >= framesWritten) {
                    completed = true
                    main.post { if (!quit) onCompletion() }
                }
                Thread.sleep(20)
                continue
            }
            if (!inputDone) {
                val ii = c.dequeueInputBuffer(5000)
                if (ii >= 0) {
                    val buf = c.getInputBuffer(ii)!!
                    val n = ex.readSampleData(buf, 0)
                    if (n < 0) {
                        c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        c.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val oi = c.dequeueOutputBuffer(info, 5000)
            when {
                oi >= 0 -> {
                    val ob = c.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        convertAndWrite(ob.slice().order(ByteOrder.LITTLE_ENDIAN), t)
                    }
                    c.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        eq?.flush { b, n -> writeFloats(b, n, t) }
                        outputDone = true
                    }
                }
                oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = c.outputFormat
                    if (!raw) inEnc = encOf(f)
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE) && f.getInteger(MediaFormat.KEY_SAMPLE_RATE) != outRate)
                        UsbAudio.note("decoder rate ${f.getInteger(MediaFormat.KEY_SAMPLE_RATE)} != DAC $outRate")
                }
            }
        }
    }

    // ---------------------------------------------------------------- samples

    private val visRing = FloatArray(1024)
    private var visPos = 0
    private var visLast = 0L

    /** Decoder frames (float or 16-bit, any channel count) -> stereo frames in the DAC format, values unchanged. */
    private fun convertAndWrite(src: ByteBuffer, t: AudioTrack) {
        eq?.let { processAndWrite(src, t, it); return }
        val inBytes = inBytesOf(inEnc)
        val ch = inChannels.coerceAtLeast(1)
        var frames = src.remaining() / (inBytes * ch)
        var first = 0
        if (skipFrames > 0) {
            val s = minOf(skipFrames, frames.toLong()).toInt()
            skipFrames -= s; first = s
        }
        val need = (frames - first) * 2 * outBytes
        if (need <= 0) return
        if (outBuf.capacity() < need) outBuf = ByteBuffer.allocateDirect(need * 2).order(ByteOrder.LITTLE_ENDIAN)
        val o = outBuf
        o.clear()
        for (f in first until frames) {
            val base = f * ch * inBytes
            for (k in 0 until 2) {
                val idx = base + (if (ch == 1) 0 else k) * inBytes
                if (inFormatFloat) putFloat(o, readF(src, idx)) else putInt32(o, readI32(src, idx))
                if (k == 0) {
                    val v = readF(src, idx)
                    visRing[visPos] = v; visPos = (visPos + 1) and 1023
                }
            }
        }
        o.flip()
        val total = o.remaining()
        while (o.hasRemaining() && !quit && seekReq.get() < 0) {
            val n = t.write(o, o.remaining(), AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) error("AudioTrack write $n")
            if (n == 0) Thread.sleep(5)
        }
        framesWritten += (total - o.remaining()) / (2 * outBytes)
        val now = System.nanoTime()
        if (now - visLast > 45_000_000L) { visLast = now; emitVis() }
    }

    private var fBuf = FloatArray(8192)

    /** Processed mode: decoder frames -> stereo float -> RetroPlay's EQ + balance -> float track. */
    private fun processAndWrite(src: ByteBuffer, t: AudioTrack, e: FirEq) {
        val inBytes = inBytesOf(inEnc)
        val ch = inChannels.coerceAtLeast(1)
        val frames = src.remaining() / (inBytes * ch)
        var first = 0
        if (skipFrames > 0) {
            val s = minOf(skipFrames, frames.toLong()).toInt()
            skipFrames -= s; first = s
        }
        val cnt = frames - first
        if (cnt <= 0) return
        if (fBuf.size < cnt * 2) fBuf = FloatArray(cnt * 2)
        val b = fBuf
        for (f in first until frames) {
            val base = f * ch * inBytes
            for (k in 0 until 2) {
                val idx = base + (if (ch == 1) 0 else k) * inBytes
                b[2 * (f - first) + k] = readF(src, idx)
            }
        }
        e.process(b, cnt) { o, n -> writeFloats(o, n, t) }
    }

    private fun writeFloats(o: FloatArray, frames: Int, t: AudioTrack) {
        for (f in 0 until frames) { visRing[visPos] = o[2 * f]; visPos = (visPos + 1) and 1023 }
        var off = 0
        val total = frames * 2
        while (off < total && !quit && seekReq.get() < 0) {
            val n = t.write(o, off, total - off, AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) error("AudioTrack write $n")
            if (n == 0) Thread.sleep(5) else off += n
        }
        framesWritten += off / 2
        val now = System.nanoTime()
        if (now - visLast > 45_000_000L) { visLast = now; emitVis() }
    }

    private fun encOf(f: MediaFormat): Int =
        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT

    private fun inBytesOf(e: Int): Int = when (e) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> 2
    }

    private fun get24(src: ByteBuffer, i: Int): Int =
        (src.get(i).toInt() and 0xFF) or ((src.get(i + 1).toInt() and 0xFF) shl 8) or (src.get(i + 2).toInt() shl 16)

    /** One decoded sample as float (-1..1). */
    private fun readF(src: ByteBuffer, i: Int): Float = when (inEnc) {
        AudioFormat.ENCODING_PCM_FLOAT -> src.getFloat(i).let { if (it.isNaN()) 0f else it }
        AudioFormat.ENCODING_PCM_32BIT -> src.getInt(i) / 2147483648f
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> get24(src, i) / 8388608f
        AudioFormat.ENCODING_PCM_8BIT -> ((src.get(i).toInt() and 0xFF) - 128) / 128f
        else -> src.getShort(i) / 32768f
    }

    /** One decoded integer sample, left-justified in 32 bits (exact). */
    private fun readI32(src: ByteBuffer, i: Int): Int = when (inEnc) {
        AudioFormat.ENCODING_PCM_32BIT -> src.getInt(i)
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> get24(src, i) shl 8
        AudioFormat.ENCODING_PCM_8BIT -> ((src.get(i).toInt() and 0xFF) - 128) shl 24
        else -> src.getShort(i).toInt() shl 16
    }

    private fun putInt32(o: ByteBuffer, v: Int) {
        when (outEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> o.putShort((v shr 16).toShort())
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> put24(o, v shr 8)
            AudioFormat.ENCODING_PCM_FLOAT -> o.putFloat(v / 2147483648f)
            else -> o.putInt(v)
        }
    }

    private fun putFloat(o: ByteBuffer, v: Float) {
        val x = v.coerceIn(-1f, 1f).toDouble()
        when (outEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> o.putShort((x * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> put24(o, (x * 8388608.0).roundToInt().coerceIn(-8388608, 8388607))
            AudioFormat.ENCODING_PCM_FLOAT -> o.putFloat(x.toFloat())
            else -> o.putInt((x * 2147483648.0).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
        }
    }

    private fun put24(o: ByteBuffer, v: Int) {
        o.put((v and 0xFF).toByte()); o.put(((v shr 8) and 0xFF).toByte()); o.put(((v shr 16) and 0xFF).toByte())
    }

    // ---------------------------------------------------------------- visualizer (same byte layout as android Visualizer)

    private val re = FloatArray(1024)
    private val im = FloatArray(1024)

    private fun emitVis() {
        val n = 1024
        val wave = ByteArray(n)
        for (i in 0 until n) {
            val v = visRing[(visPos + i) and 1023].let { if (it.isNaN()) 0f else it.coerceIn(-1f, 1f) }
            wave[i] = ((v * 127f).roundToInt() + 128).coerceIn(0, 255).toByte()
            re[i] = v * (0.5f - 0.5f * cos(2.0 * PI * i / (n - 1)).toFloat())
            im[i] = 0f
        }
        fft(re, im)
        val out = ByteArray(n)
        val scale = 512f / n                      // a full-scale sine lands near the top of the Visualizer range
        out[0] = (re[0] * scale).roundToInt().coerceIn(-128, 127).toByte()
        out[1] = (re[n / 2] * scale).roundToInt().coerceIn(-128, 127).toByte()
        for (k in 1 until n / 2) {
            out[2 * k] = (re[k] * scale).roundToInt().coerceIn(-128, 127).toByte()
            out[2 * k + 1] = (im[k] * scale).roundToInt().coerceIn(-128, 127).toByte()
        }
        main.post { if (!quit && playing) onVis(out, wave) }
    }

    private fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = x[i]; x[i] = x[j]; x[j] = t; t = y[i]; y[i] = y[j]; y[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val tr = x[b] * cr - y[b] * ci
                    val ti = x[b] * ci + y[b] * cr
                    x[b] = x[a] - tr; y[b] = y[a] - ti
                    x[a] += tr; y[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

}
