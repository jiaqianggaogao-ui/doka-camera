package com.dokaai.camera.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class DeviceMotionState(
    val rollDegrees: Float = 0f,     // 0 = perfectly level left-right in portrait
    val pitchDegrees: Float = 0f,    // >0 = tilted UP (仰拍), <0 = tilted DOWN (俯拍), ~0 = level (平拍)
    val isLevel: Boolean = true,     // within +-2.5 degrees
    val isSteady: Boolean = true     // low linear acceleration jitter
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

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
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

        // In portrait, gravity points along +Y; roll is X-Y tilt
        val rollRad = atan2(smoothX.toDouble(), smoothY.toDouble())
        val rollDeg = Math.toDegrees(rollRad).toFloat().coerceIn(-45f, 45f)

        // When rear camera tilts UP (仰拍), phone top leans toward user -> +Z faces down -> smoothZ < 0
        // So pitch = -atan2(smoothZ, smoothY): positive = 仰拍, negative = 俯拍
        val pitchRad = atan2((-smoothZ).toDouble(), smoothY.toDouble())
        val pitchDeg = Math.toDegrees(pitchRad).toFloat().coerceIn(-60f, 60f)

        val isLevel = abs(rollDeg) <= 2.5f
        val isSteady = jitterEma < 0.45f

        onUpdate(
            DeviceMotionState(
                rollDegrees = rollDeg,
                pitchDegrees = pitchDeg,
                isLevel = isLevel,
                isSteady = isSteady
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
