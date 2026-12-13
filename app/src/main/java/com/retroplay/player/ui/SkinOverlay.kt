package com.retroplay.player.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Full-screen window for the library, lyrics, search, playlist and the other panels.
 * Most skins: a dialog on the skin's desktop colour. RetroVinyl: drawn over the player itself, see-through navy
 * on top of the blurred player (VinylScreen blurs itself while one is open), no frame. Back closes it.
 */
@Composable
fun SkinOverlay(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val s = LocalSkin.current
    if (s.isVinyl) {
        BackHandler(onBack = onDismiss)
        Box(
            Modifier
                .fillMaxSize()
                // Blur needs Android 12+; on older phones the overlay is nearly solid instead
                .background(Color(0xFF0A1226).copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.50f else 0.90f))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } } // keep touches off the player
                .safeDrawingPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            content = content,
        )
    } else {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            SkinLocals {
                Box(Modifier.fillMaxSize().background(s.desktop).padding(10.dp), content = content)
            }
        }
    }
}
