package com.retroplay.player.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.player.ArtLoader
import com.retroplay.player.player.LibTab
import com.retroplay.player.player.PlayState
import com.retroplay.player.player.PlayerController
import com.retroplay.player.player.RecordPhoto
import com.retroplay.player.player.RecordStyle
import com.retroplay.player.player.SkinId
import com.retroplay.player.player.VisMode
import com.retroplay.player.player.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * RetroReel: a reel-to-reel tape deck, after the user's sketch. Portrait: the take-up reel top right, the supply reel
 * bottom left (cut by the screen edge), the tape running down the right past a guide roller, the play head and the
 * capstan. Both hubs are the album cover; the rest of each reel is chosen in Reel style (plain, the cover blurred, a
 * colour or the user's photo; hold a reel). The tape moves from the bottom reel to the top one as the song plays (the
 * wound tape shows how far in you are), the reels turn while it plays (the emptier one faster), and turning a reel or
 * pulling the tape between the rollers winds (seeks). Landscape uses a wider deck so the reels fill the height. Under the deck: title, format, position and the
 * transport keys, a column of five small menu buttons on the right, and the visualizer across the bottom
 * (Studio Silver: two VU meters, Night Studio: a mirrored neon spectrum). Landscape: the deck left, the rest right.
 * Two looks share all of it: Studio Silver (brushed aluminium, metal reels, piano keys) and Night Studio (dark glass,
 * see-through reels, cyan neon).
 */

private enum class LookKind { SILVER, NIGHT, CLEAR, MIX }

/**
 * One look of the tape family. [silver]: metal piano keys, solid format badge, VU-style meters (Studio Silver and the
 * Clear Shell cassette). [light]: a light background (dark status-bar icons).
 */
private class ReelLook(
    val silver: Boolean,
    val text: Color, val dim: Color, val accent: Color,
    val tape: List<Color>, val tapeRing: Color, val tapeEdge: Color, val tapeLine: Color,
    val post: Color, val postDot: Color, val headBody: Color, val headText: Color, val pinch: Color,
    val plate: Color,
    val kind: LookKind = LookKind.SILVER,
    val light: Boolean = false,
    val keyText: Color = Color(0xFF9FE8FF),
    val titleFont: FontFamily? = null,
) {
    val cassette get() = kind == LookKind.CLEAR || kind == LookKind.MIX
}

private val SILVER = ReelLook(
    silver = true,
    text = Color(0xFFF4F4F4), dim = Color(0xFFA9ADB3), accent = Color(0xFFFF4A3A),
    tape = listOf(Color(0xFF5A3B29), Color(0xFF6E4A33), Color(0xFF3C2719)),
    tapeRing = Color(0x22000000), tapeEdge = Color(0xFF2B1C12), tapeLine = Color(0xFF4A3020),
    post = Color(0xFF3A3C40), postDot = Color(0xFF333333), headBody = Color(0xFF2A2C30), headText = Color(0xFF9AA0A8),
    pinch = Color(0xFF141414), plate = Color(0xFF2A2C30),
)

private val NIGHT = ReelLook(
    silver = false, kind = LookKind.NIGHT,
    text = Color(0xFFEEF8FF), dim = Color(0xFF8AA4B8), accent = Color(0xFF3FE0FF),
    tape = listOf(Color(0xFF151820), Color(0xFF262B36), Color(0xFF0B0D12)),
    tapeRing = Color(0x1478B4FF), tapeEdge = Color(0x553FE0FF), tapeLine = Color(0xFF3A4252),
    post = Color(0xFF1C2330), postDot = Color(0xFF3FE0FF), headBody = Color(0xFF151A24), headText = Color(0xFF3FE0FF),
    pinch = Color(0xFF0A0A0A), plate = Color(0xFF3FE0FF),
)

/** RetroCassette Clear Shell: a see-through cassette on a light desk, red accent. */
private val CLEAR = ReelLook(
    silver = true, kind = LookKind.CLEAR, light = true,
    text = Color(0xFF1E1E22), dim = Color(0xFF5E5E66), accent = Color(0xFFE8402D),
    tape = listOf(Color(0xFF5A3B29), Color(0xFF6E4A33), Color(0xFF3C2719)),
    tapeRing = Color(0x22000000), tapeEdge = Color(0xFF2B1C12), tapeLine = Color(0xFF3A2516),
    post = Color(0xFF3A3C40), postDot = Color(0xFF333333), headBody = Color(0xFF2A2C30), headText = Color(0xFF9AA0A8),
    pinch = Color(0xFF141414), plate = Color(0xFF2A2A2E), keyText = Color(0xFF222222),
)

/** RetroCassette Mixtape: a yellow cassette with a handwritten label over the blurred cover, yellow accent. */
private val MIX = ReelLook(
    silver = false, kind = LookKind.MIX,
    text = Color(0xFFFFFFFF), dim = Color(0xB8FFFFFF), accent = Color(0xFFFFD24A),
    tape = listOf(Color(0xFF5A3B29), Color(0xFF6E4A33), Color(0xFF3C2719)),
    tapeRing = Color(0x22000000), tapeEdge = Color(0xFF2B1C12), tapeLine = Color(0xFF3A2516),
    post = Color(0xFF3A3C40), postDot = Color(0xFF333333), headBody = Color(0xFF2A2C30), headText = Color(0xFF9AA0A8),
    pinch = Color(0xFF141414), plate = Color(0xFFFFFFFF), keyText = Color(0xFFFFFFFF), titleFont = FontFamily.Cursive,
)

private val LocalReel = staticCompositionLocalOf { SILVER }

private fun lookFor(id: SkinId) = when (id) {
    SkinId.REEL_NIGHT -> NIGHT
    SkinId.CASSETTE_CLEAR -> CLEAR
    SkinId.CASSETTE_MIX -> MIX
    else -> SILVER
}

// Silver deck colours
private val METAL_TOP = Color(0xFFD5D7DA)
private val METAL_BOTTOM = Color(0xFFBDC0C4)
private val PANEL_TOP = Color(0xFF26282C)
private val PANEL_BOTTOM = Color(0xFF16171A)
// Night background
private val NIGHT_TOP = Color(0xFF0B1322)
private val NIGHT_BOTTOM = Color(0xFF04060B)

/**
 * Deck geometry in units of the deck width; the deck is [aspect] widths tall. Stroke widths and the small parts
 * (rollers, head) use u = reel radius / 124 (the mock-up's reel was 124 px). [headTurn] turns the head, the capstan
 * and the tape around them (0 = as in the portrait mock-up).
 */
private class DeckGeo(
    val aspect: Float, val t: Offset, val b: Offset, val r: Float,
    val guide: Offset, val head: Offset, val headTurn: Float, val capstan: Offset,
    val screws: List<Offset>,
)

/** Portrait, after the sketch: take-up reel top right, supply reel bottom left, the tape down the right. */
private val GEO_PORTRAIT = DeckGeo(
    aspect = 1.34f, t = Offset(0.655f, 0.42f), b = Offset(0.23f, 1.01f), r = 0.31f,
    guide = Offset(0.88f, 0.795f), head = Offset(0.76f, 1.025f), headTurn = 0f, capstan = Offset(0.58f, 1.215f),
    screws = listOf(Offset(0.045f, 0.125f), Offset(0.955f, 0.125f), Offset(0.045f, 1.30f), Offset(0.955f, 1.30f)),
)

/** Landscape: a wide deck so the reels fill the height: take-up reel top right, supply reel left, the tape along the bottom. */
private val GEO_LANDSCAPE = DeckGeo(
    aspect = 0.752f, t = Offset(0.729f, 0.286f), b = Offset(0.2105f, 0.436f), r = 0.2556f,
    guide = Offset(0.902f, 0.612f), head = Offset(0.67f, 0.65f), headTurn = 48.95f, capstan = Offset(0.425f, 0.645f),
    screws = listOf(Offset(0.97f, 0.04f), Offset(0.97f, 0.72f)),
)

private const val HUB = 0.31f     // hub (cover) radius, in reel radii
private const val FULL = 0.95f    // a full reel of tape, in reel radii

/** What the reel bodies show around the cover hub (RetroVinyl's record styles, kept separately for the reels). */
private class ReelFace(val style: RecordStyle, val color: Int, val photo: ImageBitmap?) {
    val key get() = "$style/$color/${System.identityHashCode(photo)}"
}

internal fun reelStyleLabel(st: RecordStyle) = if (st == RecordStyle.BLACK) "Plain" else st.label

/** Radius of the wound tape (in reel radii) holding [share] of the tape. */
private fun packR(share: Float): Float = sqrt(HUB * HUB + (FULL * FULL - HUB * HUB) * share.coerceIn(0f, 1f))

