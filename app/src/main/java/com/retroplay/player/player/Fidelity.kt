package com.retroplay.player.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build

/** Quality class of a song, shown as the fidelity badge (album art window / under the RetroVinyl seek bar). */
enum class Tier(val label: String, val short: String) {
    HIRES("Hi-Res Lossless", "HI-RES"),
    LOSSLESS("Lossless", "LOSSLESS"),
    HIGH("High Quality", "HIGH QUALITY"),
    STANDARD("Standard", "STANDARD"),
    LOW("Low", "LOW"),
}

/** The fidelity page: a score card and the rows of each section (Track info, Decoder, Resampler, DSP, Output device). */
data class FidelityReport(
    val score: Int,
    val title: String,
    val chip: String,
    val note: String,
    val sections: List<Pair<String, List<Pair<String, String>>>>,
)

/** What the controller knows about the current song and how it is being played, read on the main thread. */
class FidelityInput(
    val track: Track,
    val info: StreamInfo?,
    val mode: OutputMode,
    val route: UsbRoute?,
    val bitPerfect: Boolean,
    val ownEngine: Boolean,       // RetroPlay's own engine + EQ (high-rate songs on a USB DAC)
    val routed: AudioDeviceInfo?,
    val pcmDecoder: String?,
    val pcmEncoding: Int?,        // RetroPlay engine: the decoder's output encoding
    val playerFormat: MediaFormat?,
    val eq: String?,              // the equalizer that is changing the sound, null = off or flat
    val balance: Float,
)

object Fidelity {
    private val LOSSLESS = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WV", "DSD")

    fun isLossless(i: StreamInfo): Boolean = i.format.uppercase() in LOSSLESS

    fun rateOf(i: StreamInfo): Int = if (i.rate > 0) i.rate else i.khz * 1000

    fun tier(i: StreamInfo?): Tier? {
        if (i == null) return null
        if (isLossless(i)) return if (i.bits > 16 || rateOf(i) > 48000 || i.format.equals("DSD", true)) Tier.HIRES else Tier.LOSSLESS
        return when {
            i.kbps >= 256 -> Tier.HIGH
            i.kbps >= 128 -> Tier.STANDARD
            i.kbps > 0 -> Tier.LOW
            else -> if (i.format.isEmpty()) null else Tier.STANDARD
        }
    }

    /** "24-bit / 96 kHz" for lossless, "320 kbps" for lossy. */
    fun spec(i: StreamInfo): String {
        val r = rateOf(i)
        return if (isLossless(i)) listOfNotNull(i.bits.takeIf { it > 0 }?.let { "$it-bit" }, r.takeIf { it > 0 }?.let { UsbAudio.khz(it) + " kHz" }).joinToString(" / ")
        else i.kbps.takeIf { it > 0 }?.let { "$it kbps" } ?: ""
    }

