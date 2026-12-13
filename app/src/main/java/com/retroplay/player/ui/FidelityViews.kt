package com.retroplay.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.player.Fidelity
import com.retroplay.player.player.FidelityReport
import com.retroplay.player.player.PlayerController
import com.retroplay.player.player.Tier

private fun tierColor(t: Tier?): Color = when (t) {
    Tier.HIRES -> Color(0xFFFFC14D)
    Tier.LOSSLESS -> Color(0xFF7FD3FF)
    Tier.HIGH -> Color(0xFF9BE3B0)
    Tier.STANDARD -> Color(0xFFD8DEE8)
    Tier.LOW -> Color(0xFFB0B6C0)
    null -> Color(0xFFFF9E80)
}

private fun scoreColor(score: Int): Color = when {
    score >= 90 -> Color(0xFF8FD6A8)
    score >= 70 -> Color(0xFFFFC14D)
    else -> Color(0xFFFF8A65)
}

/**
 * The song's fidelity class (HI-RES, LOSSLESS, HIGH QUALITY, STANDARD ...). Tap it for the fidelity page.
 * [detail] (RetroVinyl) spells the class out and adds BIT-PERFECT when that path is in use; it is drawn softer
 * (see-through text and background) so it sits quietly under the seek bar.
 */
@Composable
fun FidelityBadge(c: PlayerController, modifier: Modifier = Modifier, detail: Boolean = false) {
    val t = c.currentTrack ?: return
    val i = c.info
    val tier = Fidelity.tier(i)
    if (tier == null && !t.isStream) return
    val base = tierColor(tier)
    val text = buildString {
        append(if (tier == null) "LIVE STREAM" else if (detail) tier.label.uppercase() else tier.short)
        if (detail && c.outputStatus.startsWith("Bit-perfect")) append("  ·  BIT-PERFECT")
    }
    val bg = if (detail) 0.22f else 0.55f
    val edge = if (detail) 0.40f else 0.8f
    val col = if (detail) base.copy(alpha = 0.72f) else base
    Row(
        modifier
            .background(Color.Black.copy(alpha = bg), RoundedCornerShape(6.dp))
            .border(1.dp, col.copy(alpha = edge), RoundedCornerShape(6.dp))
            .tap { c.openFidelity() }
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // small diamond, the "fidelity" mark
        Canvas(Modifier.size(7.dp)) {
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width / 2, 0f); lineTo(size.width, size.height / 2)
                lineTo(size.width / 2, size.height); lineTo(0f, size.height / 2); close()
            }
            drawPath(p, col)
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text, color = col, fontSize = if (detail) 11.sp else 10.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Full-screen fidelity page: score card, then Track info, Decoder, Resampler, DSP and Output device. */
@Composable
fun FidelitySheet(c: PlayerController) {
    if (!c.showFidelity) return
    val s = LocalSkin.current
    SkinOverlay(onDismiss = { c.closeFidelity() }) {
        SkinWindow("AUDIO FIDELITY", Modifier.fillMaxSize(), onClose = { c.closeFidelity() }, fill = true) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val r = c.fidelity
                if (r == null) {
                    Text("Reading the audio path…", color = s.labelText, fontSize = 14.sp, modifier = Modifier.padding(12.dp))
                } else {
                    ScoreCard(r, Fidelity.tier(c.info))
                    r.sections.forEach { (head, rows) -> Section(head, rows) }
                    Text(
                        "The score is RetroPlay's own estimate from the song and the path it takes to your ears. " +
                            "Android does not tell apps everything (for example its resampler quality or the Bluetooth codec).",
                        color = s.labelText.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreCard(r: FidelityReport, tier: Tier?) {
    val s = LocalSkin.current
    val col = scoreColor(r.score)
    LcdBox(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 9.dp.toPx()
                    val tl = Offset(w / 2, w / 2)
                    val sz = Size(size.width - w, size.height - w)
                    drawArc(col.copy(alpha = 0.22f), 135f, 270f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                    drawArc(col, 135f, 270f * r.score / 100f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${r.score}", color = col, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("/ 100", color = s.lcdDim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("FIDELITY", color = s.lcdDim, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text(r.title, color = s.lcdText, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                val chipCol = if (tier == null) col else tierColor(tier)
                Text(
                    r.chip, color = chipCol, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(chipCol.copy(alpha = 0.14f), RoundedCornerShape(50))
                        .border(1.dp, chipCol.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
                Text(r.note, color = s.lcdDim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Section(head: String, rows: List<Pair<String, String>>) {
    val s = LocalSkin.current
    Column {
        Text(head, color = s.labelText, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        LcdBox(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(k, color = s.lcdDim, fontSize = 13.sp, modifier = Modifier.weight(0.4f))
                        Spacer(Modifier.width(8.dp))
                        Text(v, color = s.lcdText, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(0.6f))
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}
