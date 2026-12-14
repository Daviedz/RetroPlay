package com.retroplay.player.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import com.retroplay.player.player.RecordPhoto
import com.retroplay.player.player.RecordStyle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.player.ArtLoader
import com.retroplay.player.player.LibTab
import com.retroplay.player.player.OutputMode
import com.retroplay.player.player.PlayState
import com.retroplay.player.player.PlayerController
import com.retroplay.player.player.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/*
 * RetroVinyl: a turntable screen. The album cover is the record label and turns while the music plays; the curved
 * tonearm swings onto the record on play (and moves inward as the song goes on) and back to its rest when paused or
 * stopped. Portrait: the record is pushed left (about a quarter off screen) with the song info and see-through
 * controls under it. Landscape: record left, info and controls right, like the Desk Hub vinyl skin.
 * PL / EQ / AUDIO OUT open glass panels over the record; LYRICS, the library (ML) and SKIN open as in the other skins.
 */

private enum class VinylPanel { NONE, MENU, PL, EQ, AUDIO, RECORD }

private val V_WHITE = Color(0xFFF0F4FC)
private val V_DIM = Color(0xFFA0B2D2)
private val V_GOLD = Color(0xFFFFB040)
private val V_TOP = Color(0xFF22345C)
private val V_BOTTOM = Color(0xFF0A1226)

// Turntable geometry, in "units" of a record radius of 470 (u = r / 470). The arm shape is relative to its bearing.
private const val HEAD_DEG = 138f
private const val RPM_DEG_PER_S = 72f   // a calm 12 rpm (a real 33 1/3 looks hectic on a phone)

/** Where the bearing sits (relative to the record centre) and where the counterweight points, per layout. */
private class ArmSetup(val pivot: Offset, val cw: Offset) {
    // Arm angles for: stylus on the outer groove, near the label (song end), and parked off the record
    val start = solve(0.93f)
    val end = solve(0.50f)
    val rest = solve(1.25f)

    private fun tipDist(deg: Float): Float {
        val a = Math.toRadians(HEAD_DEG.toDouble())
        val tx = -200.0 + 188.0 * kotlin.math.cos(a)
        val ty = 520.0 + 188.0 * kotlin.math.sin(a)
        val t = Math.toRadians(deg.toDouble())
        val x = pivot.x + tx * kotlin.math.cos(t) - ty * kotlin.math.sin(t)
        val y = pivot.y + tx * kotlin.math.sin(t) + ty * kotlin.math.cos(t)
        return (kotlin.math.hypot(x, y) / 470.0).toFloat()
    }

    /** Smallest swing that puts the stylus [target] record-radii from the centre, on the inward-moving side. */
    private fun solve(target: Float): Float {
        var best = 0f
        var bestErr = Float.MAX_VALUE
        var d = -70f
        while (d <= 45f) {
            if (tipDist(d + 0.5f) < tipDist(d)) {
                val e = kotlin.math.abs(tipDist(d) - target)
                if (e < bestErr) { bestErr = e; best = d }
            }
            d += 0.25f
        }
        return best
    }
}

private val ARM_LANDSCAPE = ArmSetup(Offset(540f, -360f), Offset(70f, -118f))
// Portrait: bigger record, so the bearing sits lower to stay on screen and clear of the buttons
private val ARM_PORTRAIT = ArmSetup(Offset(552f, -185f), Offset(30f, -125f))

