package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import kotlin.math.pow

object HdrProcessor {
    /**
     * GCam-inspired 3-bracket exposure fusion (Underexposed / Normal / Overexposed).
     */
    fun processBracketedExposures(
        under: Bitmap,
        normal: Bitmap,
        over: Bitmap
    ): Bitmap {
        val w = normal.width
        val h = normal.height
        val uBmp = if (under.width == w && under.height == h) under else Bitmap.createScaledBitmap(under, w, h, true)
        val oBmp = if (over.width == w && over.height == h) over else Bitmap.createScaledBitmap(over, w, h, true)

        val pU = IntArray(w * h)
        val pN = IntArray(w * h)
        val pO = IntArray(w * h)
        uBmp.getPixels(pU, 0, w, 0, 0, w, h)
        normal.getPixels(pN, 0, w, 0, 0, w, h)
        oBmp.getPixels(pO, 0, w, 0, 0, w, h)

        val out = IntArray(w * h)
        for (i in out.indices) {
            val cu = pU[i]; val cn = pN[i]; val co = pO[i]
            val rN = ((cn shr 16) and 0xFF) / 255f
            val gN = ((cn shr 8) and 0xFF) / 255f
            val bN = (cn and 0xFF) / 255f
            val lumN = 0.299f * rN + 0.587f * gN + 0.114f * bN

            // Weight highlights toward underexposed, shadows toward overexposed
            val wOver = ((1f - lumN).coerceIn(0f, 1f)).pow(1.8f) * 0.55f
            val wUnder = (lumN.coerceIn(0f, 1f)).pow(1.8f) * 0.55f
            val wNorm = (1f - wOver - wUnder).coerceAtLeast(0.25f)
            val wSum = wOver + wUnder + wNorm

            val r = ((((cu shr 16) and 0xFF) * wUnder + ((cn shr 16) and 0xFF) * wNorm + ((co shr 16) and 0xFF) * wOver) / wSum).toInt().coerceIn(0, 255)
            val g = ((((cu shr 8) and 0xFF) * wUnder + ((cn shr 8) and 0xFF) * wNorm + ((co shr 8) and 0xFF) * wOver) / wSum).toInt().coerceIn(0, 255)
            val b = (((cu and 0xFF) * wUnder + (cn and 0xFF) * wNorm + (co and 0xFF) * wOver) / wSum).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        res.setPixels(out, 0, w, 0, 0, w, h)
        return res
    }
}
