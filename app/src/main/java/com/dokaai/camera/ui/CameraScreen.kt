package com.dokaai.camera.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Surface
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FaceRetouchingNatural
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dokaai.camera.ai.DeepSeekClient
import com.dokaai.camera.ai.VoiceCoach
import com.dokaai.camera.camera.DeviceMotionState
import com.dokaai.camera.camera.FaceDetectorHelper
import com.dokaai.camera.camera.NormalizedFaceBox
import com.dokaai.camera.camera.SensorHelper
import com.dokaai.camera.image.PhotoProcessor
import com.dokaai.camera.image.ProcessedPhoto
import com.dokaai.camera.model.AppSettings
import com.dokaai.camera.model.FilmPreset
import com.dokaai.camera.model.GuidanceResult
import com.dokaai.camera.model.MoveDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val DokaGold = Color(0xFFF5B841)
private val DokaGreen = Color(0xFF4ADE80)
private val GlassBg = Color(0xB8111116)

private data class FaceOverlayState(
    val boxes: List<NormalizedFaceBox> = emptyList(),
    val surfaceRotation: Int = Surface.ROTATION_0,
    val isFrontCamera: Boolean = false
)

@Composable
fun CameraScreen(
    settings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit,
    lastPhoto: ProcessedPhoto?,
    onPhotoCaptured: (ProcessedPhoto) -> Unit,
    onOpenPreview: () -> Unit,
    faceDetector: FaceDetectorHelper,
    photoProcessor: PhotoProcessor
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val deepSeekClient = remember { DeepSeekClient() }
    val voiceCoach = remember { VoiceCoach(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var maxZoomRatio by remember { mutableFloatStateOf(5.0f) }
    var minZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var focusTapPoint by remember { mutableStateOf<Offset?>(null) }

    var showSettings by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var isAnalyzingAi by remember { mutableStateOf(false) }
    var flashFeedback by remember { mutableStateOf(false) }

    var motionState by remember { mutableStateOf(DeviceMotionState()) }
    var faceOverlay by remember { mutableStateOf(FaceOverlayState()) }
    var frameAspect by remember { mutableFloatStateOf(3f / 4f) }

    var guidance by remember {
        mutableStateOf(
            GuidanceResult(
                score = 0f,
                readyToShoot = false,
                tip = if (settings.apiKey.isBlank()) "点击右上角设置填入 DeepSeek API Key" else "AI 摄影师已就绪，请将镜头对准对象"
            )
        )
    }

    var lastAiCallMs by remember { mutableLongStateOf(0L) }
    var lastFaceCallMs by remember { mutableLongStateOf(0L) }
    var lastAutoShootMs by remember { mutableLongStateOf(0L) }
    val aiBusy = remember { AtomicBoolean(false) }
    val faceBusy = remember { AtomicBoolean(false) }

    val latestSettings by rememberUpdatedState(settings)
    val latestMotion by rememberUpdatedState(motionState)
    val latestGuidance by rememberUpdatedState(guidance)
    val latestIsCapturing by rememberUpdatedState(isCapturing)
    val latestShowSettings by rememberUpdatedState(showSettings)
    val latestLensFacing by rememberUpdatedState(lensFacing)

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var imageAnalysis by remember { mutableStateOf<ImageAnalysis?>(null) }
    var cameraControl by remember { mutableStateOf<androidx.camera.core.CameraControl?>(null) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val uiAngle by animateFloatAsState(
        targetValue = motionState.uiRotationDegrees,
        label = "uiRotation"
    )

    // Auto-clear focus ring after 1.1s
    LaunchedEffect(focusTapPoint) {
        if (focusTapPoint != null) {
            delay(1100)
            focusTapPoint = null
        }
    }

    // Keep flashMode synced to ImageCapture
    LaunchedEffect(flashMode, imageCapture) {
        imageCapture?.flashMode = flashMode
    }

    // Silence voice immediately when user disables voice toggle
    LaunchedEffect(settings.voiceEnabled) {
        if (!settings.voiceEnabled) {
            voiceCoach.stop()
        }
    }

    // Seamlessly update capture & analysis rotation when user rotates phone to landscape/portrait
    LaunchedEffect(motionState.surfaceRotation, imageCapture, imageAnalysis) {
        imageCapture?.targetRotation = motionState.surfaceRotation
        imageAnalysis?.targetRotation = motionState.surfaceRotation
    }

    // Lifecycle-aware sensor & TTS management (stops cleanly on background / lock screen)
    DisposableEffect(lifecycleOwner) {
        val sensorHelper = SensorHelper(context) { state -> motionState = state }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sensorHelper.start()
                Lifecycle.Event.ON_PAUSE -> {
                    sensorHelper.stop()
                    voiceCoach.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            sensorHelper.start()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensorHelper.stop()
            voiceCoach.shutdown()
            cameraExecutor.shutdown()
        }
    }

    fun applyZoom(target: Float) {
        val clamped = target.coerceIn(minZoomRatio, maxZoomRatio)
        zoomRatio = clamped
        cameraControl?.setZoomRatio(clamped)
    }

    fun triggerCapture(isAuto: Boolean) {
        val capture = imageCapture ?: return
        if (latestIsCapturing) return
        isCapturing = true
        flashFeedback = true
        vibrateHaptic(context)

        if (isAuto && latestSettings.voiceEnabled) {
            voiceCoach.speak("咔嚓，拍好啦", force = true)
        }

        val tempFile = File(context.cacheDir, "capture_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    flashFeedback = false
                    scope.launch {
                        try {
                            val activeFilm = if (latestSettings.selectedFilm == FilmPreset.AUTO) {
                                latestGuidance.recommendedFilm
                            } else {
                                latestSettings.selectedFilm
                            }
                            val processed = photoProcessor.processCapturedFile(
                                tempFile = tempFile,
                                filmPreset = activeFilm,
                                beautyStrength = latestSettings.beautyStrength,
                                whiteningStrength = latestSettings.whiteningStrength,
                                exposureDelta = latestGuidance.exposureDelta,
                                warmthDelta = latestGuidance.warmthDelta,
                                saveOriginal = latestSettings.saveOriginal,
                                mirrorHorizontal = (latestLensFacing == CameraSelector.LENS_FACING_FRONT)
                            )
                            tempFile.delete()
                            onPhotoCaptured(processed)
                            val prefix = if (isAuto) "AI自动拍摄 · " else ""
                            Toast.makeText(
                                context,
                                "${prefix}已保存美颜+${activeFilm.displayName}成片",
                                Toast.LENGTH_SHORT
                            ).show()
                        } catch (e: Exception) {
                            tempFile.delete()
                            Toast.makeText(context, "成片处理失败：${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isCapturing = false
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tempFile.delete()
                    flashFeedback = false
                    isCapturing = false
                    Toast.makeText(context, "拍照失败：${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // Bind CameraX whenever lensFacing changes
    LaunchedEffect(lensFacing) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
                .setTargetRotation(latestMotion.surfaceRotation)
                .build()
            imageCapture = capture

            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetRotation(latestMotion.surfaceRotation)
                .build()
            imageAnalysis = analyzer

            analyzer.setAnalyzer(cameraExecutor) { imageProxy ->
                val now = System.currentTimeMillis()
                val curSettings = latestSettings

                // Pause all analysis while SettingsSheet is open
                if (latestShowSettings) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val needAi = curSettings.aiGuideEnabled &&
                    curSettings.apiKey.isNotBlank() &&
                    !latestIsCapturing &&
                    (now - lastAiCallMs >= curSettings.analyzeIntervalMs) &&
                    aiBusy.compareAndSet(false, true)

                val needFace = !needAi &&
                    (now - lastFaceCallMs >= 180L) &&
                    faceBusy.compareAndSet(false, true)

                if (!needAi && !needFace) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val frameSurfaceRot = analyzer.targetRotation
                val isFront = (latestLensFacing == CameraSelector.LENS_FACING_FRONT)
                val uprightBitmap = imageProxyToUprightBitmap(imageProxy, isFront)
                imageProxy.close()

                if (uprightBitmap == null) {
                    if (needAi) aiBusy.set(false)
                    if (needFace) faceBusy.set(false)
                    return@setAnalyzer
                }

                val minSide = minOf(uprightBitmap.width, uprightBitmap.height).toFloat().coerceAtLeast(1f)
                val maxSide = maxOf(uprightBitmap.width, uprightBitmap.height).toFloat().coerceAtLeast(1f)
                frameAspect = minSide / maxSide

                if (needFace) {
                    lastFaceCallMs = now
                    scope.launch {
                        try {
                            val boxes = faceDetector.detectNormalizedFaces(uprightBitmap)
                            faceOverlay = FaceOverlayState(
                                boxes = boxes,
                                surfaceRotation = frameSurfaceRot,
                                isFrontCamera = isFront
                            )
                        } finally {
                            faceBusy.set(false)
                        }
                    }
                }

                if (needAi) {
                    lastAiCallMs = now
                    lastFaceCallMs = now
                    isAnalyzingAi = true
                    scope.launch {
                        try {
                            // Detect faces on THIS exact frame first so AI receives 100% synced geometry
                            val syncedFaces = faceDetector.detectNormalizedFaces(uprightBitmap)
                            faceOverlay = FaceOverlayState(
                                boxes = syncedFaces,
                                surfaceRotation = frameSurfaceRot,
                                isFrontCamera = isFront
                            )

                            val motionSnapshot = latestMotion
                            val result = deepSeekClient.analyzeFrame(
                                frameBitmap = uprightBitmap,
                                settings = curSettings,
                                rollDegrees = motionSnapshot.rollDegrees,
                                pitchDegrees = motionSnapshot.pitchDegrees,
                                isLandscape = (frameSurfaceRot == Surface.ROTATION_90 || frameSurfaceRot == Surface.ROTATION_270),
                                faces = syncedFaces,
                                previousTip = if (latestGuidance.errorMessage == null) latestGuidance.tip else ""
                            )
                            guidance = result

                            if (curSettings.voiceEnabled && result.errorMessage == null && !latestShowSettings) {
                                val spoken = if (result.poseTip.isNotBlank() && !result.readyToShoot) {
                                    "${result.tip}，${result.poseTip}"
                                } else {
                                    result.tip
                                }
                                voiceCoach.speak(spoken)
                            }

                            val nowAfter = System.currentTimeMillis()
                            val canAutoShoot = curSettings.autoShootEnabled &&
                                !latestShowSettings &&
                                result.readyToShoot &&
                                latestMotion.isSteady &&
                                !latestIsCapturing &&
                                (nowAfter - lastAutoShootMs >= 4500L)

                            if (canAutoShoot) {
                                lastAutoShootMs = nowAfter
                                triggerCapture(isAuto = true)
                            }
                        } finally {
                            isAnalyzingAi = false
                            aiBusy.set(false)
                        }
                    }
                }
            }

            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            try {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    capture,
                    analyzer
                )
                cameraControl = camera.cameraControl
                val zoomState = camera.cameraInfo.zoomState.value
                minZoomRatio = zoomState?.minZoomRatio ?: 1.0f
                maxZoomRatio = (zoomState?.maxZoomRatio ?: 5.0f).coerceAtMost(8.0f)
                zoomRatio = 1.0f.coerceIn(minZoomRatio, maxZoomRatio)
                camera.cameraControl.setZoomRatio(zoomRatio)
            } catch (e: Exception) {
                Toast.makeText(context, "相机启动失败：${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live CameraX Preview with Tap-to-Focus & Pinch-to-Zoom
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            applyZoom(zoomRatio * zoomChange)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusTapPoint = offset
                        val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(point).build()
                        cameraControl?.startFocusAndMetering(action)
                    }
                }
        )

        // 2. Viewfinder Overlays (Rule-of-thirds grid, accurate Face boxes, Focus Ring, Electronic Level)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Rule of thirds
            if (settings.showGrid) {
                val gridColor = Color.White.copy(alpha = 0.22f)
                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = 1f)
            }

            // Compute exact FILL_CENTER transform from camera frame aspect to view size
            val viewAspect = w / h.coerceAtLeast(1f)
            val drawnW: Float
            val drawnH: Float
            if (frameAspect > viewAspect) {
                drawnH = h
                drawnW = h * frameAspect
            } else {
                drawnW = w
                drawnH = w / frameAspect.coerceAtLeast(0.1f)
            }
            val offsetX = (w - drawnW) / 2f
            val offsetY = (h - drawnH) / 2f

            // Face tracking corner brackets using the exact rotation & lens that detected them
            val overlay = faceOverlay
            overlay.boxes.forEach { rawBox ->
                val mapped = mapFaceBoxToPortraitDisplay(
                    rawBox,
                    overlay.surfaceRotation,
                    overlay.isFrontCamera
                )
                val l = offsetX + mapped.left * drawnW
                val t = offsetY + mapped.top * drawnH
                val r = offsetX + mapped.right * drawnW
                val b = offsetY + mapped.bottom * drawnH
                val corner = ((r - l) * 0.22f).coerceIn(14f, 40f)
                val color = if (guidance.readyToShoot) DokaGreen else DokaGold
                val sw = 3.5f

                drawLine(color, Offset(l, t), Offset(l + corner, t), sw, StrokeCap.Round)
                drawLine(color, Offset(l, t), Offset(l, t + corner), sw, StrokeCap.Round)
                drawLine(color, Offset(r, t), Offset(r - corner, t), sw, StrokeCap.Round)
                drawLine(color, Offset(r, t), Offset(r, t + corner), sw, StrokeCap.Round)
                drawLine(color, Offset(l, b), Offset(l + corner, b), sw, StrokeCap.Round)
                drawLine(color, Offset(l, b), Offset(l, b - corner), sw, StrokeCap.Round)
                drawLine(color, Offset(r, b), Offset(r - corner, b), sw, StrokeCap.Round)
                drawLine(color, Offset(r, b), Offset(r, b - corner), sw, StrokeCap.Round)
            }

            // Tap-to-focus ring
            focusTapPoint?.let { pt ->
                drawCircle(
                    color = DokaGold,
                    radius = 44f,
                    center = pt,
                    style = Stroke(width = 3f)
                )
            }

            // Center Electronic Level Bar (tracks real-world horizon accurately in both portrait & landscape)
            val cx = w / 2f
            val cy = h * 0.50f
            val barHalf = 46f
            val levelColor = if (motionState.isLevel) DokaGreen else Color.White.copy(alpha = 0.65f)
            val baseRad = Math.toRadians(uiAngle.toDouble())
            val rad = Math.toRadians((uiAngle + motionState.rollDegrees).toDouble())
            val dx = (cos(rad) * barHalf).toFloat()
            val dy = (sin(rad) * barHalf).toFloat()
            drawLine(
                color = levelColor,
                start = Offset(cx - dx, cy - dy),
                end = Offset(cx + dx, cy + dy),
                strokeWidth = if (motionState.isLevel) 4f else 2.5f,
                cap = StrokeCap.Round
            )
            val bx1 = (cos(baseRad) * (barHalf + 6f)).toFloat()
            val by1 = (sin(baseRad) * (barHalf + 6f)).toFloat()
            val bx2 = (cos(baseRad) * (barHalf + 16f)).toFloat()
            val by2 = (sin(baseRad) * (barHalf + 16f)).toFloat()
            drawLine(Color.White.copy(alpha = 0.45f), Offset(cx - bx2, cy - by2), Offset(cx - bx1, cy - by1), 2f)
            drawLine(Color.White.copy(alpha = 0.45f), Offset(cx + bx1, cy + by1), Offset(cx + bx2, cy + by2), 2f)
        }

        // Shutter flash animation
        if (flashFeedback) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.45f))
            )
        }

        // 3. Top Toolbar + Floating AI Guidance Card (respects Xiaomi status bar & punch hole)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 8.dp, start = 14.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TopPillToggle(
                        label = "AI指导",
                        active = settings.aiGuideEnabled,
                        icon = Icons.Default.AutoAwesome,
                        onClick = { onUpdateSettings(settings.copy(aiGuideEnabled = !settings.aiGuideEnabled)) }
                    )
                    TopPillToggle(
                        label = "自动拍",
                        active = settings.autoShootEnabled,
                        icon = Icons.Default.ShutterSpeed,
                        onClick = { onUpdateSettings(settings.copy(autoShootEnabled = !settings.autoShootEnabled)) }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                    ) {
                        Icon(
                            imageVector = when (flashMode) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                                ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto
                                else -> Icons.Default.FlashOff
                            },
                            contentDescription = "闪光灯",
                            tint = if (flashMode == ImageCapture.FLASH_MODE_OFF) Color.White else DokaGold,
                            modifier = Modifier.size(19.dp).graphicsLayer { rotationZ = uiAngle }
                        )
                    }

                    IconButton(
                        onClick = { onUpdateSettings(settings.copy(voiceEnabled = !settings.voiceEnabled)) },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                    ) {
                        Icon(
                            imageVector = if (settings.voiceEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "语音提示开关",
                            tint = if (settings.voiceEnabled) DokaGold else Color.White,
                            modifier = Modifier.size(19.dp).graphicsLayer { rotationZ = uiAngle }
                        )
                    }

                    IconButton(
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cameraswitch,
                            contentDescription = "切换前后镜头",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp).graphicsLayer { rotationZ = uiAngle }
                        )
                    }

                    IconButton(
                        onClick = { showSettings = true },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "设置",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp).graphicsLayer { rotationZ = uiAngle }
                        )
                    }
                }
            }

            // Floating AI Photographer Guidance Pill
            if (settings.aiGuideEnabled) {
                val borderColor by animateColorAsState(
                    targetValue = when {
                        guidance.readyToShoot -> DokaGreen
                        guidance.errorMessage != null -> Color(0xFFF87171)
                        else -> DokaGold.copy(alpha = 0.65f)
                    },
                    label = "guideBorder"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlassBg)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (guidance.score > 0f) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (guidance.readyToShoot) DokaGreen else DokaGold)
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${"%.1f".format(guidance.score)}",
                                        color = Color.Black,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            val dirPrefix = if (guidance.moveDirection != MoveDirection.NONE) {
                                "${directionArrow(guidance.moveDirection)} "
                            } else ""

                            Text(
                                text = "$dirPrefix${guidance.tip}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isAnalyzingAi) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = DokaGold,
                                strokeWidth = 2.dp
                            )
                        }
                    }

                    if (guidance.poseTip.isNotBlank()) {
                        Text(
                            text = "对象摆姿：${guidance.poseTip}",
                            color = DokaGold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val activeFilmName = if (settings.selectedFilm == FilmPreset.AUTO) {
                            "AI推荐：${guidance.recommendedFilm.displayName}"
                        } else {
                            "胶片：${settings.selectedFilm.displayName}"
                        }
                        Text(text = activeFilmName, color = Color(0xFFB5B5C0), fontSize = 11.sp)

                        val orientHint = if (motionState.isLandscape) "横屏" else "竖屏"
                        val pitchHint = when {
                            motionState.pitchDegrees >= 4f -> "仰拍"
                            motionState.pitchDegrees <= -8f -> "俯拍"
                            else -> "平拍"
                        }
                        val statusText = if (!motionState.isSteady) {
                            "$orientHint · 请拿稳手机"
                        } else if (motionState.isLevel) {
                            "$orientHint · $pitchHint · 水平对齐"
                        } else {
                            "$orientHint · $pitchHint · 倾斜 ${"%.0f".format(abs(motionState.rollDegrees))}°"
                        }
                        Text(
                            text = statusText,
                            color = if (motionState.isLevel && motionState.isSteady) DokaGreen else Color(0xFFB5B5C0),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // 4. Bottom Controls (Zoom Pill + Film Strip + Shutter + Gallery + Beauty)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Quick Focal Length Selector + live zoom indicator
            if (lensFacing == CameraSelector.LENS_FACING_BACK && maxZoomRatio >= 2f) {
                val zoomStops = buildList {
                    if (minZoomRatio <= 0.7f) add(minZoomRatio to "0.6x")
                    add(1.0f to "1x")
                    add(2.0f to "2x人像")
                }
                val matchesPreset = zoomStops.any { abs(zoomRatio - it.first) < 0.2f }

                Row(
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(GlassBg)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    zoomStops.forEach { (ratio, label) ->
                        val isActive = abs(zoomRatio - ratio) < 0.2f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isActive) DokaGold else Color.Transparent)
                                .clickable { applyZoom(ratio) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isActive) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                    if (!matchesPreset) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(DokaGold)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${"%.1f".format(zoomRatio)}x",
                                color = Color.Black,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC0D0D10))
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Film Preset Quick Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilmPreset.entries.forEach { preset ->
                        val selected = settings.selectedFilm == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (selected) DokaGold else Color(0xFF23232A))
                                .clickable { onUpdateSettings(settings.copy(selectedFilm = preset)) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = preset.displayName,
                                color = if (selected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                // Shutter Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Last Photo Thumbnail
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .graphicsLayer { rotationZ = uiAngle }
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF23232A))
                            .border(1.dp, Color(0xFF3E3E48), RoundedCornerShape(12.dp))
                            .clickable(enabled = lastPhoto != null) { onOpenPreview() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (lastPhoto != null) {
                            Image(
                                bitmap = lastPhoto.enhancedBitmap.asImageBitmap(),
                                contentDescription = "最新成片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = "暂无照片",
                                tint = Color(0xFF7A7A86)
                            )
                        }
                    }

                    // Doka-style Tactile Shutter Button
                    val ringColor = if (guidance.readyToShoot) DokaGreen else DokaGold
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(4.dp, ringColor, CircleShape)
                            .clickable(enabled = !isCapturing) { triggerCapture(isAuto = false) }
                            .padding(7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    color = Color.Black,
                                    strokeWidth = 3.dp
                                )
                            }
                        }
                    }

                    // Quick Beauty Level Cycle Button
                    Column(
                        modifier = Modifier
                            .width(52.dp)
                            .graphicsLayer { rotationZ = uiAngle }
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (settings.beautyStrength > 0.05f) DokaGold.copy(alpha = 0.2f) else Color(0xFF23232A))
                            .border(
                                1.dp,
                                if (settings.beautyStrength > 0.05f) DokaGold else Color(0xFF3E3E48),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                val nextBeauty = when {
                                    settings.beautyStrength < 0.2f -> 0.45f
                                    settings.beautyStrength < 0.65f -> 0.78f
                                    else -> 0f
                                }
                                val nextWhiten = if (nextBeauty == 0f) 0f else (nextBeauty * 0.55f)
                                onUpdateSettings(
                                    settings.copy(
                                        beautyStrength = nextBeauty,
                                        whiteningStrength = nextWhiten
                                    )
                                )
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.FaceRetouchingNatural,
                            contentDescription = "美颜档位",
                            tint = if (settings.beautyStrength > 0.05f) DokaGold else Color(0xFF9E9EA8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                settings.beautyStrength < 0.05f -> "关"
                                settings.beautyStrength < 0.65f -> "自然"
                                else -> "精致"
                            },
                            color = Color.White,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = settings,
            deepSeekClient = deepSeekClient,
            onDismiss = { showSettings = false },
            onSave = onUpdateSettings
        )
    }
}