@Composable
fun VinylScreen(c: PlayerController) {
    val ctx = LocalContext.current
    var panel by rememberSaveable { mutableStateOf(VinylPanel.NONE) }
    BackHandler(panel != VinylPanel.NONE) { panel = VinylPanel.NONE }
    val toggle = { p: VinylPanel -> panel = if (panel == p) VinylPanel.NONE else p }

    val track = c.currentTrack
    val art by produceState(track?.let { ArtLoader.cached(it) }, track?.uri, track?.albumId) {
        value = if (track == null) null else withContext(Dispatchers.IO) { ArtLoader.load(ctx, track) }
    }
    // No cover (internet radio, files without art): a printed record label with the title and artist on it
    val noArt = art == null
    val printed by produceState<ImageBitmap?>(null, track?.uri, track?.title, noArt) {
        value = if (noArt) withContext(Dispatchers.Default) { runCatching { printedLabel(track, 640) }.getOrNull() } else null
    }
    val label = art ?: printed
    // A tiny copy of the label, stretched over the whole background = a soft blur on every Android version
    val haze = remember(label) {
        label?.let {
            runCatching {
                val b = Bitmap.createScaledBitmap(it.asAndroidBitmap(), 32, 32, true)
                Bitmap.createScaledBitmap(b, 8, 8, true).asImageBitmap()
            }.getOrNull()
        }
    }

    // The record around the label: black, the cover blurred, a colour, or the user's own photo (grooves on top)
    val style = c.recordStyle
    val photo by produceState<ImageBitmap?>(null, c.recordPhotoRev, style) {
        value = if (style == RecordStyle.PHOTO) withContext(Dispatchers.IO) { runCatching { RecordPhoto.load(ctx)?.asImageBitmap() }.getOrNull() } else null
    }
    val coverBlur = remember(label, style) {
        if (style != RecordStyle.BLUR) null else label?.let {
            runCatching {
                val b = Bitmap.createScaledBitmap(it.asAndroidBitmap(), 30, 30, true)
                Bitmap.createScaledBitmap(b, 180, 180, true).asImageBitmap()
            }.getOrNull()
        }
    }
    val bg = when (style) {
        RecordStyle.BLACK -> null
        RecordStyle.BLUR -> coverBlur?.let { RecordBg(image = it) }
        RecordStyle.COLOR -> RecordBg(color = Color(c.recordColor))
        RecordStyle.PHOTO -> photo?.let { RecordBg(image = it, sharp = true) }
    }
    val openRecord = { panel = VinylPanel.RECORD }

    // Record spin: 33 1/3 rpm while playing, stops where it is on pause
    val playing = c.playState == PlayState.PLAYING
    val spin = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) spin.floatValue = (spin.floatValue + (t - last) / 1e9f * RPM_DEG_PER_S) % 360f
                last = t
            }
        }
    }
    val frac = when {
        track?.isStream == true -> 0.3f
        c.durationMs > 0 -> (c.positionMs.toFloat() / c.durationMs).coerceIn(0f, 1f)
        else -> 0f
    }
    val conf = LocalConfiguration.current
    val landscape = conf.screenWidthDp > conf.screenHeightDp
    val arm = if (landscape) ARM_LANDSCAPE else ARM_PORTRAIT
    // Only the swing on / off the record is animated; on the record the arm follows the song position directly
    // (animating every position change restarted the swing each time and left the arm lagging at the edge)
    val onRecord by animateFloatAsState(if (playing) 1f else 0f, tween(900), label = "arm")
    val armDeg = arm.rest + (arm.start + (arm.end - arm.start) * frac - arm.rest) * onRecord
    // Full-screen windows (panels, lyrics, library, search) float over the blurred player
    val covered = (panel != VinylPanel.NONE && panel != VinylPanel.RECORD) || c.showLyrics || c.libraryTab != null || c.showSearch || c.showFidelity
    val insets = if (landscape && c.fullScreen >= 1) Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
    else Modifier.safeDrawingPadding()

    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().blur(if (covered) 26.dp else 0.dp).drawBehind { drawVinylBackground(haze) }) {
        if (landscape) {
            // ---------------------------------------------------------------- landscape
            BoxWithConstraints(Modifier.fillMaxSize().then(insets)) {
                val visH = maxHeight * 0.14f
                Row(Modifier.fillMaxSize()) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val r = min(maxHeight.value * 0.44f, maxWidth.value / 2.75f).dp
                        val cx = maxWidth / 2 - r * 0.23f
                        val cy = maxHeight / 2 + r * 0.03f
                        Deck(Modifier.fillMaxSize(), cx, cy, r, arm, label, { spin.floatValue }, armDeg, bg, openRecord)
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MenuButton { toggle(VinylPanel.MENU) }
                            LibraryButton(c)
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(start = 6.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PillRow(c, panel, toggle)
                        Spacer(Modifier.height(2.dp))
                        SongInfo(c, titleSize = 24, landscape = true)
                        Spacer(Modifier.weight(1f))
                        SeekRow(c)
                        Controls(c, landscape = true)
                        VolumeRow(c)
                        FormatLine(c, withCount = false)
                        VisDisplay(c, Modifier.fillMaxWidth().height(visH), segmented = true)
                    }
                }
            }
        } else {
            // ---------------------------------------------------------------- portrait
            // Edge to edge: the record reaches the top of the screen, into the camera strip; buttons stay below it
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val safe = WindowInsets.safeDrawing.asPaddingValues()
                val top = safe.calculateTopPadding()
                val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val bottom = safe.calculateBottomPadding()
                val restMin = 416.dp
                val w = maxWidth.value
                val r = max(90f, min(w * 0.52f, (maxHeight - bottom - restMin).value / 2.1f - w * 0.03f)).dp
                val cy = maxWidth * 0.05f + r
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(cy + r * 1.14f)) {
                        Deck(Modifier.fillMaxSize(), r * 0.56f, cy, r, arm, label, { spin.floatValue }, armDeg, bg, openRecord)
                        // Top-right corner, off the record and above the counterweight (beside the camera, not under it)
                        Row(
                            Modifier.align(Alignment.TopEnd).padding(top = statusTop + 10.dp, end = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MenuButton { toggle(VinylPanel.MENU) }
                            LibraryButton(c)
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottom + 6.dp),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        SongInfo(c, titleSize = 26, landscape = false)
                        FormatLine(c, withCount = true)
                        VisDisplay(c, Modifier.fillMaxWidth().height(40.dp), segmented = true)
                        SeekRow(c)
                        Controls(c, landscape = false)
                        VolumeRow(c)
                        PillRow(c, panel, toggle)
                    }
                }
            }
        }
      }
      val othersOpen = c.showLyrics || c.libraryTab != null || c.showSearch || c.showFidelity
      if (panel == VinylPanel.RECORD && !othersOpen) RecordStyleSheet(c, landscape) { panel = VinylPanel.NONE }
      else if (panel != VinylPanel.NONE && !othersOpen) SkinOverlay(onDismiss = { panel = VinylPanel.NONE }) {
          VinylPanelHost(c, panel, { panel = VinylPanel.NONE }, openRecord)
      }
    }
}

// ====================================================================== panels

@Composable
private fun BoxScope.VinylPanelHost(c: PlayerController, panel: VinylPanel, close: () -> Unit, openRecord: () -> Unit) {
    when (panel) {
        VinylPanel.MENU -> VinylMenuWindow(c, close, openRecord)
        VinylPanel.RECORD -> Unit
        VinylPanel.PL -> PlaylistWindow(c, Modifier.fillMaxSize(), onClose = close)
        VinylPanel.EQ -> EqWindow(c, onClose = close, modifier = Modifier.fillMaxSize(), fill = true)
        VinylPanel.AUDIO -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { AudioOutWindow(c, close) }
        VinylPanel.NONE -> Unit
    }
}

