package com.retroplay.player.player

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * 1.15.2: RetroPlay's own FLAC frame reader, used in place of MediaExtractor for FLAC files above 16 bits.
 *
 * Android's FLAC extractor decodes inside the extractor and gives 16-bit samples to apps (checked on the user's phone:
 * a 24-bit file comes out at 2 bytes per sample), so the lower 8 bits of a 24-bit file were lost. This reader only finds
 * the FLAC frames in the file (frame header with its CRC-8, the whole frame with its CRC-16) and hands them, still
 * compressed, to Android's FLAC decoder (c2.android.flac.decoder), which is asked for float output and keeps all 24 bits.
 *
 * Works like MediaExtractor: [readSampleData], [sampleTimeUs], [advance], [seekTo]. Not thread-safe.
 */
class FlacReader private constructor(
    private val pfd: ParcelFileDescriptor,
    private val ch: FileChannel,
    private val audioStart: Long,
    private val fileLen: Long,
    si: ByteArray,                              // the 34 bytes of STREAMINFO
) {
    val minBlock: Int = ((si[0].toInt() and 0xFF) shl 8) or (si[1].toInt() and 0xFF)
    val maxBlock: Int = ((si[2].toInt() and 0xFF) shl 8) or (si[3].toInt() and 0xFF)
    val maxFrame: Int = ((si[7].toInt() and 0xFF) shl 16) or ((si[8].toInt() and 0xFF) shl 8) or (si[9].toInt() and 0xFF)
    private val packed: Long = (0 until 8).fold(0L) { a, i -> (a shl 8) or (si[10 + i].toLong() and 0xFF) }
    val rate: Int = (packed ushr 44).toInt()
    val channels: Int = ((packed ushr 41) and 7).toInt() + 1
    val bits: Int = ((packed ushr 36) and 31).toInt() + 1
    val totalSamples: Long = packed and 0xFFFFFFFFFL
    val durationUs: Long get() = if (rate > 0) totalSamples * 1_000_000L / rate else 0

    /** "fLaC" + a last STREAMINFO block: what Android's FLAC decoder takes as csd-0. */
    private val csd: ByteArray = ByteArray(42).also {
        it[0] = 'f'.code.toByte(); it[1] = 'L'.code.toByte(); it[2] = 'a'.code.toByte(); it[3] = 'C'.code.toByte()
        it[4] = 0x80.toByte(); it[5] = 0; it[6] = 0; it[7] = 34
        System.arraycopy(si, 0, it, 8, 34)
    }

    /** Decoder format: float output (exact for 24-bit), input buffers big enough for the largest frame. */
    fun mediaFormat(): MediaFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, rate, channels).apply {
        setByteBuffer("csd-0", ByteBuffer.wrap(csd))
        setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_FLOAT)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, if (maxFrame > 0) maxOf(maxFrame + 64, 65536) else 1 shl 20)
        setLong(MediaFormat.KEY_DURATION, durationUs)
    }

    // ---- a window of the file in memory
    private var buf = ByteArray(WINDOW)
    private var bufPos = 0L
    private var bufLen = 0

    private fun load(off: Long, need: Int) {
        if (buf.size < need) buf = ByteArray(need)
        bufPos = off
        bufLen = 0
        val bb = ByteBuffer.wrap(buf)
        while (bb.hasRemaining()) {
            val n = ch.read(bb, off + bb.position())
            if (n <= 0) break
        }
        bufLen = bb.position()
    }

    /** One byte of the file (0..255), or -1 past the end. */
    private fun at(off: Long): Int {
        if (off >= fileLen || off < 0) return -1
        if (off < bufPos || off >= bufPos + bufLen) load(off, WINDOW)
        val i = (off - bufPos).toInt()
        return if (i < bufLen) buf[i].toInt() and 0xFF else -1
    }

    // ---- frames
    private val hb = IntArray(16)

    /** Length of a valid frame header at [off] (sync, reserved bits, coded number, CRC-8), or 0. */
    private fun headerLen(off: Long): Int {
        if (at(off) != 0xFF) return 0
        for (k in 0 until 16) { hb[k] = at(off + k); if (hb[k] < 0) return 0 }
        if (hb[1] and 0xFE != 0xF8) return 0
        val bs = hb[2] shr 4; val sr = hb[2] and 15
        val ca = hb[3] shr 4; val ss = (hb[3] shr 1) and 7
        if (bs == 0 || sr == 15 || ca > 10 || ss == 3 || hb[3] and 1 != 0) return 0
        var x = hb[4]; var n = 0
        while (x and 0x80 != 0) { n++; x = (x shl 1) and 0xFF }
        if (n == 1 || n > 7) return 0
        var k = 5 + (if (n > 1) n - 1 else 0)
        k += when (bs) { 6 -> 1; 7 -> 2; else -> 0 }
        k += when (sr) { 12 -> 1; 13, 14 -> 2; else -> 0 }
        if (k >= 16) return 0
        var c = 0
        for (i in 0 until k) c = CRC8[(c xor hb[i]) and 0xFF]
        return if (c == hb[k]) k + 1 else 0
    }

    /** The first sample of the frame at [off] (its header must be valid). */
    private fun sampleAt(off: Long): Long {
        for (k in 0 until 12) hb[k] = at(off + k).coerceAtLeast(0)
        var b0 = hb[4]; var n = 0
        while (b0 and 0x80 != 0) { n++; b0 = (b0 shl 1) and 0xFF }
        var v = (if (n == 0) hb[4] else hb[4] and (0xFF ushr (n + 1))).toLong()
        for (i in 1 until n) v = (v shl 6) or (hb[4 + i] and 0x3F).toLong()
        val variable = hb[1] and 1 != 0
        return if (variable) v else v * maxBlock
    }

    /**
     * End of the frame that starts at [start]: the first valid frame header after it where the CRC-16 of everything
     * before it checks out. At the end of the file: the file's end if the CRC checks out there, else the last point
     * where it did (a tag may follow). -1 if [start] is not a frame or no end is found within the largest frame size.
     */
    private fun frameEnd(start: Long): Long {
        val h = headerLen(start)
        if (h == 0) return -1
        val limit = start + (if (maxFrame > 0) maxFrame + 16 else 1 shl 20)
        var crc = 0
        var q = start
        var lastZero = -1L
        while (true) {
            val b = at(q)
            // the end of the file: the frame runs to it if the CRC checks out there (an earlier match can be chance),
            // otherwise something follows the audio (a tag) and the last match is the end
            if (b < 0) return if (crc == 0 || lastZero <= start + h) q else lastZero
            if (q > start + h && crc == 0) {
                lastZero = q
                if (b == 0xFF && headerLen(q) > 0) return q
            }
            crc = ((crc shl 8) xor CRC16[((crc ushr 8) xor b) and 0xFF]) and 0xFFFF
            q++
            if (q > limit) return -1
        }
    }

    /** The first real frame (header + CRC-16 both good) at or after [off], within [span] bytes; -1 if none. */
    private fun firstFrameFrom(off: Long, span: Int): Long {
        var q = off
        val end = minOf(fileLen, off + span)
        while (q < end) {
            if (at(q) == 0xFF && headerLen(q) > 0 && frameEnd(q) > q) return q
            q++
        }
        return -1
    }

    private var cur = 0L                 // file offset of the current frame
    private var curEnd = -1L             // its end, found when needed
    /** Frames passed over because they did not check out, and bytes skipped (for the audio log). */
    var resyncs = 0; private set

    var sampleTimeUs = 0L; private set

    private fun setCur(off: Long) {
        cur = off; curEnd = -1
        sampleTimeUs = if (off < fileLen && headerLen(off) > 0) sampleAt(off) * 1_000_000L / rate else durationUs
    }

    /** Copies the current frame into [dst]; returns its size, or -1 at the end of the song. */
    fun readSampleData(dst: ByteBuffer): Int {
        if (cur >= fileLen) return -1
        if (curEnd < 0) {
            curEnd = frameEnd(cur)
            if (curEnd < 0) {
                // not a frame here (damaged file): go on at the next good one
                val nx = firstFrameFrom(cur + 1, 4 shl 20)
                resyncs++
                if (nx < 0) { cur = fileLen; return -1 }
                setCur(nx)
                curEnd = frameEnd(cur)
                if (curEnd < 0) { cur = fileLen; return -1 }
            }
        }
        val len = (curEnd - cur).toInt()
        if (cur < bufPos || curEnd > bufPos + bufLen) load(cur, maxOf(WINDOW, len))
        val n = minOf(len, dst.remaining())
        dst.put(buf, (cur - bufPos).toInt(), n)
        return n
    }

    fun advance() {
        if (curEnd < 0) curEnd = frameEnd(cur).let { if (it < 0) fileLen else it }
        setCur(curEnd)
    }

    /** Goes to the last frame that starts at or before [us] (like SEEK_TO_PREVIOUS_SYNC). */
    fun seekTo(us: Long) {
        val s = us * rate / 1_000_000L
        var lo = audioStart
        var hi = fileLen
        while (hi - lo > 65536) {
            val mid = lo + (hi - lo) / 2
            val f = firstFrameFrom(mid, (hi - mid).toInt().coerceAtMost(1 shl 20))
            if (f < 0 || sampleAt(f) > s) hi = mid else lo = f
        }
        var p = lo
        while (true) {
            val e = frameEnd(p)
            if (e <= p || e >= fileLen || headerLen(e) == 0 || sampleAt(e) > s) break
            p = e
        }
        setCur(p)
    }

    fun close() {
        try { ch.close() } catch (_: Exception) {}
        try { pfd.close() } catch (_: Exception) {}
    }

    companion object {
        private const val WINDOW = 256 * 1024

        private val CRC8 = IntArray(256) { i ->
            var c = i
            repeat(8) { c = if (c and 0x80 != 0) ((c shl 1) xor 0x07) and 0xFF else (c shl 1) and 0xFF }
            c
        }
        private val CRC16 = IntArray(256) { i ->
            var c = i shl 8
            repeat(8) { c = if (c and 0x8000 != 0) ((c shl 1) xor 0x8005) and 0xFFFF else (c shl 1) and 0xFFFF }
            c
        }

        /** Opens [uri] if it is a FLAC file (an ID3v2 tag in front is allowed); null if it is not one. */
        fun open(ctx: Context, uri: Uri): FlacReader? {
            val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return null
            try {
                val ch = FileInputStream(pfd.fileDescriptor).channel
                val len = ch.size()
                fun read(off: Long, n: Int): ByteArray? {
                    if (off < 0 || off + n > len) return null
                    val bb = ByteBuffer.allocate(n)
                    while (bb.hasRemaining()) if (ch.read(bb, off + bb.position()) <= 0) return null
                    return bb.array()
                }
                var pos = 0L
                val id3 = read(0, 10) ?: run { pfd.close(); return null }
                if (id3[0] == 'I'.code.toByte() && id3[1] == 'D'.code.toByte() && id3[2] == '3'.code.toByte()) {
                    val sz = ((id3[6].toInt() and 0x7F) shl 21) or ((id3[7].toInt() and 0x7F) shl 14) or
                        ((id3[8].toInt() and 0x7F) shl 7) or (id3[9].toInt() and 0x7F)
                    pos = 10L + sz + (if (id3[5].toInt() and 0x10 != 0) 10 else 0)
                }
                val magic = read(pos, 4)
                if (magic == null || String(magic, Charsets.US_ASCII) != "fLaC") { pfd.close(); return null }
                pos += 4
                var si: ByteArray? = null
                var last = false
                var guard = 0
                while (!last && guard++ < 1000) {
                    val h = read(pos, 4) ?: break
                    last = h[0].toInt() and 0x80 != 0
                    val type = h[0].toInt() and 0x7F
                    val bl = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
                    if (type == 0 && bl >= 34) si = read(pos + 4, 34)
                    pos += 4L + bl
                }
                if (si == null || !last || pos >= len) { pfd.close(); return null }
                val r = FlacReader(pfd, ch, pos, len, si)
                if (r.rate <= 0 || r.maxBlock <= 0) { r.close(); return null }
                r.setCur(pos)
                return r
            } catch (e: Exception) {
                try { pfd.close() } catch (_: Exception) {}
                throw e
            }
        }
    }
}
