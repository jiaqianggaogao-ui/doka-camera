package com.dokaai.camera.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.OrientationEventListener
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class DeviceMotionState(
    val rollDegrees: Float = 0f,     // 0 = perfectly level in current orientation
    val pitchDegrees: Float = 0f,    // >0 = tilted UP (仰拍), <0 = tilted DOWN (俯拍)
    val isLevel: Boolean = true,     // within +-2.5 degrees
    val isSteady: Boolean = true,    // low linear acceleration jitter
    val surfaceRotation: Int = Surface.ROTATION_0,
    val uiRotationDegrees: Float = 0f, // 0, 90, -90, 180 for rotating icons upright
    val isLandscape: Boolean = false
)

class SensorHelper(
    context: Context,
    private val onUpdate: (DeviceMotionState) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var smoothX = 0f
    private var smoothY = 9.8f
    private var smoothZ = 0f
    private var lastMag = 9.8f
    private var jitterEma = 0f
    private var lastEmitMs = 0L

    @Volatile
    private var currentSurfaceRotation: Int = Surface.ROTATION_0

    private val orientationListener = object : OrientationEventListener(context.applicationContext) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            // Hysteresis of ~10 deg around 45/135/225/315 to prevent jitter
            val next = when (currentSurfaceRotation) {
                Surface.ROTATION_0 -> when {
                    orientation in 55..135 -> Surface.ROTATION_270
                    orientation in 225..305 -> Surface.ROTATION_90
                    orientation in 145..215 -> Surface.ROTATION_180
                    else -> Surface.ROTATION_0
                }
                Surface.ROTATION_90 -> when {
                    orientation in 325..359 || orientation in 0..35 -> Surface.ROTATION_0
                    orientation in 145..215 -> Surface.ROTATION_180
                    orientation in 55..125 -> Surface.ROTATION_270
                    else -> Surface.ROTATION_90
                }
                Surface.ROTATION_270 -> when {
                    orientation in 325..359 || orientation in 0..35 -> Surface.ROTATION_0
                    orientation in 145..215 -> Surface.ROTATION_180
                    orientation in 235..305 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_270
                }
                else -> when {
                    orientation in 315..359 || orientation in 0..45 -> Surface.ROTATION_0
                    orientation in 55..125 -> Surface.ROTATION_270
                    orientation in 235..305 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_180
                }
            }
            currentSurfaceRotation = next
        }
    }

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        orientationListener.disable()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        val alpha = 0.22f
        smoothX += alpha * (ax - smoothX)
        smoothY += alpha * (ay - smoothY)
        smoothZ += alpha * (az - smoothZ)

        val mag = sqrt(ax * ax + ay * ay + az * az)
        val deltaMag = abs(mag - lastMag)
        lastMag = mag
        jitterEma = jitterEma * 0.75f + deltaMag * 0.25f

        val now = System.currentTimeMillis()
        if (now - lastEmitMs < 60L) return
        lastEmitMs = now

        val rot = currentSurfaceRotation
        val (rollRad, pitchRad, uiDeg) = when (rot) {
            Surface.ROTATION_90 -> Triple(
                atan2((-smoothY).toDouble(), smoothX.toDouble()),
                atan2((-smoothZ).toDouble(), smoothX.toDouble()),
                90f
            )
            Surface.ROTATION_270 -> Triple(
                atan2(smoothY.toDouble(), (-smoothX).toDouble()),
                atan2((-smoothZ).toDouble(), (-smoothX).toDouble()),
                -90f
            )
            Surface.ROTATION_180 -> Triple(
                atan2((-smoothX).toDouble(), (-smoothY).toDouble()),
                atan2((-smoothZ).toDouble(), (-smoothY).toDouble()),
                180f
            )
            else -> Triple(
                atan2(smoothX.toDouble(), smoothY.toDouble()),
                atan2((-smoothZ).toDouble(), smoothY.toDouble()),
                0f
            )
        }

        val rollDeg = Math.toDegrees(rollRad).toFloat().coerceIn(-45f, 45f)
        val pitchDeg = Math.toDegrees(pitchRad).toFloat().coerceIn(-60f, 60f)
        val isLevel = abs(rollDeg) <= 2.5f
        val isSteady = jitterEma < 0.45f
        val isLandscape = (rot == Surface.ROTATION_90 || rot == Surface.ROTATION_270)

        onUpdate(
            DeviceMotionState(
                rollDegrees = rollDeg,
                pitchDegrees = pitchDeg,
                isLevel = isLevel,
                isSteady = isSteady,
                surfaceRotation = rot,
                uiRotationDegrees = uiDeg,
                isLandscape = isLandscape
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