/** Options → Audio output, as a panel: current route, the three modes, DAC auto-switch, and the explanation. */
@Composable
private fun AudioOutWindow(c: PlayerController, close: () -> Unit) {
    val s = LocalSkin.current
    SkinWindow("AUDIO OUTPUT", onClose = close) {
        Spacer(Modifier.height(8.dp))
        Text(
            "Now: ${c.outputStatus}" + (c.dacName?.let { "  ·  $it" } ?: ""),
            color = s.lcdText, fontSize = 13.sp, maxLines = 2,
        )
        Spacer(Modifier.height(8.dp))
        OutputMode.entries.forEach { m ->
            LedToggle(m.label, c.outputMode == m, { c.chooseOutputMode(m) }, Modifier.fillMaxWidth().height(34.dp))
            Spacer(Modifier.height(6.dp))
        }
        LedToggle("Use the USB DAC when plugged in", c.dacAuto, { c.toggleDacAuto() }, Modifier.fillMaxWidth().height(34.dp))
        Spacer(Modifier.height(8.dp))
        SkinTextButton("ABOUT THESE MODES", { c.showAudioInfo() }, Modifier.fillMaxWidth().height(32.dp), fontSize = 11.sp)
    }
}

private val RECORD_COLORS = longArrayOf(
    0xFFB3262E, 0xFFD9822B, 0xFFC9A227, 0xFF1F7A5C, 0xFF167C8C, 0xFF2A4FA8,
    0xFF2C3E7A, 0xFF6B3FA0, 0xFFC2477E, 0xFF6E4A2F, 0xFF6A7080, 0xFFD8DCE4,
)

/**
 * Record style, as a small sheet at the bottom (portrait) or bottom right (landscape) so the record stays in view
 * and every change shows on it at once. Opened from the menu or by a long press on the record.
 */
@Composable
private fun BoxScope.RecordStyleSheet(c: PlayerController, landscape: Boolean, close: () -> Unit) {
    BackHandler(onBack = close)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) c.setRecordPhoto(uri)
    }
    val choosePhoto = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })   // a tap outside closes
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .align(if (landscape) Alignment.BottomEnd else Alignment.BottomCenter)
            .then(if (landscape) Modifier.fillMaxWidth(0.5f) else Modifier.fillMaxWidth())
            .navigationBarsPadding()
            .padding(10.dp)
            .clip(shape)
            .background(Color(0xFF0A1226).copy(alpha = 0.90f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "RECORD STYLE", color = V_GOLD.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp, modifier = Modifier.weight(1f),
            )
            Glass(30.dp, onClick = close) { Text("✕", color = V_WHITE, fontSize = 13.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RecordStyle.entries.forEach { st ->
                Pill(st.label, c.recordStyle == st, Modifier.weight(1f)) {
                    if (st == RecordStyle.PHOTO && !c.hasRecordPhoto) choosePhoto() else c.chooseRecordStyle(st)
                }
            }
        }
        Text("Colour", color = V_DIM, fontSize = 12.sp)
        RECORD_COLORS.toList().chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { v ->
                    val col = Color(v)
                    val on = c.recordStyle == RecordStyle.COLOR && c.recordColor == v.toInt()
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(col, CircleShape)
                            .border(if (on) 3.dp else 1.dp, if (on) V_GOLD else Color.White.copy(alpha = 0.30f), CircleShape)
                            .clickable { c.chooseRecordColor(v.toInt()) },
                    )
                }
            }
        }
        Pill(if (c.hasRecordPhoto) "CHOOSE ANOTHER PHOTO…" else "CHOOSE A PHOTO…", false, Modifier.fillMaxWidth()) { choosePhoto() }
        Text(
            "My photo fills the whole record; the other styles keep the album cover in the middle. Long-press the record to open this.",
            color = V_DIM.copy(alpha = 0.8f), fontSize = 11.sp,
        )
    }
}

// ====================================================================== pieces

