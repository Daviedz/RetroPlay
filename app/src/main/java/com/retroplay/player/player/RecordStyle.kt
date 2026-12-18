package com.retroplay.player.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File

/** RetroVinyl: what the record looks like around its label (the label is always the album cover). */
enum class RecordStyle(val label: String) {
    BLACK("Black"),
    BLUR("Cover blur"),
    COLOR("Colour"),
    PHOTO("My photo"),
}

object RecordPhoto {
    private const val SIDE = 1024

    const val RECORD = "record_photo.jpg"
    /** RetroReel: its own picture for the reels. */
    const val REEL = "reel_photo.jpg"

    fun file(ctx: Context, name: String = RECORD) = File(ctx.filesDir, name)

    /**
     * Copies the chosen picture into the app (a square from its middle, 1024 px), so it stays after the gallery
     * permission is gone. Camera photos are turned upright on Android 9+ (ImageDecoder reads the orientation).
     */
    fun import(ctx: Context, uri: Uri, name: String = RECORD): Boolean {
        val src: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                val m = minOf(info.size.width, info.size.height)
                if (m > SIDE * 2) {
                    val k = m / (SIDE * 2f)
                    d.setTargetSize((info.size.width / k).toInt(), (info.size.height / k).toInt())
                }
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= SIDE) sample *= 2
            ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return false
        }
        val m = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - m) / 2, (src.height - m) / 2, m, m)
        val out = if (m > SIDE) Bitmap.createScaledBitmap(sq, SIDE, SIDE, true) else sq
        val tmp = File(ctx.filesDir, "$name.tmp")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return tmp.renameTo(file(ctx, name)) || run { tmp.copyTo(file(ctx, name), overwrite = true); tmp.delete(); true }
    }

    fun load(ctx: Context, name: String = RECORD): Bitmap? = file(ctx, name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
}
