package com.retroplay.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/** How RetroPlay sends audio out (Options → Audio output). */
enum class OutputMode(val label: String) {
    NORMAL("Normal (Android mixer)"),
    NATIVE_RATE("USB DAC: original sample rate"),
    BIT_PERFECT("USB DAC: bit-perfect"),
}

/** Format of a music file, read before it is played. bits = 0 when the file does not say (lossy files). */
data class TrackFormat(val rate: Int, val channels: Int, val bits: Int, val mime: String)

/** What a track was set up with on the USB DAC (shown in Options and in the debug log). */
data class UsbRoute(
    val device: AudioDeviceInfo,
    val bitPerfect: Boolean,
    val format: AudioFormat,       // the DAC mode exactly as the phone offered it (rate, encoding, channel mask)
    val decim: Int = 1,            // 1.15.1: 2 / 4 = RetroPlay brings the song down to this rate (88.2 / 176.4 -> 44.1 kHz)
) {
    val rate: Int get() = format.sampleRate
    val encoding: Int get() = format.encoding
    val bitsLabel: String get() = UsbAudio.encodingName(encoding)
}

/**
 * USB DAC support with the platform API (Android 14+): AudioManager.getSupportedMixerAttributes /
 * setPreferredMixerAttributes. With MIXER_BEHAVIOR_BIT_PERFECT the framework sends the app's samples to the DAC
 * untouched (no resampling, no volume, no effects). With MIXER_BEHAVIOR_DEFAULT the DAC is only switched to the
 * track's sample rate, so Android does not resample but still applies volume and the equalizer.
 */
object UsbAudio {
    const val TAG = "RetroPlayAudio"

    /**
     * RetroPlay's own audio log (last 80 lines), added to "Share debug log". The system log is not enough: on some
     * phones (MIUI) it fills with other messages within minutes and RetroPlay's lines are gone.
     */
    private val ring = ArrayDeque<String>()

    /** 1.15.1: the audio log is also kept in a file (Android/data/<app>/files/audio-log.txt), readable over USB / adb. */
    @Volatile var logFile: java.io.File? = null

    fun note(msg: String, e: Throwable? = null) {
        if (e == null) Log.i(TAG, msg) else Log.w(TAG, msg, e)
        val line = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " " + msg +
            (e?.let { " ($it)" } ?: "")
        synchronized(ring) { ring.addLast(line); while (ring.size > 80) ring.removeFirst() }
        toFile(line)
    }

    /** A long text (e.g. the DAC's mode list) that goes to the log file only. */
    fun fileOnly(msg: String) {
        toFile(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " " + msg)
    }

    private fun toFile(line: String) {
        val f = logFile ?: return
        try {
            synchronized(this) {
                if (f.length() > 1_000_000) {
                    val old = java.io.File(f.parentFile, "audio-log-old.txt"); old.delete(); f.renameTo(old)
                }
                f.appendText(java.text.SimpleDateFormat("yyyy-MM-dd ", java.util.Locale.US).format(java.util.Date()) + line + "\n")
            }
        } catch (_: Exception) {}
    }

    fun dump(): String = synchronized(ring) { ring.joinToString("\n") }

    fun encodingName(enc: Int): String = when (enc) {
        AudioFormat.ENCODING_PCM_FLOAT -> "32-bit float"
        else -> encodingBits(enc)?.let { "$it-bit" } ?: "encoding $enc"
    }

    /** One DAC mode as text, e.g. "44.1 kHz 24-bit 2ch (mask 0xc) BIT_PERFECT". */
    @RequiresApi(34)
    fun mixerText(m: AudioMixerAttributes): String {
        val f = m.format
        val mask = if (f.channelMask != 0) "mask 0x" + Integer.toHexString(f.channelMask) else "index 0x" + Integer.toHexString(f.channelIndexMask)
        val beh = if (m.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) "BIT_PERFECT" else "DEFAULT"
        return "${khz(f.sampleRate)} kHz ${encodingName(f.encoding)} ${f.channelCount}ch ($mask) $beh"
    }