@Composable
private fun MenuButton(open: () -> Unit) {
    Glass(40.dp, onClick = open) {
        Canvas(Modifier.size(16.dp)) {
            val w = 2.dp.toPx()
            for (k in 0..2) {
                val y = size.height * (0.2f + 0.3f * k)
                drawLine(V_WHITE, Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
            }
        }
    }
}

/**
 * The ☰ menu as a full-screen see-through page, in sections. The play / pause / stop / previous / next items are
 * left out (the buttons are on the player). Ticked options stay open so the change shows; other items close it.
 */
@Composable
private fun VinylMenuWindow(c: PlayerController, close: () -> Unit, openRecord: () -> Unit) {
    val s = LocalSkin.current
    val a = LocalActions.current
    val sections = listOf(
        "MUSIC" to playMenu(c, a).take(3) + libraryMenu(c, a).last(),
        "LIBRARY" to libraryMenu(c, a).dropLast(1),
        "OPTIONS" to optionsMenu(c),
        "VIEW" to listOf(
            MenuItem("Lyrics") { c.openLyrics() },
            MenuItem("Record style: ${c.recordStyle.label}") { openRecord() },
            MenuItem("Visualizer: ${if (c.hasVisPermission) c.visMode.label else "needs permission"}") {
                if (!c.hasVisPermission) a.requestVis() else c.cycleVisMode()
            },
        ) + helpMenu(a),
    )
    SkinWindow("MENU", Modifier.fillMaxSize(), onClose = close, fill = true) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            sections.forEach { (head, items) ->
                Text(
                    head, color = V_GOLD.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp, modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 6.dp),
                )
                items.forEach { m ->
                    val sub = m.label.startsWith(" ")
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (m.checked == null) close()
                                m.action()
                            }
                            .padding(start = if (sub) 28.dp else 8.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            m.label.trim(), color = s.menuText.copy(alpha = if (sub) 0.85f else 1f),
                            fontSize = if (sub) 15.sp else 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (m.checked == true) Text("✓", color = V_GOLD, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 8.dp).background(Color.White.copy(alpha = 0.07f)))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LibraryButton(c: PlayerController) {
    Glass(40.dp, onClick = { c.libraryTab = LibTab.ALBUMS }) {
        Text("ML", color = V_WHITE, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Long text slides sideways (pausing at the start each time) so the whole title can be read. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.slide(): Modifier = this.basicMarquee(
    iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 2500,
    velocity = 40.dp, spacing = androidx.compose.foundation.MarqueeSpacing(48.dp),
)

@Composable
private fun SongInfo(c: PlayerController, titleSize: Int, landscape: Boolean) {
    val t = c.currentTrack
    Column(Modifier.fillMaxWidth()) {
        Text(
            t?.let { it.title.ifBlank { it.display } } ?: "RetroVinyl",
            color = V_WHITE, fontSize = titleSize.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false, modifier = Modifier.slide(),
        )
        Text(
            t?.artist?.ifBlank { null } ?: if (t == null) "Tap ☰ → Open files, or ML for your library" else "",
            color = V_WHITE.copy(alpha = 0.92f), fontSize = (titleSize * 0.7f).sp, fontWeight = FontWeight.Medium,
            maxLines = 1, softWrap = false, modifier = Modifier.slide(),
        )
        val album = t?.album.orEmpty()
        val line = if (landscape && t != null) listOf(album, "${c.current + 1} of ${c.playlist.size}").filter { it.isNotBlank() }
            .joinToString("  |  ") else album
        if (line.isNotBlank()) Text(
            line, color = V_DIM, fontSize = (titleSize * 0.55f).sp, maxLines = 1, softWrap = false,
            modifier = Modifier.slide(),
        )
    }
}

/** [MP3]  128 kbps | 44 kHz | Stereo | 109 of 245 */
@Composable
private fun FormatLine(c: PlayerController, withCount: Boolean) {
    val inf = c.info
    val parts = buildList {
        inf?.kbps?.takeIf { it > 0 }?.let { add("$it kbps") }
        inf?.khz?.takeIf { it > 0 }?.let { add("$it kHz") }
        if (inf != null) add(if (inf.stereo) "Stereo" else "Mono")
        if (withCount && c.currentTrack != null) add("${c.current + 1} of ${c.playlist.size}")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        inf?.format?.takeIf { it.isNotEmpty() }?.let { f ->
            Text(
                f, color = V_GOLD, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier
                    .border(1.dp, V_GOLD.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(parts.joinToString("  |  "), color = V_DIM, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SeekRow(c: PlayerController) {
    Column(Modifier.fillMaxWidth()) {
        SeekBar(c, Modifier.fillMaxWidth().height(22.dp))
        val radio = c.currentTrack?.isStream == true
        // times at the ends, the fidelity badge in the middle (tap: fidelity page)
        Box(Modifier.fillMaxWidth()) {
            Text(formatTime(c.positionMs), color = V_DIM, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterStart))
            if (!radio && c.durationMs > 0) Text(
                "-" + formatTime(c.durationMs - c.positionMs), color = V_DIM, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            FidelityBadge(c, Modifier.align(Alignment.Center).padding(horizontal = 46.dp), detail = true)
        }
    }
}

@Composable
private fun Controls(c: PlayerController, landscape: Boolean) {
    val a = LocalActions.current
    val playing = c.playState == PlayState.PLAYING
    val small = if (landscape) 46.dp else 52.dp
    val big = if (landscape) 62.dp else 72.dp
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!landscape) GlassGlyph(Glyph.SHUFFLE, small, c.shuffleOn) { c.toggleShuffle() }
        GlassGlyph(Glyph.PREV, small) { c.prev() }
        Glass(big, strong = true, onClick = { if (playing) c.pause() else onPlayPressed(c, a) }) {
            GlyphIcon(if (playing) Glyph.PAUSE else Glyph.PLAY, V_WHITE, Modifier.size(big * 0.38f))
        }
        GlassGlyph(Glyph.NEXT, small) { c.next() }
        if (landscape) GlassGlyph(Glyph.STOP, small) { c.stop() }
        if (landscape) GlassGlyph(Glyph.SHUFFLE, small, c.shuffleOn) { c.toggleShuffle() }
        GlassGlyph(Glyph.REPEAT, small, c.repeatOn) { c.toggleRepeat() }
    }
}

@Composable
private fun VolumeRow(c: PlayerController) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlyphIcon(Glyph.SPEAKER, V_DIM, Modifier.size(14.dp))
        Spacer(Modifier.width(10.dp))
        HBar(
            c.volume, { c.setVolumeLevel(it) }, Modifier.weight(1f).height(26.dp),
            fill = s.volumeFill, onFinished = { c.endVolumeDrag() },
        )
        Spacer(Modifier.width(10.dp))
        GlyphIcon(Glyph.SPEAKER, V_DIM, Modifier.size(18.dp))
    }
}

@Composable
private fun PillRow(c: PlayerController, panel: VinylPanel, toggle: (VinylPanel) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill("PL", panel == VinylPanel.PL, Modifier.weight(0.8f)) { toggle(VinylPanel.PL) }
        Pill("EQ", panel == VinylPanel.EQ, Modifier.weight(0.8f)) { toggle(VinylPanel.EQ) }
        Pill("AUDIO OUT", panel == VinylPanel.AUDIO, Modifier.weight(1.75f)) { toggle(VinylPanel.AUDIO) }
        Pill("LYRICS", c.showLyrics, Modifier.weight(1.3f)) { c.openLyrics() }
        Box(Modifier.weight(1.1f)) {
            MenuAnchor({ skinMenu(c) }) { open -> Pill("SKIN", false, Modifier.fillMaxWidth(), open) }
        }
    }
}

@Composable
private fun Pill(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = if (pressed) 0.28f else 0.12f), shape)
            .border(1.dp, if (on) V_GOLD.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.32f), shape)
            .clickable(src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = if (on) V_GOLD else V_WHITE, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false,
        )
    }
}

/** Translucent round button. */
@Composable
private fun Glass(size: Dp, on: Boolean = false, strong: Boolean = false, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (pressed) 0.30f else if (strong) 0.20f else 0.11f), CircleShape)
            .border(1.dp, if (on) V_GOLD.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.34f), CircleShape)
            .clickable(src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun GlassGlyph(g: Glyph, size: Dp, on: Boolean = false, onClick: () -> Unit) {
    Glass(size, on = on, onClick = onClick) {
        GlyphIcon(g, if (on) V_GOLD else V_WHITE, Modifier.size(size * 0.36f))
    }
}

// ====================================================================== drawing

private fun DrawScope.drawVinylBackground(haze: ImageBitmap?) {
    drawRect(Brush.verticalGradient(listOf(V_TOP, V_BOTTOM)))
    if (haze != null) {
        val side = max(size.width, size.height).toInt()
        drawImage(
            haze, IntOffset.Zero, IntSize(haze.width, haze.height),
            IntOffset(((size.width - side) / 2).toInt(), ((size.height - side) / 2).toInt()), IntSize(side, side),
            alpha = 0.24f, filterQuality = FilterQuality.Low,
        )
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, V_BOTTOM.copy(alpha = 0.55f))))
    }
}

