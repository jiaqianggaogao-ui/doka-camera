package com.dokaai.camera.image

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceLandmark
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Portrait beauty engine:
 * - Restricts processing strictly to detected face regions (fast even on 12MP photos).
 * - Uses YCbCr soft skin detection + edge-preserving surface blur so blemishes soften while
 *   hair, edges, eyes, and lips remain crisp and natural.
 * - Adds gentle skin brightening & healthy warm-rosy tone.
 */
object BeautyEngine {

    fun applyBeauty(
        source: Bitmap,
        faces: List<Face>,
        smoothStrength: Float,
        whiteningStrength: Float
    ): Bitmap {
        val smooth = smoothStrength.coerceIn(0f, 1f)
        val whiten = whiteningStrength.coerceIn(0f, 1f)
        if (faces.isEmpty() || (smooth < 0.02f && whiten < 0.02f)) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val imgW = result.width
        val imgH = result.height

        for (face in faces) {
            val box = face.boundingBox
            val padX = (box.width() * 0.22f).toInt()
            val padTop = (box.height() * 0.20f).toInt()
            val padBottom = (box.height() * 0.35f).toInt() // include chin & upper neck

            val roi = Rect(
                (box.left - padX).coerceAtLeast(0),
                (box.top - padTop).coerceAtLeast(0),
                (box.right + padX).coerceAtMost(imgW),
                (box.bottom + padBottom).coerceAtMost(imgH)
            )
            val rw = roi.width()
            val rh = roi.height()
            if (rw < 16 || rh < 16) continue

            val pixels = IntArray(rw * rh)
            result.getPixels(pixels, 0, rw, roi.left, roi.top, rw, rh)

            // Radius scales proportionally to face size so smoothing looks consistent across resolutions
            val blurRadius = (min(rw, rh) * (0.018f + smooth * 0.022f)).toInt().coerceIn(2, 18)
            val blurred = fastBoxBlur(pixels, rw, rh, blurRadius)

            // Landmark protection zones (eyes & mouth) in ROI-local coordinates
            val eyeRadius = (box.width() * 0.14f).coerceAtLeast(8f)
            val mouthRadius = (box.width() * 0.16f).coerceAtLeast(10f)
            val protectedPoints = buildList {
                face.getLandmark(FaceLandmark.LEFT_EYE)?.position?.let {
                    add(ProtectedZone(it.x - roi.left, it.y - roi.top, eyeRadius))
                }
                face.getLandmark(FaceLandmark.RIGHT_EYE)?.position?.let {
                    add(ProtectedZone(it.x - roi.left, it.y - roi.top, eyeRadius))
                }
                face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position?.let {
                    add(ProtectedZone(it.x - roi.left, it.y - roi.top, mouthRadius))
                }
                face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position?.let {
                    add(ProtectedZone(it.x - roi.left, it.y - roi.top, mouthRadius * 0.75f))
                }
                face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position?.let {
                    add(ProtectedZone(it.x - roi.left, it.y - roi.top, mouthRadius * 0.75f))
                }
            }

            val cx = (box.exactCenterX() - roi.left)
            val cy = (box.exactCenterY() - roi.top + box.height() * 0.06f)
            val rx = (box.width() * 0.62f).coerceAtLeast(1f)
            val ry = (box.height() * 0.78f).coerceAtLeast(1f)

            val out = IntArray(rw * rh)
            val edgeSigma = 24f + smooth * 18f

            for (y in 0 until rh) {
                val dy = (y - cy) / ry
                val dy2 = dy * dy
                val rowOffset = y * rw
                for (x in 0 until rw) {
                    val idx = rowOffset + x
                    val orig = pixels[idx]
                    val dx = (x - cx) / rx
                    val ovalDist = sqrt(dx * dx + dy2)
                    if (ovalDist >= 1.15f) {
                        out[idx] = orig
                        continue
                    }

                    // Soft elliptical feathering around face/neck
                    val ovalMask = ((1.15f - ovalDist) / 0.35f).coerceIn(0f, 1f)

                    val a = (orig ushr 24) and 0xFF
                    val r = (orig ushr 16) and 0xFF
                    val g = (orig ushr 8) and 0xFF
                    val b = orig and 0xFF

                    val skinMask = skinProbability(r, g, b)
                    if (skinMask <= 0.01f) {
                        out[idx] = orig
                        continue
                    }

                    // Protect eyes & lips so they stay sharp
                    var featureProtect = 1f
                    for (zone in protectedPoints) {
                        val pdx = x - zone.x
                        val pdy = y - zone.y
                        val dist = sqrt(pdx * pdx + pdy * pdy)
                        if (dist < zone.radius) {
                            val factor = (dist / zone.radius).coerceIn(0f, 1f)
                            featureProtect = min(featureProtect, factor * factor)
                        }
                    }

                    val blurPx = blurred[idx]
                    val br = (blurPx ushr 16) and 0xFF
                    val bg = (blurPx ushr 8) and 0xFF
                    val bb = blurPx and 0xFF

                    // Edge-preserving weight: preserve strong edges (eyebrows, nostrils, jaw)
                    val lumDiff = abs((r * 77 + g * 150 + b * 29) - (br * 77 + bg * 150 + bb * 29)) / 256f
                    val edgeWeight = exp(-(lumDiff * lumDiff) / (2f * edgeSigma * edgeSigma))

                    val blendSmooth = (smooth * 0.78f * ovalMask * skinMask * featureProtect * edgeWeight)
                        .coerceIn(0f, 0.85f)

                    var nr = r + (br - r) * blendSmooth
                    var ng = g + (bg - g) * blendSmooth
                    var nb = b + (bb - b) * blendSmooth

                    // Gentle skin brightening + healthy rosy tint
                    if (whiten > 0.01f) {
                        val wFactor = whiten * ovalMask * skinMask * (0.45f + 0.55f * featureProtect)
                        val lift = wFactor * 20f
                        nr = nr + lift * 1.06f + (255f - nr) * (wFactor * 0.09f)
                        ng = ng + lift * 0.98f + (255f - ng) * (wFactor * 0.07f)
                        nb = nb + lift * 0.94f + (255f - nb) * (wFactor * 0.06f)
                    }

                    val ir = nr.toInt().coerceIn(0, 255)
                    val ig = ng.toInt().coerceIn(0, 255)
                    val ib = nb.toInt().coerceIn(0, 255)
                    out[idx] = (a shl 24) or (ir shl 16) or (ig shl 8) or ib
                }
            }

            result.setPixels(out, 0, rw, roi.left, roi.top, rw, rh)
        }

        return result
    }

