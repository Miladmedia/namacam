package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import kotlin.math.max

object PanoramaProcessor {
    /**
     * Stitches sequentially auto-captured frames with smooth feathered overlap blending.
     */
    fun stitchFrames(frames: List<Bitmap>, overlapFraction: Float = 0.28f): Bitmap {
        if (frames.isEmpty()) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        if (frames.size == 1) return frames.first()

        val targetH = frames.first().height.coerceAtMost(1600)
        val resized = frames.map { f ->
            if (f.height == targetH) f else {
                val tw = (f.width * (targetH.toFloat() / f.height)).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(f, tw, targetH, true)
            }
        }

        val frameW = resized.first().width
        val overlapW = (frameW * overlapFraction).toInt().coerceIn(16, frameW / 2)
        val stepW = max(1, frameW - overlapW)
        val totalW = frameW + (resized.size - 1) * stepW

        val outPixels = IntArray(totalW * targetH)
        val firstPix = IntArray(frameW * targetH)
        resized.first().getPixels(firstPix, 0, frameW, 0, 0, frameW, targetH)
        for (y in 0 until targetH) {
            System.arraycopy(firstPix, y * frameW, outPixels, y * totalW, frameW)
        }

        val curPix = IntArray(frameW * targetH)
        for (idx in 1 until resized.size) {
            val bmp = resized[idx]
            val bw = bmp.width
            if (bw != frameW) continue
            bmp.getPixels(curPix, 0, bw, 0, 0, bw, targetH)
            val startX = idx * stepW

            for (y in 0 until targetH) {
                val outRow = y * totalW
                val curRow = y * bw
                for (x in 0 until bw) {
                    val dstX = startX + x
                    if (dstX >= totalW) break
                    if (x < overlapW) {
                        val alpha = x.toFloat() / overlapW.toFloat()
                        val p1 = outPixels[outRow + dstX]
                        val p2 = curPix[curRow + x]
                        val r = (((p1 shr 16) and 0xFF) * (1f - alpha) + ((p2 shr 16) and 0xFF) * alpha).toInt()
                        val g = (((p1 shr 8) and 0xFF) * (1f - alpha) + ((p2 shr 8) and 0xFF) * alpha).toInt()
                        val b = ((p1 and 0xFF) * (1f - alpha) + (p2 and 0xFF) * alpha).toInt()
                        outPixels[outRow + dstX] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    } else {
                        outPixels[outRow + dstX] = curPix[curRow + x]
                    }
                }
            }
        }

        val result = Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, totalW, 0, 0, totalW, targetH)
        return result
    }
}
