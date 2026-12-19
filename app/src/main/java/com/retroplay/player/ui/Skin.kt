package com.retroplay.player.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.retroplay.player.player.SkinId

/**
 * Every colour and shape choice a skin makes. Both skins are original designs
 * that borrow the *era* (late-90s pixel LCD, early-2000s glossy chrome) rather
 * than copying any real skin's artwork.
 */
@Immutable
data class Skin(
    val id: SkinId,
    val desktop: Color,
    val faceTop: Color, val faceBottom: Color,
    val edgeLight: Color, val edgeDark: Color,
    val titleTop: Color, val titleBottom: Color, val titleText: Color, val titleStripe: Color,
    val lcdTop: Color, val lcdBottom: Color, val lcdText: Color, val lcdDim: Color, val lcdLabel: Color,
    val btnTop: Color, val btnBottom: Color, val btnText: Color,
    val btnPressedTop: Color, val btnPressedBottom: Color,
    val ledOn: Color, val ledOff: Color,
    /** Glyph colour of the transport button that matches the current state (green). */
    val activeGlyph: Color,
    val volumeFill: Color, val balanceFill: Color, val seekFill: Color,
    val groove: Color,
    val thumbTop: Color, val thumbBottom: Color,
    val eqCurve: Color, val eqCurveBg: Color,
    val visBars: List<Color>, val visPeak: Color,
    val listBg: Color, val listText: Color, val listCurrent: Color, val listSelBg: Color,
    val menuBg: Color, val menuText: Color,
    val labelText: Color,
    val corner: Dp,
    val lcdFont: FontFamily, val uiFont: FontFamily, val listFont: FontFamily,
    /** Full-screen skins: tint of the see-through layer under the panels, library, lyrics and search. */
    val overlay: Color = Color(0xFF0A1226),
) {
    /** Square, bevelled window family (Classic Pixel and Graphite share its layout and drawing code). */
    val isClassic: Boolean get() = id == SkinId.CLASSIC || id == SkinId.GRAPHITE
    /**
     * Full-screen family (RetroVinyl and the two RetroReel looks): one screen instead of the stacked windows, panels
     * and the library as see-through pages over the blurred player, the RetroVinyl home-screen widget.
     */
    val isVinyl: Boolean get() = id == SkinId.VINYL || isReel
    /** RetroVinyl itself: the turntable screen (VinylScreen) and its record styles. */
    val isTurntable: Boolean get() = id == SkinId.VINYL
    /** RetroReel: the reel-to-reel tape deck screen (ReelScreen), Studio Silver or Night Studio. */
    /** The tape family (RetroReel and RetroCassette): they share ReelScreen. */
    val isReel: Boolean get() = id == SkinId.REEL_SILVER || id == SkinId.REEL_NIGHT || isCassette
    val isCassette: Boolean get() = id == SkinId.CASSETTE_CLEAR || id == SkinId.CASSETTE_MIX
    /** Classic Pixel only: the green-orange-red volume bar. Other skins use [volumeFill]. */
    val rainbowVolume: Boolean get() = id == SkinId.CLASSIC
    /** Graphite: seek and balance bars use the volume bar's single colour instead of the green-yellow-orange seek and green/red balance. */
    val monoBars: Boolean get() = id == SkinId.GRAPHITE || isVinyl
    val faceBrush: Brush get() = Brush.verticalGradient(listOf(faceTop, faceBottom))
    val lcdBrush: Brush get() = Brush.verticalGradient(listOf(lcdTop, lcdBottom))
}

