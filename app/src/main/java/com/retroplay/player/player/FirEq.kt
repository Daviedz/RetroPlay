package com.retroplay.player.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * RetroPlay's own equalizer, used on the USB DAC path at high sample rates (88.2 kHz and up), where Android's
 * DynamicsProcessing effect runs inside the DAC's mixer thread and makes the sound stutter.
 *
 * The EQ curve (dB at a frequency, the same function the graphic / parametric EQ draws) becomes a linear-phase FIR
 * filter that is run as FFT convolution (overlap-save) on RetroPlay's decoding thread, which works ahead of the DAC
 * with a large buffer. Both stereo channels go through one complex FFT (left = real part, right = imaginary part):
 * the filter is real, so they stay separate. The filter's delay is removed, so the position stays exact.
 *
 * Not thread-safe except [setSpec] and the gains, which may be set from any thread.
 */
class FirEq(rate: Int, private val lowpassHz: Float = 0f, private val stopHz: Float = 0f) {
    // 1.15.1: lowpassHz > 0 = the filter is also a low-pass (flat to lowpassHz, raised-cosine down to 0 at stopHz), used before
    // RetroPlay drops samples to bring 88.2 / 176.4 kHz songs to 44.1 kHz (the DAC does not take those rates).
    private val n = if (rate > 100_000) 32768 else 16384   // ~6-12 Hz bins: enough for the 31 Hz band
    private val hop = n / 2                                   // new samples per block
    private val taps = n / 2 + 1                              // odd length -> linear phase
    private val delay = n / 4                                 // the filter's delay, (taps - 1) / 2
    private val fs = rate.toFloat()
    private val fft = Fft(n)

    private class Spec(val on: Boolean, val preampDb: Float, val curve: (Float) -> Float)
    @Volatile private var pending: Spec? = null
    @Volatile var gainL = 1f
    @Volatile var gainR = 1f

    private var kRe = FloatArray(n)                           // filter spectrum in use
    private var kIm = FloatArray(n)
    private var started = false

    private val xL = FloatArray(n)                            // input: taps-1 old samples + hop new ones
    private val xR = FloatArray(n)
    private var fill = 0
    private var drop = delay
    private var inCount = 0L
    private var outCount = 0L
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val re2 = FloatArray(n)
    private val im2 = FloatArray(n)
    private val out = FloatArray(hop * 2)

    init {
        design(null).let { kRe = it.first; kIm = it.second }
    }

    /** New EQ settings; picked up at the next block (crossfaded over one block, so a change does not click). */
    fun setSpec(on: Boolean, preampDb: Float, curve: (Float) -> Float) { pending = Spec(on, preampDb, curve) }

    /** Forget the audio (after a seek). The filter is kept. */
    fun reset() {
        xL.fill(0f); xR.fill(0f)
        fill = 0; drop = delay; inCount = 0; outCount = 0; started = false
    }

    /** [src] = interleaved stereo float frames; filtered frames go to [emit] (interleaved, frame count). */
    fun process(src: FloatArray, frames: Int, emit: (FloatArray, Int) -> Unit) {
        var i = 0
        while (i < frames) {
            val take = minOf(hop - fill, frames - i)
            val at = n - hop + fill
            for (j in 0 until take) {
                xL[at + j] = src[2 * (i + j)]
                xR[at + j] = src[2 * (i + j) + 1]
            }
            fill += take; i += take; inCount += take
            if (fill == hop) block(emit)
        }
    }

    /** End of the song: push the last samples (and the filter's tail up to the song's length) out. */
    fun flush(emit: (FloatArray, Int) -> Unit) {
        var guard = 0
        while (outCount < inCount && guard++ < 8) {
            for (j in fill until hop) { xL[n - hop + j] = 0f; xR[n - hop + j] = 0f }
            fill = hop
            block(emit)
        }
    }