/** The record (with the cover as its label) and the tonearm. Positions are in dp inside [modifier]. */
@Composable
private fun Deck(
    modifier: Modifier, cx: Dp, cy: Dp, r: Dp, arm: ArmSetup,
    art: ImageBitmap?, spin: () -> Float, armDeg: Float,
    bg: RecordBg? = null, onLongPress: () -> Unit = {},
) {
    val rPx = with(androidx.compose.ui.platform.LocalDensity.current) { r.roundToPx() }
    val disc by produceState(synchronized(recordCache) { recordCache[rPx] }, rPx) {
        if (value == null) value = withContext(Dispatchers.Default) { recordBitmap(rPx) }
    }
    val picture = bg?.sharp == true
    val gKey = if (picture) -rPx else rPx
    val grooves by produceState(synchronized(grooveCache) { grooveCache[gKey] }, gKey, bg != null) {
        if (value == null && bg != null) value = withContext(Dispatchers.Default) { grooveBitmap(rPx, picture) }
    }
    val longPress by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    Canvas(modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { longPress() }) }) {
        val c = Offset(cx.toPx(), cy.toPx())
        val rp = r.toPx()
        if (bg != null && grooves != null) drawCustomRecord(c, rp, art, spin(), bg, grooves!!)
        else drawRecord(c, rp, art, spin(), disc)
        drawTonearm(c, rp / 470f, arm, armDeg)
    }
}

/** Label colours for records without a cover, picked from the album / station name so each keeps its colour. */
private val LABEL_COLORS = intArrayOf(
    0xFFB3262E.toInt(), 0xFF2A4FA8.toInt(), 0xFF1F7A5C.toInt(), 0xFFD9822B.toInt(), 0xFF6B3FA0.toInt(),
    0xFF167C8C.toInt(), 0xFFC9A227.toInt(), 0xFF8C2F6B.toInt(), 0xFF3F6B2A.toInt(), 0xFF2C3E7A.toInt(),
)

private fun shade(c: Int, f: Float): Int {
    fun ch(v: Int) = if (f >= 0) (v + (255 - v) * f).toInt() else (v * (1 + f)).toInt()
    return android.graphics.Color.rgb(ch(android.graphics.Color.red(c)), ch(android.graphics.Color.green(c)), ch(android.graphics.Color.blue(c)))
}

/**
 * A printed record label: coloured paper with rings, the title (or station name) curved along the top, the artist
 * (or LIVE RADIO) along the bottom, and SIDE A / 33 1/3 RPM, or a radio mark for streams, in the middle.
 */