val ClassicSkin = Skin(
    id = SkinId.CLASSIC,
    desktop = Color(0xFF0E0E16),
    faceTop = Color(0xFF3A3A58), faceBottom = Color(0xFF24243A),
    edgeLight = Color(0xFF6E6E96), edgeDark = Color(0xFF0A0A12),
    titleTop = Color(0xFF34344F), titleBottom = Color(0xFF26263D),
    titleText = Color(0xFFE4DDBA), titleStripe = Color(0xFFC8B36A),
    lcdTop = Color(0xFF000000), lcdBottom = Color(0xFF000000),
    lcdText = Color(0xFF00E800), lcdDim = Color(0xFF0F4A16), lcdLabel = Color(0xFFC8C8DC),
    btnTop = Color(0xFFD2D3E2), btnBottom = Color(0xFF8E90A8), btnText = Color(0xFF1C1C30),
    btnPressedTop = Color(0xFF7E8098), btnPressedBottom = Color(0xFFAEB0C4),
    ledOn = Color(0xFF22FF22), ledOff = Color(0xFF1D3D1D), activeGlyph = Color(0xFF0FA824),
    volumeFill = Color(0xFFE8A33A), balanceFill = Color(0xFF33C24A), seekFill = Color(0xFF4A4A70),
    groove = Color(0xFF121220),
    thumbTop = Color(0xFFE6E6F0), thumbBottom = Color(0xFF9A9CB2),
    eqCurve = Color(0xFFF0D848), eqCurveBg = Color(0xFF15151F),
    visBars = listOf(Color(0xFFE8402A), Color(0xFFE8C82A), Color(0xFF2AC83A)),
    visPeak = Color(0xFFB8B8C8),
    listBg = Color(0xFF000000), listText = Color(0xFF00E000),
    listCurrent = Color(0xFFFFFFFF), listSelBg = Color(0xFF0A1A9A),
    menuBg = Color(0xFF2A2A40), menuText = Color(0xFFE4DDBA),
    labelText = Color(0xFFC8C8DC),
    corner = 0.dp,
    lcdFont = FontFamily.Monospace, uiFont = FontFamily.Monospace, listFont = FontFamily.SansSerif,
)

val ModernSkin = Skin(
    id = SkinId.MODERN,
    desktop = Color(0xFF2B3F73),
    faceTop = Color(0xFFF4F5F9), faceBottom = Color(0xFFBFC4D2),
    edgeLight = Color(0xFFFFFFFF), edgeDark = Color(0xFF6D7385),
    titleTop = Color(0xFF6C8FDB), titleBottom = Color(0xFF2C4D9E),
    titleText = Color(0xFFE6EEFF), titleStripe = Color(0xFF9DB6EE),
    lcdTop = Color(0xFF2A4CA6), lcdBottom = Color(0xFF0F2163),
    lcdText = Color(0xFFD2E2FF), lcdDim = Color(0xFF4A66B4), lcdLabel = Color(0xFF9DB6EE),
    btnTop = Color(0xFFFFFFFF), btnBottom = Color(0xFFC3C9D8), btnText = Color(0xFF1B2B60),
    btnPressedTop = Color(0xFFA9B4CF), btnPressedBottom = Color(0xFFE6EAF3),
    ledOn = Color(0xFF2FC44A), ledOff = Color(0xFFA8B0C4), activeGlyph = Color(0xFF16A834),
    volumeFill = Color(0xFF3A6EE8), balanceFill = Color(0xFF3A6EE8), seekFill = Color(0xFF3A6EE8),
    groove = Color(0xFF8E96AC),
    thumbTop = Color(0xFFFFFFFF), thumbBottom = Color(0xFFBCC3D6),
    eqCurve = Color(0xFFD2E2FF), eqCurveBg = Color(0xFF14286E),
    visBars = listOf(Color(0xFFFFFFFF), Color(0xFFB8CCF8), Color(0xFF6E90E0)),
    visPeak = Color(0xFFD2E2FF),
    listBg = Color(0xFF233A8E), listText = Color(0xFFDCE6FF),
    listCurrent = Color(0xFFFFFFFF), listSelBg = Color(0xFF4E6FD6),
    menuBg = Color(0xFFF2F3F7), menuText = Color(0xFF1B2B60),
    labelText = Color(0xFF2A3456),
    corner = 12.dp,
    lcdFont = FontFamily.Monospace, uiFont = FontFamily.SansSerif, listFont = FontFamily.SansSerif,
)

