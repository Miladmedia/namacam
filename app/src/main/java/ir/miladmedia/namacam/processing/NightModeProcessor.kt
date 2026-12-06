package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import kotlin.math.pow

object NightModeProcessor {
    fun processNightFrames(frames: List<Bitmap>): Bitmap {
        if (frames.isEmpty()) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        if (frames.size == 1) return frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val count = frames.size
        val rAcc = IntArray(w * h)
        val gAcc = IntArray(w * h)
        val bAcc = IntArray(w * h)
        val buf = IntArray(w * h)

        for (bmp in frames) {
            val aligned = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
            aligned.getPixels(buf, 0, w, 0, 0, w, h)
            for (i in buf.indices) {
                val p = buf[i]
                rAcc[i] += (p shr 16) and 0xFF
                gAcc[i] += (p shr 8) and 0xFF
                bAcc[i] += p and 0xFF
            }
        }

        // Average + gentle Night Sight gamma boost
        for (i in buf.indices) {
            val rf = (rAcc[i].toFloat() / count / 255f).pow(0.84f) * 255f
            val gf = (gAcc[i].toFloat() / count / 255f).pow(0.84f) * 255f
            val bf = (bAcc[i].toFloat() / count / 255f).pow(0.84f) * 255f
            buf[i] = (0xFF shl 24) or
                (rf.toInt().coerceIn(0, 255) shl 16) or
                (gf.toInt().coerceIn(0, 255) shl 8) or
                bf.toInt().coerceIn(0, 255)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(buf, 0, w, 0, 0, w, h)
        return out
    }
}
