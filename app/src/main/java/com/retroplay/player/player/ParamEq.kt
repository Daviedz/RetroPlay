package com.retroplay.player.player

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Graphic (10 sliders) or parametric (filters with frequency / gain / Q). */
enum class EqMode { GRAPHIC, PARAMETRIC }

enum class PeqType(val label: String, val hasGain: Boolean) {
    PEAK("PEAK", true),
    LOW_SHELF("LOW SHELF", true),
    HIGH_SHELF("HIGH SHELF", true),
    LOW_CUT("LOW CUT", false),
    HIGH_CUT("HIGH CUT", false),
}

data class PeqBand(
    val on: Boolean = true,
    val type: PeqType = PeqType.PEAK,
    val freq: Float = 1000f,   // Hz, 20..20000
    val gain: Float = 0f,      // dB, -12..+12 (not used by the cuts)
    val q: Float = 1f,         // 0.3..8 (shelves: slope)
)

data class PeqPreset(val name: String, val preamp: Float, val bands: List<PeqBand>)

/**
 * Parametric EQ maths: each band is an RBJ "Audio EQ Cookbook" biquad; the curve is the sum of their magnitude
 * responses in dB. The curve is then laid onto the phone's DynamicsProcessing equalizer (see AudioEngine).
 */
object ParamEq {
    const val MIN_HZ = 20f
    const val MAX_HZ = 20000f
    const val MIN_Q = 0.3f
    const val MAX_Q = 8f
    private const val FS = 48000.0

    val DEFAULT: List<PeqBand> = listOf(
        PeqBand(type = PeqType.LOW_SHELF, freq = 80f, q = 0.7f),
        PeqBand(freq = 250f, q = 1f),
        PeqBand(freq = 1000f, q = 1f),
        PeqBand(freq = 3000f, q = 1f),
        PeqBand(freq = 8000f, q = 1f),
        PeqBand(type = PeqType.HIGH_SHELF, freq = 12000f, q = 0.7f),
    )

    val PRESETS: List<PeqPreset> = listOf(
        PeqPreset("Flat", 0f, DEFAULT),
        PeqPreset("Bass shelf +6", -3f, DEFAULT.mapIndexed { i, b -> if (i == 0) b.copy(gain = 6f, freq = 100f) else b }),
        PeqPreset("Treble shelf +4", -2f, DEFAULT.mapIndexed { i, b -> if (i == 5) b.copy(gain = 4f, freq = 8000f) else b }),
        PeqPreset("V-shape", -3f, DEFAULT.mapIndexed { i, b ->
            when (i) { 0 -> b.copy(gain = 5f); 2 -> b.copy(gain = -3f, q = 0.7f); 5 -> b.copy(gain = 4f); else -> b }
        }),
        PeqPreset("Warm", -1f, DEFAULT.mapIndexed { i, b ->
            when (i) { 1 -> b.copy(gain = 2f, freq = 200f, q = 0.8f); 4 -> b.copy(gain = -2f, freq = 7000f, q = 0.8f); else -> b }
        }),
        PeqPreset("Vocal presence", -2f, DEFAULT.mapIndexed { i, b ->
            when (i) { 1 -> b.copy(gain = -2f, freq = 300f); 3 -> b.copy(gain = 3f, freq = 2500f, q = 1.2f); else -> b }
        }),
        PeqPreset("De-harsh (cut 3 kHz)", 0f, DEFAULT.mapIndexed { i, b -> if (i == 3) b.copy(gain = -4f, freq = 3200f, q = 2f) else b }),
        PeqPreset("Rumble cut", 0f, listOf(PeqBand(type = PeqType.LOW_CUT, freq = 40f, q = 0.7f)) + DEFAULT.drop(1)),
    )

    /** Response of all bands at [hz], in dB. */
    fun responseDb(bands: List<PeqBand>, hz: Float): Float {
        var db = 0.0
        for (b in bands) if (b.on) db += bandDb(b, hz.toDouble())
        return db.toFloat()
    }