/**
 * Graphite: a mid-2000s "modular" dark player look: gunmetal-grey bevelled windows, a near-black LCD with cool
 * white text, silver buttons and sliders, and a single orange accent. Original colours drawn in code, no copied artwork.
 */
val GraphiteSkin = Skin(
    id = SkinId.GRAPHITE,
    desktop = Color(0xFF1B1B1D),
    faceTop = Color(0xFF3E3F42), faceBottom = Color(0xFF2A2B2E),
    edgeLight = Color(0xFF6C6E72), edgeDark = Color(0xFF0E0E10),
    titleTop = Color(0xFF5C5E62), titleBottom = Color(0xFF393A3E),
    titleText = Color(0xFFF2F2F2), titleStripe = Color(0xFF6E7074),
    lcdTop = Color(0xFF0E0F11), lcdBottom = Color(0xFF060607),
    lcdText = Color(0xFFDCE6F0), lcdDim = Color(0xFF2C3540), lcdLabel = Color(0xFFA9B3BE),
    btnTop = Color(0xFFA4A6AA), btnBottom = Color(0xFF5E6064), btnText = Color(0xFF15161A),
    btnPressedTop = Color(0xFF4C4E52), btnPressedBottom = Color(0xFF7C7E82),
    ledOn = Color(0xFFFF9A1F), ledOff = Color(0xFF3A3026), activeGlyph = Color(0xFFFF8A00),
    volumeFill = Color(0xFFB9BCC1), balanceFill = Color(0xFFB9BCC1), seekFill = Color(0xFF8C9096),
    groove = Color(0xFF131416),
    thumbTop = Color(0xFFEDEEF0), thumbBottom = Color(0xFF9EA1A6),
    eqCurve = Color(0xFFFF9A1F), eqCurveBg = Color(0xFF0D0E10),
    visBars = listOf(Color(0xFFF4F7FA), Color(0xFFAEBBCA), Color(0xFF5B6A7C)),
    visPeak = Color(0xFFB9BCC1),
    listBg = Color(0xFF0D0E10), listText = Color(0xFFD2D5DA),
    listCurrent = Color(0xFFFFFFFF), listSelBg = Color(0xFF3B4A5C),
    menuBg = Color(0xFF2E2F33), menuText = Color(0xFFE9E9EA),
    labelText = Color(0xFFB9BCC1),
    corner = 0.dp,
    lcdFont = FontFamily.Monospace, uiFont = FontFamily.SansSerif, listFont = FontFamily.SansSerif,
)

/**
 * RetroVinyl: a turntable on a deep navy background with the album cover faintly behind it. Windows and buttons are
 * see-through glass (white at low alpha), sliders and spectrum light blue, one warm gold accent for what is switched on.
 * The main screen is VinylScreen; the EQ, playlist, library and menus use these colours through the shared windows.
 */
val VinylSkin = Skin(
    id = SkinId.VINYL,
    desktop = Color(0xFF16233F),
    faceTop = Color(0xEB24385F), faceBottom = Color(0xEB121F3A),
    edgeLight = Color(0x66FFFFFF), edgeDark = Color(0x59FFFFFF),
    titleTop = Color(0x33FFFFFF), titleBottom = Color(0x12FFFFFF),
    titleText = Color(0xFFF0F4FC), titleStripe = Color(0x66A8C8FF),
    lcdTop = Color(0x99101A30), lcdBottom = Color(0x990A1224),
    lcdText = Color(0xFFE8F0FF), lcdDim = Color(0xFF4A5E86), lcdLabel = Color(0xFFA0B2D2),
    btnTop = Color(0x38FFFFFF), btnBottom = Color(0x1AFFFFFF), btnText = Color(0xFFF0F4FC),
    btnPressedTop = Color(0x66FFFFFF), btnPressedBottom = Color(0x40FFFFFF),
    ledOn = Color(0xFFFFB040), ledOff = Color(0x40FFFFFF), activeGlyph = Color(0xFFFFB040),
    volumeFill = Color(0xFFCDE4FF), balanceFill = Color(0xFFCDE4FF), seekFill = Color(0xFFCDE4FF),
    groove = Color(0x40FFFFFF),
    thumbTop = Color(0xFFF6F8FC), thumbBottom = Color(0xFFC8D4E8),
    eqCurve = Color(0xFFFFB040), eqCurveBg = Color(0x99101A30),
    visBars = listOf(Color(0xFFF0F6FF), Color(0xFFA8D4FF), Color(0xFF5A9CE8)),
    visPeak = Color(0xFFEAF0FA),
    listBg = Color(0x99101A30), listText = Color(0xFFD8E2F4),
    listCurrent = Color(0xFFFFFFFF), listSelBg = Color(0x664A78C8),
    menuBg = Color(0xFF1E2E52), menuText = Color(0xFFF0F4FC),
    labelText = Color(0xFFB4C4E0),
    corner = 16.dp,
    lcdFont = FontFamily.SansSerif, uiFont = FontFamily.SansSerif, listFont = FontFamily.SansSerif,
)