@Composable
fun ReelScreen(c: PlayerController) {
    val ctx = LocalContext.current
    val look = lookFor(c.skin)
    var panel by rememberSaveable { mutableStateOf(VinylPanel.NONE) }
    BackHandler(panel != VinylPanel.NONE) { panel = VinylPanel.NONE }
    val toggle = { p: VinylPanel -> panel = if (panel == p) VinylPanel.NONE else p }

    val track = c.currentTrack
    val art by produceState(track?.let { ArtLoader.cached(it) }, track?.uri, track?.albumId) {
        value = if (track == null) null else withContext(Dispatchers.IO) { ArtLoader.load(ctx, track) }
    }
    // No cover (radio, files without art): the printed label RetroVinyl uses
    val noArt = art == null && track != null
    val printed by produceState<ImageBitmap?>(null, track?.uri, track?.title, noArt) {
        value = if (noArt) withContext(Dispatchers.Default) { runCatching { printedLabel(track, 512) }.getOrNull() } else null
    }
    val label = art ?: printed
    // The reel bodies: Plain / Cover blur / Colour / My photo (Reel style)
    val reelPhoto by produceState<ImageBitmap?>(null, c.reelPhotoRev, c.reelStyle) {
        value = if (c.reelStyle == RecordStyle.PHOTO) withContext(Dispatchers.IO) {
            runCatching { RecordPhoto.load(ctx, RecordPhoto.REEL)?.asImageBitmap() }.getOrNull()
        } else null
    }
    val face = remember(c.reelStyle, c.reelColor, reelPhoto) { ReelFace(c.reelStyle, c.reelColor, reelPhoto) }
    val openStyle = { panel = VinylPanel.RECORD }
    // hold the reels (or the cassette) = the skin card
    val openSkins = { c.showSkinPicker = true }
    // the head's counter: elapsed, and the length under it (LIVE for radio)
    val counter = {
        val radio = c.currentTrack?.isStream == true
        formatTime(c.positionMs) to (if (radio) "LIVE" else if (c.durationMs > 0) formatTime(c.durationMs) else "--:--")
    }
    // Night / the cassettes: the cover behind everything (a tiny copy stretched = soft blur)
    val haze = remember(label, look) {
        if (look.kind == LookKind.SILVER) null else label?.let {
            runCatching {
                val b = Bitmap.createScaledBitmap(it.asAndroidBitmap(), 32, 32, true)
                Bitmap.createScaledBitmap(b, 8, 8, true).asImageBitmap()
            }.getOrNull()
        }
    }

    val playing = c.playState == PlayState.PLAYING
    val radio = track?.isStream == true
    val canSeek = track != null && !radio && c.durationMs > 0
    val frac = when {
        radio -> 0.5f
        c.durationMs > 0 -> (c.positionMs.toFloat() / c.durationMs).coerceIn(0f, 1f)
        else -> 0f
    }
    // Hand winding: the target position while a reel is held (null = not held)
    var windMs by remember { mutableStateOf<Long?>(null) }
    val shownFrac = windMs?.let { (it.toFloat() / c.durationMs).coerceIn(0f, 1f) } ?: frac

    // Reel turn: the tape runs at a steady speed, so the emptier reel turns faster. Stops where it is on pause.
    val angT = remember { mutableFloatStateOf(0f) }
    val angB = remember { mutableFloatStateOf(37f) }
    val fracNow by rememberUpdatedState(shownFrac)
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = (t - last) / 1e9f
                    // anticlockwise: the tape leaves the left (supply) reel and winds on to the right (take-up) one
                    angT.floatValue = (angT.floatValue - dt * 54f / packR(fracNow)) % 360f
                    angB.floatValue = (angB.floatValue - dt * 54f / packR(1f - fracNow)) % 360f
                }
                last = t
            }
        }
    }
    val turnMs = max(20_000L, c.durationMs / 8)
    val wind = object : ReelWind {
        override val enabled get() = canSeek
        override fun start() = c.positionMs
        override fun preview(ms: Long?) { windMs = ms?.coerceIn(0L, c.durationMs) }
        override fun commit(ms: Long) { c.seekToMs(ms.coerceIn(0L, max(0L, c.durationMs - 500))) }
        override fun label(ms: Long, forward: Boolean) =
            (if (forward) "▶▶ " else "◀◀ ") + formatTime(ms.coerceIn(0L, c.durationMs)) + " / " + formatTime(c.durationMs)
        override val msPerTurn get() = turnMs
        override fun turn(reelTop: Boolean, deg: Float) {
            // the other reel turns by the same length of tape
            val pt = packR(fracNow); val pb = packR(1f - fracNow)
            if (reelTop) { angT.floatValue += deg; angB.floatValue += deg * pt / pb }
            else { angB.floatValue += deg; angT.floatValue += deg * pb / pt }
        }
    }

    val covered = (panel != VinylPanel.NONE && panel != VinylPanel.RECORD) || c.showLyrics || c.libraryTab != null || c.showSearch || c.showFidelity || c.showSkinPicker
    val conf = LocalConfiguration.current
    val landscape = conf.screenWidthDp > conf.screenHeightDp
    // Studio Silver in portrait: light metal under the status bar, so dark status icons while it is shown
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(look, landscape) {
        val win = view.context.findActivity()?.window
        val ctl = win?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        ctl?.isAppearanceLightStatusBars = look.light || (look.kind == LookKind.SILVER && !landscape)
        onDispose { ctl?.isAppearanceLightStatusBars = false }
    }
    val insets = if (landscape && c.fullScreen >= 1) Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
    else Modifier.safeDrawingPadding()
    val menu = ReelMenu(
        open = { toggle(VinylPanel.MENU) }, lib = { c.libraryTab = LibTab.ALBUMS },
        list = { toggle(VinylPanel.PL) }, eq = { toggle(VinylPanel.EQ) }, lyrics = { c.openLyrics() },
        listOn = panel == VinylPanel.PL, eqOn = panel == VinylPanel.EQ, lyricsOn = c.showLyrics, menuOn = panel == VinylPanel.MENU,
    )

    CompositionLocalProvider(LocalReel provides look) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().blur(if (covered) 26.dp else 0.dp)
                    .drawBehind {
                        when (look.kind) {
                            LookKind.SILVER -> drawRect(Brush.verticalGradient(listOf(PANEL_TOP, PANEL_BOTTOM)))
                            LookKind.NIGHT -> drawNightBackground(haze)
                            LookKind.CLEAR -> drawClearBackground(haze)
                            LookKind.MIX -> drawMixBackground(haze)
                        }
                    }
            ) {
                if (landscape) {
                    // ------------------------------------------------------------ landscape
                    Row(Modifier.fillMaxSize()) {
                        // the deck gets most of the width: reels (or the cassette) as tall as the screen
                        if (look.cassette) BoxWithConstraints(Modifier.fillMaxHeight().width(
                            (conf.screenHeightDp.dp * 1.55f).coerceAtMost(conf.screenWidthDp.dp * 0.58f)
                        )) {
                            CassetteArea(c, look, maxWidth, maxHeight, label, angB, angT, shownFrac, wind, top = 8.dp, counter = counter)
                        } else BoxWithConstraints(Modifier.fillMaxHeight().width(
                            (conf.screenHeightDp.dp / GEO_LANDSCAPE.aspect).coerceAtMost(conf.screenWidthDp.dp * 0.62f)
                        )) {
                            DeckArea(look, GEO_LANDSCAPE, maxWidth, maxHeight, label, face, angT, angB, shownFrac, wind, top = 8.dp, onLongPress = openSkins, counter = counter)
                        }
                        Column(
                            Modifier.weight(1f).fillMaxHeight().then(insets).padding(start = 12.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            ReelSongInfo(c, titleSize = 20)
                            ReelFormat(c)
                            Spacer(Modifier.weight(1f))
                            ReelVolume(c)
                            ReelControls(c, landscape = true)
                            MenuButtons(menu, vertical = false, modifier = Modifier.fillMaxWidth())
                            ReelVis(c, Modifier.fillMaxWidth().height(46.dp))
                        }
                    }
                } else {
                    // ------------------------------------------------------------ portrait
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val safe = WindowInsets.safeDrawing.asPaddingValues()
                        val bottom = safe.calculateBottomPadding()
                        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        val restMin = 318.dp
                        val fullW = maxWidth
                        val deckH = if (look.cassette) statusTop + CAS_TOP + (maxWidth - CAS_SIDE * 2) / CAS_ASPECT + CAS_BOTTOM + 8.dp
                        else (maxWidth * GEO_PORTRAIT.aspect).coerceAtMost(maxHeight - bottom - restMin).coerceAtLeast(maxWidth * 0.9f)
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().height(deckH)) {
                                if (look.cassette) CassetteArea(c, look, fullW, deckH, label, angB, angT, shownFrac, wind, top = statusTop + 10.dp, counter = counter)
                                else DeckArea(look, GEO_PORTRAIT, fullW, deckH, label, face, angT, angB, shownFrac, wind, top = statusTop + 10.dp, onLongPress = openSkins, counter = counter)
                            }
                            Column(
                                Modifier.weight(1f).fillMaxWidth()
                                    .drawBehind {
                                        if (look.kind == LookKind.SILVER) drawRect(Color(0xFF8C9096), Offset.Zero, Size(size.width, 2.dp.toPx()))
                                    }
                                    .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = bottom + if (look.cassette) 22.dp else 6.dp),
                            ) {
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                                        ReelSongInfo(c, titleSize = 26)
                                        ReelFormat(c)
                                        ReelVolume(c)
                                        ReelControls(c, landscape = false) { MenuFold(c, menu, Modifier) }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                ReelVis(c, Modifier.fillMaxWidth().height(62.dp))
                            }
                        }
                    }
                }
            }
            val othersOpen = c.showLyrics || c.libraryTab != null || c.showSearch || c.showFidelity
            if (panel == VinylPanel.RECORD && !othersOpen) ReelStyleSheet(c, landscape) { panel = VinylPanel.NONE }
            else if (panel != VinylPanel.NONE && !othersOpen) SkinOverlay(onDismiss = { panel = VinylPanel.NONE }) {
                VinylPanelHost(c, panel, { panel = VinylPanel.NONE }, openStyle)
            }
        }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** What the deck needs for winding a reel by hand. */
private interface ReelWind {
    val enabled: Boolean
    val msPerTurn: Long
    fun start(): Long
    fun preview(ms: Long?)
    fun commit(ms: Long)
    fun label(ms: Long, forward: Boolean): String
    fun turn(reelTop: Boolean, deg: Float)
}

private class ReelMenu(
    val open: () -> Unit, val lib: () -> Unit, val list: () -> Unit, val eq: () -> Unit, val lyrics: () -> Unit,
    val listOn: Boolean, val eqOn: Boolean, val lyricsOn: Boolean, val menuOn: Boolean,
)

// ====================================================================== deck

/** The deck panel: background (brushed metal or nothing), the brand plate, and the reels with the tape. */
@Composable
private fun DeckArea(
    look: ReelLook, geo: DeckGeo, w: Dp, h: Dp, label: ImageBitmap?, face: ReelFace,
    angT: androidx.compose.runtime.MutableFloatState, angB: androidx.compose.runtime.MutableFloatState,
    frac: Float, wind: ReelWind, top: Dp, onLongPress: () -> Unit, counter: () -> Pair<String, String>,
) {
    // The deck is anchored to the right edge; on a short screen it shrinks towards it
    val wd = min(w.value, h.value / geo.aspect).dp
    val ox = w - wd
    Box(Modifier.fillMaxSize().drawBehind { if (look.silver) drawBrushedMetal(geo, ox.toPx(), wd.toPx()) }) {
        ReelDeckCanvas(look, geo, Modifier.fillMaxSize(), ox, wd, label, face, { angT.floatValue }, { angB.floatValue }, frac, wind, onLongPress, counter)
        Column(Modifier.padding(start = 22.dp, top = top)) {
            Text(
                if (look.silver) "RetroReel" else "RETROREEL", color = look.plate, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
            )
            Text(
                if (look.silver) "2 TRACK · STEREO" else "STUDIO MASTER", color = look.plate.copy(alpha = 0.75f),
                fontSize = 9.sp, letterSpacing = 2.sp,
            )
        }
    }
}

/** The tape's corner points, in px: off the take-up reel, round the guide, past the head, round the capstan, onto the supply reel. */
private class TapePts(
    val a: Offset, val g1: Offset, val h1: Offset, val h2: Offset, val c1: Offset, val q: Offset, val c2: Offset, val b: Offset,
    /** The head: the middle of its face (on the tape), its angle (along the tape, degrees) and the side its body is on. */
    val headAt: Offset, val headAng: Float, val headIn: Offset,
)

private fun turnBy(v: Offset, deg: Float): Offset {
    if (deg == 0f) return v
    val t = Math.toRadians(deg.toDouble())
    return Offset((v.x * cos(t) - v.y * sin(t)).toFloat(), (v.x * sin(t) + v.y * cos(t)).toFloat())
}

private fun tapePts(geo: DeckGeo, o: Offset, d: Float, frac: Float): TapePts {
    val r = geo.r * d
    val u = r / 124f
    val ct = o + geo.t * d
    val cb = o + geo.b * d
    val pt = packR(frac) * r
    val pb = packR(1f - frac) * r
    val g = o + geo.guide * d
    val gr = 9f * u
    val cap = o + geo.capstan * d
    val cr = 9f * u
    val head = o + geo.head * d
    val tn = geo.headTurn
    val a = tangent(ct, pt, Offset(g.x + gr, g.y)) { p1, p2 -> p1.x > p2.x }
    val g1 = Offset(g.x + gr, g.y + 2 * u)
    // the tape is held between the capstan and the pinch roller, where they meet
    val pinOff = turnBy(Offset(16f, 15f) * u, tn)
    val c1 = cap + pinOff / pinOff.getDistance() * cr
    val q = c1
    val c2 = c1
    val b = tangent(cb, pb, c2) { p1, p2 -> p1.y > p2.y }
    // the tape runs straight from the guide to the capstan; the head touches it from the outside (away from the reels)
    val run = c1 - g1
    val len = run.getDistance()
    val dir = run / len
    var nIn = Offset(-dir.y, dir.x)
    val mid = (ct + cb) / 2f
    if ((mid.x - g1.x) * nIn.x + (mid.y - g1.y) * nIn.y < 0f) nIn = -nIn
    val tH = (((head.x - g1.x) * dir.x + (head.y - g1.y) * dir.y) / len).coerceIn(0.3f, 0.7f)
    val at = g1 + run * tH
    // the head stands across that line, pushed out, and the tape bends round its outer (chrome) face
    val face = -nIn * (HEAD_OUT * HEAD_DEEP * u)
    val h1 = at - dir * (HEAD_LEN * 0.34f * u) + face
    val h2 = at + dir * (HEAD_LEN * 0.34f * u) + face
    val ang = Math.toDegrees(atan2(dir.y.toDouble(), dir.x.toDouble())).toFloat()
    return TapePts(a, g1, h1, h2, c1, q, c2, b, at, ang, -nIn)
}

private const val HEAD_LEN = 84f   // head length along the tape, in u
private const val HEAD_DEEP = 46f  // head depth, in u
private const val HEAD_OUT = 0.75f // share of the head beyond the straight guide-capstan line (its face is there)

