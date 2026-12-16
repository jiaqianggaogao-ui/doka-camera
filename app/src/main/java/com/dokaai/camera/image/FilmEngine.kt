package com.dokaai.camera.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.dokaai.camera.model.FilmPreset
import kotlin.math.max
import kotlin.random.Random

/**
 * Film color-grading engine inspired by Doka Cam:
 * - Applies film exposure, contrast, saturation, warmth, tint, lifted blacks (fade),
 *   soft radial vignette, and subtle organic grain.
 */
object FilmEngine {

    fun applyFilm(
        source: Bitmap,
        preset: FilmPreset,
        exposureDelta: Float = 0f,
        warmthDelta: Float = 0f
    ): Bitmap {
        if (preset == FilmPreset.ORIGINAL && exposureDelta == 0f && warmthDelta == 0f) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val totalExposure = (preset.exposure + exposureDelta).coerceIn(-0.30f, 0.30f)
        val totalWarmth = (preset.warmth + warmthDelta).coerceIn(-0.30f, 0.30f)

        // Build composite ColorMatrix
        val cm = ColorMatrix()

        // 1. Saturation
        val satMatrix = ColorMatrix().apply { setSaturation(preset.saturation) }
        cm.postConcat(satMatrix)

        // 2. Contrast + Exposure + Film Fade (lifted blacks)
        val c = preset.contrast
        val expOffset = totalExposure * 180f
        val fadeLift = preset.fade * 42f
        val translate = (-0.5f * c + 0.5f) * 255f + expOffset + fadeLift
        val fadeScale = 1f - preset.fade * 0.14f

        // 3. Warmth & Tint channel multipliers
        val rScale = (1f + totalWarmth * 0.45f + preset.tint * 0.20f) * c * fadeScale
        val gScale = (1f - preset.tint * 0.25f) * c * fadeScale
        val bScale = (1f - totalWarmth * 0.48f + preset.tint * 0.18f) * c * fadeScale

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rScale, 0f, 0f, 0f, translate,
                0f, gScale, 0f, 0f, translate,
                0f, 0f, bScale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(toneMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        // 4. Soft Vignette
        if (preset.vignette > 0.01f) {
            val radius = max(width, height) * 0.78f
            val alpha = (preset.vignette * 210f).toInt().coerceIn(0, 175)
            val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    width / 2f,
                    height / 2f,
                    radius,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        Color.argb(alpha, 12, 10, 8)
                    ),
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)
        }

        // 5. Subtle Organic Film Grain (tiled lightweight noise bitmap scaled gently)
        if (preset.grain > 0.01f) {
            drawFilmGrain(canvas, width, height, preset.grain)
        }

        return output
    }

    private fun drawFilmGrain(canvas: Canvas, width: Int, height: Int, grainStrength: Float) {
        val tileSize = 192
        val grainBmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(tileSize * tileSize)
        val rng = Random(42)
        val alphaMax = (grainStrength * 72f).toInt().coerceIn(6, 36)

        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            val a = rng.nextInt(alphaMax)
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        grainBmp.setPixels(pixels, 0, tileSize, 0, 0, tileSize, tileSize)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val step = max(tileSize, minOf(width, height) / 4)
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                canvas.drawBitmap(
                    grainBmp,
                    null,
                    android.graphics.Rect(x, y, x + step, y + step),
                    paint
                )
                x += step
            }
            y += step
        }
        grainBmp.recycle()
    }
}
