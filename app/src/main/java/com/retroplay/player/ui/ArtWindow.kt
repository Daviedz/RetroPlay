package com.retroplay.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.player.LibTab
import com.retroplay.player.player.PlayerController

/**
 * Now-playing cover. Tap the cover (or BROWSE) to pick another album by its art.
 * With [fill] (landscape layout) the window takes the height it is given and the cover grows to fit it.
 */
@Composable
fun ArtWindow(c: PlayerController, modifier: Modifier = Modifier, fill: Boolean = false) {
    SkinWindow(title = "ALBUM ART", modifier = modifier, onClose = { c.showArt = false }, fill = fill) {
        Spacer(Modifier.height(8.dp))
        if (fill) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val side = minOf(maxHeight, maxWidth * 0.55f).coerceAtLeast(96.dp)
                ArtRow(c, side)
            }
        } else {
            ArtRow(c, 128.dp)
        }
    }
}

@Composable
private fun ArtRow(c: PlayerController, side: Dp) {
    val s = LocalSkin.current
    val t = c.currentTrack
    val big = side >= 200.dp
    Row(Modifier.fillMaxWidth().height(side)) {
        ArtImage(t, Modifier.size(side).tapOrSkins(c) { c.libraryTab = LibTab.ALBUMS })
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                t?.title ?: "Nothing loaded",
                color = s.labelText, fontSize = if (big) 19.sp else 15.sp, fontFamily = s.listFont, fontWeight = FontWeight.Bold,
                maxLines = if (big) 3 else 2, overflow = TextOverflow.Ellipsis,
            )
            FaceLabel(
                if (t?.isStream == true) "Live radio" else t?.artist?.ifBlank { "Unknown artist" } ?: "",
                size = if (big) 14.sp else 12.sp, bold = false,
            )
            FaceLabel(
                if (t?.isStream == true) t.folder else t?.album ?: "",
                size = if (big) 14.sp else 12.sp, bold = false, active = false,
            )
            // fidelity class under the album name (tap: fidelity page)
            FidelityBadge(c)
            Spacer(Modifier.weight(1f))
            if (big) {
                // Room for a column of full-width buttons beside a big cover.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SkinTextButton("BROWSE ALBUMS", { c.libraryTab = LibTab.ALBUMS }, Modifier.fillMaxWidth().height(30.dp))
                    SkinTextButton("RADIO", { c.libraryTab = LibTab.RADIO }, Modifier.fillMaxWidth().height(30.dp))
                    SkinTextButton("LYRICS", { c.openLyrics() }, Modifier.fillMaxWidth().height(30.dp))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SkinTextButton("BROWSE ALBUMS", { c.libraryTab = LibTab.ALBUMS }, Modifier.height(26.dp))
                    SkinTextButton("RADIO", { c.libraryTab = LibTab.RADIO }, Modifier.height(26.dp))
                    SkinTextButton("LYRICS", { c.openLyrics() }, Modifier.height(26.dp))
                }
            }
        }
    }
}
