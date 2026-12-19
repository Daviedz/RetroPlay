package com.retroplay.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AColor
import android.os.Build
import android.os.PowerManager
import android.util.SizeF
import android.util.TypedValue
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.retroplay.player.ui.drawWidgetArm
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.retroplay.player.MainActivity
import com.retroplay.player.PlaybackService
import com.retroplay.player.R
import com.retroplay.player.player.PlayState
import com.retroplay.player.player.PlayerController
import com.retroplay.player.ui.Skin
import com.retroplay.player.ui.marqueeText
import com.retroplay.player.ui.skinFor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pushes player state to every home-screen widget.
 * - A full update whenever something visible changes (track, state, toggles, volume…).
 * - A cheap partial update (LCD + seek bitmaps only) twice a second while playing
 *   and the screen is on, so the clock and spectrum move.
 */
object WidgetUpdater {

    private val VOL_ZONES = intArrayOf(
        R.id.w_vol_z0, R.id.w_vol_z1, R.id.w_vol_z2, R.id.w_vol_z3, R.id.w_vol_z4, R.id.w_vol_z5,
        R.id.w_vol_z6, R.id.w_vol_z7, R.id.w_vol_z8, R.id.w_vol_z9, R.id.w_vol_z10,
    )
    private val BAL_ZONES = intArrayOf(R.id.w_bal_z0, R.id.w_bal_z1, R.id.w_bal_z2, R.id.w_bal_z3, R.id.w_bal_z4)
    private val SEEK_ZONES = intArrayOf(
        R.id.w_seek_z0, R.id.w_seek_z1, R.id.w_seek_z2, R.id.w_seek_z3, R.id.w_seek_z4,
        R.id.w_seek_z5, R.id.w_seek_z6, R.id.w_seek_z7, R.id.w_seek_z8, R.id.w_seek_z9,
        R.id.w_seek_z10, R.id.w_seek_z11, R.id.w_seek_z12, R.id.w_seek_z13, R.id.w_seek_z14,
        R.id.w_seek_z15, R.id.w_seek_z16, R.id.w_seek_z17, R.id.w_seek_z18, R.id.w_seek_z19,
    )
    private val BUTTONS = intArrayOf(
        R.id.w_eq, R.id.w_pl, R.id.w_art, R.id.w_ml,
        R.id.w_prev, R.id.w_play, R.id.w_pause, R.id.w_stop, R.id.w_next, R.id.w_eject,
        R.id.w_shuf, R.id.w_rep,
    )

    @Volatile
    private var cachedIds: IntArray? = null
    private var lastSig: List<Any?>? = null

    /** True while RetroPlay's own screen is showing (the home screen isn't, so skip live redraws). */
    @Volatile
    var appVisible = false

    fun invalidate() {
        cachedIds = null
        lastSig = null
    }

    private fun ids(ctx: Context): IntArray = cachedIds ?: AppWidgetManager.getInstance(ctx)
        .getAppWidgetIds(ComponentName(ctx, RetroPlayWidget::class.java))
        .also { cachedIds = it }