/** The deck: tape, reels, guide roller, head (with the counter) and capstan; [o] = the deck's top-left, [d] = its width. */
private fun DrawScope.drawDeck(
    look: ReelLook, geo: DeckGeo, o: Offset, d: Float, frac: Float, angT: Float, angB: Float, reel: ImageBitmap?,
    measurer: TextMeasurer, counter: Pair<String, String>, heldTape: Boolean,
) {
    val r = geo.r * d
    val u = r / 124f
    val ct = o + geo.t * d
    val cb = o + geo.b * d
    val pt = packR(frac) * r
    val pb = packR(1f - frac) * r
    val tp = tapePts(geo, o, d, frac)

    // tape path (under the reels: the front flange hides it where it winds on)
    val tape = Path().apply {
        moveTo(tp.a.x, tp.a.y); lineTo(tp.g1.x, tp.g1.y); lineTo(tp.h1.x, tp.h1.y); lineTo(tp.h2.x, tp.h2.y)
        lineTo(tp.c1.x, tp.c1.y); quadraticTo(tp.q.x, tp.q.y, tp.c2.x, tp.c2.y); lineTo(tp.b.x, tp.b.y)
    }
    drawPath(tape, look.tapeLine, style = Stroke(3.2f * u, join = StrokeJoin.Round))
    drawPath(
        Path().apply { moveTo(tp.a.x, tp.a.y); lineTo(tp.g1.x, tp.g1.y); lineTo(tp.h1.x, tp.h1.y) },
        Color.White.copy(alpha = 0.22f), style = Stroke(0.7f * u),
    )
    if (heldTape) drawPath(tape, look.accent.copy(alpha = 0.35f), style = Stroke(7f * u, join = StrokeJoin.Round))

    // reels
    drawReel(look, cb, r, pb, angB, reel, u)
    drawReel(look, ct, r, pt, angT, reel, u)

    // guide roller
    val g = o + geo.guide * d
    val gr = 9f * u
    drawCircle(Color.Black.copy(alpha = 0.35f), gr + 5 * u, g + Offset(0f, 2 * u))
    drawCircle(look.post, gr + 4 * u, g)
    drawCircle(chromeBrush(g, gr), gr, g)
    drawCircle(look.postDot, 2.5f * u, g)
    // head block: lies along the tape, face on it, with the elapsed-time counter in a window
    run {
        val (el, tot) = counter
        val L = HEAD_LEN * u
        val D = HEAD_DEEP * u
        // local frame: x along the tape, y inward (away from the tape)
        val ang = tp.headAng
        val ar = Math.toRadians(ang.toDouble())
        // local +y on screen is (-sin, cos): is it the inward side?
        val flip = (-sin(ar) * tp.headIn.x + cos(ar) * tp.headIn.y) < 0
        val c0 = tp.headAt
        rotate(ang, c0) {
            val sgn = if (flip) -1f else 1f   // which local y side the face (outer side) is on
            val top = if (sgn > 0) -(1f - HEAD_OUT) * D else -HEAD_OUT * D
            drawRoundRect(Color.Black.copy(alpha = 0.35f), c0 + Offset(-L / 2, top + 3 * u), Size(L, D), CornerRadius(8 * u))
            drawRoundRect(look.headBody, c0 + Offset(-L / 2, top), Size(L, D), CornerRadius(8 * u))
            // the chrome face where the tape wraps, with the head gap
            val fy = if (sgn > 0) HEAD_OUT * D - 7 * u else -HEAD_OUT * D
            drawRoundRect(chromeBrush(c0 + Offset(0f, fy + 3.5f * u), L * 0.4f), c0 + Offset(-L * 0.32f, fy), Size(L * 0.64f, 7 * u), CornerRadius(3 * u))
            drawLine(Color(0xFF222222), c0 + Offset(0f, fy), c0 + Offset(0f, fy + 7 * u), u)
        }
        // the counter, kept upright enough to read
        // the counter in the middle of the body, clear of the chrome face
        val cIn = c0 + tp.headIn * ((HEAD_OUT * D - 7 * u - (1f - HEAD_OUT) * D) / 2f - u)
        var ta = ang
        while (ta > 90f) ta -= 180f
        while (ta < -90f) ta += 180f
        rotate(ta, cIn) {
            val big = measurer.measure(el, TextStyle(color = Color.White, fontSize = (14f * u).toSp(), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
            val small = measurer.measure(tot, TextStyle(color = look.headText, fontSize = (9f * u).toSp(), fontFamily = FontFamily.Monospace))
            // one line: the elapsed time big, the length small after it
            val gapX = 3 * u
            val ww = big.size.width + gapX + small.size.width + 10 * u
            val hh = big.size.height + 2 * u
            drawRoundRect(Color(0xFF07080A), cIn - Offset(ww / 2, hh / 2), Size(ww, hh), CornerRadius(3 * u))
            drawRoundRect(Color(0xFF55585E), cIn - Offset(ww / 2, hh / 2), Size(ww, hh), CornerRadius(3 * u), style = Stroke(0.8f * u))
            val x0 = cIn.x - ww / 2 + 5 * u
            drawText(big, topLeft = Offset(x0, cIn.y - big.size.height / 2f))
            drawText(small, topLeft = Offset(x0 + big.size.width + gapX,
                cIn.y - big.size.height / 2f + big.firstBaseline - small.firstBaseline))
        }
    }
    // capstan + pinch roller
    val cap = o + geo.capstan * d
    val cr = 9f * u
    val pin = cap + turnBy(Offset(16f, 15f) * u, geo.headTurn)
    drawCircle(Color.Black.copy(alpha = 0.4f), 15 * u, pin + Offset(0f, 2 * u))
    drawCircle(look.pinch, 14 * u, pin)
    drawCircle(Color.Black, 14 * u, pin, style = Stroke(u))
    drawCircle(look.post, 5 * u, pin)
    drawCircle(Color.Black.copy(alpha = 0.35f), cr + u, cap + Offset(0f, 2 * u))
    drawCircle(chromeBrush(cap, cr), cr, cap)
    drawCircle(look.postDot, 3 * u, cap)
}

/** Distance from [p] to the polyline through [pts]. */
private fun distToLine(p: Offset, pts: List<Offset>): Float {
    var best = Float.MAX_VALUE
    for (i in 0 until pts.size - 1) {
        val a = pts[i]
        val ab = pts[i + 1] - a
        val len2 = ab.x * ab.x + ab.y * ab.y
        val t = if (len2 == 0f) 0f else (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0f, 1f)
        best = min(best, (p - (a + ab * t)).getDistance())
    }
    return best
}

private const val HELD_TOP = 0
private const val HELD_BOTTOM = 1
private const val HELD_TAPE = 2

@Composable
private fun ReelDeckCanvas(
    look: ReelLook, geo: DeckGeo, modifier: Modifier, ox: Dp, wd: Dp, label: ImageBitmap?, face: ReelFace,
    angT: () -> Float, angB: () -> Float, frac: Float, wind: ReelWind, onLongPress: () -> Unit,
    counter: () -> Pair<String, String>,
) {
    val density = LocalDensity.current
    val rPx = with(density) { (wd * geo.r).roundToPx() }.coerceAtLeast(8)
    val reel by produceState(synchronized(reelCache) { reelCache[reelKey(look.silver, rPx, label, face)] }, look, rPx, label, face.key) {
        value = withContext(Dispatchers.Default) { runCatching { reelBitmap(look.silver, rPx, label, face) }.getOrNull() }
    }
    val measurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val w by rememberUpdatedState(wind)
    val fracNow by rememberUpdatedState(frac)
    val longPress by rememberUpdatedState(onLongPress)
    var bubble by remember { mutableStateOf<Pair<Int, String>?>(null) }   // (what is held, text) while winding
    Canvas(
        modifier.pointerInput(ox, wd, geo) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val o = Offset(ox.toPx(), 0f)
                val d = wd.toPx()
                val r = geo.r * d
                val ct = o + geo.t * d
                val cb = o + geo.b * d
                val onTop = (down.position - ct).getDistance() < r
                val onBot = !onTop && (down.position - cb).getDistance() < r
                val tp = tapePts(geo, o, d, fracNow)
                val onTape = !onTop && !onBot && w.enabled &&
                    distToLine(down.position, listOf(tp.g1, tp.h1, tp.h2, tp.c1, tp.c2)) < 26.dp.toPx()
                if (!onTop && !onBot && !onTape) return@awaitEachGesture
                // A tap does nothing, holding a reel still opens the skin card, moving winds
                val slop = viewConfiguration.touchSlop
                val kind = withTimeoutOrNull(if (onTape) 600_000L else 550L) {
                    var k = 0
                    while (k == 0) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null || !ch.pressed) k = 1
                        else if ((ch.position - down.position).getDistance() > slop) k = 2
                    }
                    k
                }
                if (kind == null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    longPress()
                    return@awaitEachGesture
                }
                if (kind == 1 || !w.enabled) return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val held = if (onTop) HELD_TOP else if (onBot) HELD_BOTTOM else HELD_TAPE
                val start = w.start()
                var target = start
                var total = 0f
                var released = false
                try {
                    if (held == HELD_TAPE) {
                        // pull the tape: towards the take-up reel = forward; one guide-to-capstan length = one reel turn of time
                        val along = tp.g1 - tp.c1
                        val span = along.getDistance()
                        val dir = along / span
                        val pt = packR(fracNow) * r
                        var last = down.position
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); released = true; break }
                            val dv = ch.position - last
                            last = ch.position
                            val step = dv.x * dir.x + dv.y * dir.y
                            total += step
                            w.turn(true, -Math.toDegrees((step / pt).toDouble()).toFloat())
                            target = start + (total / span * w.msPerTurn).toLong()
                            w.preview(target)
                            bubble = held to w.label(target, total >= 0f)
                            ch.consume()
                        }
                    } else {
                        val cen = if (onTop) ct else cb
                        fun ang(p: Offset) = Math.toDegrees(atan2((p.y - cen.y).toDouble(), (p.x - cen.x).toDouble())).toFloat()
                        var a0 = ang(down.position)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); released = true; break }
                            val a = ang(ch.position)
                            var dd = a - a0
                            while (dd > 180f) dd -= 360f
                            while (dd < -180f) dd += 360f
                            a0 = a
                            total -= dd   // anticlockwise (negative on screen) = forward, as when playing
                            w.turn(onTop, dd)
                            target = start + (total / 360f * w.msPerTurn).toLong()
                            w.preview(target)
                            bubble = held to w.label(target, total >= 0f)
                            ch.consume()
                        }
                    }
                } finally {
                    bubble = null
                    if (released) {
                        w.commit(target)
                        // keep showing the wound position until the player has moved there
                        scope.launch { kotlinx.coroutines.delay(700); w.preview(null) }
                    } else w.preview(null)
                }
            }
        },
    ) {
        val o = Offset(ox.toPx(), 0f)
        val d = wd.toPx()
        val r = geo.r * d
        val u = r / 124f
        val ct = o + geo.t * d
        val cb = o + geo.b * d
        val tp = tapePts(geo, o, d, frac)
        drawDeck(look, geo, o, d, frac, angT(), angB(), reel, measurer, counter(), bubble?.first == HELD_TAPE)

        // the position bubble while winding
        bubble?.let { (what, text) ->
            val at = when (what) {
                HELD_TOP -> ct - Offset(0f, r * 0.55f)
                HELD_BOTTOM -> cb - Offset(0f, r * 0.55f)
                else -> tp.headAt - Offset(0f, 70f * u)
            }
            drawBubble(measurer, text, Offset(at.x.coerceIn(96.dp.toPx(), size.width - 96.dp.toPx()), at.y.coerceAtLeast(24.dp.toPx())), look)
        }
    }
}

/** Tangent point on circle ([c], [r]) seen from [p]; [pick] chooses between the two. */
private fun tangent(c: Offset, r: Float, p: Offset, pick: (Offset, Offset) -> Boolean): Offset {
    val dx = p.x - c.x
    val dy = p.y - c.y
    val d = hypot(dx, dy)
    if (d <= r) return c + Offset(r, 0f)
    val th = atan2(dy, dx)
    val al = acos(r / d)
    val a = c + Offset(cos(th + al), sin(th + al)) * r
    val b = c + Offset(cos(th - al), sin(th - al)) * r
    return if (pick(a, b)) a else b
}

private fun chromeBrush(c: Offset, r: Float) = Brush.linearGradient(
    0f to Color(0xFFFAFAFA), 0.45f to Color(0xFF9EA2A8), 0.55f to Color(0xFFD9DCE0), 1f to Color(0xFF6B6F75),
    start = c - Offset(r, r), end = c + Offset(r, r),
)

private fun DrawScope.drawReel(look: ReelLook, c: Offset, r: Float, pack: Float, ang: Float, img: ImageBitmap?, u: Float) {
    if (look.silver) drawCircle(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.40f), Color.Transparent), c + Offset(0f, 7 * u), r * 1.08f),
        r * 1.08f, c + Offset(0f, 7 * u),
    )
    // the tape wound on the hub (round, so it does not need turning)
    drawCircle(
        Brush.radialGradient(0.3f to look.tape[0], 0.85f to look.tape[1], 1f to look.tape[2], center = c, radius = pack),
        pack, c,
    )
    var k = r * HUB + 4 * u
    while (k < pack) {
        drawCircle(look.tapeRing, k, c, style = Stroke(0.7f * u))
        k += 5 * u
    }
    drawCircle(look.tapeEdge, pack, c, style = Stroke(1.2f * u))
    if (img == null) {
        drawCircle(look.dim.copy(alpha = 0.5f), r, c, style = Stroke(1.5f * u))
        return
    }
    rotate(ang, c) {
        val half = img.width / 2
        drawImage(
            img, IntOffset.Zero, IntSize(img.width, img.height),
            IntOffset((c.x - half).toInt(), (c.y - half).toInt()), IntSize(img.width, img.height),
            filterQuality = FilterQuality.Medium,
        )
    }
}

private fun DrawScope.drawBubble(measurer: TextMeasurer, text: String, at: Offset, look: ReelLook) {
    val t = measurer.measure(text, TextStyle(color = if (look.silver) Color.White else Color(0xFF00222A), fontSize = 14.sp, fontWeight = FontWeight.Bold))
    val padX = 12.dp.toPx()
    val padY = 6.dp.toPx()
    val sz = Size(t.size.width + 2 * padX, t.size.height + 2 * padY)
    val tl = at - Offset(sz.width / 2, sz.height / 2)
    drawRoundRect(Color.Black.copy(alpha = 0.35f), tl + Offset(0f, 3.dp.toPx()), sz, CornerRadius(sz.height / 2))
    drawRoundRect(look.accent.copy(alpha = 0.95f), tl, sz, CornerRadius(sz.height / 2))
    drawText(t, topLeft = tl + Offset(padX, padY))
}

private fun DrawScope.drawBrushedMetal(geo: DeckGeo, ox: Float, wd: Float) {
    val u = geo.r * wd / 124f
    drawRect(Brush.verticalGradient(listOf(METAL_TOP, METAL_BOTTOM)))
    // fine horizontal brush lines (fixed pseudo-random pattern)
    var y = 0f
    var seed = 12345
    val step = max(1f, 1.4f * u)
    while (y < size.height) {
        seed = seed * 1103515245 + 12345
        val v = ((seed ushr 16) and 0xff) / 255f
        val col = if (v > 0.5f) Color.White.copy(alpha = (v - 0.5f) * 0.18f) else Color.Black.copy(alpha = (0.5f - v) * 0.07f)
        drawLine(col, Offset(0f, y), Offset(size.width, y), step * 0.8f)
        y += step
    }
    // corner screws
    for (pt in geo.screws) {
        val cc = Offset(ox + pt.x * wd, pt.y * wd)
        if (cc.y > size.height - 6 * u || cc.x < 6 * u) continue
        drawCircle(chromeBrush(cc, 4.5f * u), 4.5f * u, cc)
        drawCircle(Color(0xFF777777), 4.5f * u, cc, style = Stroke(0.6f * u))
        drawLine(Color(0xFF555555), cc - Offset(3 * u, 0f), cc + Offset(3 * u, 0f), u)
    }
}

private fun DrawScope.drawNightBackground(haze: ImageBitmap?) {
    drawRect(Brush.verticalGradient(listOf(NIGHT_TOP, NIGHT_BOTTOM)))
    if (haze != null) {
        val side = max(size.width, size.height).toInt()
        drawImage(
            haze, IntOffset.Zero, IntSize(haze.width, haze.height),
            IntOffset(((size.width - side) / 2).toInt(), ((size.height - side) / 2).toInt()), IntSize(side, side),
            alpha = 0.16f, filterQuality = FilterQuality.Low,
        )
    }
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFF2A5AA0).copy(alpha = 0.35f), Color.Transparent),
            center = Offset(size.width * 0.65f, size.height * 0.2f), radius = max(size.width, size.height) * 0.7f,
        )
    )
}

