package com.dokaai.camera

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.dokaai.camera.camera.FaceDetectorHelper
import com.dokaai.camera.image.PhotoProcessor
import com.dokaai.camera.image.ProcessedPhoto
import com.dokaai.camera.model.SettingsStore
import com.dokaai.camera.ui.CameraScreen
import com.dokaai.camera.ui.PreviewScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep screen awake while framing photos
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFF5B841),
                    background = Color.Black,
                    surface = Color(0xFF141418)
                )
            ) {
                DokaAiApp()
            }
        }
    }
}

@Composable
private fun DokaAiApp() {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    var settings by remember { mutableStateOf(settingsStore.load()) }

    val faceDetector = remember { FaceDetectorHelper() }
    val photoProcessor = remember { PhotoProcessor(context, faceDetector) }

    DisposableEffect(Unit) {
        onDispose {
            faceDetector.close()
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var lastPhoto by remember { mutableStateOf<ProcessedPhoto?>(null) }
    var inPreview by remember { mutableStateOf(false) }

    // System back gesture in PreviewScreen returns to CameraScreen instead of exiting app
    BackHandler(enabled = inPreview) {
        inPreview = false
    }

    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "DokaAI 相机",
                color = Color(0xFFF5B841),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "需要相机权限来实时分析构图、自动拍照并美化成片。",
                color = Color(0xFFB5B5C0),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF5B841),
                    contentColor = Color.Black
                )
            ) {
                Text("授予相机权限", fontWeight = FontWeight.Bold)
            }
        }
    } else if (inPreview && lastPhoto != null) {
        PreviewScreen(
            photo = lastPhoto!!,
            photoProcessor = photoProcessor,
            onBack = { inPreview = false }
        )
    } else {
        CameraScreen(
            settings = settings,
            onUpdateSettings = { updated ->
                settings = updated
                settingsStore.save(updated)
            },
            lastPhoto = lastPhoto,
            onPhotoCaptured = { processed ->
                lastPhoto = processed
            },
            onOpenPreview = {
                if (lastPhoto != null) inPreview = true
            },
            faceDetector = faceDetector,
            photoProcessor = photoProcessor
        )
    }
}
