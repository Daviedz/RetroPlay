package com.retroplay.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.R
import com.retroplay.player.player.PlayerController
import com.retroplay.player.player.SkinId
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** A screenshot of each skin, for the skin card. */
private fun previewFor(id: SkinId) = when (id) {
    SkinId.CLASSIC -> R.drawable.skin_prev_classic
    SkinId.MODERN -> R.drawable.skin_prev_chrome
    SkinId.GRAPHITE -> R.drawable.skin_prev_graphite
    SkinId.VINYL -> R.drawable.skin_prev_vinyl
    SkinId.REEL_SILVER -> R.drawable.skin_prev_reel_silver
    SkinId.REEL_NIGHT -> R.drawable.skin_prev_reel_night
    SkinId.CASSETTE_CLEAR -> R.drawable.skin_prev_cassette_clear
    SkinId.CASSETTE_MIX -> R.drawable.skin_prev_cassette_mix
}

private val CARD = Color(0xF21B1D23)
private val GOLD = Color(0xFFFFC14D)
private val DIM = Color(0xFF9AA2AE)

/**
 * The skin card, opened by holding the middle of the player (the record, the reels, the cassette, or the album art /
 * visualiser in the window skins). Swipe left and right through the skins; tap the picture in the middle or
 * "Use this skin" to switch. A tap outside or Back closes it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SkinPicker(c: PlayerController) {
    val skins = SkinId.entries
    val close = { c.showSkinPicker = false }
    BackHandler(onBack = close)
    val pager = rememberPagerState(initialPage = skins.indexOf(c.skin).coerceAtLeast(0)) { skins.size }
    val scope = rememberCoroutineScope()
    val use = { id: SkinId ->
        c.setSkinId(id)
        c.showSkinPicker = false
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .pointerInput(Unit) { detectTapGestures { close() } },
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(14.dp).widthIn(max = 520.dp)) {
            // the picture as tall as fits under the title, name, dots and buttons; the next skins peek in at the sides
            val prevH = minOf(maxHeight - 168.dp, maxWidth * 0.66f / PREV_ASPECT, 600.dp).coerceAtLeast(140.dp)
            val prevW = prevH * PREV_ASPECT
            val side = ((maxWidth - prevW) / 2).coerceAtLeast(0.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(CARD)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
                    .pointerInput(Unit) { detectTapGestures { } }   // taps on the card do not close it
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("SKINS", color = DIM, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Spacer(Modifier.height(10.dp))
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth().height(prevH),
                    contentPadding = PaddingValues(horizontal = side),
                    pageSpacing = 12.dp,
                ) { i ->
                    val off = ((pager.currentPage - i) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                    val inUse = skins[i] == c.skin
                    Box(
                        Modifier
                            .width(prevW)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val sc = 1f - 0.12f * off
                                scaleX = sc
                                scaleY = sc
                                alpha = 1f - 0.5f * off
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .border(if (inUse) 2.dp else 1.dp, if (inUse) GOLD else Color(0x40FFFFFF), RoundedCornerShape(16.dp))
                            .pointerInput(i) {
                                detectTapGestures {
                                    if (pager.currentPage == i) use(skins[i]) else scope.launch { pager.animateScrollToPage(i) }
                                }
                            },
                    ) {
                        Image(painterResource(previewFor(skins[i])), contentDescription = skins[i].label,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.height(12.dp))
                val sel = skins[pager.currentPage]
                val selInUse = sel == c.skin
                Text(sel.label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (selInUse) "In use" else "Swipe to browse · tap the picture to use it",
                    color = if (selInUse) GOLD else DIM, fontSize = 12.sp, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    skins.indices.forEach { k ->
                        Box(
                            Modifier.size(if (k == pager.currentPage) 9.dp else 7.dp).clip(CircleShape)
                                .background(if (k == pager.currentPage) Color.White else Color(0x55FFFFFF))
                                .pointerInput(k) { detectTapGestures { scope.launch { pager.animateScrollToPage(k) } } },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CardButton("Cancel", false, Modifier.weight(1f)) { close() }
                    CardButton(if (selInUse) "In use" else "Use this skin", !selInUse, Modifier.weight(1f)) {
                        if (!selInUse) use(sel) else close()
                    }
                }
            }
        }
    }
}

private const val PREV_ASPECT = 610f / 1328f

@Composable
private fun CardButton(text: String, strong: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(if (strong) GOLD else Color(0x1FFFFFFF))
            .border(1.dp, if (strong) GOLD else Color(0x40FFFFFF), RoundedCornerShape(21.dp))
            .pointerInput(onClick) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (strong) Color(0xFF2A1C00) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