// ---------------------------------------------------------------------- the reel picture

private val reelCache = object : LinkedHashMap<String, ImageBitmap>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 4
}

private fun reelKey(silver: Boolean, rPx: Int, label: ImageBitmap?, face: ReelFace) =
    "$silver/$rPx/${System.identityHashCode(label)}/${face.key}"

/** Square middle of [src] drawn over the square ([c] ± [s]). */
private fun android.graphics.Canvas.drawSquare(src: Bitmap, c: Float, s: Float, p: Paint) {
    val m = min(src.width, src.height)
    val sr = android.graphics.Rect((src.width - m) / 2, (src.height - m) / 2, (src.width + m) / 2, (src.height + m) / 2)
    drawBitmap(src, sr, RectF(c - s, c - s, c + s, c + s), p)
}

private fun softCopy(b: ImageBitmap?): Bitmap? {
    val src = b?.asAndroidBitmap() ?: return null
    return if (Build.VERSION.SDK_INT >= 26 && src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
}

/**
 * One reel (flange, its body as chosen in Reel style, the sharp cover as the hub, the spindle), drawn once per look,
 * size, cover and style; the deck turns it. Transparent where the tape shows through (Silver: the three windows;
 * Night: see-through plastic).
 */
private fun reelBitmap(silver: Boolean, rPx: Int, label: ImageBitmap?, face: ReelFace): ImageBitmap {
    val key = reelKey(silver, rPx, label, face)
    synchronized(reelCache) { reelCache[key] }?.let { return it }
    val pad = (rPx * 0.06f).toInt() + 2
    val side = 2 * (rPx + pad)
    val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(bmp)
    val c = side / 2f
    val r = rPx.toFloat()
    val u = r / 124f
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val src = softCopy(label)
    // the reel body: the cover softly blurred (a 56 px copy stretched), the user's photo, or nothing
    val body: Bitmap? = when (face.style) {
        RecordStyle.BLUR -> src?.let { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(it, 56, 56, true), 256, 256, true) }
        RecordStyle.PHOTO -> softCopy(face.photo)
        else -> null
    }
    val bodyS = if (face.style == RecordStyle.PHOTO) r else r * 1.12f
    fun rad(d: Double) = Math.toRadians(d).toFloat()
    val hr = r * HUB

    if (silver) {
        // three windows between 0.40 and 0.86 r, 72 degrees each
        val flange = android.graphics.Path().apply {
            fillType = android.graphics.Path.FillType.EVEN_ODD
            addCircle(c, c, r, android.graphics.Path.Direction.CW)
            val rin = r * 0.40f
            val rout = r * 0.86f
            for (i in 0 until 3) {
                val a0 = i * 120f - 36f
                val w = android.graphics.Path()
                w.arcTo(RectF(c - rout, c - rout, c + rout, c + rout), a0, 72f, true)
                w.arcTo(RectF(c - rin, c - rin, c + rin, c + rin), a0 + 72f, -72f)
                w.close()
                addPath(w)
            }
        }
        p.color = if (face.style == RecordStyle.COLOR) face.color else 0xFFD8DADD.toInt()
        cv.drawPath(flange, p)
        cv.save()
        cv.clipPath(flange)
        if (body != null) {
            p.alpha = if (face.style == RecordStyle.PHOTO) 255 else 235
            cv.drawSquare(body, c, bodyS, p)
            p.alpha = 255
        }
        p.shader = LinearGradient(c - r, c - r, c + r, c + r,
            intArrayOf(0xFFFBFBFB.toInt(), 0xFFB7BABF.toInt(), 0xFFECEEF0.toInt(), 0xFF8F9399.toInt()), null, Shader.TileMode.CLAMP)
        p.alpha = when {
            face.style == RecordStyle.COLOR -> 110
            face.style == RecordStyle.PHOTO && body != null -> 45
            body != null -> 80
            else -> 255
        }
        cv.drawCircle(c, c, r, p)
        p.shader = null
        p.alpha = 255
        // machined rings
        p.style = Paint.Style.STROKE
        var k = 0
        while (k < 36) {
            p.strokeWidth = 0.6f * u
            p.color = if (k % 2 == 0) 0x10FFFFFF else 0x0C000000
            cv.drawCircle(c, c, r * (0.42f + 0.55f * k / 36f), p)
            k++
        }
        cv.restore()
        p.strokeWidth = 0.8f * u
        p.color = 0x1F000000
        cv.drawCircle(c, c, r * 0.90f, p)
        cv.drawCircle(c, c, r * 0.95f, p)
        p.strokeWidth = 3f * u
        p.color = 0xFFF4F5F6.toInt()
        cv.drawCircle(c, c, r - 1.5f * u, p)
        p.strokeWidth = 1.4f * u
        p.color = 0xFF6F7378.toInt()
        cv.drawPath(flange, p)
        p.style = Paint.Style.FILL
    } else {
        // see-through plastic: the body (blurred cover, photo or a colour) inside, a faint tint, three moulded spokes
        cv.save()
        cv.clipPath(android.graphics.Path().apply { addCircle(c, c, r, android.graphics.Path.Direction.CW) })
        if (body != null) {
            p.alpha = if (face.style == RecordStyle.PHOTO) 215 else 175
            cv.drawSquare(body, c, bodyS, p)
            p.alpha = 255
        } else if (face.style == RecordStyle.COLOR) {
            p.color = (face.color and 0x00FFFFFF) or (0x8C shl 24)
            cv.drawCircle(c, c, r, p)
        }
        p.shader = LinearGradient(c - r, c - r, c + r, c + r,
            intArrayOf(0x29BFE9FF, 0x0D7FB8D8, 0x24D8F4FF, 0x0A5D8AA8), null, Shader.TileMode.CLAMP)
        cv.drawCircle(c, c, r, p)
        p.shader = null
        cv.restore()
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 3) {
            val a = rad(i * 120.0 + 75.0)
            val x0 = c + (hr + 2 * u) * kotlin.math.cos(a)
            val y0 = c + (hr + 2 * u) * kotlin.math.sin(a)
            val x1 = c + (r - 3 * u) * kotlin.math.cos(a)
            val y1 = c + (r - 3 * u) * kotlin.math.sin(a)
            p.strokeWidth = 7f * u
            p.color = 0x598FD8FF
            cv.drawLine(x0, y0, x1, y1, p)
            p.strokeWidth = 1f * u
            p.color = 0x59FFFFFF
            cv.drawLine(x0, y0, x1, y1, p)
        }
        p.strokeWidth = 0.8f * u
        p.color = 0x40FFFFFF
        cv.drawCircle(c, c, r - 6 * u, p)
        p.strokeWidth = 1.6f * u
        p.color = 0xFF8FD8FF.toInt()
        cv.drawCircle(c, c, r - 0.8f * u, p)
        p.style = Paint.Style.FILL
    }

    // hub = the cover, sharp
    cv.save()
    cv.clipPath(android.graphics.Path().apply { addCircle(c, c, hr, android.graphics.Path.Direction.CW) })
    if (src != null) cv.drawSquare(src, c, hr, p)
    else {
        p.color = if (silver) 0xFF3A3C40.toInt() else 0xFF101521.toInt()
        cv.drawCircle(c, c, hr, p)
    }
    p.shader = LinearGradient(0f, c - hr, 0f, c + hr, intArrayOf(0x47FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.45f), Shader.TileMode.CLAMP)
    cv.drawCircle(c, c, hr, p)
    p.shader = null
    cv.restore()
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4.5f * u
    p.color = if (silver) 0xFFE9EAEC.toInt() else 0xFF0D1016.toInt()
    cv.drawCircle(c, c, hr, p)
    if (!silver) {
        p.strokeWidth = 1.8f * u
        p.color = 0xFF3FE0FF.toInt()
        p.maskFilter = BlurMaskFilter(2.5f * u, BlurMaskFilter.Blur.NORMAL)
        cv.drawCircle(c, c, hr + 3 * u, p)
        p.maskFilter = null
        p.strokeWidth = 1f * u
        cv.drawCircle(c, c, hr + 3 * u, p)
    }
    p.style = Paint.Style.FILL
    // spindle with three drive tabs
    val spR = r * 0.085f
    val ring = if (silver) 0xFFC9CCD0.toInt() else 0xFF9FE8FF.toInt()
    p.color = ring
    cv.drawCircle(c, c, spR + 3 * u, p)
    p.color = if (silver) 0xFF2B2D30.toInt() else 0xFF0B0D12.toInt()
    cv.drawCircle(c, c, spR, p)
    p.color = ring
    for (i in 0 until 3) {
        val a = rad(i * 120.0 + 30.0)
        val tab = android.graphics.Path().apply {
            moveTo(c + (spR - u) * kotlin.math.cos(a - 0.35f), c + (spR - u) * kotlin.math.sin(a - 0.35f))
            lineTo(c + (spR + 6 * u) * kotlin.math.cos(a), c + (spR + 6 * u) * kotlin.math.sin(a))
            lineTo(c + (spR - u) * kotlin.math.cos(a + 0.35f), c + (spR - u) * kotlin.math.sin(a + 0.35f))
            close()
        }
        cv.drawPath(tab, p)
    }
    cv.drawCircle(c, c, spR * 0.35f, p)

    val out = bmp.asImageBitmap()
    synchronized(reelCache) { reelCache[key] = out }
    return out
}

// ---------------------------------------------------------------------- reel style sheet

private val REEL_COLORS = longArrayOf(
    0xFFB3262E, 0xFFD9822B, 0xFFC9A227, 0xFF1F7A5C, 0xFF167C8C, 0xFF2A4FA8,
    0xFF2C3E7A, 0xFF6B3FA0, 0xFFC2477E, 0xFF6E4A2F, 0xFF6A7080, 0xFF1A1A1A,
)

/**
 * Reel style, as a small sheet at the bottom (portrait) or bottom right (landscape) so the reels stay in view and
 * every change shows on them at once. From MENU → Reel style or by holding a reel.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ReelStyleSheet(c: PlayerController, landscape: Boolean, close: () -> Unit) {
    val look = LocalReel.current
    BackHandler(onBack = close)
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) c.setReelPhoto(uri) }
    val choosePhoto = {
        pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .align(if (landscape) Alignment.BottomEnd else Alignment.BottomCenter)
            .then(if (landscape) Modifier.fillMaxWidth(0.42f) else Modifier.fillMaxWidth())
            .navigationBarsPadding()
            .padding(10.dp)
            .clip(shape)
            .background((if (look.silver) Color(0xFF16171A) else Color(0xFF070B14)).copy(alpha = 0.92f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "REEL STYLE", color = look.accent.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp, modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.11f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.34f), CircleShape).clickable(onClick = close),
                contentAlignment = Alignment.Center,
            ) { Text("✕", color = look.text, fontSize = 13.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RecordStyle.entries.forEach { st ->
                StylePill(reelStyleLabel(st), c.reelStyle == st, Modifier.weight(1f)) {
                    if (st == RecordStyle.PHOTO && !c.hasReelPhoto) choosePhoto() else c.chooseReelStyle(st)
                }
            }
        }
        Text("Colour", color = look.dim, fontSize = 12.sp)
        REEL_COLORS.toList().chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { v ->
                    val on = c.reelStyle == RecordStyle.COLOR && c.reelColor == v.toInt()
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Color(v), CircleShape)
                            .border(if (on) 3.dp else 1.dp, if (on) look.accent else Color.White.copy(alpha = 0.30f), CircleShape)
                            .clickable { c.chooseReelColor(v.toInt()) },
                    )
                }
            }
        }
        StylePill(if (c.hasReelPhoto) "CHOOSE ANOTHER PHOTO…" else "CHOOSE A PHOTO…", false, Modifier.fillMaxWidth()) { choosePhoto() }
        Text(
            "The hubs always show the album cover. Hold a reel to open this.",
            color = look.dim.copy(alpha = 0.8f), fontSize = 11.sp,
        )
    }
}

@Composable
private fun StylePill(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalReel.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier.height(32.dp).clip(shape)
            .background(if (on) look.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.10f), shape)
            .border(1.dp, if (on) look.accent else Color.White.copy(alpha = 0.32f), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) look.accent else look.text, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

// ====================================================================== cassette (RetroCassette)

// The cassette in units of its width (100); a real cassette is 100.4 x 63.8 mm
private const val CAS_W = 100f
private const val CAS_H = 63.8f
private const val CAS_ASPECT = CAS_W / CAS_H
private const val SPOOL_MIN = 6.4f   // empty spool (the hub)
private const val SPOOL_MAX = 19.5f  // a full spool of tape
private val HUB_L = Offset(28.75f, 31f)
private val HUB_R = Offset(71.25f, 31f)
private val CAS_TOP = 46.dp     // the brand plate above the cassette
private val CAS_BOTTOM = 40.dp  // the side / time row under it
private val CAS_SIDE = 18.dp
private val CAS_TAPE = Color(0xFF3A2516)
// Clear Shell: the guide rollers in the bottom corners the tape runs round
private val GUIDE_L = Offset(11.5f, 56.5f)
private val GUIDE_RT = Offset(88.5f, 56.5f)
private const val GUIDE_R = 2.4f

private class CassetteLook(
    val clear: Boolean, val shellTop: Color, val shellBottom: Color, val edge: Color, val rim: Color,
    val labelFill: Color, val window: Color, val windowEdge: Color, val scale: Color,
    val hub: Color, val hubEdge: Color, val hubHole: Color, val trap: Color, val trapHole: Color, val screw: Color,
    val pen: Color, val pen2: Color, val tilt: Float,
)

/** A see-through shell: both tape packs show; the label is a strip along the top. */
private val CAS_CLEAR = CassetteLook(
    clear = true, shellTop = Color(0x8CEBF0F5), shellBottom = Color(0x99C8D0D8), edge = Color(0x8C3C4650), rim = Color(0x7346505A),
    labelFill = Color(0xEBFFFFFF), window = Color(0x0DFFFFFF), windowEdge = Color(0x803C4650), scale = Color(0x8C1E1E1E),
    hub = Color(0xFFF4F4F4), hubEdge = Color(0xFF9AA0A8), hubHole = Color(0x593C3C3C),
    trap = Color(0x73BEC6CE), trapHole = Color(0x8C282828), screw = Color(0xFFC9CED4),
    pen = Color(0xFF1B2A6B), pen2 = Color(0xFF7A7F8C), tilt = 0f,
)

