package com.mccal.folio

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Fix #2: lifecycle-bound gyro specular observer. Registers ONLY on ON_RESUME,
 * unregisters immediately on ON_PAUSE / onDispose => zero background battery drain.
 * Auto-disabled when [reduceMotion] or [enabled] is false.
 *
 * Canonical types ([GyroSpecularVector], [GyroSpecularMath], [LocalGyroSpecularProvider],
 * [DuolioGlassMotion], `duolioGyroSpecularRim`) live in `DuolioPrismalGlass.kt` and are reused
 * here to avoid redeclaration. The provider lambda is stable across frames, so tilting
 * causes ZERO recompositions/sec.
 */
@Composable
fun GyroSpecularObserver(
    enabled: Boolean = true,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val vector = remember { mutableStateOf(GyroSpecularVector()) }

    DisposableEffect(lifecycleOwner) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        var previous = GyroSpecularVector()
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(change: SensorEvent) {
                val (roll, pitch) = when (change.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> rollPitchFromRotationVector(change.values)
                    Sensor.TYPE_GRAVITY -> rollPitchFromGravity(change.values)
                    else -> rollPitchFromAcceleration(change.values)
                }
                previous = GyroSpecularMath.tiltToSpecular(previous, roll, pitch)
                vector.value = previous
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun unregister() {
            if (registered && manager != null) {
                manager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    unregister()
                    if (!latestEnabled || latestReduceMotion || manager == null) return@LifecycleEventObserver
                    val sensor = SENSOR_FALLBACK_ORDER
                        .asSequence()
                        .mapNotNull { manager.getDefaultSensor(it) }
                        .firstOrNull()
                        ?: return@LifecycleEventObserver
                    manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                    registered = true
                }
                Lifecycle.Event.ON_PAUSE -> unregister()
                Lifecycle.Event.ON_DESTROY -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    val stableProvider = remember { { vector.value } }
    CompositionLocalProvider(LocalGyroSpecularProvider provides stableProvider) {
        content()
    }
}

/** Snappier tactile spring for glass capsule press / rubber-squish feedback. */
internal fun <T> DuolioGlassMotion.tactileSpring(visibilityThreshold: T? = null): SpringSpec<T> =
    spring(
        dampingRatio = 0.70f,
        stiffness = 460f,
        visibilityThreshold = visibilityThreshold,
    )

private val SENSOR_FALLBACK_ORDER = intArrayOf(
    Sensor.TYPE_ROTATION_VECTOR,
    Sensor.TYPE_GRAVITY,
    Sensor.TYPE_ACCELEROMETER,
)

private fun rollPitchFromRotationVector(values: FloatArray): Pair<Float, Float> {
    val rotation = FloatArray(9)
    if (values.size < 3) return 0f to 0f
    SensorManager.getRotationMatrixFromVector(rotation, values)
    val roll = atan2(rotation[1].toDouble(), rotation[4].toDouble()).toFloat()
    val pitch = atan2(
        -rotation[2].toDouble(),
        sqrt(rotation[0].toDouble().pow(2.0) + rotation[1].toDouble().pow(2.0)),
    ).toFloat()
    return roll to pitch
}

private fun rollPitchFromGravity(values: FloatArray): Pair<Float, Float> {
    val gx = (values[0] / 9.81f).coerceIn(-1f, 1f)
    val gy = (values[1] / 9.81f).coerceIn(-1f, 1f)
    return atan2(gx.toDouble(), 1.0).toFloat() to atan2(gy.toDouble(), 1.0).toFloat()
}

private fun rollPitchFromAcceleration(values: FloatArray): Pair<Float, Float> =
    (values[0] / 9.81f).coerceIn(-1f, 1f) to (values[1] / 9.81f).coerceIn(-1f, 1f)
