package com.retroplay.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.retroplay.player.player.EQ_LABELS
import com.retroplay.player.player.EQ_PRESETS
import com.retroplay.player.player.EqMode
import com.retroplay.player.player.ParamEq
import com.retroplay.player.player.PeqType
import com.retroplay.player.player.PlayerController
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.ln

@Composable
fun EqWindow(c: PlayerController) {
    val graphic = c.eqMode == EqMode.GRAPHIC
    SkinWindow(title = if (graphic) "EQUALIZER" else "PARAMETRIC EQ", onClose = { c.showEq = false }) {
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            LedToggle("ON", c.eqOn, { c.toggleEq() }, Modifier.fillMaxHeight())
            Spacer(Modifier.width(4.dp))
            SkinTextButton(if (graphic) "GEQ" else "PEQ", { c.toggleEqMode() }, Modifier.fillMaxHeight())
            Spacer(Modifier.width(4.dp))
            SkinTextButton(
                "RESET",
                { if (graphic) c.applyPreset(EQ_PRESETS.first()) else c.applyPeqPreset(ParamEq.PRESETS.first()) },
                Modifier.fillMaxHeight(),
            )
            Spacer(Modifier.width(6.dp))
            LcdBox(Modifier.weight(1f).fillMaxHeight()) { EqCurve(c) }
            Spacer(Modifier.width(6.dp))
            MenuAnchor({
                if (graphic) EQ_PRESETS.map { p -> MenuItem(p.name) { c.applyPreset(p) } }
                else ParamEq.PRESETS.map { p -> MenuItem(p.name) { c.applyPeqPreset(p) } }
            }) { open ->
                SkinTextButton("PRESETS", open, Modifier.height(24.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (graphic) GraphicBody(c) else ParametricBody(c)
    }
}

@Composable
private fun GraphicBody(c: PlayerController) {
    Row(Modifier.fillMaxWidth().height(118.dp)) {
        EqColumn("PRE", c.preamp) { c.setPreampDb(it) }
        DbScale()
        for (i in 0 until 10) {
            EqColumn(EQ_LABELS[i], c.bands[i]) { c.setBandDb(i, it) }
        }
    }
}

@Composable
private fun DbScale() {
    Column(
        Modifier.width(30.dp).fillMaxHeight().padding(bottom = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FaceLabel("+12", size = 8.sp)
        FaceLabel("0", size = 8.sp)
        FaceLabel("-12", size = 8.sp)
    }
}

@Composable
private fun RowScope.EqColumn(label: String, db: Float, onChange: (Float) -> Unit) {
    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        VBar((db + 12f) / 24f, { onChange(it * 24f - 12f) }, Modifier.weight(1f).fillMaxWidth())
        Spacer(Modifier.height(2.dp))
        FaceLabel(label, size = 8.sp)
    }
}

// ================================================================= parametric

@Composable
private fun ParametricBody(c: PlayerController) {
    val sel = c.peqSel.coerceIn(0, (c.peq.size - 1).coerceAtLeast(0))
    val b = c.peq.getOrNull(sel) ?: return
    Row(Modifier.fillMaxWidth().height(128.dp)) {
        Column(Modifier.width(26.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            VBar((c.peqPreamp + 12f) / 24f, { c.setPeqPreampDb(it * 24f - 12f) }, Modifier.weight(1f).fillMaxWidth())
            Spacer(Modifier.height(2.dp))
            FaceLabel("PRE", size = 8.sp)
        }
        DbScale()
        LcdBox(Modifier.weight(1f).fillMaxHeight()) { PeqGraph(c) }
    }
    Spacer(Modifier.height(6.dp))
    // band chips + band on/off + filter type
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in c.peq.indices) {
            LedToggle("${i + 1}", i == sel, { c.peqSel = i }, Modifier.fillMaxHeight())
            Spacer(Modifier.width(3.dp))
        }
        Spacer(Modifier.weight(1f))
        LedToggle("BAND", b.on, { c.setPeqBand(sel, b.copy(on = !b.on)) }, Modifier.fillMaxHeight())
        Spacer(Modifier.width(4.dp))
        MenuAnchor({
            PeqType.entries.map { t -> MenuItem(t.label, checked = b.type == t) { c.setPeqBand(sel, b.copy(type = t)) } }
        }) { open -> SkinTextButton(b.type.label, open, Modifier.fillMaxHeight()) }
    }
    Spacer(Modifier.height(4.dp))
    PeqRow("FREQ", ParamEq.hzToX(b.freq), "${ParamEq.hzLabel(b.freq)} Hz") {
        c.setPeqBand(sel, b.copy(freq = snapHz(ParamEq.xToHz(it))))
    }
    PeqRow("GAIN", (b.gain + 12f) / 24f, if (b.type.hasGain) String.format(Locale.US, "%+.1f dB", b.gain) else "—", centered = true,
        enabled = b.type.hasGain) {
        c.setPeqBand(sel, b.copy(gain = Math.round((it * 24f - 12f) * 2f) / 2f))
    }
    PeqRow("Q", qToX(b.q), String.format(Locale.US, "%.2f", b.q)) {
        c.setPeqBand(sel, b.copy(q = xToQ(it)))
    }
}

private fun qToX(q: Float) = (ln(q / ParamEq.MIN_Q) / ln(ParamEq.MAX_Q / ParamEq.MIN_Q)).coerceIn(0f, 1f)
private fun xToQ(x: Float): Float {
    val q = ParamEq.MIN_Q * Math.pow((ParamEq.MAX_Q / ParamEq.MIN_Q).toDouble(), x.toDouble()).toFloat()
    return Math.round(q * 100f) / 100f
}

/** Rounds to a sensible step: whole Hz below 100, 5 Hz below 1k, 50 Hz below 10k, 100 Hz above. */
private fun snapHz(hz: Float): Float {
    val step = when { hz < 100f -> 1f; hz < 1000f -> 5f; hz < 10000f -> 50f; else -> 100f }
    return Math.round(hz / step) * step
}

@Composable
private fun PeqRow(
    label: String, value: Float, text: String, centered: Boolean = false, enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        FaceLabel(label, Modifier.width(38.dp), active = enabled)
        HBar(value, { if (enabled) onChange(it) }, Modifier.weight(1f).fillMaxHeight().padding(vertical = 3.dp),
            fill = if (enabled) s.balanceFill else null, centered = centered)
        Spacer(Modifier.width(6.dp))
        FaceLabel(text, Modifier.width(66.dp), active = enabled)
    }
}

/**
 * Response graph with a handle per band. Drag a handle: sideways = frequency, up / down = gain.
 * Tap a handle to select it (its settings are in the rows below).
 */
@Composable
private fun PeqGraph(c: PlayerController) {
    val s = LocalSkin.current
    val tm = rememberTextMeasurer()
    val ctl by rememberUpdatedState(c)
    Canvas(
        Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                fun handle(i: Int): Offset {
                    val b = ctl.peq[i]
                    val y = if (b.type.hasGain) h / 2 - b.gain / 12f * (h / 2) else h / 2
                    return Offset(ParamEq.hzToX(b.freq) * w, y)
                }
                var best = -1
                var bestD = 36.dp.toPx()
                for (i in ctl.peq.indices) {
                    val p = handle(i)
                    val d = hypot(p.x - down.position.x, p.y - down.position.y)
                    if (d < bestD) { bestD = d; best = i }
                }
                if (best < 0) return@awaitEachGesture
                down.consume()
                ctl.peqSel = best
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    val b = ctl.peq[best]
                    val hz = snapHz(ParamEq.xToHz(ch.position.x / w))
                    val g = if (b.type.hasGain) Math.round(((h / 2 - ch.position.y) / (h / 2) * 12f).coerceIn(-12f, 12f) * 2f) / 2f else b.gain
                    ctl.setPeqBand(best, b.copy(freq = hz, gain = g))
                    ch.consume()
                }
            }
        }
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2
        // grid: 0 / ±6 dB lines, 100 Hz / 1 kHz / 10 kHz marks
        drawLine(s.lcdDim, Offset(0f, mid), Offset(w, mid), 1f)
        for (db in listOf(-6f, 6f)) {
            val y = mid - db / 12f * mid
            drawLine(s.lcdDim.copy(alpha = 0.45f), Offset(0f, y), Offset(w, y), 1f)
        }
        val lbl = TextStyle(color = s.lcdDim, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        for ((hz, t) in listOf(100f to "100", 1000f to "1k", 10000f to "10k")) {
            val x = ParamEq.hzToX(hz) * w
            drawLine(s.lcdDim.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, h), 1f)
            drawText(tm, t, Offset(x + 2.dp.toPx(), h - 11.dp.toPx()), lbl)
        }
        // response curve
        val bands = c.peq.toList()
        val n = 120
        val path = Path()
        for (k in 0..n) {
            val x = k / n.toFloat()
            val db = ParamEq.responseDb(bands, ParamEq.xToHz(x)).coerceIn(-14f, 14f)
            val px = x * w
            val py = mid - db / 12f * mid
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, if (c.eqOn) s.eqCurve else s.lcdDim, style = Stroke(2.dp.toPx()))
        // handles
        val r = 7.dp.toPx()
        val num = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold)
        bands.forEachIndexed { i, b ->
            val p = Offset(ParamEq.hzToX(b.freq) * w, if (b.type.hasGain) mid - b.gain / 12f * mid else mid)
            val selected = i == c.peqSel
            val col = if (!b.on) s.lcdDim else if (selected) s.lcdText else s.eqCurve
            drawCircle(col, if (selected) r * 1.15f else r, p, style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else Stroke(1.5.dp.toPx()))
            val t = tm.measure("${i + 1}", num.copy(color = if (selected) s.lcdTop else col))
            drawText(t, topLeft = Offset(p.x - t.size.width / 2f, p.y - t.size.height / 2f))
        }
    }
}