/**
 * RetroReel Studio Silver: brushed aluminium deck with a dark charcoal lower panel and one red accent. The shared
 * windows (EQ, playlist, library, menus) are see-through charcoal glass over the blurred deck.
 */
val ReelSilverSkin = VinylSkin.copy(
    id = SkinId.REEL_SILVER,
    desktop = Color(0xFF1C1D20),
    faceTop = Color(0xEB2A2C30), faceBottom = Color(0xEB16171A),
    titleText = Color(0xFFF4F4F4), titleStripe = Color(0x66FF8A80),
    lcdTop = Color(0x99101114), lcdBottom = Color(0x990A0B0D),
    lcdText = Color(0xFFF2F2F2), lcdDim = Color(0xFF5A5E66), lcdLabel = Color(0xFFA9ADB3),
    btnText = Color(0xFFF4F4F4),
    ledOn = Color(0xFFFF4A3A), activeGlyph = Color(0xFFFF4A3A),
    volumeFill = Color(0xFFFF5A4A), balanceFill = Color(0xFFFF5A4A), seekFill = Color(0xFFFF5A4A),
    thumbTop = Color(0xFFF6F7F8), thumbBottom = Color(0xFFB8BBC0),
    eqCurve = Color(0xFFFF4A3A), eqCurveBg = Color(0x99101114),
    visBars = listOf(Color(0xFFF4F4F4), Color(0xFFC8CCD2), Color(0xFF8C9096)), visPeak = Color(0xFFF4F4F4),
    listBg = Color(0x99101114), listText = Color(0xFFE2E4E8), listSelBg = Color(0x66FF4A3A),
    menuBg = Color(0xFF2A2C30), menuText = Color(0xFFF4F4F4),
    labelText = Color(0xFFB9BCC1),
    overlay = Color(0xFF0E0F11),
)

/** RetroReel Night Studio: dark studio glass, see-through reels and cyan neon. */
val ReelNightSkin = VinylSkin.copy(
    id = SkinId.REEL_NIGHT,
    desktop = Color(0xFF0A0F1A),
    faceTop = Color(0xEB13203A), faceBottom = Color(0xEB070B14),
    titleText = Color(0xFFEEF8FF), titleStripe = Color(0x663FE0FF),
    lcdTop = Color(0x99070B14), lcdBottom = Color(0x9904070D),
    lcdText = Color(0xFFEEF8FF), lcdDim = Color(0xFF3A5068), lcdLabel = Color(0xFF8AA4B8),
    btnText = Color(0xFFEEF8FF),
    ledOn = Color(0xFF3FE0FF), activeGlyph = Color(0xFF3FE0FF),
    volumeFill = Color(0xFF3FE0FF), balanceFill = Color(0xFF3FE0FF), seekFill = Color(0xFF3FE0FF),
    eqCurve = Color(0xFF3FE0FF), eqCurveBg = Color(0x99070B14),
    visBars = listOf(Color(0xFFEAFBFF), Color(0xFF7FE8FF), Color(0xFF1D6BFF)), visPeak = Color(0xFFEAFBFF),
    listBg = Color(0x99070B14), listText = Color(0xFFD8ECF8), listSelBg = Color(0x553FE0FF),
    menuBg = Color(0xFF13203A), menuText = Color(0xFFEEF8FF),
    labelText = Color(0xFF8AA4B8),
    overlay = Color(0xFF04070D),
)

