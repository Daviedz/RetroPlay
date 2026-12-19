package com.retroplay.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.retroplay.player.player.PlayerController
import com.retroplay.player.player.Updater

@Composable
fun PlayerScreen(c: PlayerController, actions: UiActions) {
    val skin = skinFor(c.skin)
    var showHelp by remember { mutableStateOf(false) }
    val a = remember(actions) { actions.copy(showHelp = { showHelp = true }) }

    // RetroVinyl: dialogs (audio info, updates, help) in the skin's dark navy and gold instead of the light default
    val dialogColors = when {
        skin.id == com.retroplay.player.player.SkinId.REEL_SILVER -> ReelSilverDialogColors
        skin.id == com.retroplay.player.player.SkinId.CASSETTE_CLEAR -> ReelSilverDialogColors
        skin.id == com.retroplay.player.player.SkinId.CASSETTE_MIX -> CassetteMixDialogColors
        skin.id == com.retroplay.player.player.SkinId.REEL_NIGHT -> ReelNightDialogColors
        skin.isVinyl -> VinylDialogColors
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = dialogColors) {
        CompositionLocalProvider(LocalSkin provides skin, LocalActions provides a) {
            SkinLocals { Box(Modifier.fillMaxSize()) {
              if (skin.isReel) ReelScreen(c) else if (skin.isVinyl) VinylScreen(c) else {
                // Landscape full screen: use the whole screen, the camera-hole strip too (the hole is a small dot
                // at the edge). Otherwise keep clear of the bars and the camera hole as before.
                val conf = LocalConfiguration.current
                val landscape = conf.screenWidthDp > conf.screenHeightDp
                // Full screen (portrait too): the windows also use the camera strip, like RetroVinyl
                val edgeToEdge = c.fullScreen >= 1
                // Portrait full screen with a camera hole: keep the top window's title off it
                val hole = WindowInsets.displayCutout.getTop(androidx.compose.ui.platform.LocalDensity.current) > 0
                val avoidHole = edgeToEdge && !landscape && hole
                val insets = if (edgeToEdge) Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
                else Modifier.safeDrawingPadding()
                BoxWithConstraints(
                    Modifier.fillMaxSize().background(skin.desktop).then(insets),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val viewport = maxHeight - 20.dp // minus the 10.dp padding top and bottom
                    // Landscape (phone on its side or tablet): two columns. Left = main window with the playlist
                    // under it, right = equalizer with the album art under it. Each column scrolls on its own
                    // when the screen is too short.
                    val sideBySide = maxWidth > maxHeight && maxWidth >= 560.dp && (c.showEq || c.showArt)
                    if (sideBySide) {
                        val colW = minOf(560.dp, (maxWidth - 30.dp) / 2)
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        ) {
                            Column(Modifier.width(colW).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                                WindowStack(viewport = viewport, minFill = 150.dp, gap = 8.dp) {
                                    CompositionLocalProvider(LocalAvoidTopCenter provides avoidHole) { if (skin.isClassic) ClassicMainWindow(c) else ModernMainWindow(c) }
                                    if (c.showPl) Box(Modifier.layoutId(FILL)) { PlaylistWindow(c, Modifier.fillMaxSize()) }
                                }
                            }
                            Column(Modifier.width(colW).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                                WindowStack(viewport = viewport, minFill = 170.dp, gap = 8.dp) {
                                    if (c.showEq) EqWindow(c)
                                    if (c.showArt) Box(Modifier.layoutId(FILL)) { ArtWindow(c, Modifier.fillMaxSize(), fill = true) }
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp),
                        ) {
                            WindowStack(viewport = viewport, minFill = 190.dp, gap = 8.dp) {
                                CompositionLocalProvider(LocalAvoidTopCenter provides avoidHole) { if (skin.isClassic) ClassicMainWindow(c) else ModernMainWindow(c) }
                                if (c.showArt) ArtWindow(c)
                                if (c.showEq) EqWindow(c)
                                if (c.showPl) Box(Modifier.layoutId(FILL)) { PlaylistWindow(c, Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
              }
                LibraryDialog(c)
                SearchDialog(c)
                AddToPlaylistDialog(c)
                LyricsOverlay(c)
                FidelitySheet(c)
                if (c.showSkinPicker) SkinPicker(c)
            } }
            Updater.available?.let { u ->
                val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application
                AlertDialog(
                    onDismissRequest = { if (!Updater.busy) Updater.available = null },
                    confirmButton = {
                        TextButton(enabled = !Updater.busy, onClick = { Updater.install(app, u) }) {
                            Text(if (Updater.busy) "Downloading ${Updater.progress.coerceAtLeast(0)}%" else "Update")
                        }
                    },
                    dismissButton = {
                        TextButton(enabled = !Updater.busy, onClick = { Updater.available = null }) { Text("Later") }
                    },
                    title = { Text("RetroPlay ${u.version} is available") },
                    text = { Text(u.notes.ifBlank { "A new version is ready to install." }) },
                )
            }
            c.audioInfo?.let { txt ->
                AlertDialog(
                    onDismissRequest = { c.audioInfo = null },
                    confirmButton = { TextButton(onClick = { c.audioInfo = null }) { Text("OK") } },
                    title = { Text("Audio output" + (c.dacName?.let { " · $it" } ?: "")) },
                    text = { Text(txt, Modifier.verticalScroll(rememberScrollState())) },
                )
            }
            if (showHelp) {
                AlertDialog(
                    onDismissRequest = { showHelp = false },
                    confirmButton = { TextButton(onClick = { showHelp = false }) { Text("OK") } },
                    title = { Text("RetroPlay") },
                    text = { Text(HELP_TEXT, Modifier.verticalScroll(rememberScrollState())) },
                )
            }
        }
    }
}

private const val FILL = "fill"

private val VinylDialogColors = darkColorScheme(
    primary = Color(0xFFFFB040), onPrimary = Color(0xFF1A1200),
    surface = Color(0xFF1E2E52), onSurface = Color(0xFFF0F4FC), onSurfaceVariant = Color(0xFFB4C4E0),
    surfaceContainer = Color(0xFF1E2E52), surfaceContainerHigh = Color(0xFF1E2E52), surfaceContainerHighest = Color(0xFF24385F),
    background = Color(0xFF16233F), onBackground = Color(0xFFF0F4FC),
)

private val ReelSilverDialogColors = darkColorScheme(
    primary = Color(0xFFFF4A3A), onPrimary = Color(0xFFFFFFFF),
    surface = Color(0xFF2A2C30), onSurface = Color(0xFFF4F4F4), onSurfaceVariant = Color(0xFFB9BCC1),
    surfaceContainer = Color(0xFF2A2C30), surfaceContainerHigh = Color(0xFF2A2C30), surfaceContainerHighest = Color(0xFF34363B),
    background = Color(0xFF1C1D20), onBackground = Color(0xFFF4F4F4),
)

private val CassetteMixDialogColors = darkColorScheme(
    primary = Color(0xFFFFD24A), onPrimary = Color(0xFF3A2400),
    surface = Color(0xFF2E2148), onSurface = Color(0xFFFFFFFF), onSurfaceVariant = Color(0xFFCBBEE6),
    surfaceContainer = Color(0xFF2E2148), surfaceContainerHigh = Color(0xFF2E2148), surfaceContainerHighest = Color(0xFF3A2C58),
    background = Color(0xFF1C1430), onBackground = Color(0xFFFFFFFF),
)

private val ReelNightDialogColors = darkColorScheme(
    primary = Color(0xFF3FE0FF), onPrimary = Color(0xFF00222A),
    surface = Color(0xFF13203A), onSurface = Color(0xFFEEF8FF), onSurfaceVariant = Color(0xFF8AA4B8),
    surfaceContainer = Color(0xFF13203A), surfaceContainerHigh = Color(0xFF13203A), surfaceContainerHighest = Color(0xFF1A2A48),
    background = Color(0xFF0A0F1A), onBackground = Color(0xFFEEF8FF),
)

/**
 * Stacks the windows vertically. The window tagged [FILL] (the playlist) gets all the
 * screen height the others leave, so its buttons sit at the bottom of the screen.
 * If there isn't room for [minFill], it keeps that height and the page scrolls instead.
 */
@Composable
private fun WindowStack(viewport: Dp, minFill: Dp, gap: Dp, content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val w = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val fillM = measurables.firstOrNull { it.layoutId == FILL }
        val fixed = measurables.filter { it !== fillM }
            .map { it to it.measure(Constraints(minWidth = w, maxWidth = w)) }
        val gaps = gapPx * (measurables.size - 1).coerceAtLeast(0)
        val used = fixed.sumOf { it.second.height } + gaps
        val fillH = maxOf(minFill.roundToPx(), viewport.roundToPx() - used)
        val fillP = fillM?.measure(Constraints.fixed(w, fillH))
        val placeables = measurables.map { m ->
            if (m === fillM) fillP!! else fixed.first { it.first === m }.second
        }
        val total = placeables.sumOf { it.height } + gaps
        layout(w, total) {
            var y = 0
            placeables.forEach {
                it.place(0, y)
                y += it.height + gapPx
            }
        }
    }
}
