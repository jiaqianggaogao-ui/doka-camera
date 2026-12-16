package com.dokaai.camera.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.dokaai.camera.camera.FaceDetectorHelper
import com.dokaai.camera.model.FilmPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProcessedPhoto(
    val originalBitmap: Bitmap,
    val enhancedBitmap: Bitmap,
    val appliedFilm: FilmPreset,
    val beautyStrength: Float,
    val whiteningStrength: Float,
    val exposureDelta: Float,
    val warmthDelta: Float,
    val savedUri: Uri?
)

class PhotoProcessor(
    private val context: Context,
    private val faceDetector: FaceDetectorHelper
) {

    suspend fun processCapturedFile(
        tempFile: File,
        filmPreset: FilmPreset,
        beautyStrength: Float,
        whiteningStrength: Float,
        exposureDelta: Float,
        warmthDelta: Float,
        saveOriginal: Boolean,
        mirrorHorizontal: Boolean = false
    ): ProcessedPhoto = withContext(Dispatchers.Default) {
        val original = decodeRotatedBitmap(tempFile, maxDim = 2048, mirrorHorizontal = mirrorHorizontal)
        if (saveOriginal) {
            saveBitmapToGallery(original, suffix = "RAW")
        }

        val faces = faceDetector.detectFacesForBeauty(original)
        val beautified = BeautyEngine.applyBeauty(
            source = original,
            faces = faces,
            smoothStrength = beautyStrength,
            whiteningStrength = whiteningStrength
        )
        val enhanced = FilmEngine.applyFilm(
            source = beautified,
            preset = filmPreset,
            exposureDelta = exposureDelta,
            warmthDelta = warmthDelta
        )
        if (beautified !== original) {
            beautified.recycle()
        }

        val savedUri = saveBitmapToGallery(enhanced, suffix = filmPreset.id.uppercase())

        ProcessedPhoto(
            originalBitmap = original,
            enhancedBitmap = enhanced,
            appliedFilm = filmPreset,
            beautyStrength = beautyStrength,
            whiteningStrength = whiteningStrength,
            exposureDelta = exposureDelta,
            warmthDelta = warmthDelta,
            savedUri = savedUri
        )
    }

    suspend fun reprocessBitmap(
        original: Bitmap,
        filmPreset: FilmPreset,
        beautyStrength: Float,
        whiteningStrength: Float,
        exposureDelta: Float,
        warmthDelta: Float
    ): Bitmap = withContext(Dispatchers.Default) {
        val faces = faceDetector.detectFacesForBeauty(original)
        val beautified = BeautyEngine.applyBeauty(
            source = original,
            faces = faces,
            smoothStrength = beautyStrength,
            whiteningStrength = whiteningStrength
        )
        val enhanced = FilmEngine.applyFilm(
            source = beautified,
            preset = filmPreset,
            exposureDelta = exposureDelta,
            warmthDelta = warmthDelta
        )
        if (beautified !== original) {
            beautified.recycle()
        }
        enhanced
    }

    suspend fun saveBitmapToGallery(bitmap: Bitmap, suffix: String): Uri? = withContext(Dispatchers.IO) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "DokaAI_${timestamp}_${suffix}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/DokaAI")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeRotatedBitmap(file: File, maxDim: Int, mirrorHorizontal: Boolean): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longest / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
        val exif = ExifInterface(file.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f && !mirrorHorizontal) return decoded
        val matrix = Matrix().apply {
            if (degrees != 0f) postRotate(degrees)
            if (mirrorHorizontal) postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }
}