    private fun bandDb(b: PeqBand, f: Double): Double {
        val w0 = 2 * PI * b.freq.coerceIn(MIN_HZ, 20000f) / FS
        val cw = cos(w0)
        val sw = sin(w0)
        val q = b.q.coerceIn(MIN_Q, MAX_Q).toDouble()
        val a = 10.0.pow(b.gain / 40.0)
        val alpha = sw / (2 * q)
        val b0: Double; val b1: Double; val b2: Double; val a0: Double; val a1: Double; val a2: Double
        when (b.type) {
            PeqType.PEAK -> {
                b0 = 1 + alpha * a; b1 = -2 * cw; b2 = 1 - alpha * a
                a0 = 1 + alpha / a; a1 = -2 * cw; a2 = 1 - alpha / a
            }
            PeqType.LOW_SHELF, PeqType.HIGH_SHELF -> {
                val sa = 2 * sqrt(a) * alpha
                if (b.type == PeqType.LOW_SHELF) {
                    b0 = a * ((a + 1) - (a - 1) * cw + sa); b1 = 2 * a * ((a - 1) - (a + 1) * cw); b2 = a * ((a + 1) - (a - 1) * cw - sa)
                    a0 = (a + 1) + (a - 1) * cw + sa; a1 = -2 * ((a - 1) + (a + 1) * cw); a2 = (a + 1) + (a - 1) * cw - sa
                } else {
                    b0 = a * ((a + 1) + (a - 1) * cw + sa); b1 = -2 * a * ((a - 1) + (a + 1) * cw); b2 = a * ((a + 1) + (a - 1) * cw - sa)
                    a0 = (a + 1) - (a - 1) * cw + sa; a1 = 2 * ((a - 1) - (a + 1) * cw); a2 = (a + 1) - (a - 1) * cw - sa
                }
            }
            PeqType.LOW_CUT -> {
                b0 = (1 + cw) / 2; b1 = -(1 + cw); b2 = (1 + cw) / 2
                a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha
            }
            PeqType.HIGH_CUT -> {
                b0 = (1 - cw) / 2; b1 = 1 - cw; b2 = (1 - cw) / 2
                a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha
            }
        }
        // |H(e^jw)|^2 at f
        val w = 2 * PI * f / FS
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = -(b1 * s1 + b2 * s2)
        val dr = a0 + a1 * c1 + a2 * c2; val di = -(a1 * s1 + a2 * s2)
        val mag2 = (nr * nr + ni * ni) / (dr * dr + di * di).coerceAtLeast(1e-30)
        return 10 * log10(mag2.coerceAtLeast(1e-12))
    }

    /** The 10 graphic sliders as a smooth curve: value at [hz], interpolated on a log-frequency axis. */
    fun graphicDb(bands: List<Float>, hz: Float): Float {
        if (hz <= EQ_FREQS.first()) return bands.first()
        if (hz >= EQ_FREQS.last()) return bands.last()
        for (i in 0 until EQ_FREQS.size - 1) {
            val f0 = EQ_FREQS[i]
            val f1 = EQ_FREQS[i + 1]
            if (hz in f0..f1) {
                val t = (ln(hz) - ln(f0)) / (ln(f1) - ln(f0))
                return bands[i] + (bands[i + 1] - bands[i]) * t
            }
        }
        return 0f
    }

    /** Graph x (0..1) <-> frequency on a log axis. */
    fun xToHz(x: Float): Float = MIN_HZ * (MAX_HZ / MIN_HZ).pow(x.coerceIn(0f, 1f))
    fun hzToX(hz: Float): Float = (ln(hz.coerceIn(MIN_HZ, MAX_HZ) / MIN_HZ) / ln(MAX_HZ / MIN_HZ))

    fun hzLabel(hz: Float): String = if (hz >= 1000f) {
        val k = hz / 1000f
        if (k >= 10f) "${k.toInt()}k" else String.format(java.util.Locale.US, "%.1fk", k)
    } else "${hz.toInt()}"

    fun toJson(bands: List<PeqBand>): String = JSONArray().apply {
        bands.forEach {
            put(JSONObject().put("on", it.on).put("t", it.type.name).put("f", it.freq.toDouble()).put("g", it.gain.toDouble()).put("q", it.q.toDouble()))
        }
    }.toString()

    fun fromJson(s: String?): List<PeqBand>? = try {
        val a = JSONArray(s ?: return null)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            PeqBand(
                o.optBoolean("on", true),
                runCatching { PeqType.valueOf(o.getString("t")) }.getOrDefault(PeqType.PEAK),
                o.optDouble("f", 1000.0).toFloat(), o.optDouble("g", 0.0).toFloat(), o.optDouble("q", 1.0).toFloat(),
            )
        }.takeIf { it.isNotEmpty() }
    } catch (_: Exception) { null }
}