    // ----------------------------------------------------------- ART mode

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)
    fun artMode(ctx: Context) = prefs(ctx).getBoolean("art", false)
    fun toggleArt(ctx: Context) = prefs(ctx).edit().putBoolean("art", !artMode(ctx)).apply()

    // -------------------------------------------------------------- update

    /** Called by the controller every 500 ms. */

    /** One-line state summary for the exported debug log. */
    fun diag(ctx: Context, c: PlayerController): String {
        val interactive = try { ctx.getSystemService(PowerManager::class.java).isInteractive } catch (_: Throwable) { null }
        return "widgetIds=${ids(ctx).size} interactive=$interactive appVisible=$appVisible skin=${c.skin} vis=${c.visMode} " +
            "state=${c.playState} pos=${c.positionMs} sigChanged=${signature(ctx, c) != lastSig}"
    }

    fun onTick(ctx: Context, c: PlayerController) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        if (!ctx.getSystemService(PowerManager::class.java).isInteractive) return
        val sig = signature(ctx, c)
        if (sig != lastSig) pushAll(ctx, c)
        else if (c.playState == PlayState.PLAYING && !appVisible) {
            val mgr = AppWidgetManager.getInstance(ctx)
            ids.forEach { id ->
                try { mgr.partiallyUpdateAppWidget(id, build(ctx, c, id, full = false)) } catch (e: Throwable) { android.util.Log.w("RetroPlayWidget", "partial update failed", e) }
            }
        }
    }

    fun pushAll(ctx: Context, c: PlayerController) {
        val ids = ids(ctx)
        lastSig = signature(ctx, c)
        val mgr = AppWidgetManager.getInstance(ctx)
        ids.forEach { id ->
            try { mgr.updateAppWidget(id, build(ctx, c, id, full = true)) } catch (e: Throwable) { android.util.Log.w("RetroPlayWidget", "full update failed", e) }
        }
    }

    private fun signature(ctx: Context, c: PlayerController): List<Any?> = listOf(
        c.playState, c.current, c.currentTrack?.uri, c.playlist.isEmpty(),
        c.shuffleOn, c.repeatOn, c.eqOn, c.showPl, c.skin,
        (c.volume * 100).roundToInt(), c.balance, c.info, c.durationMs,
        c.currentArt != null, artMode(ctx), c.showRemaining, c.hasVisPermission, c.visMode, c.widgetLcd,
        if (c.playState != PlayState.PLAYING) c.positionMs / 1000 else null,
    )

    // ------------------------------------------------------- geometry

    // Small hides the EQ / PL / ART / ML row so the whole widget fits in 2 rows.
    private const val LCD_SMALL = 48
    private const val LCD_MEDIUM = 92

    private class Geo(val titleChars: Int, val lcdDp: Int, val d: Float, val lcdW: Int, val lcdH: Int, val volW: Int, val balW: Int, val seekW: Int, val barH: Int, val seekH: Int)

    /** Mirrors the dp sizes in widget_player.xml so bitmaps match their views' aspect. */
    private fun geometry(ctx: Context, id: Int, size: Int): Geo {
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val land = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val wDp = (if (land) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
            .takeIf { it > 0 } ?: 320
        var hDp = (if (land) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
            .takeIf { it > 0 } ?: 200
        if (Build.VERSION.SDK_INT >= 31) {
            // Newer launchers report the exact sizes here; prefer the tallest one
            val sizes: ArrayList<SizeF>? =
                if (Build.VERSION.SDK_INT >= 33) o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                else @Suppress("DEPRECATION") o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            sizes?.maxOfOrNull { it.height }?.toInt()?.takeIf { it > 0 }?.let { hDp = maxOf(hDp, it) }
        }
        val d = min(ctx.resources.displayMetrics.density, 2f)
        val inner = (wDp - 12).coerceAtLeast(200)
        val lcdW = (inner - 6) * 0.42f
        // Small / Medium are fixed sizes and never depend on what the launcher reports
        // (some launchers report a smaller height than they show). The right-hand column
        // needs 66dp, so the display is never shorter than that.
        // Large fills the widget: everything except the LCD row takes about 110dp.
        val lcdH = if (size == 0) LCD_SMALL else LCD_MEDIUM
        val sliders = (inner - 62).toFloat()
        // Title box: right column minus its 4dp side padding. Bold monospace at 11dp is ~6.7dp per char.
        val titleBox = (inner - 6) * 0.58f - 8
        val titleChars = (titleBox / 6.9f).toInt().coerceAtLeast(8)
        return Geo(
            titleChars, lcdH, d,
            (lcdW * d).toInt(), (lcdH * d).toInt(),
            (sliders * 0.62f * d).toInt(), (sliders * 0.38f * d).toInt(),
            (inner * d).toInt(), (16 * d).toInt(), (14 * d).toInt(),
        )
    }

    // ------------------------------------------------------- views

    private fun build(ctx: Context, c: PlayerController, id: Int, full: Boolean): RemoteViews {
        val s = skinFor(c.skin)
        if (s.isReel) return buildTape(ctx, c, s, id, full)
        if (s.isVinyl) return buildVinyl(ctx, c, s, id, full)
        val rv = RemoteViews(ctx.packageName, R.layout.widget_player)
        val g = geometry(ctx, id, c.widgetLcd)
        val art = artMode(ctx)

        rv.setImageViewBitmap(R.id.w_lcd, WidgetRenderer.lcd(c, s, g.lcdW, g.lcdH, g.d, art))
        if (Build.VERSION.SDK_INT >= 31) {
            // Set the display height explicitly too, rather than relying only on the bitmap size
            rv.setViewLayoutHeight(R.id.w_lcd, g.lcdDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
        // Clock as plain text on top of the LCD picture (sized/placed like the picture's own clock)
        val clock = WidgetRenderer.clockText(c)
        val availDp = g.lcdW / g.d - 10f - 8f - 5f
        val tsDp = min(g.lcdDp * 0.36f, availDp / (clock.length * 0.6f))
        rv.setTextViewText(R.id.w_clock, clock)
        rv.setTextViewTextSize(R.id.w_clock, TypedValue.COMPLEX_UNIT_DIP, tsDp)
        rv.setTextColor(R.id.w_clock, (if (c.playState == PlayState.STOPPED) s.lcdDim else s.lcdText).toArgb())
        rv.setViewPadding(R.id.w_clock, (18 * g.d).toInt(), (5 * g.d).toInt(), 0, 0)
        val radio = c.currentTrack?.isStream == true
        val pos = when {
            radio -> com.retroplay.player.player.RadioSweep.fraction(
                c.currentTrack, c.playState == com.retroplay.player.player.PlayState.PLAYING)
            c.durationMs > 0 -> c.positionMs.toFloat() / c.durationMs
            else -> 0f
        }
        val seekFill = if (s.monoBars) s.volumeFill.toArgb() else 0xFFFFF59D.toInt()
        rv.setImageViewBitmap(R.id.w_seek, WidgetRenderer.slider(s, pos, seekFill, false, g.seekW, g.seekH, g.d, gradient = !s.monoBars))
        if (!full) return rv

        val volFill = if (s.rainbowVolume) volumeColor(c.volume) else s.volumeFill.toArgb()
        rv.setImageViewBitmap(R.id.w_vol, WidgetRenderer.slider(s, c.volume, volFill, false, g.volW, g.barH, g.d))
        rv.setImageViewBitmap(
            R.id.w_bal,
            WidgetRenderer.slider(s, (c.balance + 1f) / 2f, (if (s.monoBars) s.volumeFill.toArgb() else if (c.balance == 0f) 0xFF33C24A.toInt() else 0xFFE53935.toInt()), true, g.balW, g.barH, g.d),
        )

        // ---- skin
        val res = when (s.id) {
            com.retroplay.player.player.SkinId.CLASSIC -> intArrayOf(R.drawable.widget_btn_classic, R.drawable.widget_lcd_classic,
                R.drawable.widget_face_classic, R.drawable.widget_title_classic, R.drawable.widget_stripes_classic)
            com.retroplay.player.player.SkinId.MODERN -> intArrayOf(R.drawable.widget_btn_modern, R.drawable.widget_lcd_modern,
                R.drawable.widget_face_modern, R.drawable.widget_title_modern, R.drawable.widget_stripes_modern)
            com.retroplay.player.player.SkinId.GRAPHITE -> intArrayOf(R.drawable.widget_btn_graphite, R.drawable.widget_lcd_graphite,
                R.drawable.widget_face_graphite, R.drawable.widget_title_graphite, R.drawable.widget_stripes_graphite)
            com.retroplay.player.player.SkinId.VINYL, com.retroplay.player.player.SkinId.REEL_SILVER,
            com.retroplay.player.player.SkinId.REEL_NIGHT, com.retroplay.player.player.SkinId.CASSETTE_CLEAR,
            com.retroplay.player.player.SkinId.CASSETTE_MIX -> intArrayOf(R.drawable.widget_btn_vinyl, R.drawable.widget_lcd_vinyl,
                R.drawable.widget_face_vinyl, R.drawable.widget_title_vinyl, R.drawable.widget_stripes_vinyl)
        }
        val btnBg = res[0]
        val lcdBg = res[1]
        rv.setInt(R.id.w_root, "setBackgroundResource", res[2])
        rv.setInt(R.id.w_title, "setBackgroundResource", res[3])
        val stripes = res[4]
        rv.setInt(R.id.w_stripe1, "setBackgroundResource", stripes)
        rv.setInt(R.id.w_stripe2, "setBackgroundResource", stripes)
        intArrayOf(R.id.w_lcd, R.id.w_marquee_box, R.id.w_kbps, R.id.w_khz).forEach {
            rv.setInt(it, "setBackgroundResource", lcdBg)
        }
        BUTTONS.forEach { rv.setInt(it, "setBackgroundResource", btnBg) }
        rv.setTextColor(R.id.w_menu, s.titleText.toArgb())
        rv.setTextColor(R.id.w_title_text, s.titleText.toArgb())
        val label = s.labelText.toArgb()
        intArrayOf(R.id.w_kbps_l, R.id.w_khz_l, R.id.w_vol_l, R.id.w_bal_l).forEach { rv.setTextColor(it, label) }

        // ---- text
        rv.removeAllViews(R.id.w_title_flip)
        titlePieces(marqueeText(c, upper = true).substringBefore("   ***").trim(), g.titleChars).forEach { piece ->
            val t = RemoteViews(ctx.packageName, R.layout.widget_title_piece)
            t.setTextViewText(R.id.w_piece, piece)
            t.setTextColor(R.id.w_piece, s.lcdText.toArgb())
            rv.addView(R.id.w_title_flip, t)
        }
        rv.setTextViewText(R.id.w_kbps, c.info?.kbps?.takeIf { it > 0 }?.toString() ?: "")
        rv.setTextViewText(R.id.w_khz, c.info?.khz?.takeIf { it > 0 }?.toString() ?: "")
        rv.setTextColor(R.id.w_kbps, s.lcdText.toArgb())
        rv.setTextColor(R.id.w_khz, s.lcdText.toArgb())
        rv.setTextViewText(
            R.id.w_stereo,
            when (c.info?.stereo) { true -> "stereo"; false -> "mono"; null -> "" },
        )
        rv.setTextColor(R.id.w_stereo, label)

        // ---- toggles with LEDs (the row is hidden in Small)
        rv.setViewVisibility(R.id.w_toggles, if (c.widgetLcd == 0) View.GONE else View.VISIBLE)
        led(rv, s, R.id.w_eq_led, c.eqOn)
        led(rv, s, R.id.w_pl_led, c.showPl)
        led(rv, s, R.id.w_art_led, art)
        led(rv, s, R.id.w_ml_led, false)
        led(rv, s, R.id.w_shuf_led, c.shuffleOn)
        led(rv, s, R.id.w_rep_led, c.repeatOn)
        intArrayOf(R.id.w_eq_text, R.id.w_pl_text, R.id.w_art_text, R.id.w_ml_text, R.id.w_shuf_text)
            .forEach { rv.setTextColor(it, s.btnText.toArgb()) }
        rv.setInt(R.id.w_rep_icon, "setColorFilter", (if (c.repeatOn) s.activeGlyph else s.btnText).toArgb())

        // ---- transport: the button matching the state is lit green
        val st = c.playState
        val hasTrack = c.currentTrack != null
        transport(rv, s, R.id.w_prev_icon, R.id.w_prev_led, false)
        transport(rv, s, R.id.w_play_icon, R.id.w_play_led, st == PlayState.PLAYING)
        transport(rv, s, R.id.w_pause_icon, R.id.w_pause_led, st == PlayState.PAUSED)
        transport(rv, s, R.id.w_stop_icon, R.id.w_stop_led, st == PlayState.STOPPED && hasTrack)
        transport(rv, s, R.id.w_next_icon, R.id.w_next_led, false)
        transport(rv, s, R.id.w_eject_icon, R.id.w_eject_led, false)

        // ---- clicks
        rv.setOnClickPendingIntent(R.id.w_prev, service(ctx, PlaybackService.ACTION_PREV, 11))
        rv.setOnClickPendingIntent(
            R.id.w_play,
            if (c.playlist.isEmpty()) activity(ctx, "files", 101) else service(ctx, PlaybackService.ACTION_PLAY, 12),
        )
        rv.setOnClickPendingIntent(R.id.w_pause, service(ctx, PlaybackService.ACTION_PAUSE, 13))
        rv.setOnClickPendingIntent(R.id.w_stop, service(ctx, PlaybackService.ACTION_STOP, 14))
        rv.setOnClickPendingIntent(R.id.w_next, service(ctx, PlaybackService.ACTION_NEXT, 15))
        rv.setOnClickPendingIntent(R.id.w_eject, activity(ctx, "files", 101))
        rv.setOnClickPendingIntent(R.id.w_menu, command(ctx, "size", 0, 204))
        rv.setOnClickPendingIntent(R.id.w_title_text, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.w_lcd, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.w_marquee_box, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.w_pl, activity(ctx, "playlist", 102))
        rv.setOnClickPendingIntent(R.id.w_ml, activity(ctx, "library", 103))
        rv.setOnClickPendingIntent(R.id.w_eq, command(ctx, "eq", 0, 200))
        rv.setOnClickPendingIntent(R.id.w_art, command(ctx, "art", 0, 201))
        rv.setOnClickPendingIntent(R.id.w_shuf, command(ctx, "shuffle", 0, 202))
        rv.setOnClickPendingIntent(R.id.w_rep, command(ctx, "repeat", 0, 203))
        VOL_ZONES.forEachIndexed { i, z -> rv.setOnClickPendingIntent(z, command(ctx, "vol", i, 300 + i)) }
        BAL_ZONES.forEachIndexed { i, z -> rv.setOnClickPendingIntent(z, command(ctx, "bal", i, 400 + i)) }
        SEEK_ZONES.forEachIndexed { i, z -> rv.setOnClickPendingIntent(z, command(ctx, "seek", i, 500 + i)) }
        return rv
    }

    // ------------------------------------------------------- RetroVinyl widget

    /** Widget size in dp as the launcher reports it (width, height). */
    private fun sizeDp(ctx: Context, id: Int): Pair<Int, Int> {
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val land = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val w = (if (land) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
            .takeIf { it > 0 } ?: 320
        val h = (if (land) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
            .takeIf { it > 0 } ?: 140
        return w to h
    }

    private var labelKey: Any? = null
    private var labelBmp: android.graphics.Bitmap? = null

    /** The cover for the record label, or the printed label (title / artist) when there is none. */
    private fun labelFor(c: PlayerController): android.graphics.Bitmap? {
        c.currentArt?.let { return it }
        val t = c.currentTrack
        val key = listOf(t?.uri, t?.title)
        if (key != labelKey || labelBmp == null) {
            labelBmp = runCatching { com.retroplay.player.ui.printedLabel(t, 360).asAndroidBitmap() }.getOrNull()
            labelKey = key
        }
        return labelBmp
    }

    /**
     * The record for the widget: grooves, the label turned to [angle] (so each frame differs while playing:
     * some launchers skip a picture identical to the last one) and a small tonearm, on the record while playing.
     */
    /** Width / height of the turntable picture: the record plus room for the tonearm on its right and top. */
    private const val DECK_ASPECT = 2.5f / 2.3f

    private fun vinylDisc(c: PlayerController, hPx: Int, angle: Float, frac: Float): android.graphics.Bitmap {
        val wPx = (hPx * DECK_ASPECT).roundToInt()
        val bmp = android.graphics.Bitmap.createBitmap(wPx, hPx, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val r = hPx / 2.3f
        val ctr = r * 1.06f          // record centre x
        val cty = r * 1.22f          // record centre y (the counterweight swings up when the arm is parked)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = AColor.argb(90, 0, 0, 0)
        cv.drawCircle(ctr + r * 0.03f, cty + r * 0.05f, r * 1.01f, p)
        val rec = com.retroplay.player.ui.recordBitmap(r.roundToInt()).asAndroidBitmap()
        cv.drawBitmap(rec, ctr - rec.width / 2f, cty - rec.height / 2f, null)
        val lr = r * 0.44f
        labelFor(c)?.let { lab ->
            cv.save()
            cv.rotate(angle, ctr, cty)
            cv.clipPath(android.graphics.Path().apply { addCircle(ctr, cty, lr, android.graphics.Path.Direction.CW) })
            val side = min(lab.width, lab.height)
            val src = android.graphics.Rect((lab.width - side) / 2, (lab.height - side) / 2, (lab.width + side) / 2, (lab.height + side) / 2)
            cv.drawBitmap(lab, src, android.graphics.RectF(ctr - lr, cty - lr, ctr + lr, cty + lr),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
            cv.restore()
        }
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = maxOf(1f, r / 120f)
        p.color = 0xFF14161C.toInt()
        cv.drawCircle(ctr, cty, lr, p)
        p.style = android.graphics.Paint.Style.FILL
        p.color = 0xFFDDE2EA.toInt()
        cv.drawCircle(ctr, cty, r * 0.035f, p)
        // the same curved tonearm as in the app (bearing, counterweight, S-arm, slotted headshell)
        val img = bmp.asImageBitmap()
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
            androidx.compose.ui.graphics.Canvas(img), androidx.compose.ui.geometry.Size(wPx.toFloat(), hPx.toFloat()),
        ) {
            drawWidgetArm(androidx.compose.ui.geometry.Offset(ctr, cty), r, c.playState == PlayState.PLAYING, frac)
        }
        return bmp
    }

    /** RetroVinyl widget: record left, song + round see-through buttons right (layout widget_vinyl). */
    private fun buildVinyl(ctx: Context, c: PlayerController, s: Skin, id: Int, full: Boolean): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_vinyl)
        val (wDp, hDp) = sizeDp(ctx, id)
        val d = min(ctx.resources.displayMetrics.density, 2.5f)
        // Turntable beside the song, the buttons row (56 dp) below: the picture takes at most 45 % of the width
        val discDp = min(hDp - 20 - 56, (wDp * 0.45f / DECK_ASPECT).toInt()).coerceIn(56, 200)
        val t = c.currentTrack
        val radio = t?.isStream == true
        val playing = c.playState == PlayState.PLAYING
        val angle = (c.positionMs / 1000f * 72f) % 360f
        val pos = when {
            radio -> com.retroplay.player.player.RadioSweep.fraction(t, playing)
            c.durationMs > 0 -> c.positionMs.toFloat() / c.durationMs
            else -> 0f
        }
        rv.setImageViewBitmap(R.id.wv_disc, vinylDisc(c, (discDp * d).toInt(), angle, if (radio) 0.3f else pos))
        if (Build.VERSION.SDK_INT >= 31) {
            rv.setViewLayoutWidth(R.id.wv_disc, discDp * DECK_ASPECT, TypedValue.COMPLEX_UNIT_DIP)
            rv.setViewLayoutHeight(R.id.wv_disc, discDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
        val seekW = ((wDp - 20 - discDp * DECK_ASPECT - 14).toInt().coerceAtLeast(60) * d).toInt()
        rv.setImageViewBitmap(R.id.wv_seek, WidgetRenderer.slider(s, pos, s.volumeFill.toArgb(), false, seekW, (12 * d).toInt(), d))
        if (!full) return rv

        rv.setTextViewText(R.id.wv_title, t?.let { it.title.ifBlank { it.display } } ?: "RetroVinyl")
        rv.setTextViewText(R.id.wv_artist, when {
            t == null -> "Tap to open your music"
            radio -> "Internet radio"
            else -> t.artist.ifBlank { t.album }
        })
        val inf = c.info
        rv.setTextViewText(R.id.wv_info, buildList {
            if (radio) add("LIVE RADIO")
            inf?.format?.takeIf { it.isNotEmpty() }?.let { add(it) }
            inf?.kbps?.takeIf { it > 0 }?.let { add("$it kbps") }
            inf?.khz?.takeIf { it > 0 }?.let { add("$it kHz") }
            if (inf != null) add(if (inf.stereo) "Stereo" else "Mono")
        }.joinToString("  |  "))
        rv.setImageViewResource(R.id.wv_play_icon, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        val gold = s.activeGlyph.toArgb()
        val white = s.btnText.toArgb()
        rv.setInt(R.id.wv_shuf_icon, "setColorFilter", if (c.shuffleOn) gold else white)
        rv.setInt(R.id.wv_rep_icon, "setColorFilter", if (c.repeatOn) gold else white)
        rv.setInt(R.id.wv_shuf, "setBackgroundResource", if (c.shuffleOn) R.drawable.widget_vinyl_round_on else R.drawable.widget_vinyl_round)
        rv.setInt(R.id.wv_rep, "setBackgroundResource", if (c.repeatOn) R.drawable.widget_vinyl_round_on else R.drawable.widget_vinyl_round)

        rv.setOnClickPendingIntent(R.id.wv_prev, service(ctx, PlaybackService.ACTION_PREV, 11))
        rv.setOnClickPendingIntent(R.id.wv_next, service(ctx, PlaybackService.ACTION_NEXT, 15))
        rv.setOnClickPendingIntent(
            R.id.wv_play,
            when {
                c.playlist.isEmpty() -> activity(ctx, "files", 101)
                playing -> service(ctx, PlaybackService.ACTION_PAUSE, 13)
                else -> service(ctx, PlaybackService.ACTION_PLAY, 12)
            },
        )
        rv.setOnClickPendingIntent(R.id.wv_shuf, command(ctx, "shuffle", 0, 202))
        rv.setOnClickPendingIntent(R.id.wv_rep, command(ctx, "repeat", 0, 203))
        rv.setOnClickPendingIntent(R.id.wv_disc, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.wv_title, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.wv_artist, activity(ctx, null, 100))
        return rv
    }

    // ------------------------------------------------------- RetroReel / RetroCassette widget

    /** Colours and key shapes of the tape widget for each skin. */
    private class TapeLook(
        val face: Int, val text: Int, val dim: Int, val accent: Int, val icon: Int,
        val key: Int, val playKey: Int, val playIcon: Int, val square: Boolean,
    ) {
        /** Light face (Silver, Clear Shell): darker tier colours and a light badge. */
        val light get() = square
    }

    private fun tapeLook(id: com.retroplay.player.player.SkinId) = when (id) {
        com.retroplay.player.player.SkinId.REEL_NIGHT -> TapeLook(
            R.drawable.widget_face_reel_night, 0xFFEEF8FF.toInt(), 0xFF8AA4B8.toInt(), 0xFF3FE0FF.toInt(), 0xFFDCE9F3.toInt(),
            R.drawable.widget_round_glass, R.drawable.widget_round_play_night, 0xFF3FE0FF.toInt(), false,
        )
        com.retroplay.player.player.SkinId.CASSETTE_CLEAR -> TapeLook(
            R.drawable.widget_face_cassette_clear, 0xFF1E1E22.toInt(), 0xFF5E5E66.toInt(), 0xFFE8402D.toInt(), 0xFF222222.toInt(),
            R.drawable.widget_key_silver, R.drawable.widget_key_silver, 0xFF222222.toInt(), true,
        )
        com.retroplay.player.player.SkinId.CASSETTE_MIX -> TapeLook(
            R.drawable.widget_face_cassette_mix, 0xFFFFFFFF.toInt(), 0xCCFFFFFF.toInt(), 0xFFFFD24A.toInt(), 0xFFFFFFFF.toInt(),
            R.drawable.widget_round_glass, R.drawable.widget_round_play_mix, 0xFF3A2400.toInt(), false,
        )
        else -> TapeLook(
            R.drawable.widget_face_reel_silver, 0xFF1E1F22.toInt(), 0xFF50545A.toInt(), 0xFFE0392A.toInt(), 0xFF222222.toInt(),
            R.drawable.widget_key_silver, R.drawable.widget_key_silver, 0xFF222222.toInt(), true,
        )
    }

    /**
     * RetroReel / RetroCassette widget (layout widget_tape, after the user's sketch): the reels with the tape and head,
     * or the cassette, on the left (drawn by the app's own code, turning while playing); the format, title and artist
     * beside it; the album and the controls underneath.
     */
    private fun buildTape(ctx: Context, c: PlayerController, s: Skin, id: Int, full: Boolean): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_tape)
        val (wDp, hDp) = sizeDp(ctx, id)
        val d = min(ctx.resources.displayMetrics.density, 2.5f)
        val asp = com.retroplay.player.ui.tapeWidgetAspect(s.id)
        // the picture beside the file details; the song line (26 dp) and the controls (46 dp) below
        val picDp = min(hDp - 20 - 52 - 26, (wDp * 0.52f / asp).toInt()).coerceIn(48, 240)
        rv.setImageViewBitmap(R.id.wt_deck, com.retroplay.player.ui.tapeWidgetPicture(ctx, c, labelFor(c), (picDp * d).toInt()))
        if (Build.VERSION.SDK_INT >= 31) {
            rv.setViewLayoutWidth(R.id.wt_deck, picDp * asp, TypedValue.COMPLEX_UNIT_DIP)
            rv.setViewLayoutHeight(R.id.wt_deck, picDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
        }
        if (!full) return rv

        val lk = tapeLook(s.id)
        val t = c.currentTrack
        val radio = t?.isStream == true
        val playing = c.playState == PlayState.PLAYING
        // the background as a picture, like the app's (launchers ignore a changed background on the root view)
        rv.setImageViewBitmap(R.id.wt_bg, tapeBackground(s.id, (wDp * d).toInt(), (hDp * d).toInt(), d, labelFor(c)))

        // right: the file type, its rate, and the quality (standard / lossless / hi-res)
        val inf = c.info
        rv.setTextViewText(R.id.wt_format, if (radio) "RADIO" else inf?.format.orEmpty())
        rv.setTextColor(R.id.wt_format, lk.accent)
        // two lines: bit depth and sample rate, then the bit rate
        val l1 = buildList {
            if (inf != null && inf.bits > 0) add("${inf.bits}-bit")
            inf?.khz?.takeIf { it > 0 }?.let { add("$it kHz") }
        }.joinToString(" · ")
        val l2 = inf?.kbps?.takeIf { it > 0 }?.let { "$it kbps" }.orEmpty()
        rv.setTextViewText(R.id.wt_rate, listOf(l1, l2).filter { it.isNotEmpty() }.joinToString("\n"))
        rv.setTextColor(R.id.wt_rate, lk.dim)
        val tier = com.retroplay.player.player.Fidelity.tier(inf)
        val tierText = when {
            tier != null -> "◆ " + tier.short
            radio -> "◆ LIVE STREAM"
            else -> ""
        }
        rv.setTextViewText(R.id.wt_tier, tierText)
        rv.setViewVisibility(R.id.wt_tier, if (tierText.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE)
        rv.setTextColor(R.id.wt_tier, tierColor(tier, lk.light))
        rv.setInt(R.id.wt_tier, "setBackgroundResource", if (lk.light) R.drawable.widget_tier_badge_light else R.drawable.widget_tier_badge)

        // above the controls: the song (title, then the artist dimmer)
        val title = t?.let { it.title.ifBlank { it.display } } ?: (if (s.isCassette) "RetroCassette" else "RetroReel")
        val artist = when {
            t == null -> "Tap to open your music"
            radio -> "Internet radio"
            else -> t.artist
        }
        val song = android.text.SpannableStringBuilder(title)
        song.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length, 0)
        song.setSpan(android.text.style.ForegroundColorSpan(lk.text), 0, title.length, 0)
        if (artist.isNotBlank()) {
            val st = song.length
            song.append("  ·  ").append(artist)
            song.setSpan(android.text.style.ForegroundColorSpan(lk.dim), st, song.length, 0)
        }
        rv.setTextViewText(R.id.wt_song, song)

        // keys: silver piano keys (Silver, Clear Shell) or round glass (Night, Mixtape)
        // round keys are a fixed-size circle picture (fitCenter), so they stay round however the launcher sizes the key
        val keys = listOf(R.id.wt_shuf to R.id.wt_shuf_disc, R.id.wt_prev to R.id.wt_prev_disc,
            R.id.wt_next to R.id.wt_next_disc, R.id.wt_rep to R.id.wt_rep_disc, R.id.wt_play to R.id.wt_play_disc)
        keys.forEach { (k, disc) ->
            val play = k == R.id.wt_play
            if (lk.square) {
                rv.setInt(k, "setBackgroundResource", lk.key)
                rv.setViewVisibility(disc, android.view.View.GONE)
                if (Build.VERSION.SDK_INT >= 31) {
                    rv.setViewLayoutWidth(k, if (play) 58f else 46f, TypedValue.COMPLEX_UNIT_DIP)
                    rv.setViewLayoutHeight(k, 38f, TypedValue.COMPLEX_UNIT_DIP)
                }
            } else {
                rv.setInt(k, "setBackgroundResource", 0)
                rv.setViewVisibility(disc, android.view.View.VISIBLE)
                rv.setImageViewResource(disc, if (play) lk.playKey else lk.key)
                if (Build.VERSION.SDK_INT >= 31) {
                    rv.setViewLayoutWidth(k, if (play) 50f else 44f, TypedValue.COMPLEX_UNIT_DIP)
                    rv.setViewLayoutHeight(k, if (play) 50f else 44f, TypedValue.COMPLEX_UNIT_DIP)
                }
            }
        }
        rv.setImageViewResource(R.id.wt_play_icon, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        rv.setInt(R.id.wt_play_icon, "setColorFilter", lk.playIcon)
        rv.setInt(R.id.wt_prev_icon, "setColorFilter", lk.icon)
        rv.setInt(R.id.wt_next_icon, "setColorFilter", lk.icon)
        rv.setInt(R.id.wt_shuf_icon, "setColorFilter", if (c.shuffleOn) lk.accent else lk.icon)
        rv.setInt(R.id.wt_rep_icon, "setColorFilter", if (c.repeatOn) lk.accent else lk.icon)

        rv.setOnClickPendingIntent(R.id.wt_prev, service(ctx, PlaybackService.ACTION_PREV, 11))
        rv.setOnClickPendingIntent(R.id.wt_next, service(ctx, PlaybackService.ACTION_NEXT, 15))
        rv.setOnClickPendingIntent(
            R.id.wt_play,
            when {
                c.playlist.isEmpty() -> activity(ctx, "files", 101)
                playing -> service(ctx, PlaybackService.ACTION_PAUSE, 13)
                else -> service(ctx, PlaybackService.ACTION_PLAY, 12)
            },
        )
        rv.setOnClickPendingIntent(R.id.wt_shuf, command(ctx, "shuffle", 0, 202))
        rv.setOnClickPendingIntent(R.id.wt_rep, command(ctx, "repeat", 0, 203))
        rv.setOnClickPendingIntent(R.id.wt_deck, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.wt_song, activity(ctx, null, 100))
        rv.setOnClickPendingIntent(R.id.wt_bg, activity(ctx, null, 100))
        return rv
    }

    /** The quality badge colour, like the app's (darker on the light faces). */
    private fun tierColor(t: com.retroplay.player.player.Tier?, light: Boolean): Int = when (t) {
        com.retroplay.player.player.Tier.HIRES -> if (light) 0xFFB07A00.toInt() else 0xFFFFC14D.toInt()
        com.retroplay.player.player.Tier.LOSSLESS -> if (light) 0xFF1E7FB8.toInt() else 0xFF7FD3FF.toInt()
        com.retroplay.player.player.Tier.HIGH -> if (light) 0xFF2E8B57.toInt() else 0xFF9BE3B0.toInt()
        com.retroplay.player.player.Tier.STANDARD -> if (light) 0xFF5E6470.toInt() else 0xFFD8DEE8.toInt()
        com.retroplay.player.player.Tier.LOW -> if (light) 0xFF6E7480.toInt() else 0xFFB0B6C0.toInt()
        null -> if (light) 0xFFC0502A.toInt() else 0xFFFF9E80.toInt()
    }

    /**
     * The tape widget's background, following the app: Silver brushed metal, Night dark navy with the cover faintly
     * behind and a blue glow, Clear Shell light grey with the cover glowing at the top, Mixtape the blurred cover
     * under a purple tint. Rounded corners and a thin edge.
     */
    private fun tapeBackground(id: com.retroplay.player.player.SkinId, wPx: Int, hPx: Int, d: Float, cover: android.graphics.Bitmap?): android.graphics.Bitmap {
        val w = wPx.coerceAtLeast(16)
        val h = hPx.coerceAtLeast(16)
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val rad = 18 * d
        val box = android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat())
        cv.clipPath(android.graphics.Path().apply { addRoundRect(box, rad, rad, android.graphics.Path.Direction.CW) })
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        fun vgrad(vararg cols: Int) {
            p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), cols, null, android.graphics.Shader.TileMode.CLAMP)
            cv.drawRect(box, p)
            p.shader = null
        }
        // the cover as a soft blur: an 8 x 8 copy stretched with filtering
        val haze = cover?.takeIf { !it.isRecycled }?.let {
            runCatching {
                val src = if (Build.VERSION.SDK_INT >= 26 && it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it
                android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createScaledBitmap(src, 32, 32, true), 8, 8, true)
            }.getOrNull()
        }
        fun drawHaze(dst: android.graphics.RectF, alpha: Int) {
            haze ?: return
            p.alpha = alpha
            cv.drawBitmap(haze, null, dst, p)
            p.alpha = 255
        }
        val edge: Int
        when (id) {
            com.retroplay.player.player.SkinId.REEL_NIGHT -> {
                vgrad(0xFF0B1322.toInt(), 0xFF04060B.toInt())
                val side = maxOf(w, h) * 1.2f
                drawHaze(android.graphics.RectF((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2), 46)
                p.shader = android.graphics.RadialGradient(w * 0.65f, h * 0.2f, maxOf(w, h) * 0.7f,
                    intArrayOf(0x592A5AA0, 0x002A5AA0), null, android.graphics.Shader.TileMode.CLAMP)
                cv.drawRect(box, p); p.shader = null
                edge = 0x663FE0FF
            }
            com.retroplay.player.player.SkinId.CASSETTE_MIX -> {
                vgrad(0xFF5B3A8C.toInt(), 0xFF2B1F3F.toInt())
                val side = maxOf(w, h) * 1.3f
                drawHaze(android.graphics.RectF((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2), 230)
                p.color = 0x521C1430; cv.drawRect(box, p)
                p.shader = android.graphics.LinearGradient(0f, h * 0.4f, 0f, h.toFloat(), 0x001C1430, 0x8C1C1430.toInt(), android.graphics.Shader.TileMode.CLAMP)
                cv.drawRect(box, p); p.shader = null
                edge = 0x59FFD24A
            }
            com.retroplay.player.player.SkinId.CASSETTE_CLEAR -> {
                val base = 0xFFE6E3DE.toInt()
                vgrad(0xFFF0EDE8.toInt(), base)
                drawHaze(android.graphics.RectF(-w * 0.35f, -h * 0.25f, w * 1.35f, h * 0.75f), 150)
                p.shader = android.graphics.LinearGradient(0f, h * 0.25f, 0f, h * 0.8f, base and 0x00FFFFFF, base, android.graphics.Shader.TileMode.CLAMP)
                cv.drawRect(box, p); p.shader = null
                edge = 0xFFB0B4BA.toInt()
            }
            else -> {
                vgrad(0xFFDCDEE1.toInt(), 0xFFCDD0D4.toInt(), 0xFFB9BCC1.toInt())
                // fine brush lines
                p.strokeWidth = maxOf(1f, d * 0.5f)
                val rnd = java.util.Random(7)
                var y = 0f
                while (y < h) {
                    p.color = if (rnd.nextBoolean()) 0x14FFFFFF else 0x0F000000
                    cv.drawLine(0f, y, w.toFloat(), y, p)
                    y += d * (1.2f + rnd.nextFloat() * 1.6f)
                }
                edge = 0xFF8C9096.toInt()
            }
        }
        p.style = android.graphics.Paint.Style.STROKE
        p.strokeWidth = d
        p.color = edge
        cv.drawRoundRect(android.graphics.RectF(d / 2, d / 2, w - d / 2, h - d / 2), rad, rad, p)
        return bmp
    }

    /** Splits the title into pieces of at most [max] chars, breaking at spaces where possible. */
    private fun titlePieces(text: String, max: Int): List<String> {
        if (text.length <= max) return listOf(text)
        val out = ArrayList<String>()
        var line = StringBuilder()
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            var wd = word
            while (wd.length > max) { // a single word longer than the box
                if (line.isNotEmpty()) { out += line.toString(); line = StringBuilder() }
                out += wd.take(max)
                wd = wd.drop(max)
            }
            if (line.isEmpty()) line.append(wd)
            else if (line.length + 1 + wd.length <= max) line.append(' ').append(wd)
            else { out += line.toString(); line = StringBuilder(wd) }
        }
        if (line.isNotEmpty()) out += line.toString()
        return out.ifEmpty { listOf(text.take(max)) }
    }

    private fun led(rv: RemoteViews, s: Skin, id: Int, on: Boolean) {
        rv.setImageViewResource(id, if (s.isClassic) R.drawable.widget_led_square else R.drawable.widget_led_round)
        rv.setInt(id, "setColorFilter", (if (on) s.ledOn else s.ledOff).toArgb())
    }

    private fun transport(rv: RemoteViews, s: Skin, icon: Int, ledId: Int, active: Boolean) {
        rv.setInt(icon, "setColorFilter", (if (active) s.activeGlyph else s.btnText).toArgb())
        rv.setViewVisibility(ledId, if (active) View.VISIBLE else View.GONE)
        if (active) led(rv, s, ledId, true)
    }

    private fun stereoText(stereo: Boolean?, color: Int): CharSequence {
        val dim = AColor.argb(77, AColor.red(color), AColor.green(color), AColor.blue(color))
        val b = SpannableStringBuilder()
        fun part(t: String, on: Boolean) {
            val start = b.length
            b.append(t)
            b.setSpan(ForegroundColorSpan(if (on) color else dim), start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        part("mono ", stereo == false)
        part("stereo", stereo == true)
        return b
    }

    private fun volumeColor(v: Float): Int = when {
        v < 0.5f -> lerp(Color(0xFF2DB84A), Color(0xFFE8A33A), v / 0.5f)
        else -> lerp(Color(0xFFE8A33A), Color(0xFFE0402A), (v - 0.5f) / 0.5f)
    }.toArgb()

    // ------------------------------------------------------- intents

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun service(ctx: Context, action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(ctx, code, Intent(ctx, PlaybackService::class.java).setAction(action), FLAGS)

    private fun command(ctx: Context, cmd: String, arg: Int, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, RetroPlayWidget::class.java)
                .setAction(RetroPlayWidget.ACTION_CMD)
                .putExtra(RetroPlayWidget.EXTRA_CMD, cmd)
                .putExtra(RetroPlayWidget.EXTRA_ARG, arg),
            FLAGS,
        )

    private fun activity(ctx: Context, open: String?, code: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, code,
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { if (open != null) putExtra(MainActivity.EXTRA_OPEN, open) },
            FLAGS,
        )
}
