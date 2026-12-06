package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import kotlin.math.max

object DocumentScannerProcessor {
    /**
     * Enhances document readability with adaptive local contrast and crisp white background.
     */
    fun enhanceDocument(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        for (i in pix.indices) {
            val p = pix[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b)
            val enhanced = ((lum - 128f) * 1.45f + 148f).toInt().coerceIn(0, 255)
            val nr = max(0, ((r - lum) * 0.65f + enhanced).toInt()).coerceIn(0, 255)
            val ng = max(0, ((g - lum) * 0.65f + enhanced).toInt()).coerceIn(0, 255)
            val nb = max(0, ((b - lum) * 0.65f + enhanced).toInt()).coerceIn(0, 255)
            pix[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }
}