/** A yellow shell with a big handwritten label (the tape shows through the window), slightly tilted. */
private val CAS_MIX = CassetteLook(
    clear = false, shellTop = Color(0xFFFFCF4A), shellBottom = Color(0xFFF2A93B), edge = Color(0xFF9A5C10), rim = Color(0xFFD98F2A),
    labelFill = Color(0xFFFFFAF0), window = Color(0xD9281408), windowEdge = Color(0xFF9A5C10), scale = Color(0x99FFE6B4),
    hub = Color(0xFFFFFFFF), hubEdge = Color(0xFFB98C4A), hubHole = Color(0xFF2A1A0E),
    trap = Color(0xFFE89A30), trapHole = Color(0xFF5A3408), screw = Color(0xFFF7D98A),
    pen = Color(0xFF2342A8), pen2 = Color(0xFF7A4FB0), tilt = -4f,
)

/** Where the cassette sits: top-left corner [o] and the scale [s] (px per cassette unit). */
private class CasGeo(val o: Offset, val s: Float) {
    fun p(x: Float, y: Float) = o + Offset(x * s, y * s)
    val center get() = p(CAS_W / 2f, CAS_H / 2f)
}

private fun casGeo(w: Float, h: Float, top: Float, d: androidx.compose.ui.unit.Density): CasGeo = with(d) {
    val side = CAS_SIDE.toPx()
    val availW = w - 2 * side
    val availH = h - top - CAS_TOP.toPx() - CAS_BOTTOM.toPx()
    val cw = min(availW, availH * CAS_ASPECT).coerceAtLeast(10f)
    val s = cw / CAS_W
    CasGeo(Offset((w - cw) / 2f, top + CAS_TOP.toPx() + (availH - cw / CAS_ASPECT) / 2f), s)
}

/** Radius of a tape pack holding [share] of the tape, in cassette units. */
private fun spoolR(share: Float) = sqrt(SPOOL_MIN * SPOOL_MIN + (SPOOL_MAX * SPOOL_MAX - SPOOL_MIN * SPOOL_MIN) * share.coerceIn(0f, 1f))

/** The cassette panel: the brand plate, the cassette, and the side / time row under it. */
@Composable
private fun CassetteArea(
    c: PlayerController, look: ReelLook, w: Dp, h: Dp, label: ImageBitmap?,
    angL: androidx.compose.runtime.MutableFloatState, angR: androidx.compose.runtime.MutableFloatState,
    frac: Float, wind: ReelWind, top: Dp, counter: () -> Pair<String, String>,
) {
    val cl = if (look.kind == LookKind.MIX) CAS_MIX else CAS_CLEAR
    Box(Modifier.fillMaxSize()) {
        CassetteCanvas(c, look, cl, label, { angL.floatValue }, { angR.floatValue }, frac, wind, top, counter)
        Column(Modifier.padding(start = 22.dp, top = top)) {
            Text("RetroCassette", color = look.plate, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Text(
                if (cl.clear) "CLEAR SHELL · TYPE I" else "MIXTAPE", color = look.plate.copy(alpha = 0.7f),
                fontSize = 9.sp, letterSpacing = 2.sp,
            )
        }
    }
}

/**
 * The cassette. Turn a hub with a finger to wind (anticlockwise = forward, like winding with a pencil); a bubble shows
 * the time and the song jumps there on release. Swipe the cassette sideways for the next / previous song.
 */
@Composable
private fun CassetteCanvas(
    c: PlayerController, look: ReelLook, cl: CassetteLook, label: ImageBitmap?,
    angL: () -> Float, angR: () -> Float, frac: Float, wind: ReelWind, top: Dp, counter: () -> Pair<String, String>,
) {
    val measurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
    var bubble by remember { mutableStateOf<String?>(null) }
    val w by rememberUpdatedState(wind)
    val cc by rememberUpdatedState(c)
    val t = c.currentTrack
    val title = t?.let { it.title.ifBlank { it.display } } ?: "RetroCassette"
    val artist = t?.artist.orEmpty()
    val album = t?.album.orEmpty()
    Canvas(
        Modifier.fillMaxSize().pointerInput(cl, top) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val g = casGeo(size.width.toFloat(), size.height.toFloat(), top.toPx(), this)
                val cen = g.center
                // in the cassette's own (untilted) frame
                val p0 = cen + turnBy(down.position - cen, -cl.tilt)
                val reach = SPOOL_MAX * g.s * 1.05f
                val onL = (p0 - g.p(HUB_L.x, HUB_L.y)).getDistance() < reach
                val onR = !onL && (p0 - g.p(HUB_R.x, HUB_R.y)).getDistance() < reach
                val inside = p0.x in g.o.x..(g.o.x + CAS_W * g.s) && p0.y in g.o.y..(g.o.y + CAS_H * g.s)
                if (!inside) return@awaitEachGesture
                // a tap does nothing; holding still opens the skin card; moving starts a wind (on a hub) or a swipe
                val slop = viewConfiguration.touchSlop
                val moved = withTimeoutOrNull(550L) {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        if (!ch.pressed) return@withTimeoutOrNull false
                        if ((ch.position - down.position).getDistance() > slop) break
                    }
                    true
                }
                if (moved == null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cc.showSkinPicker = true
                    return@awaitEachGesture
                }
                if (!moved) return@awaitEachGesture
                if (onL || onR) {
                    if (!w.enabled) return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val hub = cen + turnBy(g.p(if (onL) HUB_L.x else HUB_R.x, HUB_L.y) - cen, cl.tilt)
                    fun ang(q: Offset) = Math.toDegrees(atan2((q.y - hub.y).toDouble(), (q.x - hub.x).toDouble())).toFloat()
                    var a0 = ang(down.position)
                    val start = w.start()
                    var target = start
                    var total = 0f
                    var released = false
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); released = true; break }
                            val a = ang(ch.position)
                            var dd = a - a0
                            while (dd > 180f) dd -= 360f
                            while (dd < -180f) dd += 360f
                            a0 = a
                            total -= dd   // anticlockwise (negative on screen) = forward, as when playing
                            w.turn(onR, dd)
                            target = start + (total / 360f * w.msPerTurn).toLong()
                            w.preview(target)
                            bubble = w.label(target, total >= 0f)
                            ch.consume()
                        }
                    } finally {
                        bubble = null
                        if (released) {
                            w.commit(target)
                            // keep showing the target until the player has moved there
                            scope.launch { kotlinx.coroutines.delay(700); w.preview(null) }
                        } else w.preview(null)
                    }
                } else {
                    // swipe the cassette out: next (to the left) or previous (to the right) song
                    var dx = 0f
                    val wPx = size.width.toFloat()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        dx = ch.position.x - down.position.x
                        val now = dx
                        scope.launch { swipe.snapTo(now) }
                        ch.consume()
                        if (!ch.pressed) break
                    }
                    val far = abs(dx) > 70.dp.toPx()
                    if (far) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch {
                        if (far) {
                            val dir = if (dx < 0) -1f else 1f
                            swipe.animateTo(dir * wPx, androidx.compose.animation.core.tween(170))
                            if (dir < 0) cc.next() else cc.prev()
                            swipe.snapTo(-dir * wPx)
                            swipe.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f))
                        } else swipe.animateTo(0f, androidx.compose.animation.core.spring())
                    }
                }
            }
        },
    ) {
        val g = casGeo(size.width, size.height, top.toPx(), this)
        translate(left = swipe.value) {
            rotate(cl.tilt, g.center) {
                drawCassette(cl, look, g, label, title, artist, album, frac, angL(), angR(), measurer)
            }
        }
        // under the cassette: the side on the left, elapsed / length on the right
        val (el, tot) = counter()
        val rowY = g.o.y + CAS_H * g.s + 12.dp.toPx()
        val rightX = g.o.x + CAS_W * g.s
        if (cl.clear) {
            val big = measurer.measure(el, TextStyle(color = Color(0xFFF2F2F2), fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
            val small = measurer.measure(" / $tot", TextStyle(color = Color(0xFF9A9EA6), fontSize = 11.sp, fontFamily = FontFamily.Monospace))
            val padX = 8.dp.toPx()
            val bw = big.size.width + small.size.width + 2 * padX
            val bh = big.size.height + 4.dp.toPx()
            val x0 = rightX - bw
            drawRoundRect(Color(0xFF1B1C1F), Offset(x0, rowY), Size(bw, bh), CornerRadius(5.dp.toPx()))
            drawText(big, topLeft = Offset(x0 + padX, rowY + 2.dp.toPx()))
            drawText(small, topLeft = Offset(x0 + padX + big.size.width, rowY + 2.dp.toPx() + big.firstBaseline - small.firstBaseline))
            val side = measurer.measure("SIDE A", TextStyle(color = look.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
            drawText(side, topLeft = Offset(g.o.x, rowY + (bh - side.size.height) / 2))
        } else {
            val tl = measurer.measure("$el / $tot", TextStyle(color = Color.White, fontSize = 17.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold))
            drawText(tl, topLeft = Offset(rightX - tl.size.width, rowY))
            val side = measurer.measure("side A", TextStyle(color = look.accent, fontSize = 17.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold))
            drawText(side, topLeft = Offset(g.o.x, rowY))
        }
        bubble?.let { text ->
            val at = g.p(50f, 17f)
            drawBubble(measurer, text, Offset(at.x.coerceIn(96.dp.toPx(), size.width - 96.dp.toPx()), at.y), look)
        }
    }
}

private fun DrawScope.drawCover(img: ImageBitmap?, tl: Offset, sz: Size, fallback: Color) {
    if (img == null) {
        drawRect(fallback, tl, sz)
        return
    }
    val side = min(img.width, img.height)
    drawImage(
        img, IntOffset((img.width - side) / 2, (img.height - side) / 2), IntSize(side, side),
        IntOffset(tl.x.roundToInt(), tl.y.roundToInt()), IntSize(sz.width.roundToInt().coerceAtLeast(1), sz.height.roundToInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.Medium,
    )
}

private fun DrawScope.drawCassette(
    cl: CassetteLook, look: ReelLook, g: CasGeo, label: ImageBitmap?, title: String, artist: String, album: String,
    frac: Float, angL: Float, angR: Float, measurer: TextMeasurer,
) {
    val s = g.s
    val o = g.o
    val full = Size(CAS_W * s, CAS_H * s)
    fun sz(w: Float, h: Float) = Size(w * s, h * s)
    fun text(str: String, px: Float, color: Color, font: FontFamily?, maxW: Float, bold: Boolean = false, spacing: Float = 0f) =
        measurer.measure(
            str,
            TextStyle(color = color, fontSize = px.toSp(), fontFamily = font, fontWeight = if (bold) FontWeight.Bold else null, letterSpacing = spacing.toSp()),
            overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW.roundToInt().coerceAtLeast(1)),
        )

    // shadow and shell
    drawRoundRect(Color.Black.copy(alpha = 0.10f), o + Offset(0f, 4f * s), full, CornerRadius(5f * s))
    drawRoundRect(Color.Black.copy(alpha = 0.22f), o + Offset(0f, 1.6f * s), full, CornerRadius(4f * s))
    drawRoundRect(Brush.verticalGradient(listOf(cl.shellTop, cl.shellBottom), startY = o.y, endY = o.y + full.height), o, full, CornerRadius(4f * s))
    drawRoundRect(cl.edge, o, full, CornerRadius(4f * s), style = Stroke(0.5f * s))
    drawRoundRect(cl.rim, g.p(1.2f, 1.2f), sz(97.6f, CAS_H - 2.4f), CornerRadius(3.2f * s), style = Stroke(0.5f * s))

    val rL = spoolR(1f - frac)   // the supply spool empties as the song plays
    val rR = spoolR(frac)
    // see-through: the whole tape packs and the tape down to the guides
    if (cl.clear) {
        listOf(HUB_L to rL, HUB_R to rR).forEach { (h, r) ->
            val cc = g.p(h.x, h.y)
            drawCircle(CAS_TAPE, r * s, cc)
            for (k in 1..4) drawCircle(Color(0xFF5A3D27), (SPOOL_MIN + (r - SPOOL_MIN) * k / 5f) * s, cc, style = Stroke(0.15f * s))
            drawCircle(Color(0xB36B4A30), r * s, cc, style = Stroke(0.25f * s))
        }
        val ta = tangent(g.p(HUB_L.x, HUB_L.y), rL * s, g.p(GUIDE_L.x - GUIDE_R, GUIDE_L.y)) { p1, p2 -> p1.x < p2.x }
        val tb = tangent(g.p(HUB_R.x, HUB_R.y), rR * s, g.p(GUIDE_RT.x + GUIDE_R, GUIDE_RT.y)) { p1, p2 -> p1.x > p2.x }
        drawPath(
            Path().apply {
                moveTo(ta.x, ta.y)
                val a = g.p(GUIDE_L.x - GUIDE_R, GUIDE_L.y); lineTo(a.x, a.y)
                val a1 = g.p(GUIDE_L.x - GUIDE_R, GUIDE_L.y + GUIDE_R); val a2 = g.p(GUIDE_L.x, GUIDE_L.y + GUIDE_R)
                quadraticTo(a1.x, a1.y, a2.x, a2.y)
                val b = g.p(GUIDE_RT.x, GUIDE_RT.y + GUIDE_R); lineTo(b.x, b.y)
                val b1 = g.p(GUIDE_RT.x + GUIDE_R, GUIDE_RT.y + GUIDE_R); val b2 = g.p(GUIDE_RT.x + GUIDE_R, GUIDE_RT.y)
                quadraticTo(b1.x, b1.y, b2.x, b2.y)
                lineTo(tb.x, tb.y)
            },
            CAS_TAPE, style = Stroke(0.7f * s, join = StrokeJoin.Round),
        )
    }

    // the label
    if (cl.clear) {
        drawRoundRect(cl.labelFill, g.p(7f, 5f), sz(86f, 15f), CornerRadius(2.5f * s))
        drawCover(label, g.p(8.5f, 6.5f), sz(12f, 12f), look.accent)
        val line1 = text(if (artist.isNotBlank()) "$title — $artist" else title, 4.4f * s, cl.pen, FontFamily.Cursive, 57f * s, bold = true)
        drawText(line1, topLeft = g.p(23f, 6.4f))
        drawLine(Color(0xFFC9CCD6), g.p(23f, 13.6f), g.p(81f, 13.6f), 0.3f * s)
        val line2 = text(album.uppercase(), 2.5f * s, cl.pen2, FontFamily.SansSerif, 57f * s, spacing = 0.3f * s)
        drawText(line2, topLeft = g.p(23f, 14.4f))
        drawRoundRect(look.accent, g.p(83f, 6.5f), sz(8.5f, 6.5f), CornerRadius(1f * s))
        val a = text("A", 4.6f * s, Color.White, FontFamily.SansSerif, 8f * s, bold = true)
        drawText(a, topLeft = g.p(87.25f, 9.75f) - Offset(a.size.width / 2f, a.size.height / 2f))
    } else {
        drawRoundRect(cl.labelFill, g.p(6f, 5f), sz(88f, 40f), CornerRadius(2.5f * s))
        for (k in 0..3) drawLine(Color(0xFFB9D3F0), g.p(32f, 10f + k * 4.2f), g.p(91f, 10f + k * 4.2f), 0.22f * s)
        // the cover as a photo sticker, with a bit of tape
        rotate(-6f, g.p(17f, 14f)) {
            drawRect(Color.Black.copy(alpha = 0.12f), g.p(8.3f, 6.5f), sz(18f, 19.5f))
            drawRect(Color.White, g.p(8f, 6f), sz(18f, 19.5f))
            drawCover(label, g.p(9f, 7f), sz(16f, 15f), look.accent)
        }
        rotate(-8f, g.p(17f, 5.6f)) { drawRect(Color(0xD9FFE9A0), g.p(13f, 4.3f), sz(8f, 2.6f)) }
        val t1 = text("$title ♥", 4.6f * s, cl.pen, FontFamily.Cursive, 59f * s, bold = true)
        drawText(t1, topLeft = g.p(32f, 4.4f))
        if (artist.isNotBlank()) drawText(text(artist, 3.4f * s, cl.pen, FontFamily.Cursive, 59f * s), topLeft = g.p(32f, 10.6f))
        drawText(text(if (album.isNotBlank()) "side A · $album" else "side A", 2.8f * s, cl.pen2, FontFamily.Cursive, 59f * s), topLeft = g.p(32f, 15.4f))
    }

    // the window: the tape packs (behind a solid label) and the scale
    drawRoundRect(cl.window, g.p(30f, 24f), sz(40f, 14f), CornerRadius(2f * s))
    val w0 = g.p(30f, 24f)
    val w1 = g.p(70f, 38f)
    clipRect(w0.x, w0.y, w1.x, w1.y) {
        if (!cl.clear) {
            drawCircle(CAS_TAPE, rL * s, g.p(HUB_L.x, HUB_L.y))
            drawCircle(CAS_TAPE, rR * s, g.p(HUB_R.x, HUB_R.y))
        }
        for (k in 0..10) {
            val x = 33f + k * 3.4f
            drawLine(cl.scale, g.p(x, 24.4f), g.p(x, if (k % 5 == 0) 26.4f else 25.6f), 0.25f * s)
        }
        drawRect(Color.White.copy(alpha = 0.10f), w0, Size(w1.x - w0.x, 5f * s))
    }
    drawRoundRect(cl.windowEdge, g.p(30f, 24f), sz(40f, 14f), CornerRadius(2f * s), style = Stroke(0.45f * s))

    // the hubs, turning (six teeth inside each)
    listOf(HUB_L to angL, HUB_R to angR).forEach { (h, ang) ->
        val hc = g.p(h.x, h.y)
        drawCircle(cl.hub, 6.4f * s, hc)
        drawCircle(cl.hubEdge, 6.4f * s, hc, style = Stroke(0.35f * s))
        drawCircle(cl.hubHole, 4f * s, hc)
        rotate(ang, hc) {
            for (k in 0 until 6) rotate(k * 60f, hc) {
                drawRoundRect(cl.hub, Offset(hc.x + 2.3f * s, hc.y - 0.75f * s), sz(1.9f, 1.5f), CornerRadius(0.3f * s))
            }
        }
    }

    // the lower part with the head opening, holes and screws, and the tape across the bottom
    val trap = Path().apply {
        val a = g.p(16f, CAS_H); moveTo(a.x, a.y)
        val b = g.p(21f, 48f); lineTo(b.x, b.y)
        val c = g.p(79f, 48f); lineTo(c.x, c.y)
        val d = g.p(84f, CAS_H); lineTo(d.x, d.y)
        close()
    }
    drawPath(trap, cl.trap)
    drawPath(trap, cl.rim, style = Stroke(0.45f * s))
    listOf(Offset(27f, 56f), Offset(50f, 57.5f), Offset(73f, 56f)).forEach { drawCircle(cl.trapHole, 1.7f * s, g.p(it.x, it.y)) }
    listOf(Offset(4f, 4f), Offset(96f, 4f), Offset(4f, CAS_H - 4f), Offset(96f, CAS_H - 4f), Offset(50f, 51.5f)).forEach {
        val sc = g.p(it.x, it.y)
        drawCircle(cl.screw, 1.25f * s, sc)
        drawCircle(cl.rim, 1.25f * s, sc, style = Stroke(0.2f * s))
        drawLine(cl.rim, sc - Offset(0.8f * s, 0f), sc + Offset(0.8f * s, 0f), 0.3f * s)
    }
    if (cl.clear) {
        // the tape across the bottom (over the see-through lower part) and the two guide rollers
        drawLine(CAS_TAPE, g.p(GUIDE_L.x, GUIDE_L.y + GUIDE_R), g.p(GUIDE_RT.x, GUIDE_RT.y + GUIDE_R), 0.7f * s)
        listOf(GUIDE_L, GUIDE_RT).forEach {
            val gc = g.p(it.x, it.y)
            drawCircle(Color.Black.copy(alpha = 0.25f), (GUIDE_R + 0.5f) * s, gc + Offset(0f, 0.4f * s))
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFBFC4CA)), center = gc - Offset(0.6f * s, 0.6f * s), radius = GUIDE_R * s * 1.4f), GUIDE_R * s, gc)
            drawCircle(Color(0xFF7D838B), GUIDE_R * s, gc, style = Stroke(0.3f * s))
            drawCircle(Color(0xFF5A5F66), 0.7f * s, gc)
        }
    } else drawRect(CAS_TAPE, g.p(14f, CAS_H - 1.9f), sz(72f, 1.1f))
}

