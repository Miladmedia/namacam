package ir.miladmedia.namacam.processing

import android.graphics.Bitmap

object HistogramAnalyzer {
    fun computeLumaBins(bmp: Bitmap, binsCount: Int = 32): FloatArray {
        val bins = FloatArray(binsCount)
        val w = bmp.width
        val h = bmp.height
        val stepX = (w / 48).coerceAtLeast(1)
        val stepY = (h / 48).coerceAtLeast(1)
        var samples = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val idx = (lum * (binsCount - 1)).toInt().coerceIn(0, binsCount - 1)
                bins[idx] += 1f
                samples++
                x += stepX
            }
            y += stepY
        }
        val maxVal = bins.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (i in bins.indices) bins[i] /= maxVal
        return bins
    }
}
