package com.skatemartin.app.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import com.skatemartin.engine.core.Quat
import com.skatemartin.engine.core.SensorFrame
import com.skatemartin.engine.core.Vec3

data class SensorAvailability(
    val gyroscope: Boolean,
    val accelerometer: Boolean,
    val gameRotationVector: Boolean,
    val gyroName: String?,
    val gyroMaxRateHz: Float,
) {
    val canPlayWithSensors: Boolean get() = gyroscope && accelerometer
}

/**
 * Wraps Android SensorManager. Registers gyroscope + accelerometer (+ game rotation vector when present,
 * which needs no magnetometer) at up to 200 Hz on a dedicated handler thread and merges them into
 * synchronized [SensorFrame]s: one frame per gyroscope event, carrying the latest accelerometer and
 * rotation-vector values. Unregisters everything in [stop] (battery).
 */
class SensorController(context: Context) {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rotation: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    val availability = SensorAvailability(
        gyroscope = gyro != null,
        accelerometer = accel != null,
        gameRotationVector = rotation != null,
        gyroName = gyro?.name,
        gyroMaxRateHz = gyro?.minDelay?.takeIf { it > 0 }?.let { 1_000_000f / it } ?: 0f,
    )

    @Volatile private var lastAccel = Vec3(0f, 0f, 9.81f)
    @Volatile private var lastRotation: Quat? = null
    private var listener: ((SensorFrame) -> Unit)? = null
    private val quat = FloatArray(4)
    var running = false
        private set

    private val callback = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            when (e.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    lastAccel = Vec3(e.values[0], e.values[1], e.values[2])
                    if (gyro == null) listener?.invoke(SensorFrame(e.timestamp, Vec3.ZERO, lastAccel, lastRotation))
                }
                Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                    SensorManager.getQuaternionFromVector(quat, e.values)
                    lastRotation = Quat(quat[0], quat[1], quat[2], quat[3])
                }
                Sensor.TYPE_GYROSCOPE -> listener?.invoke(
                    SensorFrame(e.timestamp, Vec3(e.values[0], e.values[1], e.values[2]), lastAccel, lastRotation),
                )
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** @param useRotationVector prefer the fused game rotation vector for orientation (recommended). */
    fun start(handler: Handler, useRotationVector: Boolean = true, onFrame: (SensorFrame) -> Unit) {
        if (running) stop()
        listener = onFrame
        lastRotation = null
        val periodUs = 5_000 // 200 Hz request; Android adapts to what the hardware supports.
        accel?.let { sm.registerListener(callback, it, periodUs, handler) }
        if (useRotationVector) rotation?.let { sm.registerListener(callback, it, periodUs, handler) }
        gyro?.let { sm.registerListener(callback, it, periodUs, handler) }
        running = true
    }

    fun stop() {
        sm.unregisterListener(callback)
        listener = null
        running = false
    }
}