/** Clear Shell: a light warm-grey desk with the cover glowing softly at the top. */
private fun DrawScope.drawClearBackground(haze: ImageBitmap?) {
    val base = Color(0xFFE6E3DE)
    drawRect(base)
    if (haze != null) {
        val wd = size.width * 1.7f
        val ht = size.height * 0.7f
        drawImage(
            haze, IntOffset.Zero, IntSize(haze.width, haze.height),
            IntOffset((-(wd - size.width) / 2f).toInt(), (-size.height * 0.12f).toInt()), IntSize(wd.toInt(), ht.toInt()),
            alpha = 0.6f, filterQuality = FilterQuality.Low,
        )
        drawRect(Brush.verticalGradient(listOf(base.copy(alpha = 0f), base), startY = size.height * 0.2f, endY = size.height * 0.55f))
    }
}

/** Mixtape: the blurred cover fills the screen, a little darker towards the bottom for the controls. */
private fun DrawScope.drawMixBackground(haze: ImageBitmap?) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF5B3A8C), Color(0xFF2B1F3F))))
    if (haze != null) {
        val side = max(size.width, size.height) * 1.2f
        drawImage(
            haze, IntOffset.Zero, IntSize(haze.width, haze.height),
            IntOffset(((size.width - side) / 2f).toInt(), ((size.height - side) / 2f).toInt()), IntSize(side.toInt(), side.toInt()),
            alpha = 0.9f, filterQuality = FilterQuality.Low,
        )
    }
    drawRect(Color(0xFF1C1430).copy(alpha = 0.32f))
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF1C1430).copy(alpha = 0.55f)), startY = size.height * 0.45f, endY = size.height))
}

/** Clear Shell: a green-to-red LED level meter, left and right. */
@Composable
private fun LedMeter(c: PlayerController, modifier: Modifier) {
    val on = c.hasVisPermission && c.visMode != VisMode.OFF
    val (left, right) = stereoLevels(c, on)
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val px = 1.dp.toPx()
        // a white-to-silver panel, like brushed aluminium
        drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(0f, 2 * px), size, CornerRadius(12 * px))
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFBFBFC), Color(0xFFE1E3E6), Color(0xFFC2C6CB))), Offset.Zero, size, CornerRadius(12 * px))
        drawRoundRect(Color(0xFF9AA0A8), Offset.Zero, size, CornerRadius(12 * px), style = Stroke(1 * px))
        drawRoundRect(Color.White.copy(alpha = 0.8f), Offset(1.5f * px, 1.5f * px), Size(size.width - 3 * px, size.height * 0.45f), CornerRadius(11 * px), style = Stroke(0.8f * px))
        val n = 22
        val padX = 12 * px
        val labW = 14 * px
        val gap = 3 * px
        val rowH = min(13 * px, (size.height - 3 * 8 * px) / 2f)
        val segW = (size.width - 2 * padX - labW - gap * (n - 1)) / n
        val y0 = (size.height - 2 * rowH - 8 * px) / 2f
        listOf("L" to left.floatValue, "R" to right.floatValue).forEachIndexed { row, (ch, v) ->
            val y = y0 + row * (rowH + 8 * px)
            val t = measurer.measure(ch, TextStyle(color = Color(0xFF3A3C40), fontSize = 10.sp, fontWeight = FontWeight.Bold))
            drawText(t, topLeft = Offset(padX, y + (rowH - t.size.height) / 2f))
            val lit = if (on) (v / 1.05f * n).roundToInt() else 0
            for (i in 0 until n) {
                val col = if (i < 14) Color(0xFF35C759) else if (i < 18) Color(0xFFFFCC00) else Color(0xFFFF3B30)
                val x = padX + labW + i * (segW + gap)
                if (i < lit) {
                    drawRoundRect(col.copy(alpha = 0.3f), Offset(x - 1.5f * px, y - 1.5f * px), Size(segW + 3 * px, rowH + 3 * px), CornerRadius(3 * px))
                    drawRoundRect(col, Offset(x, y), Size(segW, rowH), CornerRadius(2 * px))
                } else {
                    drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(x, y), Size(segW, rowH), CornerRadius(2 * px))
                    drawRoundRect(Color.Black.copy(alpha = 0.12f), Offset(x, y), Size(segW, rowH), CornerRadius(2 * px), style = Stroke(0.6f * px))
                }
            }
        }
    }
}