/** RetroCassette Clear Shell: a see-through cassette on a light desk; the windows are charcoal glass with a red accent. */
val CassetteClearSkin = ReelSilverSkin.copy(
    id = SkinId.CASSETTE_CLEAR,
    ledOn = Color(0xFFE8402D), activeGlyph = Color(0xFFE8402D),
    volumeFill = Color(0xFFE8402D), balanceFill = Color(0xFFE8402D), seekFill = Color(0xFFE8402D),
    eqCurve = Color(0xFFE8402D), listSelBg = Color(0x66E8402D), titleStripe = Color(0x66FF8A80),
    groove = Color(0x2E000000),
)

/** RetroCassette Mixtape: a yellow cassette with a handwritten label over the blurred cover; purple glass, yellow accent. */
val CassetteMixSkin = ReelNightSkin.copy(
    id = SkinId.CASSETTE_MIX,
    desktop = Color(0xFF1C1430),
    faceTop = Color(0xEB2E2148), faceBottom = Color(0xEB1A1230),
    titleText = Color(0xFFFFFFFF), titleStripe = Color(0x66FFD24A),
    lcdTop = Color(0x99140E24), lcdBottom = Color(0x990C0818),
    lcdText = Color(0xFFFFFFFF), lcdDim = Color(0xFF6A5A88), lcdLabel = Color(0xFFCBBEE6),
    btnText = Color(0xFFFFFFFF),
    ledOn = Color(0xFFFFD24A), activeGlyph = Color(0xFFFFD24A),
    volumeFill = Color(0xFFFFD24A), balanceFill = Color(0xFFFFD24A), seekFill = Color(0xFFFFD24A),
    eqCurve = Color(0xFFFFD24A), eqCurveBg = Color(0x99140E24),
    visBars = listOf(Color(0xFFFF9EC7), Color(0xFFFFD24A), Color(0xFF8EF0C4)), visPeak = Color(0xFFFFFFFF),
    listBg = Color(0x99140E24), listText = Color(0xFFF2ECFF), listSelBg = Color(0x55FFD24A),
    menuBg = Color(0xFF2E2148), menuText = Color(0xFFFFFFFF),
    labelText = Color(0xFFCBBEE6),
    overlay = Color(0xFF120C20),
    groove = Color(0x33FFFFFF),
)

fun skinFor(id: SkinId): Skin = when (id) {
    SkinId.CLASSIC -> ClassicSkin
    SkinId.MODERN -> ModernSkin
    SkinId.GRAPHITE -> GraphiteSkin
    SkinId.VINYL -> VinylSkin
    SkinId.REEL_SILVER -> ReelSilverSkin
    SkinId.REEL_NIGHT -> ReelNightSkin
    SkinId.CASSETTE_CLEAR -> CassetteClearSkin
    SkinId.CASSETTE_MIX -> CassetteMixSkin
}

val LocalSkin = staticCompositionLocalOf { ClassicSkin }

/** Things only the Activity can do (system pickers, permission prompts). */
data class UiActions(
    val openFiles: () -> Unit,
    val scanLibrary: () -> Unit,
    val requestVis: () -> Unit,
    val showHelp: () -> Unit,
    /** Ask for the music-library permission if needed, then load the library. */
    val requestLibrary: () -> Unit,
    /** System folder picker → play that folder. */
    val pickFolder: () -> Unit,
)

val LocalActions = staticCompositionLocalOf<UiActions> { error("UiActions not provided") }
