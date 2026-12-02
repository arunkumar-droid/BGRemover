package com.example.bgremover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.IOException
import kotlin.math.max

object ImageUtil {

    const val MODE_ALPHA = 0
    const val MODE_WHITE = 1
    const val MODE_BLACK = 2

    /** Photo load karta hai, bahut badi ho to chhoti karta hai, EXIF rotation theek karta hai. */
    fun decode(ctx: Context, uri: Uri, maxSide: Int = 2048): Bitmap {
        val cr = ctx.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = cr.openInputStream(uri) ?: throw IOException("Photo khul nahi payi")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Ye image file nahi lag rahi")

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IOException("Photo decode nahi hui")

        val longSide = max(bmp.width, bmp.height)
        if (longSide > maxSide) {
            val scale = maxSide.toFloat() / longSide
            val nw = (bmp.width * scale).toInt().coerceAtLeast(1)
            val nh = (bmp.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true)
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }

        val degrees = try {
            cr.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            0f
        }
        if (degrees != 0f) {
            val m = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated
        }
        return bmp
    }

    /**
     * Alpha mask se final image banata hai.
     *  ALPHA: transparent background (PNG me save hota hai)
     *  WHITE / BLACK: soft edges ke saath rang bhar deta hai
     *     final = pixel * alpha + bg * (1 - alpha)
     */
    fun compose(srcPx: IntArray, alpha: IntArray, w: Int, h: Int, mode: Int): Bitmap {
        val out = IntArray(srcPx.size)
        val bg = if (mode == MODE_WHITE) 255 else 0
        for (i in out.indices) {
            val a = alpha[i]
            val p = srcPx[i]
            if (mode == MODE_ALPHA) {
                out[i] = (a shl 24) or (p and 0x00FFFFFF)
            } else {
                val ia = 255 - a
                val r = (((p shr 16) and 0xFF) * a + bg * ia + 127) / 255
                val g = (((p shr 8) and 0xFF) * a + bg * ia + 127) / 255
                val b = ((p and 0xFF) * a + bg * ia + 127) / 255
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}