/** Mixtape: soft pastel spectrum pills (or a scope line). */
@Composable
private fun PastelSpectrum(c: PlayerController, modifier: Modifier) {
    val cols = listOf(Color(0xFFFF9EC7), Color(0xFFFFD24A), Color(0xFF8EF0C4), Color(0xFF8EC5FF))
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val px = 1.dp.toPx()
        if (!c.hasVisPermission || c.visMode == VisMode.OFF) {
            var x = 4 * px
            var i = 0
            while (x < w) { drawCircle(cols[i % 4].copy(alpha = 0.6f), 2.5f * px, Offset(x, h - 4 * px)); x += 14 * px; i++ }
            return@Canvas
        }
        when (c.visMode) {
            VisMode.SPECTRUM -> {
                val bars = c.spectrum
                val n = bars.size
                if (n == 0) return@Canvas
                val slot = w / n
                val bw = min(slot * 0.62f, 16 * px)
                for (i in 0 until n) {
                    val bh = max(bw, bars[i] * h)
                    val x = i * slot + (slot - bw) / 2
                    drawRoundRect(cols[i % 4].copy(alpha = 0.92f), Offset(x, h - bh), Size(bw, bh), CornerRadius(bw / 2))
                }
            }
            VisMode.SCOPE -> {
                val wf = c.waveform
                if (wf.size > 1) {
                    val p = Path()
                    wf.forEachIndexed { i, v ->
                        val x = i * w / (wf.size - 1)
                        val y = h / 2 - v * h * 0.45f
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, Brush.horizontalGradient(cols), style = Stroke(3 * px, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            VisMode.OFF -> Unit
        }
    }
}

// ====================================================================== song, format, position

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.reelMarquee(): Modifier = this.basicMarquee(
    iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 2500,
    velocity = 40.dp, spacing = androidx.compose.foundation.MarqueeSpacing(48.dp),
)

@Composable
private fun ReelSongInfo(c: PlayerController, titleSize: Int) {
    val look = LocalReel.current
    val t = c.currentTrack
    Column(Modifier.fillMaxWidth()) {
        Text(
            t?.let { it.title.ifBlank { it.display } } ?: "RetroReel",
            color = look.text, fontSize = titleSize.sp, fontWeight = FontWeight.Bold, fontFamily = look.titleFont,
            maxLines = 1, softWrap = false, modifier = Modifier.reelMarquee(),
        )
        Text(
            t?.artist?.ifBlank { null } ?: if (t == null) "Tap MENU → Open files, or LIB for your library" else "",
            color = look.text.copy(alpha = 0.92f), fontSize = (titleSize * 0.66f).sp, fontWeight = FontWeight.Medium,
            maxLines = 1, softWrap = false, modifier = Modifier.reelMarquee(),
        )
        val album = t?.album.orEmpty()
        if (album.isNotBlank()) Text(
            album, color = look.dim, fontSize = (titleSize * 0.5f).sp, maxLines = 1, softWrap = false,
            modifier = Modifier.reelMarquee(),
        )
    }
}

/** [FLAC] 2304 kbps | 96 kHz | Stereo   and the fidelity badge (tap: the fidelity page). */
@Composable
private fun ReelFormat(c: PlayerController) {
    val look = LocalReel.current
    val inf = c.info
    val parts = buildList {
        inf?.kbps?.takeIf { it > 0 }?.let { add("$it kbps") }
        inf?.khz?.takeIf { it > 0 }?.let { add("$it kHz") }
        if (inf != null) add(if (inf.stereo) "Stereo" else "Mono")
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        inf?.format?.takeIf { it.isNotEmpty() }?.let { f ->
            val shape = RoundedCornerShape(5.dp)
            Text(
                f, color = if (look.silver) Color.White else look.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, letterSpacing = 1.sp,
                modifier = Modifier
                    .then(if (look.silver) Modifier.background(look.accent, shape)
                    else Modifier.background(look.accent.copy(alpha = 0.16f), shape).border(1.dp, look.accent, shape))
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            parts.joinToString(" · "), color = look.dim, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        FidelityBadge(c)
    }
}

/** Volume (the time is on the head's counter; seek with the reels or the tape). */
@Composable
private fun ReelVolume(c: PlayerController) {
    val look = LocalReel.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphIcon(Glyph.SPEAKER, look.dim, Modifier.size(14.dp))
        Spacer(Modifier.width(10.dp))
        HBar(c.volume, { c.setVolumeLevel(it) }, Modifier.weight(1f).height(26.dp), fill = look.accent, onFinished = { c.endVolumeDrag() })
        Spacer(Modifier.width(10.dp))
        GlyphIcon(Glyph.SPEAKER, look.dim, Modifier.size(18.dp))
    }
}

// ====================================================================== keys

private enum class Key { SHUFFLE, PREV, PLAY, PAUSE, NEXT, REPEAT }

/** Shuffle, previous, play / pause, next, repeat; [trailing] (portrait: the ☰ key) at the end of the row. */
@Composable
private fun ReelControls(c: PlayerController, landscape: Boolean, trailing: (@Composable () -> Unit)? = null) {
    val a = LocalActions.current
    val look = LocalReel.current
    val playing = c.playState == PlayState.PLAYING
    val play = { if (playing) c.pause() else onPlayPressed(c, a) }
    if (look.silver) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            PianoKey(Key.SHUFFLE, Modifier.weight(1f), on = c.shuffleOn) { c.toggleShuffle() }
            PianoKey(Key.PREV, Modifier.weight(1f)) { c.prev() }
            PianoKey(if (playing) Key.PAUSE else Key.PLAY, Modifier.weight(1.3f), lamp = playing, onClick = play)
            PianoKey(Key.NEXT, Modifier.weight(1f)) { c.next() }
            PianoKey(Key.REPEAT, Modifier.weight(1f), on = c.repeatOn) { c.toggleRepeat() }
            trailing?.invoke()
        }
    } else {
        val small = if (landscape) 44.dp else 46.dp
        val big = if (landscape) 58.dp else 62.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GlassKey(Key.SHUFFLE, small, on = c.shuffleOn) { c.toggleShuffle() }
                GlassKey(Key.PREV, small) { c.prev() }
                GlassKey(if (playing) Key.PAUSE else Key.PLAY, big, main = true, onClick = play)
                GlassKey(Key.NEXT, small) { c.next() }
                GlassKey(Key.REPEAT, small, on = c.repeatOn) { c.toggleRepeat() }
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
    }
}

/** Silver: a chunky piano-style transport key that dips when pressed; the play key has a green tally lamp. */
@Composable
private fun PianoKey(k: Key, modifier: Modifier, lamp: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    val look = LocalReel.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.height(48.dp).padding(top = if (pressed) 3.dp else 0.dp, bottom = if (pressed) 0.dp else 3.dp)
            .drawBehind {
                // key body and its darker front lip
                drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(0f, 3.dp.toPx()), size, CornerRadius(5.dp.toPx()))
                drawRoundRect(Color(0xFF8C9096), Offset.Zero, size, CornerRadius(5.dp.toPx()))
                drawRoundRect(
                    Brush.verticalGradient(if (pressed) listOf(Color(0xFFD9DBDE), Color(0xFFA9ACB1)) else listOf(Color(0xFFF4F5F6), Color(0xFFB8BBC0))),
                    Offset.Zero, Size(size.width, size.height - (if (pressed) 1.dp else 4.dp).toPx()), CornerRadius(5.dp.toPx()),
                )
            }
            .clip(shape)
            .clickable(src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KeyIcon(k, if (on) look.accent else Color(0xFF222222), Modifier.size(if (k == Key.PLAY || k == Key.PAUSE) 22.dp else 18.dp))
        if (lamp) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 6.dp).size(7.dp)
                .drawBehind {
                    drawCircle(Color(0xFF3DDC63).copy(alpha = 0.35f), size.minDimension)
                    drawCircle(Color(0xFF3DDC63))
                }
        )
    }
}

/** Night: a glass key; the main one is a round cyan-lit button. */
@Composable
private fun GlassKey(k: Key, size: Dp, main: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    val look = LocalReel.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val mix = look.kind == LookKind.MIX
    val shape = if (main || mix) CircleShape else RoundedCornerShape(16.dp)
    Box(
        Modifier.size(size)
            .drawBehind {
                if (main) drawCircle(
                    Brush.radialGradient(listOf(look.accent.copy(alpha = 0.45f), Color.Transparent), radius = this.size.minDimension * 0.85f),
                    this.size.minDimension * 0.85f,
                )
            }
            .clip(shape)
            .background(
                if (main && mix) look.accent.copy(alpha = if (pressed) 0.8f else 1f)
                else if (main) look.accent.copy(alpha = if (pressed) 0.30f else 0.16f)
                else Color.White.copy(alpha = if (pressed) 0.26f else if (mix) 0.16f else 0.07f),
                shape,
            )
            .border(1.dp, if (main || on) look.accent else Color.White.copy(alpha = if (mix) 0.3f else 0.18f), shape)
            .clickable(src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KeyIcon(
            k, if (main && mix) Color(0xFF3A2400) else if (main || on) look.accent else if (mix) Color.White else Color(0xFFDCE9F3),
            Modifier.size(size * if (main) 0.40f else 0.36f),
        )
    }
}

@Composable
private fun KeyIcon(k: Key, color: Color, modifier: Modifier) {
    if (k == Key.SHUFFLE || k == Key.REPEAT) {
        GlyphIcon(if (k == Key.SHUFFLE) Glyph.SHUFFLE else Glyph.REPEAT, color, modifier)
        return
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun tri(x0: Float, x1: Float) = Path().apply { moveTo(x0, 0f); lineTo(x1, h / 2); lineTo(x0, h); close() }
        when (k) {
            Key.PLAY -> drawPath(tri(w * 0.15f, w * 0.95f), color)
            Key.PAUSE -> {
                drawRect(color, Offset(w * 0.15f, 0f), Size(w * 0.24f, h))
                drawRect(color, Offset(w * 0.61f, 0f), Size(w * 0.24f, h))
            }
            Key.NEXT -> { drawPath(tri(0f, w * 0.75f), color); drawRect(color, Offset(w * 0.78f, 0f), Size(w * 0.16f, h)) }
            Key.PREV -> { drawPath(tri(w, w * 0.25f), color); drawRect(color, Offset(w * 0.06f, 0f), Size(w * 0.16f, h)) }
            Key.SHUFFLE, Key.REPEAT -> Unit
        }
    }
}

/** Landscape: the five small menu buttons in a row. */
@Composable
private fun MenuButtons(m: ReelMenu, vertical: Boolean, modifier: Modifier) {
    val items = listOf(
        Triple("MENU", m.menuOn, m.open), Triple("LIB", false, m.lib), Triple("LIST", m.listOn, m.list),
        Triple("EQ", m.eqOn, m.eq), Triple("LYR", m.lyricsOn, m.lyrics),
    )
    if (vertical) Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        items.forEach { (t, on, f) -> MenuKey(t, on, Modifier.size(36.dp), onClick = f) }
    } else Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (t, on, f) -> MenuKey(t, on, Modifier.weight(1f).height(32.dp), onClick = f) }
    }
}

/**
 * Portrait: one ☰ key at the end of the controls; a tap folds out (upwards) Library, Playlist, Equalizer, Lyrics,
 * Skins (a second page listing every skin) and the full Menu. A tap outside or Back folds it away.
 */