/** Little preview of the EQ curve (either mode). */
@Composable
private fun EqCurve(c: PlayerController) {
    val s = LocalSkin.current
    Canvas(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 4.dp, vertical = 3.dp)) {
        val w = size.width
        val h = size.height
        drawLine(s.lcdDim, Offset(0f, h / 2), Offset(w, h / 2), 1f)
        if (c.eqMode == EqMode.PARAMETRIC) {
            val bands = c.peq.toList()
            val p = Path()
            for (k in 0..40) {
                val x = k / 40f
                val db = ParamEq.responseDb(bands, ParamEq.xToHz(x)).coerceIn(-12f, 12f)
                if (k == 0) p.moveTo(x * w, h / 2 - db / 12f * (h / 2)) else p.lineTo(x * w, h / 2 - db / 12f * (h / 2))
            }
            drawPath(p, if (c.eqOn) s.eqCurve else s.lcdDim, style = Stroke(1.5.dp.toPx()))
            return@Canvas
        }
        val pts = c.bands.mapIndexed { i, db ->
            Offset(i * w / 9f, h / 2 - (db / 12f) * (h / 2))
        }
        val p = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val cur = pts[i]
                val mx = (prev.x + cur.x) / 2
                cubicTo(mx, prev.y, mx, cur.y, cur.x, cur.y)
            }
        }
        drawPath(p, if (c.eqOn) s.eqCurve else s.lcdDim, style = Stroke(1.5.dp.toPx()))
    }
}
