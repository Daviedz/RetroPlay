package com.retroplay.player.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.PowerManager

/**
 * Thin wrapper around MediaPlayer + the platform Equalizer and Visualizer effects.
 * One fixed audio session is reused for every track, so the effects stay attached.
 */
class AudioEngine(private val ctx: Context) {

    val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val sessionId = ctx.getSystemService(AudioManager::class.java).generateAudioSessionId()
    private var player: MediaPlayer? = null
    private var eq: Equalizer? = null
    private var vis: Visualizer? = null
    private var pcm: PcmEngine? = null          // bit-perfect USB DAC playback (null = MediaPlayer)
    private var visWanted = false

    /** The current track goes through the bit-perfect path (no volume / balance / EQ). */
    val bitPerfect: Boolean get() = pcm?.bitPerfect == true
    /** The current track goes through RetroPlay's own engine with its own EQ (high-rate songs on a USB DAC). */
    val ownEngine: Boolean get() = pcm?.bitPerfect == false

    /** For the fidelity page: where the audio is going now, and the bit-perfect engine's decoder. */
    val routedDevice: AudioDeviceInfo?
        get() = try { pcm?.routedDevice ?: player?.routedDevice } catch (_: Exception) { null }
    val pcmDecoder: String? get() = pcm?.decoderName
    val pcmEncoding: Int? get() = pcm?.decodedEncoding

    /** MediaPlayer's audio track format (used for internet radio, whose format is only known once it plays). */
    fun playerFormat(): android.media.MediaFormat? = try {
        if (pcm != null || !prepared) null
        else player?.trackInfo?.firstOrNull { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO }?.format
    } catch (_: Exception) { null }

    var prepared = false
        private set

    var onPrepared: (() -> Unit)? = null
    var onCompletion: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onVisData: ((fft: ByteArray?, wave: ByteArray?) -> Unit)? = null

    val position: Int get() = if (!prepared) 0 else pcm?.positionMs?.toInt() ?: (player?.currentPosition ?: 0)
    val duration: Int get() = if (!prepared) 0 else pcm?.durationMs?.toInt() ?: (player?.duration ?: 0)

    private fun obtain(): MediaPlayer = player ?: MediaPlayer().also { p ->
        p.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
        p.setOnPreparedListener {
            prepared = true
            onPrepared?.invoke()
        }
        p.setOnCompletionListener { onCompletion?.invoke() }
        p.setOnErrorListener { _, what, extra ->
            prepared = false
            onError?.invoke("Playback error ($what, $extra)")
            true
        }
        player = p
    }

    /** Throws if the file can't be opened. Calls [onPrepared] when ready. */
    /** Normal playback (MediaPlayer). [device] = the USB DAC to send it to, or null for Android's choice. */
    fun load(uri: Uri, device: AudioDeviceInfo? = null) {
        releasePcm()
        val p = obtain()
        prepared = false
        p.reset()
        p.setAudioAttributes(attributes)
        p.audioSessionId = sessionId
        if (android.os.Build.VERSION.SDK_INT >= 28) try { p.setPreferredDevice(device) } catch (_: Exception) {}
        p.setDataSource(ctx, uri)
        p.prepareAsync()
    }

    /**
     * RetroPlay's own engine to a USB DAC that was switched to [format] (see UsbAudio): bit-perfect, or (bitPerfect =
     * false) with RetroPlay's own EQ and balance, for high-rate songs in "original sample rate" mode.
     */
    fun loadPcm(uri: Uri, device: AudioDeviceInfo, format: android.media.AudioFormat, bitPerfect: Boolean, decim: Int = 1) {
        releasePcm()
        prepared = false
        try { player?.reset() } catch (_: Exception) {}
        setVisualizer(false)
        eq?.let { try { it.enabled = false } catch (_: Exception) {} }
        dyn?.let { try { it.enabled = false } catch (_: Exception) {} }
        val e = PcmEngine(
            ctx, attributes, uri, device, format, bitPerfect, decim,
            onPrepared = { prepared = true; onPrepared?.invoke() },
            onCompletion = { onCompletion?.invoke() },
            onError = { msg -> prepared = false; onError?.invoke(msg) },
            onVis = { fft, wave -> if (visWanted) { onVisData?.invoke(fft, null); onVisData?.invoke(null, wave) } },
        )
        pcm = e
        e.prepare()
    }

    private fun releasePcm() {
        pcm?.let { it.release(); pcm = null; prepared = false }
    }

    fun play() {
        if (!prepared) return
        pcm?.let { it.play(); return }
        player?.start()
    }

    fun pause() {
        if (!prepared) return
        pcm?.let { it.pause(); return }
        if (player?.isPlaying == true) player?.pause()
    }

    fun stop() {
        if (!prepared) return
        pcm?.let { it.pause(); it.seekTo(0); return }
        player?.let {
            if (it.isPlaying) it.pause()
            it.seekTo(0)
        }
    }

    fun seekTo(ms: Int) {
        if (!prepared) return
        pcm?.let { it.seekTo(ms.toLong()); return }
        player?.seekTo(ms)
    }

