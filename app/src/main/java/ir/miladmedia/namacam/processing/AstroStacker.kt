package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import kotlin.math.max

class AstroStacker {
    private var width = 0
    private var height = 0
    private var accumR: LongArray? = null
    private var accumG: LongArray? = null
    private var accumB: LongArray? = null
    private var frameCount = 0

    fun addFrame(bmp: Bitmap) {
        if (accumR == null) {
            width = bmp.width
            height = bmp.height
            val n = width * height
            accumR = LongArray(n)
            accumG = LongArray(n)
            accumB = LongArray(n)
        }
        val scaled = if (bmp.width == width && bmp.height == height) bmp else Bitmap.createScaledBitmap(bmp, width, height, true)
        val pix = IntArray(width * height)
        scaled.getPixels(pix, 0, width, 0, 0, width, height)
        val rA = accumR!!; val gA = accumG!!; val bA = accumB!!
        for (i in pix.indices) {
            val p = pix[i]
            rA[i] += ((p shr 16) and 0xFF).toLong()
            gA[i] += ((p shr 8) and 0xFF).toLong()
            bA[i] += (p and 0xFF).toLong()
        }
        frameCount++
    }

    fun finish(): Bitmap? {
        val rA = accumR ?: return null
        val gA = accumG ?: return null
        val bA = accumB ?: return null
        val count = max(1, frameCount)
        val out = IntArray(width * height)
        for (i in out.indices) {
            val r = ((rA[i] / count) * 1.15f).toInt().coerceIn(0, 255)
            val g = ((gA[i] / count) * 1.15f).toInt().coerceIn(0, 255)
            val b = ((bA[i] / count) * 1.18f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, width, 0, 0, width, height)
        return bmp
    }
}