internal fun printedLabel(t: com.retroplay.player.player.Track?, px: Int): ImageBitmap {
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(bmp)
    val r = px / 2f
    val radio = t?.isStream == true
    val name = when { t == null -> "RetroVinyl"; else -> t.title.ifBlank { t.display } }
    // "96.3 WRock - Cebu's Lite Rock Radio": station along the top, its slogan along the bottom
    val split = radio && name.contains(" - ")
    val title = if (split) name.substringBefore(" - ").trim() else name
    val sub = when {
        t == null -> "Open some music"
        split -> name.substringAfter(" - ").trim()
        radio -> "LIVE RADIO"
        else -> t.artist.ifBlank { t.album }
    }
    val key = if (radio || t == null) name else t.album.ifBlank { t.artist.ifBlank { name } }
    val base = LABEL_COLORS[(key.hashCode() and 0x7fffffff) % LABEL_COLORS.size]

    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.shader = android.graphics.RadialGradient(r * 0.85f, r * 0.75f, r * 1.1f, shade(base, 0.22f), shade(base, -0.35f),
        android.graphics.Shader.TileMode.CLAMP)
    cv.drawCircle(r, r, r, p)
    p.shader = null
    // fine printed rings
    p.style = android.graphics.Paint.Style.STROKE
    p.color = android.graphics.Color.argb(110, 255, 255, 255)
    p.strokeWidth = px * 0.006f
    cv.drawCircle(r, r, r * 0.93f, p)
    cv.drawCircle(r, r, r * 0.36f, p)
    p.color = android.graphics.Color.argb(55, 255, 255, 255)
    p.strokeWidth = px * 0.003f
    cv.drawCircle(r, r, r * 0.89f, p)
    cv.drawCircle(r, r, r * 0.32f, p)

    val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    tp.color = android.graphics.Color.WHITE
    tp.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    fun arcText(text: String, radius: Float, start: Float, sweep: Float, size: Float, alpha: Int) {
        tp.alpha = alpha
        val len = (2 * Math.PI * radius * kotlin.math.abs(sweep) / 360f).toFloat()
        // shrink long text down to 70 % before cutting it short
        tp.textSize = size
        val w = tp.measureText(text)
        if (w > len) tp.textSize = size * (len / w).coerceAtLeast(0.7f)
        val shown = android.text.TextUtils.ellipsize(text, tp, len, android.text.TextUtils.TruncateAt.END).toString()
        val path = android.graphics.Path().apply {
            addArc(android.graphics.RectF(r - radius, r - radius, r + radius, r + radius), start, sweep)
        }
        cv.drawTextOnPath(shown, path, ((len - tp.measureText(shown)) / 2f).coerceAtLeast(0f), 0f, tp)
    }
    arcText(title, r * 0.62f, 185f, 170f, px * 0.085f, 255)                       // along the top, letters face out
    if (sub.isNotBlank()) arcText(sub.uppercase(), r * 0.75f, 165f, -150f, px * 0.056f, 215) // along the bottom

    // middle
    tp.textAlign = android.graphics.Paint.Align.CENTER
    tp.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.NORMAL)
    if (radio) {
        p.style = android.graphics.Paint.Style.STROKE
        p.color = android.graphics.Color.argb(230, 255, 255, 255)
        p.strokeWidth = px * 0.012f
        p.strokeCap = android.graphics.Paint.Cap.ROUND
        for (k in 1..2) {
            val rr = r * (0.10f + 0.07f * k)
            val box = android.graphics.RectF(r - rr, r - rr, r + rr, r + rr)
            cv.drawArc(box, -40f, 80f, false, p)
            cv.drawArc(box, 140f, 80f, false, p)
        }
        tp.textSize = px * 0.045f
        tp.alpha = 220
        cv.drawText(if (split) "LIVE RADIO" else "ON AIR", r, r + r * 0.27f, tp)
    } else {
        tp.textSize = px * 0.042f
        tp.alpha = 200
        cv.drawText("SIDE A", r, r - r * 0.17f, tp)
        cv.drawText("33⅓ RPM", r, r + r * 0.23f, tp)
    }
    return bmp.asImageBitmap()
}

private val recordCache = HashMap<Int, ImageBitmap>()

/**
 * The record, drawn pixel by pixel like the Desk Hub's vinyl skin: fine grooves, darker gaps between the tracks,
 * and two broad reflections (top-left and bottom-right) that stay still while the label turns. Made once per size.
 */
