package com.dokaai.camera.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dokaai.camera.image.PhotoProcessor
import com.dokaai.camera.image.ProcessedPhoto
import com.dokaai.camera.model.FilmPreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PreviewGold = Color(0xFFF5B841)

@Composable
fun PreviewScreen(
    photo: ProcessedPhoto,
    photoProcessor: PhotoProcessor,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentFilm by remember(photo) { mutableStateOf(photo.appliedFilm) }
    var beautyStrength by remember(photo) { mutableFloatStateOf(photo.beautyStrength) }
    var whiteningStrength by remember(photo) { mutableFloatStateOf(photo.whiteningStrength) }
    var displayBitmap by remember(photo) { mutableStateOf<Bitmap>(photo.enhancedBitmap) }
    var showingOriginal by remember { mutableStateOf(false) }
    var isRendering by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var hasEdited by remember { mutableStateOf(false) }

    LaunchedEffect(currentFilm, beautyStrength, whiteningStrength) {
        if (!hasEdited) return@LaunchedEffect
        delay(160)
        isRendering = true
        try {
            val rendered = photoProcessor.reprocessBitmap(
                original = photo.originalBitmap,
                cachedFaces = photo.detectedFaces,
                filmPreset = currentFilm,
                beautyStrength = beautyStrength,
                whiteningStrength = whiteningStrength,
                exposureDelta = photo.exposureDelta,
                warmthDelta = photo.warmthDelta
            )
            displayBitmap = rendered
        } finally {
            isRendering = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Top Bar (safe below Xiaomi status bar / punch hole)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回拍照",
                    tint = Color.White
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (showingOriginal) "原图对比中" else "成片预览 · ${currentFilm.displayName}",
                    color = if (showingOriginal) PreviewGold else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "长按画面对比原图 · 已自动存入相册",
                    color = Color(0xFF9A9AA6),
                    fontSize = 11.sp
                )
            }

            IconButton(
                enabled = !isRendering && !isSaving,
                onClick = {
                    scope.launch {
                        isSaving = true
                        try {
                            val uri = photoProcessor.saveBitmapToGallery(
                                displayBitmap,
                                suffix = "${currentFilm.id.uppercase()}_EDIT"
                            )
                            val msg = if (uri != null) "已另存到相册 DCIM/DokaAI" else "保存失败"
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        } finally {
                            isSaving = false
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "另存新版本",
                    tint = if (isRendering || isSaving) Color(0xFF666670) else PreviewGold
                )
            }
        }

        // Photo Display Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            showingOriginal = true
                            tryAwaitRelease()
                            showingOriginal = false
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = if (showingOriginal) photo.originalBitmap else displayBitmap
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "拍摄成片",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            if (isRendering) {
                CircularProgressIndicator(
                    color = PreviewGold,
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp
                )
            }
        }

        // Bottom Editor Controls (safe above gesture navigation bar)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141418))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Film Presets Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilmPreset.selectableForPreview.forEach { preset ->
                    val selected = currentFilm == preset
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) PreviewGold.copy(alpha = 0.2f) else Color(0xFF222229))
                            .border(
                                width = 1.dp,
                                color = if (selected) PreviewGold else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                hasEdited = true
                                currentFilm = preset
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = preset.displayName,
                            color = if (selected) PreviewGold else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = preset.subtitle,
                            color = Color(0xFF9C9CA8),
                            fontSize = 10.sp
                        )
                    }
                }
            }

            // Compact Beauty & Whitening Sliders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("磨皮美颜", color = Color(0xFFD0D0DA), fontSize = 12.sp)
                        Text("${(beautyStrength * 100).toInt()}%", color = PreviewGold, fontSize = 12.sp)
                    }
                    Slider(
                        value = beautyStrength,
                        onValueChange = {
                            hasEdited = true
                            beautyStrength = it
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = PreviewGold,
                            activeTrackColor = PreviewGold
                        )
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("肤色提亮", color = Color(0xFFD0D0DA), fontSize = 12.sp)
                        Text("${(whiteningStrength * 100).toInt()}%", color = PreviewGold, fontSize = 12.sp)
                    }
                    Slider(
                        value = whiteningStrength,
                        onValueChange = {
                            hasEdited = true
                            whiteningStrength = it
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = PreviewGold,
                            activeTrackColor = PreviewGold
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