    private fun block(emit: (FloatArray, Int) -> Unit) {
        var nRe: FloatArray? = null
        var nIm: FloatArray? = null
        pending?.let { s ->
            pending = null
            val d = design(s)
            if (started) { nRe = d.first; nIm = d.second } else { kRe = d.first; kIm = d.second }
        }
        System.arraycopy(xL, 0, re, 0, n)
        System.arraycopy(xR, 0, im, 0, n)
        fft.forward(re, im)
        val fade = nRe != null
        if (fade) { System.arraycopy(re, 0, re2, 0, n); System.arraycopy(im, 0, im2, 0, n); mul(re2, im2, nRe!!, nIm!!); fft.inverse(re2, im2) }
        mul(re, im, kRe, kIm)
        fft.inverse(re, im)
        if (fade) {
            for (j in 0 until hop) {
                val w = (j + 0.5f) / hop
                val k = n - hop + j
                re[k] = re[k] * (1f - w) + re2[k] * w
                im[k] = im[k] * (1f - w) + im2[k] * w
            }
            kRe = nRe!!; kIm = nIm!!
        }
        started = true
        // the valid outputs of overlap-save are the last hop samples
        val gl = gainL; val gr = gainR
        var cnt = 0
        for (j in 0 until hop) {
            if (drop > 0) { drop--; continue }
            if (outCount >= inCount) break
            out[2 * cnt] = re[n - hop + j] * gl
            out[2 * cnt + 1] = im[n - hop + j] * gr
            cnt++; outCount++
        }
        // keep the newest taps-1 samples as history
        System.arraycopy(xL, hop, xL, 0, n - hop)
        System.arraycopy(xR, hop, xR, 0, n - hop)
        fill = 0
        if (cnt > 0) emit(out, cnt)
    }

    private fun mul(ar: FloatArray, ai: FloatArray, br: FloatArray, bi: FloatArray) {
        for (k in 0 until n) {
            val r = ar[k] * br[k] - ai[k] * bi[k]
            ai[k] = ar[k] * bi[k] + ai[k] * br[k]
            ar[k] = r
        }
    }

    /** Curve -> linear-phase filter (frequency sampling, Hann window) -> its spectrum. null = flat (passes the samples). */
    private fun design(s: Spec?): Pair<FloatArray, FloatArray> {
        val hr = FloatArray(n)
        val hi = FloatArray(n)
        val eqOn = s != null && s.on
        if (!eqOn && lowpassHz <= 0f) {
            hr[delay] = 1f                                     // a pure delay
        } else {
            val g = FloatArray(n)
            for (k in 0..n / 2) {
                val fk = k * fs / n
                val f = fk.coerceIn(20f, 20000f)                // hold the curve's ends below 20 Hz / above 20 kHz
                val db = if (eqOn) (s!!.curve(f) + s.preampDb).coerceIn(-24f, 24f) else 0f
                var v = 10f.pow(db / 20f)
                if (lowpassHz > 0f) v *= when {
                    fk <= lowpassHz -> 1f
                    fk >= stopHz -> 0f
                    else -> 0.5f + 0.5f * cos(PI * (fk - lowpassHz) / (stopHz - lowpassHz)).toFloat()
                }
                g[k] = v
                if (k in 1 until n / 2) g[n - k] = v
            }
            fft.inverse(g, hi)                                 // real, even -> zero-phase impulse response in g
            hi.fill(0f)
            for (m in 0 until taps) {
                val w = 0.5f - 0.5f * cos(2.0 * PI * m / (taps - 1)).toFloat()
                hr[m] = g[(m - delay + n) % n] * w
            }
        }
        fft.forward(hr, hi)
        return hr to hi
    }
}

/** In-place radix-2 complex FFT with fixed tables. */
class Fft(private val n: Int) {
    private val cosT = FloatArray(n / 2) { cos(-2.0 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(-2.0 * PI * it / n).toFloat() }
    private val rev: IntArray

    init {
        require(n > 1 && n and (n - 1) == 0)
        val bits = Integer.numberOfTrailingZeros(n)
        rev = IntArray(n) { Integer.reverse(it) ushr (32 - bits) }
    }

    fun forward(re: FloatArray, im: FloatArray) = run(re, im, false)

    fun inverse(re: FloatArray, im: FloatArray) {
        run(re, im, true)
        val s = 1f / n
        for (i in 0 until n) { re[i] *= s; im[i] *= s }
    }

    private fun run(re: FloatArray, im: FloatArray, inv: Boolean) {
        for (i in 0 until n) {
            val j = rev[i]
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                var t = 0
                for (k in 0 until half) {
                    val c = cosT[t]
                    val s = if (inv) -sinT[t] else sinT[t]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * c - im[b] * s
                    val ti = re[b] * s + im[b] * c
                    re[b] = re[a] - tr; im[b] = im[a] - ti
                    re[a] += tr; im[a] += ti
                    t += step
                }
                start += size
            }
            size = size shl 1
        }
    }
}