    /** Balance. Ignored in bit-perfect mode (it would change the samples). */
    fun setVolume(left: Float, right: Float) {
        pcm?.let { it.setGains(left, right); return }
        try { player?.setVolume(left, right) } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- Equalizer

    private var dyn: android.media.audiofx.DynamicsProcessing? = null
    private var dynFailed = false

    /**
     * Lays an EQ curve (dB at a frequency; the graphic sliders or the parametric filters) onto the phone's
     * DynamicsProcessing equalizer: 32 bands, 1/3 octave apart, each set to the curve at its centre, plus the preamp.
     * Phones without DynamicsProcessing (before Android 9, or if it fails) use the platform Equalizer (about 5 bands).
     */
    fun applyEqCurve(enabled: Boolean, preampDb: Float, curve: (Float) -> Float) {
        pcm?.let { p ->                          // RetroPlay's own engine: no Android effect on the way
            eq?.let { try { it.enabled = false } catch (_: Exception) {} }
            dyn?.let { try { it.enabled = false } catch (_: Exception) {} }
            p.setEq(enabled, preampDb, curve)     // bit-perfect: ignored, nothing may touch the samples
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 28 && !dynFailed) {
            val d = dyn ?: createDyn().also { dyn = it }
            if (d != null) {
                try {
                    eq?.let { try { it.enabled = false; it.release() } catch (_: Exception) {} }
                    eq = null
                    if (enabled) {
                        for (i in 0 until DYN_BANDS) {
                            val g = (curve(DYN_CENTRE[i]) + preampDb).coerceIn(-24f, 24f)
                            d.setPreEqBandAllChannelsTo(i, android.media.audiofx.DynamicsProcessing.EqBand(true, DYN_CUTOFF[i], g))
                        }
                    }
                    d.enabled = enabled
                    return
                } catch (e: Exception) {
                    android.util.Log.w(UsbAudio.TAG, "DynamicsProcessing failed, using Equalizer", e)
                    dynFailed = true
                    try { d.release() } catch (_: Exception) {}
                    dyn = null
                }
            }
        }
        if (eq == null) eq = try { Equalizer(0, sessionId) } catch (_: Exception) { null }
        val e = eq ?: return
        try {
            e.enabled = enabled
            if (!enabled) return
            val range = e.bandLevelRange
            for (b in 0 until e.numberOfBands.toInt()) {
                val hz = e.getCenterFreq(b.toShort()) / 1000f
                val db = curve(hz) + preampDb
                val mb = (db * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                e.setBandLevel(b.toShort(), mb.toShort())
            }
        } catch (_: Exception) {
        }
    }

    @androidx.annotation.RequiresApi(28)
    private fun createDyn(): android.media.audiofx.DynamicsProcessing? = try {
        val dp = android.media.audiofx.DynamicsProcessing::class.java
        val b = android.media.audiofx.DynamicsProcessing.Config.Builder(
            android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
            true, DYN_BANDS, false, 0, false, 0, false,
        )
        val q = android.media.audiofx.DynamicsProcessing.Eq(true, true, DYN_BANDS)
        for (i in 0 until DYN_BANDS) q.setBand(i, android.media.audiofx.DynamicsProcessing.EqBand(true, DYN_CUTOFF[i], 0f))
        b.setPreEqAllChannelsTo(q)
        android.media.audiofx.DynamicsProcessing(0, sessionId, b.build()).also {
            android.util.Log.i(UsbAudio.TAG, "EQ: DynamicsProcessing $DYN_BANDS bands (${dp.simpleName})")
        }
    } catch (e: Throwable) {
        android.util.Log.w(UsbAudio.TAG, "EQ: DynamicsProcessing not available", e)
        dynFailed = true
        null
    }

    private companion object {
        const val DYN_BANDS = 32
        // band i covers DYN_CUTOFF[i-1]..DYN_CUTOFF[i] (log spaced 20 Hz .. 20 kHz); its gain is the curve at the centre
        val DYN_CUTOFF = FloatArray(DYN_BANDS) { i -> 20f * Math.pow(1000.0, (i + 1).toDouble() / DYN_BANDS).toFloat() }
        val DYN_CENTRE = FloatArray(DYN_BANDS) { i -> 20f * Math.pow(1000.0, (i + 0.5) / DYN_BANDS).toFloat() }
    }

    // --------------------------------------------------------------- Visualizer

    fun setVisualizer(on: Boolean) {
        visWanted = on
        if (pcm != null) {                       // bit-perfect: the PCM engine feeds the visualizer itself
            vis?.let { try { it.enabled = false; it.release() } catch (_: Exception) {} }
            vis = null
            return
        }
        if (!on) {
            vis?.let { try { it.enabled = false; it.release() } catch (_: Exception) {} }
            vis = null
            return
        }
        if (vis != null || player == null) return
        vis = try {
            Visualizer(sessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, rate: Int) {
                        onVisData?.invoke(null, waveform?.copyOf())
                    }

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                        onVisData?.invoke(fft?.copyOf(), null)
                    }
                }, Visualizer.getMaxCaptureRate() / 2, true, true)
                enabled = true
            }
        } catch (_: Exception) {
            null
        }
    }
}