@Composable
private fun TopPillToggle(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (active) DokaGold else GlassBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.Black else Color.White,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            color = if (active) Color.Black else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun mapFaceBoxToPortraitDisplay(
    box: NormalizedFaceBox,
    surfaceRotation: Int,
    isFrontCamera: Boolean
): NormalizedFaceBox {
    return when (surfaceRotation) {
        Surface.ROTATION_90 -> if (isFrontCamera) {
            NormalizedFaceBox(
                left = (1f - box.bottom).coerceIn(0f, 1f),
                top = (1f - box.right).coerceIn(0f, 1f),
                right = (1f - box.top).coerceIn(0f, 1f),
                bottom = (1f - box.left).coerceIn(0f, 1f)
            )
        } else {
            NormalizedFaceBox(
                left = (1f - box.bottom).coerceIn(0f, 1f),
                top = box.left.coerceIn(0f, 1f),
                right = (1f - box.top).coerceIn(0f, 1f),
                bottom = box.right.coerceIn(0f, 1f)
            )
        }
        Surface.ROTATION_270 -> if (isFrontCamera) {
            NormalizedFaceBox(
                left = box.top.coerceIn(0f, 1f),
                top = box.left.coerceIn(0f, 1f),
                right = box.bottom.coerceIn(0f, 1f),
                bottom = box.right.coerceIn(0f, 1f)
            )
        } else {
            NormalizedFaceBox(
                left = box.top.coerceIn(0f, 1f),
                top = (1f - box.right).coerceIn(0f, 1f),
                right = box.bottom.coerceIn(0f, 1f),
                bottom = (1f - box.left).coerceIn(0f, 1f)
            )
        }
        Surface.ROTATION_180 -> if (isFrontCamera) {
            NormalizedFaceBox(
                left = box.left.coerceIn(0f, 1f),
                top = (1f - box.bottom).coerceIn(0f, 1f),
                right = box.right.coerceIn(0f, 1f),
                bottom = (1f - box.top).coerceIn(0f, 1f)
            )
        } else {
            NormalizedFaceBox(
                left = (1f - box.right).coerceIn(0f, 1f),
                top = (1f - box.bottom).coerceIn(0f, 1f),
                right = (1f - box.left).coerceIn(0f, 1f),
                bottom = (1f - box.top).coerceIn(0f, 1f)
            )
        }
        else -> box
    }
}

private fun directionArrow(dir: MoveDirection): String = when (dir) {
    MoveDirection.LEFT -> "⬅"
    MoveDirection.RIGHT -> "➡"
    MoveDirection.UP -> "⬆"
    MoveDirection.DOWN -> "⬇"
    MoveDirection.LOWER_CAMERA -> "⬇蹲低"
    MoveDirection.STEP_BACK -> "↩后退"
    MoveDirection.STEP_CLOSER -> "↪靠近"
    MoveDirection.HOLD -> "✨"
    MoveDirection.NONE -> ""
}

private fun imageProxyToUprightBitmap(imageProxy: ImageProxy, mirrorHorizontal: Boolean): Bitmap? {
    return try {
        val raw = imageProxy.toBitmap()
        val rotation = imageProxy.imageInfo.rotationDegrees
        if (rotation == 0 && !mirrorHorizontal) return raw
        val matrix = Matrix().apply {
            if (rotation != 0) postRotate(rotation.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        rotated
    } catch (_: Exception) {
        null
    }
}

@Suppress("DEPRECATION")
private fun vibrateHaptic(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) {
    }
}
