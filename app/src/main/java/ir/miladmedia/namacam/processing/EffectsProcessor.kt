package ir.miladmedia.namacam.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import ir.miladmedia.namacam.model.ColorProfile
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object EffectsProcessor {

    /**
     * Applies the selected ColorProfile + optional GCam shadow lift to a captured Bitmap,
     * matching the live OpenGL ES shader pipeline.
     */
    fun applyColorProfile(src: Bitmap, profile: ColorProfile, shadowLiftExtra: Float = 0f): Bitmap {
        if (profile == ColorProfile.NONE && shadowLiftExtra <= 0.01f) return src
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val sat = profile.saturation
        val con = profile.contrast
        val warmth = profile.warmth
        val tint = profile.tint
        val shadows = (profile.shadowsLift + shadowLiftExtra).coerceIn(0f, 0.35f)
        val highlights = profile.highlightsRoll
        val tealOrange = profile.tealOrange
        val vig = profile.vignette
        val mono = profile.monoMode

        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val maxDist = hypot(halfW, halfH).coerceAtLeast(1f)

        for (y in 0 until h) {
            val rowOffset = y * w
            val dy = (y - halfH) / maxDist
            for (x in 0 until w) {
                val idx = rowOffset + x
                val px = pixels[idx]
                var r = ((px shr 16) and 0xFF) / 255f
                var g = ((px shr 8) and 0xFF) / 255f
                var b = (px and 0xFF) / 255f

                val lum = 0.299f * r + 0.587f * g + 0.114f * b

                // Shadows lift & highlights roll-off
                val sLift = shadows * (1f - lum) * (1f - lum)
                val hRoll = highlights * lum * lum * 0.25f
                r += sLift - hRoll
                g += sLift - hRoll
                b += sLift - hRoll

                // Warmth & Tint
                r += warmth * 0.12f
                b -= warmth * 0.12f
                g -= tint * 0.10f

                // Hollywood Teal & Orange
                if (tealOrange > 0.01f) {
                    val sw = (1f - smoothstep(0f, 0.55f, lum)) * tealOrange * 0.45f
                    val hw = smoothstep(0.35f, 1f, lum) * tealOrange * 0.35f
                    r = lerp(r, r - 0.10f, sw)
                    g = lerp(g, g + 0.15f, sw)
                    b = lerp(b, b + 0.24f, sw)
                    r = lerp(r, r + 0.28f, hw)
                    g = lerp(g, g + 0.10f, hw)
                    b = lerp(b, b - 0.08f, hw)
                }

                // Contrast
                r = (r - 0.5f) * con + 0.5f
                g = (g - 0.5f) * con + 0.5f
                b = (b - 0.5f) * con + 0.5f

                // Saturation
                val gray = 0.299f * r + 0.587f * g + 0.114f * b
                r = lerp(gray, r, sat)
                g = lerp(gray, g, sat)
                b = lerp(gray, b, sat)

                when (mono) {
                    1 -> { r = gray; g = gray; b = gray }
                    2 -> { r = gray * 1.12f; g = gray * 0.94f; b = gray * 0.72f }
                    3 -> { r *= 0.70f; g *= 1.12f; b *= 0.85f }
                }

                if (vig > 0.01f) {
                    val dx = (x - halfW) / maxDist
                    val d = sqrt(dx * dx + dy * dy)
                    val vFactor = 1f - smoothstep(0.35f, 0.85f, d) * vig
                    r *= vFactor
                    g *= vFactor
                    b *= vFactor
                }

                val ri = (r * 255f).toInt().coerceIn(0, 255)
                val gi = (g * 255f).toInt().coerceIn(0, 255)
                val bi = (b * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Fast subject-centered Portrait Bokeh designed for speed on Redmi A3 & Redmi Note 13.
     * Uses downsampled box blur + radial/edge-preserving subject mask.
     */
    fun applyPortraitBlur(
        src: Bitmap,
        strength: Float,
        focusX: Float = 0.5f,
        focusY: Float = 0.42f
    ): Bitmap {
        if (strength <= 0.02f) return src
        val w = src.width
        val h = src.height

        // Downscale 4x for ultra-fast creamy bokeh
        val dw = max(1, w / 4)
        val dh = max(1, h / 4)
        val small = Bitmap.createScaledBitmap(src, dw, dh, true)
        val radius = (3 + (strength * 14f).toInt()).coerceIn(3, 18)
        val blurredSmall = fastBoxBlur(small, radius)
        val blurredFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        if (small != src) small.recycle()
        blurredSmall.recycle()

        val sharpPixels = IntArray(w * h)
        val blurPixels = IntArray(w * h)
        src.getPixels(sharpPixels, 0, w, 0, 0, w, h)
        blurredFull.getPixels(blurPixels, 0, w, 0, 0, w, h)
        blurredFull.recycle()

        val cx = focusX * w
        val cy = focusY * h
        val normDim = min(w, h).toFloat().coerceAtLeast(1f)

        for (y in 0 until h) {
            val row = y * w
            val dy = (y - cy) / (normDim * 1.15f)
            for (x in 0 until w) {
                val idx = row + x
                val dx = (x - cx) / (normDim * 0.85f)
                val dist = sqrt(dx * dx + dy * dy)
                val mask = (smoothstep(0.22f, 0.58f, dist) * strength).coerceIn(0f, 1f)
                if (mask <= 0.01f) continue

                val sp = sharpPixels[idx]
                val bp = blurPixels[idx]

                val sr = (sp shr 16) and 0xFF
                val sg = (sp shr 8) and 0xFF
                val sb = sp and 0xFF

                val br = (bp shr 16) and 0xFF
                val bg = (bp shr 8) and 0xFF
                val bb = bp and 0xFF

                // Subtle edge preservation near subject boundary
                val diff = (abs(sr - br) + abs(sg - bg) + abs(sb - bb)) / 765f
                val effectiveMask = if (dist < 0.42f && diff > 0.18f) mask * 0.45f else mask

                val r = (sr + (br - sr) * effectiveMask).toInt().coerceIn(0, 255)
                val g = (sg + (bg - sg) * effectiveMask).toInt().coerceIn(0, 255)
                val b = (sb + (bb - sb) * effectiveMask).toInt().coerceIn(0, 255)
                sharpPixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(sharpPixels, 0, w, 0, 0, w, h)
        return out
    }

    fun applyCinemaLetterbox(src: Bitmap, ratio: Float): Bitmap {
        if (ratio <= 1.80f) return src
        val w = src.width
        val h = src.height
        val currentRatio = w.toFloat() / h.toFloat().coerceAtLeast(1f)
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint().apply { color = Color.BLACK }
        if (currentRatio < ratio) {
            val targetH = (w / ratio).toInt()
            val bar = ((h - targetH) / 2f).coerceAtLeast(0f)
            canvas.drawRect(0f, 0f, w.toFloat(), bar, paint)
            canvas.drawRect(0f, h - bar, w.toFloat(), h.toFloat(), paint)
        }
        return out
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val div = radius * 2 + 1

        // Horizontal pass
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -radius..radius) {
                val p = pix[row + k.coerceIn(0, w - 1)]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val pOut = pix[row + (x - radius).coerceIn(0, w - 1)]
                val pIn = pix[row + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }

        // Vertical pass
        for (x in 0 until w) {
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -radius..radius) {
                val p = tmp[k.coerceIn(0, h - 1) * w + x]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                pix[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val pOut = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                val pIn = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