    /** Format of a playing internet radio stream (MediaPlayer's track info), so radio gets a badge and a format line too. */
    fun streamInfoFrom(f: MediaFormat): StreamInfo {
        val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
        val rate = if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) f.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
        val ch = if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        val kbps = if (f.containsKey(MediaFormat.KEY_BIT_RATE)) f.getInteger(MediaFormat.KEY_BIT_RATE) / 1000 else 0
        return StreamInfo(kbps, rate / 1000, ch > 1, MediaLibrary.formatLabel(mime, null, null), rate = rate, channels = ch, mime = mime)
    }

    // ------------------------------------------------------------------------------------------------ decoder

    private val decoderCache = HashMap<String, String>()

    /** The decoder Android picks for a file or stream: its name and whether it is software (Android) or the phone maker's. */
    private fun decoderFor(ctx: Context, uri: Uri, fmt: MediaFormat?, label: String): String {
        val key = uri.toString()
        synchronized(decoderCache) { decoderCache[key]?.let { return it } }
        var f = fmt
        if (f == null) {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(ctx, uri, null)
                for (i in 0 until ex.trackCount) {
                    val g = ex.getTrackFormat(i)
                    if (g.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { f = g; break }
                }
            } catch (_: Exception) {
            } finally { try { ex.release() } catch (_: Exception) {} }
        }
        val mime = f?.getString(MediaFormat.KEY_MIME) ?: return "Unknown"
        val name = codecName(f, mime) ?: return "None found for $mime"
        val desc = describeCodec(name, mime, label)
        synchronized(decoderCache) { decoderCache[key] = desc }
        return desc
    }

    private fun codecName(f: MediaFormat, mime: String): String? {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val found = try {
            MediaFormat().apply {
                setString(MediaFormat.KEY_MIME, mime)
                if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) setInteger(MediaFormat.KEY_SAMPLE_RATE, f.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) setInteger(MediaFormat.KEY_CHANNEL_COUNT, f.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
            }.let { list.findDecoderForFormat(it) }
        } catch (_: Exception) { null }
        return found ?: list.codecInfos.firstOrNull { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }?.name
    }

    private fun describeCodec(name: String, mime: String, label: String): String {
        val info = try { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { it.name == name } } catch (_: Exception) { null }
        val kind = when {
            Build.VERSION.SDK_INT >= 29 && info != null -> when {
                info.isHardwareAccelerated -> "hardware"
                info.isVendor -> "software, phone maker's"
                else -> "software, Android's own"
            }
            name.startsWith("c2.android.") || name.startsWith("OMX.google.") -> "software, Android's own"
            else -> "phone maker's"
        }
        // Android's FLAC / AIFF readers decode in the extractor and hand over raw PCM
        val extractor = mime == "audio/raw" && label !in setOf("WAV", "")
        return if (extractor) "Android $label extractor → $name ($kind)" else "$name ($kind)"
    }

    // ------------------------------------------------------------------------------------------------ report

    fun report(ctx: Context, am: AudioManager, inp: FidelityInput): FidelityReport {
        val t = inp.track
        val i = inp.info
        val tier = tier(i)
        val lossless = i != null && isLossless(i)
        val srcRate = i?.let { rateOf(it) } ?: 0
        val ch = i?.channels?.takeIf { it > 0 } ?: if (i?.stereo == false) 1 else 2
        val mixerRate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000
        val dev = inp.routed
        val type = dev?.type ?: -1
        val usb = type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET
        val bt = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || (Build.VERSION.SDK_INT >= 31 &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) ||
            (Build.VERSION.SDK_INT >= 33 && type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
        val route = inp.route
        val bp = inp.bitPerfect && route != null
        val outRate = route?.rate ?: mixerRate
        val resampled = srcRate > 0 && srcRate != outRate
        val khzSrc = if (srcRate > 0) UsbAudio.khz(srcRate) else null
        val khzOut = UsbAudio.khz(outRate)

        // decoded PCM: the bit-perfect engine knows exactly; otherwise the decoder gives 16-bit for lossy files
        val decBits = when {
            inp.pcmEncoding != null -> UsbAudio.encodingName(inp.pcmEncoding)
            lossless && i!!.bits > 0 -> "${i.bits}-bit"
            else -> "16-bit"
        }

        // ---- score card
        val srcScore = when (tier) {
            Tier.HIRES -> 100; Tier.LOSSLESS -> 95; Tier.HIGH -> 80; Tier.STANDARD -> 65; Tier.LOW -> 45; null -> 60
        }
        var score = srcScore
        val title: String
        val note: String
        when {
            bp -> { title = "Bit-Perfect"; note = "Exact audio sent to DAC" }
            route != null && route.decim > 1 -> {
                score -= 8 + (if (inp.eq != null) 5 else 0)
                title = "RetroPlay Resampled"
                note = "$khzSrc → $khzOut kHz by RetroPlay (the DAC does not take $khzSrc kHz)"
            }
            route != null -> {
                score -= 5 + (if (inp.eq != null) 5 else 0)
                title = "Original Rate"
                note = "DAC at the song's own $khzOut kHz; Android volume" + (if (inp.eq != null) " + EQ" else "") + " applied"
            }
            bt -> {
                score -= 25 + (if (resampled) 5 else 0) + (if (inp.eq != null) 5 else 0)
                title = "Bluetooth"
                note = "Re-encoded by the phone's Bluetooth codec"
            }
            resampled -> {
                score -= 10 + (if (inp.eq != null) 5 else 0)
                title = "Resampled"
                note = "$khzSrc → $khzOut kHz by Android's mixer"
            }
            else -> {
                score -= 5 + (if (inp.eq != null) 5 else 0)
                title = "Android Mixer"
                note = "Mixed at $khzOut kHz by Android" + (if (inp.eq != null) ", EQ on" else "")
            }
        }
        val chip = when {
            t.isStream && tier == null -> "Live stream"
            bp && tier == Tier.HIRES -> "Direct Hi-Res PCM"
            bp && lossless -> "Direct Lossless PCM"
            bp -> "Direct PCM from ${i?.format ?: "file"}"
            tier == null -> "Unknown source"
            t.isStream -> "${tier.label} stream"
            else -> tier.label
        }

        // ---- Track info
        val trackRows = buildList {
            add("Format" to (i?.format?.ifEmpty { null } ?: "Unknown") + (if (t.isStream) " (internet radio)" else ""))
            add("Bit depth" to when {
                lossless && i!!.bits > 0 -> "${i.bits}-bit"
                lossless -> "Not stated in the file"
                else -> "n/a (lossy; decodes to 16-bit)"
            })
            add("Sample rate" to (khzSrc?.let { "$it kHz" } ?: "Unknown"))
            add("Bitrate" to (i?.kbps?.takeIf { it > 0 }?.let { "%,d kbps".format(it) } ?: "Unknown"))
            add("PCM data rate" to if (srcRate > 0) {
                val bits = if (lossless && i!!.bits > 0) i.bits else 16
                "%,d kbps".format(srcRate.toLong() * bits * ch / 1000) + " ($bits-bit × $khzSrc kHz × $ch ch)"
            } else "Unknown")
            add("Channels" to when (ch) { 1 -> "1 (Mono)"; 2 -> "2 (Stereo)"; else -> "$ch" })
        }

        // ---- Decoder
        val decoder = inp.pcmDecoder?.let { describeCodec(it, inp.playerFormat?.getString(MediaFormat.KEY_MIME) ?: i?.mime.orEmpty(), i?.format.orEmpty()) }
            ?: decoderFor(ctx, t.uri, if (t.isStream) inp.playerFormat else null, i?.format.orEmpty())

        // ---- Resampler
        val resRows = when {
            route != null && route.decim > 1 -> listOf(
                "Type" to "RetroPlay: linear-phase low-pass (flat to 20 kHz) + every ${route.decim}th sample, $khzSrc → $khzOut kHz",
                "Quality" to "Exact ${route.decim}:1 ratio; nothing in the audible range is changed",
            )
            route != null -> listOf("Type" to "None", "Quality" to "Not needed: the DAC runs at $khzOut kHz")
            srcRate <= 0 -> listOf("Type" to "Android's mixer (if needed)", "Quality" to "Unknown: the stream's rate is not known yet")
            !resampled -> listOf("Type" to "None", "Quality" to "Not needed: the song is already $khzOut kHz")
            else -> listOf(
                "Type" to "Android's mixer (AudioFlinger), $khzSrc → $khzOut kHz",
                "Quality" to "The phone's default (Android does not report it to apps)",
            )
        }

        // ---- DSP
        val processing = if (bp) "None (volume, balance and EQ bypassed)" else buildList {
            add("Android mixer + phone volume")
            if (inp.balance != 0f) add("Balance")
            inp.eq?.let { add(if (inp.ownEngine) "$it by RetroPlay (FIR filter)" else it) }
            if (resampled && route == null) add("Resampling")
            if (bt) add("Bluetooth codec")
        }.joinToString(", ")
        val dspRows = listOf(
            "PCM format" to when {
                bp -> UsbAudio.encodingName(route!!.encoding) + " integer, unchanged"
                route != null && inp.ownEngine -> "32-bit float (RetroPlay engine → Android mixer) → " + UsbAudio.encodingName(route.encoding) + " to the DAC"
                route != null -> "32-bit float (Android mixer) → " + UsbAudio.encodingName(route.encoding) + " to the DAC"
                else -> "32-bit float (Android mixer)"
            },
            "Sample rate" to "$khzOut kHz" + if (route == null) " (Android's output rate)" else "",
            "Processing" to processing,
            "Output API" to when {
                bp -> "AudioTrack, bit-perfect mixer (Android 14+)"
                route != null && inp.ownEngine -> "RetroPlay engine (MediaCodec → float AudioTrack), DAC rate set with mixer attributes (Android 14+)"
                route != null -> "MediaPlayer → AudioTrack, DAC rate set with mixer attributes (Android 14+)"
                else -> "MediaPlayer → AudioTrack → Android mixer"
            },
            "Bit-exact to DAC" to when {
                bp -> "Yes"
                route != null -> "No: Android's volume" + (if (inp.eq != null) " and EQ" else "") + " change the samples"
                bt -> "No: Bluetooth re-encodes the audio"
                usb -> "No: Android mixes and may resample (choose a USB mode in Audio output)"
                else -> "No: the phone's own DAC, through Android's mixer"
            },
        )

        // ---- Output device
        val usbDac = UsbAudio.dac(am)
        val devName = dev?.productName?.toString()?.ifBlank { null }
        val outRows = listOf(
            "Device name" to (if (usb) devName ?: "USB audio" else when (type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headphones"
                -1 -> "Not playing yet"
                else -> devName ?: "Audio device"
            }),
            "Route" to routeName(type),
            "Transport" to when {
                usb -> "USB Audio Class (digital)"
                bt -> if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) "Bluetooth A2DP (lossy codec)" else "Bluetooth LE Audio (LC3)"
                type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Internal (phone's amplifier)"
                type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Analog (phone's headphone jack)"
                type == AudioDeviceInfo.TYPE_HDMI -> "HDMI"
                type == -1 -> "-"
                else -> "Other"
            },
            "Decoded PCM" to (if (srcRate > 0) "$khzSrc kHz / $decBits / $ch ch" else "$decBits / $ch ch"),
            "Active DAC output" to when {
                route != null -> "${UsbAudio.khz(route.rate)} kHz / ${UsbAudio.encodingName(route.encoding)} / ${route.format.channelCount} ch (" +
                    (if (bp) "bit-perfect" else "original rate") + ")"
                usb -> "Chosen by Android (mixer at $khzOut kHz)"
                bt -> "Inside the Bluetooth device"
                type == -1 -> "-"
                else -> "Phone's built-in DAC at $khzOut kHz"
            },
            "USB device capability" to (usbDac?.let { usbCapability(am, it) } ?: "No USB DAC connected"),
        )

        val modeRow = "Audio output mode" to inp.mode.label +
            if (inp.mode == OutputMode.BIT_PERFECT && route != null && !bp) " (not offered → original rate)" else ""
        return FidelityReport(
            score.coerceIn(5, 100), title, chip, note,
            listOf(
                "TRACK INFO" to trackRows,
                "DECODER" to listOf("Decoder name" to decoder),
                "RESAMPLER" to resRows,
                "DSP" to dspRows + modeRow,
                "OUTPUT DEVICE" to outRows,
            ),
        )
    }

    private fun routeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headphone jack"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        -1 -> "-"
        else -> if (Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) "Bluetooth LE" else "Other (type $type)"
    }

    private fun usbCapability(am: AudioManager, d: AudioDeviceInfo): String {
        val name = d.productName?.toString()?.ifBlank { null } ?: "USB audio"
        val rates = d.sampleRates.filter { it > 0 }.sorted().distinct().joinToString(", ") { UsbAudio.khz(it) }.ifEmpty { "any" }
        val depths = d.encodings.toList().mapNotNull { UsbAudio.encodingBits(it) }.distinct().sorted().joinToString("/").ifEmpty { "?" }
        val bp = if (!UsbAudio.supported) "bit-perfect needs Android 14"
        else if (UsbAudio.anyBitPerfect(am, d)) "bit-perfect offered" else "no bit-perfect on this phone"
        return "$name: $rates kHz, $depths-bit; $bp"
    }
}
