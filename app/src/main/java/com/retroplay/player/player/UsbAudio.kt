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
    val rate: Int,
    val encoding: Int,
) {
    val bitsLabel: String get() = UsbAudio.encodingBits(encoding)?.let { "$it-bit" } ?: "?"
}

/**
 * USB DAC support with the platform API (Android 14+): AudioManager.getSupportedMixerAttributes /
 * setPreferredMixerAttributes. With MIXER_BEHAVIOR_BIT_PERFECT the framework sends the app's samples to the DAC
 * untouched (no resampling, no volume, no effects). With MIXER_BEHAVIOR_DEFAULT the DAC is only switched to the
 * track's sample rate, so Android does not resample but still applies volume and the equalizer.
 */
object UsbAudio {
    const val TAG = "RetroPlayAudio"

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

    /** Integer PCM formats, best first; float is not offered by USB DACs. */
    private val ENC_ORDER = listOf(
        AudioFormat.ENCODING_PCM_24BIT_PACKED,
        AudioFormat.ENCODING_PCM_32BIT,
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
        val ok = all.filter {
            it.mixerBehavior == want && it.format.sampleRate == tf.rate &&
                it.format.channelMask == AudioFormat.CHANNEL_OUT_STEREO && it.format.encoding in ENC_ORDER
        }
        return ENC_ORDER.firstNotNullOfOrNull { e -> ok.firstOrNull { it.format.encoding == e } }
    }

    @RequiresApi(34)
    fun apply(am: AudioManager, attrs: AudioAttributes, dev: AudioDeviceInfo, mixer: AudioMixerAttributes): Boolean = try {
        am.setPreferredMixerAttributes(attrs, dev, mixer)
    } catch (e: Exception) {
        Log.w(TAG, "setPreferredMixerAttributes failed", e)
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
        } else sb.append("\n\nUSB modes need Android 14 or newer.")
        return sb.toString()
    }

    fun khz(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000}" else String.format(java.util.Locale.US, "%.1f", hz / 1000f)
}