internal fun recordBitmap(rPx: Int): ImageBitmap {
    synchronized(recordCache) { recordCache[rPx]?.let { return it } }
    val dim = rPx * 2 + 2
    val px = IntArray(dim * dim)
    val k = 212f / rPx                     // Desk Hub record units per pixel (its record radius is 212)
    val ctr = dim / 2f
    val lr = rPx * 0.44f
    for (y in 0 until dim) {
        val dy = y + 0.5f - ctr
        for (x in 0 until dim) {
            val dx = x + 0.5f - ctr
            val d = kotlin.math.sqrt(dx * dx + dy * dy)
            if (d > rPx + 1) continue
            val dk = d * k
            var sh = 0f
            val v = when {
                d < lr -> 12f                                  // under the label
                d < lr + 3f / k -> 8f                          // label edge
                d < lr + 8f / k -> 20f                         // run-out
                d > rPx - 2.5f / k -> 40f                      // thin dark edge (no white rim)
                else -> {
                    var g = 26f + 7f * kotlin.math.sin(dk * 2.2f) + 4f * kotlin.math.sin(dk * 0.41f)
                    if (dk.toInt() % 24 < 2) g -= 12f                                     // gaps between tracks
                    val ang = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
                    val s1 = 1f - kotlin.math.abs(ang + 140f) / 26f
                    val s2 = 1f - kotlin.math.abs(ang - 38f) / 26f
                    sh = (s1.coerceAtLeast(0f) * 80f + s2.coerceAtLeast(0f) * 60f) * (0.4f + 0.6f * d / rPx)
                    g
                }
            }
            val a = ((rPx + 0.5f - d).coerceIn(0f, 1f) * 255).toInt()
            // bluish light in the reflections, like the Desk Hub screen
            val r = (v + sh * 0.75f).toInt().coerceIn(0, 255)
            val g = (v + 3f + sh * 0.9f).toInt().coerceIn(0, 255)
            val b = (v + 10f + sh * 1.05f).toInt().coerceIn(0, 255)
            px[y * dim + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val img = Bitmap.createBitmap(px, dim, dim, Bitmap.Config.ARGB_8888).asImageBitmap()
    synchronized(recordCache) { recordCache[rPx] = img }
    return img
}

/** What fills the record around the label in the custom styles: a picture (turns with the record) or a colour. */
private class RecordBg(val image: ImageBitmap? = null, val color: Color? = null, val sharp: Boolean = false)

private val grooveCache = HashMap<Int, ImageBitmap>()

/**
 * The grooves of [recordBitmap] as a see-through layer (dark rings, the two reflections, the edge), laid over a
 * colour or picture so the record still looks like vinyl. Made once per size.
 */
internal fun grooveBitmap(rPx: Int, picture: Boolean = false): ImageBitmap {
    val key = if (picture) -rPx else rPx
    synchronized(grooveCache) { grooveCache[key]?.let { return it } }
    val dim = rPx * 2 + 2
    val px = IntArray(dim * dim)
    val k = 212f / rPx
    val ctr = dim / 2f
    val lr = rPx * 0.44f
    for (y in 0 until dim) {
        val dy = y + 0.5f - ctr
        for (x in 0 until dim) {
            val dx = x + 0.5f - ctr
            val d = kotlin.math.sqrt(dx * dx + dy * dy)
            if (d > rPx + 1 || d < lr - 1) continue          // (picture disc: the middle stays clear too)
            val dk = d * k
            var dark: Float
            var light = 0f
            when {
                d < lr + 3f / k -> dark = if (picture) 0.12f else 0.85f    // label edge
                d < lr + 8f / k -> dark = if (picture) 0.10f else 0.40f    // run-out (smooth)
                d > rPx - 2.5f / k -> dark = 0.75f             // dark edge
                else -> {
                    var g = 26f + 7f * kotlin.math.sin(dk * 2.2f) + 4f * kotlin.math.sin(dk * 0.41f)
                    if (dk.toInt() % 24 < 2) g -= 12f
                    dark = 0.58f - 0.42f * ((g - 7f) / 30f).coerceIn(0f, 1f)
                    val ang = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
                    val s1 = 1f - kotlin.math.abs(ang + 140f) / 26f
                    val s2 = 1f - kotlin.math.abs(ang - 38f) / 26f
                    val sh = (s1.coerceAtLeast(0f) * 80f + s2.coerceAtLeast(0f) * 60f) * (0.4f + 0.6f * d / rPx)
                    light = (sh / 255f * 0.6f).coerceIn(0f, 0.5f)
                    dark *= 1f - light
                }
            }
            // one pixel that darkens by "dark" and lightens by "light": alpha = both, grey level = light share
            val a = (dark + light).coerceAtMost(1f)
            val edge = (rPx + 0.5f - d).coerceIn(0f, 1f)
            val l = if (a > 0f) light / a else 0f
            val alpha = (a * edge * 255).toInt().coerceIn(0, 255)
            val r = (l * 235).toInt(); val gr = (l * 242).toInt(); val b = (l * 255).toInt()
            px[y * dim + x] = (alpha shl 24) or (r shl 16) or (gr shl 8) or b
        }
    }
    val img = Bitmap.createBitmap(px, dim, dim, Bitmap.Config.ARGB_8888).asImageBitmap()
    synchronized(grooveCache) { grooveCache[key] = img }
    return img
}

private fun DrawScope.drawCustomRecord(c: Offset, r: Float, art: ImageBitmap?, spin: Float, bg: RecordBg, grooves: ImageBitmap) {
    drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.05f, c + Offset(r * 0.03f, r * 0.05f))
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    rotate(spin, c) {
        clipPath(disc) {
            val img = bg.image
            if (img != null) {
                val side = min(img.width, img.height)
                drawImage(
                    img, IntOffset((img.width - side) / 2, (img.height - side) / 2), IntSize(side, side),
                    IntOffset((c.x - r).toInt(), (c.y - r).toInt()), IntSize((r * 2).toInt() + 1, (r * 2).toInt() + 1),
                    filterQuality = if (bg.sharp) FilterQuality.High else FilterQuality.Low,
                )
            } else {
                val col = bg.color ?: Color(0xFF15171C)
                drawCircle(Brush.radialGradient(listOf(col, col.copy(red = col.red * 0.72f, green = col.green * 0.72f, blue = col.blue * 0.72f)), c, r), r, c)
            }
        }
    }
    drawImage(grooves, Offset(c.x - grooves.width / 2f, c.y - grooves.height / 2f), alpha = if (bg.sharp) 0.8f else 1f)
    if (bg.sharp) {
        // own photo = a picture disc: the photo fills the whole record, no cover label; just the spindle
        drawCircle(Color(0xFFDDE2EA), r * 0.024f, c)
        drawCircle(Color(0xFF555A66), r * 0.024f, c, style = Stroke(1f.coerceAtLeast(r / 400f)))
    } else drawLabel(c, r, art, spin)
}

private fun DrawScope.drawRecord(c: Offset, r: Float, art: ImageBitmap?, spin: Float, disc: ImageBitmap?) {
    drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.05f, c + Offset(r * 0.03f, r * 0.05f))
    if (disc != null) drawImage(disc, Offset(c.x - disc.width / 2f, c.y - disc.height / 2f))
    else drawCircle(Color(0xFF15171C), r, c)
    drawLabel(c, r, art, spin)
}

/** The label (album cover, turning with the record), its rim and the spindle. */
private fun DrawScope.drawLabel(c: Offset, r: Float, art: ImageBitmap?, spin: Float) {
    val px = 1f.coerceAtLeast(r / 400f)
    // label = album cover, filling the circle, turning with the record
    val lr = r * 0.44f
    val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, lr)) }
    rotate(spin, c) {
        clipPath(clip) {
            if (art != null) {
                val side = min(art.width, art.height)
                drawImage(
                    art, IntOffset((art.width - side) / 2, (art.height - side) / 2), IntSize(side, side),
                    IntOffset((c.x - lr).toInt(), (c.y - lr).toInt()), IntSize((lr * 2).toInt() + 1, (lr * 2).toInt() + 1),
                    filterQuality = FilterQuality.High,
                )
            } else {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF3B5A9A), Color(0xFF1C2E58)), c, lr), lr, c)
                drawCircle(V_GOLD.copy(alpha = 0.7f), lr * 0.78f, c, style = Stroke(px * 2))
                drawCircle(V_GOLD.copy(alpha = 0.35f), lr * 0.62f, c, style = Stroke(px))
                drawLine(V_GOLD.copy(alpha = 0.8f), c + Offset(lr * 0.25f, -lr * 0.55f), c + Offset(lr * 0.25f, -lr * 0.15f), px * 3)
            }
        }
    }
    drawCircle(Color(0xFF14161C), lr, c, style = Stroke(px * 2))
    // spindle
    drawCircle(Color(0xFFDDE2EA), r * 0.024f, c)
    drawCircle(Color(0xFF555A66), r * 0.024f, c, style = Stroke(px))
}