    /** True when the phone offers bit-perfect for this DAC at any rate. */
    fun anyBitPerfect(am: AudioManager, dev: AudioDeviceInfo): Boolean = Build.VERSION.SDK_INT >= 34 && try {
        am.getSupportedMixerAttributes(dev).any { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
    } catch (_: Exception) { false }

    /** Every mode the phone offers for the DAC, for the debug log. */
    fun mixerReport(am: AudioManager, dev: AudioDeviceInfo?): String {
        if (dev == null) return "no USB DAC"
        if (Build.VERSION.SDK_INT < 34) return "Android ${Build.VERSION.SDK_INT}: no mixer attributes API"
        val all = try { am.getSupportedMixerAttributes(dev) } catch (e: Exception) { return "getSupportedMixerAttributes failed: $e" }
        return "${dev.productName} offers ${all.size} modes:\n" + all.joinToString("\n") { "  " + mixerText(it) }
    }

    fun dac(am: AudioManager): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 34

    fun encodingBits(enc: Int): Int? = when (enc) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT -> 32
        AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    fun trackFormat(ctx: Context, uri: Uri): TrackFormat? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(ctx, uri, null)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/")) continue
                val rate = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
                val ch = if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
                var bits = 0
                if (f.containsKey("bits-per-sample")) bits = f.getInteger("bits-per-sample")
                else if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) bits = encodingBits(f.getInteger(MediaFormat.KEY_PCM_ENCODING)) ?: 0
                return TrackFormat(rate, ch, bits, mime)
            }
            null
        } catch (e: Exception) {
            null
        } finally {
            try { ex.release() } catch (_: Exception) {}
        }
    }

    /**
     * PCM formats RetroPlay can write, best first. Float holds a 16- or 24-bit sample exactly, so it is still
     * bit-perfect; some phones offer their USB modes only as float.
     */
    private val ENC_ORDER = listOf(
        AudioFormat.ENCODING_PCM_24BIT_PACKED,
        AudioFormat.ENCODING_PCM_32BIT,
        AudioFormat.ENCODING_PCM_FLOAT,
        AudioFormat.ENCODING_PCM_16BIT,
    )

    /**
     * Picks the DAC mode for a track: same sample rate, stereo, the deepest integer format the DAC takes for that
     * rate (a 16-bit or 24-bit file fits exactly in a 24- or 32-bit word, so nothing is changed). Null = the DAC
     * does not offer this rate in that behaviour.
     */
    @RequiresApi(34)
    fun pickMixer(am: AudioManager, dev: AudioDeviceInfo, tf: TrackFormat, bitPerfect: Boolean): AudioMixerAttributes? {
        val want = if (bitPerfect) AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT else AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT
        val all = try { am.getSupportedMixerAttributes(dev) } catch (e: Exception) { emptyList() }
        // stereo = 2 channels, whether the phone describes it as a position mask (L+R) or as a channel index mask
        val ok = all.filter {
            it.mixerBehavior == want && it.format.sampleRate == tf.rate &&
                it.format.channelCount == 2 && it.format.encoding in ENC_ORDER
        }
        val pick = ENC_ORDER.firstNotNullOfOrNull { e ->
            ok.firstOrNull { it.format.encoding == e && it.format.channelMask != 0 } ?: ok.firstOrNull { it.format.encoding == e }
        }
        if (pick == null) {
            val sameRate = all.filter { it.mixerBehavior == want && it.format.sampleRate == tf.rate }
            note("no ${if (bitPerfect) "bit-perfect" else "default"} mode for ${tf.rate} Hz; offered at that rate: " +
                (sameRate.joinToString("; ") { mixerText(it) }.ifEmpty { "none" }))
        }
        return pick
    }

    @RequiresApi(34)
    fun apply(am: AudioManager, attrs: AudioAttributes, dev: AudioDeviceInfo, mixer: AudioMixerAttributes): Boolean = try {
        am.setPreferredMixerAttributes(attrs, dev, mixer)
    } catch (e: Exception) {
        note("setPreferredMixerAttributes failed for ${mixerText(mixer)}", e)
        false
    }

    fun clear(am: AudioManager, attrs: AudioAttributes, dev: AudioDeviceInfo?) {
        if (Build.VERSION.SDK_INT < 34 || dev == null) return
        try { am.clearPreferredMixerAttributes(attrs, dev) } catch (_: Exception) {}
    }

    /** One paragraph about the DAC for the Options dialog. */
    fun describe(am: AudioManager, dev: AudioDeviceInfo?): String {
        if (dev == null) return "No USB DAC connected. Plug in the DAC (USB-C or an OTG adapter), then choose a USB mode."
        val name = dev.productName?.toString()?.ifBlank { null } ?: "USB audio"
        val rates = dev.sampleRates.filter { it > 0 }.sorted().distinct().joinToString(", ") { khz(it) }.ifEmpty { "any" }
        val depths = dev.encodings.toList().mapNotNull { encodingBits(it) }.distinct().sorted().joinToString("/") { "$it" }.ifEmpty { "?" }
        val sb = StringBuilder("$name\nSample rates: $rates kHz\nBit depths: $depths-bit")
        if (supported) {
            val bp = try {
                am.getSupportedMixerAttributes(dev).filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            } catch (_: Exception) { emptyList() }
            if (bp.isEmpty()) sb.append("\n\nBit-perfect: this phone does not offer it for this DAC. \"Original sample rate\" still works.")
            else sb.append("\n\nBit-perfect: available at ").append(bp.map { it.format.sampleRate }.distinct().sorted().joinToString(", ") { khz(it) }).append(" kHz")
                .append(" (").append(bp.map { encodingName(it.format.encoding) }.distinct().joinToString(", ")).append(")")
        } else sb.append("\n\nUSB modes need Android 14 or newer.")
        return sb.toString()
    }

    fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else String.format(java.util.Locale.US, "%.1f", hz / 1000f)
}