@Composable
private fun MenuFold(c: PlayerController, m: ReelMenu, modifier: Modifier) {
    val look = LocalReel.current
    var open by remember { mutableStateOf(false) }
    var skins by remember { mutableStateOf(false) }
    val items = listOf(
        Triple("LIBRARY", false, m.lib), Triple("PLAYLIST", m.listOn, m.list), Triple("EQUALIZER", m.eqOn, m.eq),
        Triple("LYRICS", m.lyricsOn, m.lyrics), Triple("SKINS \u203A", false) { skins = true }, Triple("MENU", m.menuOn, m.open),
    )
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val keyH = if (look.silver) 48.dp else 46.dp
    Box(modifier) {
        MenuKey("", open || m.listOn || m.eqOn || m.lyricsOn || m.menuOn, Modifier.size(44.dp, keyH), lines = true) {
            skins = false
            open = !open
        }
        if (open) androidx.compose.ui.window.Popup(
            alignment = Alignment.BottomEnd,
            offset = IntOffset(0, -(with(LocalDensity.current) { keyH.roundToPx() } + gap)),
            onDismissRequest = { open = false },
            properties = androidx.compose.ui.window.PopupProperties(focusable = true),
        ) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .background((if (look.silver) Color(0xFF1C1D20) else Color(0xFF070B14)).copy(alpha = 0.96f), shape)
                    .border(1.dp, if (look.silver) Color(0xFF8C9096) else look.accent.copy(alpha = 0.45f), shape)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (!skins) items.forEach { (t, on, f) ->
                    MenuKey(t, on, Modifier.width(168.dp).height(40.dp), fontSize = 12) {
                        if (!t.startsWith("SKINS")) open = false
                        f()
                    }
                } else {
                    MenuKey("\u2039  BACK", false, Modifier.width(168.dp).height(36.dp), fontSize = 11) { skins = false }
                    SkinId.entries.forEach { id ->
                        MenuKey(id.label.uppercase(), c.skin == id, Modifier.width(168.dp).height(40.dp), fontSize = 12) {
                            open = false
                            if (c.skin != id) c.setSkinId(id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuKey(text: String, on: Boolean, modifier: Modifier, fontSize: Int = 9, lines: Boolean = false, onClick: () -> Unit) {
    val look = LocalReel.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    if (look.silver) {
        val shape = RoundedCornerShape(5.dp)
        Box(
            modifier
                .drawBehind {
                    drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(0f, 2.dp.toPx()), size, CornerRadius(5.dp.toPx()))
                    drawRoundRect(Color(0xFF8C9096), Offset.Zero, size, CornerRadius(5.dp.toPx()))
                    drawRoundRect(
                        Brush.verticalGradient(if (pressed) listOf(Color(0xFFD9DBDE), Color(0xFFA9ACB1)) else listOf(Color(0xFFF4F5F6), Color(0xFFB8BBC0))),
                        Offset.Zero, Size(size.width, size.height - 3.dp.toPx()), CornerRadius(5.dp.toPx()),
                    )
                }
                .clip(shape)
                .clickable(src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val col = if (on) look.accent else Color(0xFF222222)
            if (lines) MenuLines(col, Modifier.offset(y = (-1).dp))
            else Text(text, color = col, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp,
                modifier = Modifier.offset(y = (-1).dp))
        }
    } else {
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier
                .clip(shape)
                .background(if (on) look.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = if (pressed) 0.16f else 0.06f), shape)
                .border(1.dp, look.accent.copy(alpha = if (on) 1f else 0.45f), shape)
                .clickable(src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val col = if (on) look.accent else look.keyText
            if (lines) MenuLines(col, Modifier)
            else Text(text, color = col, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
        }
    }
}

/** ☰ drawn as three lines. */
@Composable
private fun MenuLines(color: Color, modifier: Modifier) {
    Canvas(modifier.size(18.dp, 14.dp)) {
        val w = 2.2.dp.toPx()
        for (k in 0..2) {
            val y = w / 2 + (size.height - w) * k / 2f
            drawLine(color, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
        }
    }
}

// ====================================================================== visualizer

@Composable
private fun ReelVis(c: PlayerController, modifier: Modifier) {
    val look = LocalReel.current
    val a = LocalActions.current
    val tapMod = modifier.tap { if (!c.hasVisPermission) a.requestVis() else c.cycleVisMode() }
    when (look.kind) {
        LookKind.SILVER -> VuMeters(c, tapMod)
        LookKind.NIGHT -> NeonSpectrum(c, tapMod)
        LookKind.CLEAR -> LedMeter(c, tapMod)
        LookKind.MIX -> PastelSpectrum(c, tapMod)
    }
}

/** Studio Silver: two lit VU meters; the needles follow the music with meter-like rise and fall. */
/** Left and right meter levels (0 .. 1.05, 0.55 = this song's usual level), auto-ranging; used by the VU and LED meters. */
@Composable
private fun stereoLevels(c: PlayerController, on: Boolean): Pair<androidx.compose.runtime.FloatState, androidx.compose.runtime.FloatState> {
    val left = remember { mutableFloatStateOf(0f) }
    val right = remember { mutableFloatStateOf(0f) }
    val playing = c.playState == PlayState.PLAYING
    LaunchedEffect(on, playing) {
        var last = 0L
        // Auto-ranging, like calibrating a meter: each needle shows the level against the last few seconds'
        // average (middle of the scale) and spread, so it swings with the music and only peaks reach the red
        val stL = floatArrayOf(-1f, 0f)
        val stR = floatArrayOf(-1f, 0f)
        fun fit(lev: Float, st: FloatArray, dt: Float): Float {
            if (st[0] < 0f) { st[0] = lev; st[1] = 0.05f }
            val a = min(1f, dt / 2.5f)
            st[0] += (lev - st[0]) * a
            st[1] += (abs(lev - st[0]) - st[1]) * a
            return 0.55f + (lev - st[0]) / (2.4f * st[1] + 0.02f) * 0.42f
        }
        while (true) {
            withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(0.1f)
                last = t
                var tl = 0f
                var tr = 0f
                if (on && playing) {
                    val bars = c.spectrum
                    if (c.visMode == VisMode.SPECTRUM && bars.isNotEmpty()) {
                        val half = bars.size / 2
                        fun lev(from: Int, to: Int): Float {
                            var sum = 0f
                            for (i in from until to) sum += bars[i]
                            return sum / max(1, to - from)
                        }
                        // left = the low half of the spectrum, right = the upper three quarters
                        tl = fit(lev(0, half), stL, dt)
                        tr = fit(lev(half / 2, bars.size), stR, dt)
                    } else {
                        val wf = c.waveform
                        if (wf.isNotEmpty()) {
                            var sl = 0f; var sr = 0f
                            wf.forEachIndexed { i, v -> if (i % 2 == 0) sl += v * v else sr += v * v }
                            tl = fit(sqrt(sl / max(1, wf.size / 2)), stL, dt)
                            tr = fit(sqrt(sr / max(1, wf.size / 2)), stR, dt)
                        }
                    }
                }
                fun move(cur: Float, target: Float): Float {
                    val k = if (target > cur) 10f else 5f
                    return cur + (target.coerceIn(0f, 1.05f) - cur) * min(1f, dt * k)
                }
                left.floatValue = move(left.floatValue, tl)
                right.floatValue = move(right.floatValue, tr)
            }
            if (!(on && playing) && left.floatValue < 0.002f && right.floatValue < 0.002f) break
        }
    }
    return left to right
}

@Composable
private fun VuMeters(c: PlayerController, modifier: Modifier) {
    val on = c.hasVisPermission && c.visMode != VisMode.OFF
    val (left, right) = stereoLevels(c, on)
    val measurer = rememberTextMeasurer()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("L" to left, "R" to right).forEach { (ch, v) ->
            Canvas(Modifier.weight(1f).fillMaxHeight()) { drawVu(measurer, ch, v.floatValue, on) }
        }
    }
}

private fun DrawScope.drawVu(measurer: TextMeasurer, ch: String, v: Float, on: Boolean) {
    val w = size.width
    val h = size.height
    val px = 1.dp.toPx()
    drawRoundRect(Color(0xFF1A1A1A), Offset.Zero, size, CornerRadius(7 * px))
    drawRoundRect(Color(0xFFB9BCC0), Offset.Zero, size, CornerRadius(7 * px), style = Stroke(2 * px))
    val face = Offset(5 * px, 5 * px)
    val fs = Size(w - 10 * px, h - 10 * px)
    val lit = if (on) 1f else 0.55f
    drawRoundRect(
        Brush.radialGradient(listOf(Color(0xFFFFF1C4).copy(alpha = lit), Color(0xFFD9BF7A).copy(alpha = lit)), center = Offset(w / 2, h), radius = w * 0.8f),
        face, fs, CornerRadius(4 * px),
    )
    val pivot = Offset(w / 2, h + h * 0.30f)
    val rr = h * 0.95f
    val span = 1.24f
    fun pt(rad: Float, ang: Float) = pivot + Offset(cos(ang), sin(ang)) * rad
    for (i in 0..10) {
        val ang = (-Math.PI / 2).toFloat() - span / 2 + i * span / 10
        drawLine(
            if (i > 7) Color(0xFFC0302A) else Color(0xFF2A2418),
            pt(rr * 0.86f, ang), pt(if (i % 2 == 1) rr * 0.94f else rr * 0.98f, ang),
            if (i % 2 == 1) px else 1.6f * px,
        )
    }
    // red zone arc
    val red = Path().apply {
        val n = 12
        for (j in 0..n) {
            val ang = (-Math.PI / 2).toFloat() - span / 2 + span * (0.75f + 0.25f * j / n)
            val q = pt(rr * 0.99f, ang)
            if (j == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
        }
    }
    drawPath(red, Color(0xFFC0302A), style = Stroke(3 * px))
    val vu = measurer.measure("VU", TextStyle(color = Color(0xFF2A2418), fontSize = 13.sp, fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif))
    drawText(vu, topLeft = Offset(w / 2 - vu.size.width / 2, h - 10 * px - vu.size.height))
    val chT = measurer.measure(ch, TextStyle(color = Color(0xFF2A2418), fontSize = 11.sp, fontWeight = FontWeight.Medium))
    drawText(chT, topLeft = Offset(14 * px, h - 10 * px - chT.size.height))
    // needle, clipped to the face
    clipRect(face.x, face.y, face.x + fs.width, face.y + fs.height) {
        val ang = (-Math.PI / 2).toFloat() - span / 2 + span * v.coerceIn(0f, 1.05f) / 1.05f
        drawLine(Color(0xFF151515), pivot, pt(rr * 1.02f, ang), 1.6f * px, StrokeCap.Round)
    }
    // peak lamp
    val lampOn = on && v > 0.9f
    val lc = Offset(w - 16 * px, h - 16 * px)
    if (lampOn) drawCircle(Color(0xFFFF4A3A).copy(alpha = 0.35f), 7 * px, lc)
    drawCircle(if (lampOn) Color(0xFFFF4A3A) else Color(0xFF6A2A24), 3.2f * px, lc)
}

/** Night Studio: a mirrored neon spectrum (or the waveform as a neon line). */
@Composable
private fun NeonSpectrum(c: PlayerController, modifier: Modifier) {
    val look = LocalReel.current
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val px = 1.dp.toPx()
        val base = h * 0.62f
        val glow = look.accent
        if (!c.hasVisPermission || c.visMode == VisMode.OFF) {
            var x = 0f
            while (x < w) { drawCircle(glow.copy(alpha = 0.35f), px, Offset(x, base)); x += 6 * px }
            return@Canvas
        }
        drawLine(glow.copy(alpha = 0.35f), Offset(0f, base), Offset(w, base), 0.6f * px)
        when (c.visMode) {
            VisMode.SPECTRUM -> {
                val bars = c.spectrum
                val n = bars.size
                if (n == 0) return@Canvas
                val slot = w / n
                val bw = slot * 0.58f
                val up = Brush.verticalGradient(listOf(Color(0xFF3FE0FF), Color(0xFF1D6BFF)), startY = 0f, endY = base)
                for (i in 0 until n) {
                    val bh = max(2 * px, bars[i] * (base - 2 * px))
                    val x = i * slot + (slot - bw) / 2
                    // glow, bar, reflection
                    drawRoundRect(glow.copy(alpha = 0.18f), Offset(x - 3 * px, base - bh - 3 * px), Size(bw + 6 * px, bh + 6 * px), CornerRadius(bw))
                    drawRoundRect(up, Offset(x, base - bh), Size(bw, bh), CornerRadius(bw / 2))
                    val rh = min(h - base - px, bh * 0.6f)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent), startY = base, endY = base + rh),
                        Offset(x, base + px), Size(bw, rh), CornerRadius(bw / 2),
                    )
                }
            }
            VisMode.SCOPE -> {
                val wf = c.waveform
                if (wf.size > 1) {
                    val p = Path()
                    wf.forEachIndexed { i, v ->
                        val x = i * w / (wf.size - 1)
                        val y = base - v * base * 0.9f
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, glow.copy(alpha = 0.25f), style = Stroke(6 * px, join = StrokeJoin.Round))
                    drawPath(p, glow, style = Stroke(1.6f * px, join = StrokeJoin.Round))
                }
            }
            VisMode.OFF -> Unit
        }
    }
}

// ====================================================================== home-screen widget picture

private var wLabelSrc: Bitmap? = null
private var wLabelImg: ImageBitmap? = null
private var wPhotoRev = -1
private var wPhoto: ImageBitmap? = null

/** Width / height of the widget picture for [id]: the landscape reel deck, or the cassette (with room for its tilt). */
internal fun tapeWidgetAspect(id: SkinId): Float = if (lookFor(id).cassette) 1.62f else 1.05f / GEO_LANDSCAPE.aspect

/**
 * The home-screen widget's picture for the tape skins, drawn with the app's own code: RetroReel's reels, tape and
 * head (with the counter), or RetroCassette's cassette. [label] is the cover (or printed label), [hPx] its height.
 */
internal fun tapeWidgetPicture(ctx: android.content.Context, c: PlayerController, label: Bitmap?, hPx: Int): Bitmap {
    val look = lookFor(c.skin)
    val h = hPx.coerceAtLeast(16)
    val w = (h * tapeWidgetAspect(c.skin)).roundToInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    if (label !== wLabelSrc) { wLabelSrc = label; wLabelImg = label?.asImageBitmap() }
    val lab = wLabelImg
    val t = c.currentTrack
    val radio = t?.isStream == true
    val frac = when {
        radio -> 0.5f
        c.durationMs > 0 -> (c.positionMs.toFloat() / c.durationMs).coerceIn(0f, 1f)
        else -> 0f
    }
    val sec = c.positionMs / 1000f
    val angT = -(sec * 54f / packR(frac)) % 360f
    val angB = (37f - sec * 54f / packR(1f - frac)) % 360f
    val measurer = TextMeasurer(androidx.compose.ui.text.font.createFontFamilyResolver(ctx), androidx.compose.ui.unit.Density(1f), LayoutDirection.Ltr)
    val counter = formatTime(c.positionMs) to (if (radio) "LIVE" else if (c.durationMs > 0) formatTime(c.durationMs) else "--:--")
    val img = bmp.asImageBitmap()
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
        androidx.compose.ui.unit.Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(w.toFloat(), h.toFloat()),
    ) {
        if (look.cassette) {
            val cl = if (look.kind == LookKind.MIX) CAS_MIX else CAS_CLEAR
            val sc = min(w * 0.94f / CAS_W, h * 0.9f / CAS_H)
            val g = CasGeo(Offset((w - CAS_W * sc) / 2f, (h - CAS_H * sc) / 2f), sc)
            rotate(cl.tilt, g.center) {
                drawCassette(cl, look, g, lab, t?.let { it.title.ifBlank { it.display } } ?: "RetroCassette", t?.artist.orEmpty(), t?.album.orEmpty(),
                    frac, angB, angT, measurer)
            }
        } else {
            val geo = GEO_LANDSCAPE
            val d = h / geo.aspect
            val rPx = (geo.r * d).roundToInt().coerceAtLeast(8)
            val photo = if (c.reelStyle == RecordStyle.PHOTO) {
                if (wPhotoRev != c.reelPhotoRev) {
                    wPhoto = runCatching { RecordPhoto.load(ctx, RecordPhoto.REEL)?.asImageBitmap() }.getOrNull()
                    wPhotoRev = c.reelPhotoRev
                }
                wPhoto
            } else null
            val face = ReelFace(c.reelStyle, c.reelColor, photo)
            val reel = runCatching { reelBitmap(look.silver, rPx, lab, face) }.getOrNull()
            drawDeck(look, geo, Offset(w - d, 0f), d, frac, angT, angB, reel, measurer, counter, false)
        }
    }
    return bmp
}