private val ARM_DARK = Color(0xFF464A54)
private val ARM_BODY = Color(0xFFC4C8D0)
private val ARM_HI = Color(0xFFF6F8FC)

/** The app's tonearm for the home-screen widget: on the record (moving inward with [frac]) while playing. */
internal fun DrawScope.drawWidgetArm(c: Offset, r: Float, playing: Boolean, frac: Float) {
    val a = ARM_LANDSCAPE
    drawTonearm(c, r / 470f, a, if (playing) a.start + (a.end - a.start) * frac.coerceIn(0f, 1f) else a.rest)
}

private fun DrawScope.tube(p: Path, w: Float, edge: Float) {
    drawPath(p, ARM_DARK, style = Stroke(w + 2 * edge, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p, ARM_BODY, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    translate(-w * 0.18f, -w * 0.18f) {
        drawPath(p, ARM_HI, style = Stroke(w * 0.22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * S-shaped tonearm (bearing + counterweight, curved silver arm, collar, dark slotted headshell), drawn at [deg]
 * around its bearing. All sizes are in units [u] = record radius / 470, from the approved concept picture.
 */
private fun DrawScope.drawTonearm(c: Offset, u: Float, setup: ArmSetup, deg: Float) {
    val piv = Offset(c.x + setup.pivot.x * u, c.y + setup.pivot.y * u)
    fun p(x: Float, y: Float) = Offset(piv.x + x * u, piv.y + y * u)
    val c1 = p(20f, 220f)
    val c2 = p(-50f, 370f)
    val j = p(-200f, 520f)
    val cw = piv + setup.cw * u
    val arm = Path().apply { moveTo(piv.x, piv.y); cubicTo(c1.x, c1.y, c2.x, c2.y, j.x, j.y) }
    val cwArm = Path().apply { moveTo(piv.x, piv.y); lineTo(cw.x, cw.y) }
    val a = Math.toRadians(HEAD_DEG.toDouble())
    val dir = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
    val col0 = j - dir * (6f * u)
    val col1 = j + dir * (34f * u)

    rotate(deg, piv) {
        // soft shadow on the deck
        translate(22f * u, 30f * u) {
            val sh = Color.Black.copy(alpha = 0.16f)
            drawPath(arm, sh, style = Stroke(52f * u, cap = StrokeCap.Round))
            drawPath(arm, sh, style = Stroke(30f * u, cap = StrokeCap.Round))
            drawCircle(sh, 96f * u, piv)
            rotate(HEAD_DEG, col1) {
                drawRoundRect(sh, Offset(col1.x - 10f * u, col1.y - 48f * u), Size(170f * u, 96f * u), CornerRadius(16f * u))
            }
        }
        // counterweight behind the bearing
        tube(cwArm, 34f * u, 3f * u)
        drawCircle(Color(0xFF3C3E46), 56f * u, cw)
        drawCircle(Color(0xFF969AA2), 50f * u, cw)
        drawCircle(Color(0xFF6E727C), 36f * u, cw)
        // bearing
        drawCircle(Color(0xFF343740), 86f * u, piv)
        drawCircle(Color(0xFFCDD1D8), 80f * u, piv)
        drawCircle(Color(0xFFA0A5AF), 62f * u, piv)
        drawCircle(Color(0xFFE4E7EC), 46f * u, piv)
        drawCircle(Color(0xFF787D88), 30f * u, piv)
        drawCircle(Color(0xFFF0F2F6), 18f * u, piv)
        // arm
        tube(arm, 24f * u, 3f * u)
        // collar
        drawLine(ARM_DARK, col0, col1, 40f * u)
        drawLine(Color(0xFFD6DAE2), col0, col1, 34f * u)
        drawLine(ARM_HI, col0 - Offset(6f * u, 6f * u), col1 - Offset(6f * u, 6f * u), 6f * u)
        // headshell, drawn along +x and turned to the arm's direction
        rotate(HEAD_DEG, col1) {
            val o = col1
            fun q(x: Float, y: Float) = Offset(o.x + x * u, o.y + y * u)
            drawRoundRect(Color(0xFF34373E), q(0f, -40f), Size(150f * u, 80f * u), CornerRadius(12f * u))
            drawRoundRect(Color(0xFF1C1E24), q(0f, -40f), Size(150f * u, 80f * u), CornerRadius(12f * u), style = Stroke(3f * u))
            for (k in 0..3) {
                val x = 50f + k * 18f
                drawRoundRect(Color(0xFF14161A), q(x, -26f), Size(10f * u, 22f * u), CornerRadius(3f * u))
                drawRoundRect(Color(0xFF14161A), q(x, 4f), Size(10f * u, 22f * u), CornerRadius(3f * u))
            }
            drawCircle(Color(0xFFE6E8EC), 11f * u, q(129f, -19f))
            drawCircle(Color(0xFFE6E8EC), 11f * u, q(129f, 19f))
            drawLine(Color(0xFFC8CCD4), q(100f, -40f), q(112f, -120f), 7f * u, StrokeCap.Round)
            drawLine(ARM_HI, q(100f, -40f), q(112f, -120f), 2f * u, StrokeCap.Round)
            drawRect(Color(0xFFC8A03C), q(140f, -3f), Size(16f * u, 6f * u))
        }
    }
}