    private data class ProtectedZone(val x: Float, val y: Float, val radius: Float)

    private fun skinProbability(r: Int, g: Int, b: Int): Float {
        // YCbCr skin tone range with soft falloff
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b

        val cbScore = when {
            cb in 80f..124f -> 1f
            cb < 80f -> ((cb - 68f) / 12f).coerceIn(0f, 1f)
            else -> ((134f - cb) / 10f).coerceIn(0f, 1f)
        }
        val crScore = when {
            cr in 134f..178f -> 1f
            cr < 134f -> ((cr - 124f) / 10f).coerceIn(0f, 1f)
            else -> ((190f - cr) / 12f).coerceIn(0f, 1f)
        }
        return cbScore * crScore
    }

    /**
     * Separable sliding-window box blur (2 passes approximates Gaussian) in O(W*H).
     */
    private fun fastBoxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val temp = IntArray(w * h)
        val dst = IntArray(w * h)
        boxBlurHorizontal(src, temp, w, h, radius)
        boxBlurVertical(temp, dst, w, h, radius)
        boxBlurHorizontal(dst, temp, w, h, max(1, radius / 2))
        boxBlurVertical(temp, dst, w, h, max(1, radius / 2))
        return dst
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val px = src[row + i.coerceIn(0, w - 1)]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addIdx = (x + radius + 1).coerceAtMost(w - 1)
                val remIdx = (x - radius).coerceAtLeast(0)
                val addPx = src[row + addIdx]
                val remPx = src[row + remIdx]
                rSum += ((addPx ushr 16) and 0xFF) - ((remPx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((remPx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (remPx and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val px = src[i.coerceIn(0, h - 1) * w + x]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val addY = (y + radius + 1).coerceAtMost(h - 1)
                val remY = (y - radius).coerceAtLeast(0)
                val addPx = src[addY * w + x]
                val remPx = src[remY * w + x]
                rSum += ((addPx ushr 16) and 0xFF) - ((remPx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((remPx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (remPx and 0xFF)
            }
        }
    }
}
