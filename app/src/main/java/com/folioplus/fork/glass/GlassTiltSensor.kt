package com.folioplus.fork.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure gyroscope/gravity math helpers for iOS 27 Dynamic Liquid Glass specular tilt (#Track 3.2).
 * Maps phone tilt monotonically within `120° ± 22°` (`98°..142°`), smooths via low-pass filter,
 * and falls back cleanly to static `120°` when disabled, paused, or Reduce Motion is active.
 */
internal object GlassTiltMath {
    const val DEFAULT_ANGLE_DEG = 120f
    const val MAX_DELTA_DEG = 22f
    const val MIN_ANGLE_DEG = DEFAULT_ANGLE_DEG - MAX_DELTA_DEG
    const val MAX_ANGLE_DEG = DEFAULT_ANGLE_DEG + MAX_DELTA_DEG
    const val LOW_PASS_ALPHA = 0.12f
    private const val EARTH_GRAVITY = 9.80665f

    fun angleFromGravity(gx: Float, gy: Float, gz: Float): Float {
        if (!gx.isFinite() || !gy.isFinite() || !gz.isFinite()) return DEFAULT_ANGLE_DEG
        val rollTerm = (gx / EARTH_GRAVITY).coerceIn(-1f, 1f)
        val pitchTerm = (gy / EARTH_GRAVITY).coerceIn(-1f, 1f)
        val combined = (rollTerm * 1.10f + pitchTerm * 0.40f).coerceIn(-1f, 1f)
        return (DEFAULT_ANGLE_DEG + combined * MAX_DELTA_DEG).coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG)
    }

    fun angleFromRotationVector(rx: Float, ry: Float, rz: Float, rw: Float? = null): Float {
        if (!rx.isFinite() || !ry.isFinite() || !rz.isFinite()) return DEFAULT_ANGLE_DEG
        val computedW = rw?.takeIf { it.isFinite() } ?: run {
            val magSq = rx * rx + ry * ry + rz * rz
            if (magSq <= 1f) sqrt(1f - magSq) else 0f
        }
        val norm = sqrt(rx * rx + ry * ry + rz * rz + computedW * computedW)
        if (norm < 1e-4f || !norm.isFinite()) return DEFAULT_ANGLE_DEG
        val x = rx / norm
        val y = ry / norm
        val z = rz / norm
        val w = computedW / norm
        val gx = 2f * (x * z - w * y) * EARTH_GRAVITY
        val gy = 2f * (y * z + w * x) * EARTH_GRAVITY
        val gz = (1f - 2f * (x * x + y * y)) * EARTH_GRAVITY
        return angleFromGravity(gx, gy, gz)
    }

    fun lowPassStep(currentDeg: Float, targetDeg: Float, alpha: Float = LOW_PASS_ALPHA): Float {
        val safeCur = if (currentDeg.isFinite()) currentDeg.coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG) else DEFAULT_ANGLE_DEG
        val safeTarget = if (targetDeg.isFinite()) targetDeg.coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG) else DEFAULT_ANGLE_DEG
        val safeAlpha = if (alpha.isFinite()) alpha.coerceIn(0.01f, 1f) else LOW_PASS_ALPHA
        return (safeCur + safeAlpha * (safeTarget - safeCur)).coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG)
    }

    fun effectiveAngleDeg(sensorAngleDeg: Float, settingEnabled: Boolean, reduceMotion: Boolean): Float {
        if (!settingEnabled || reduceMotion || !sensorAngleDeg.isFinite()) return DEFAULT_ANGLE_DEG
        return sensorAngleDeg.coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG)
    }

    /**
     * Rotates the baseline top-left-to-bottom-right corner diagonal `(0,0) -> (w,h)` around
     * card center by `angleDeg - 120°`, keeping zero allocation when called during draw phase.
     */
    fun specularGradientEndpoints(width: Float, height: Float, angleDeg: Float): Pair<Offset, Offset> {
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
            return Offset.Zero to Offset.Zero
        }
        val clampedDeg = if (angleDeg.isFinite()) angleDeg.coerceIn(MIN_ANGLE_DEG, MAX_ANGLE_DEG) else DEFAULT_ANGLE_DEG
        val deltaDeg = clampedDeg - DEFAULT_ANGLE_DEG
        if (kotlin.math.abs(deltaDeg) < 0.05f) {
            return Offset.Zero to Offset(width, height)
        }
        val rad = (deltaDeg * PI / 180.0).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val dx = -cx
        val dy = -cy
        val rx = dx * c - dy * s
        val ry = dx * s + dy * c
        return Offset(cx + rx, cy + ry) to Offset(cx - rx, cy - ry)
    }
}

/** Draw-phase reader so `120° ± 22°` glass specular rotation causes ZERO composable recomposition. */
internal val LocalGlassLightAngleProvider = staticCompositionLocalOf<() -> Float> {
    { GlassTiltMath.DEFAULT_ANGLE_DEG }
}

/**
 * Lifecycle-gated rotation/gravity listener active strictly while `RESUMED && enabled && !reduceMotion`.
 * Immediately unregisters in `ON_PAUSE` / dispose for 0.0% background battery drain.
 */
@Composable
internal fun rememberGlassTiltAngleProvider(
    enabled: Boolean,
    reduceMotion: Boolean,
): () -> Float {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val angleState = remember { mutableFloatStateOf(GlassTiltMath.DEFAULT_ANGLE_DEG) }

    DisposableEffect(context, lifecycleOwner, enabled, reduceMotion) {
        if (!enabled || reduceMotion) {
            angleState.floatValue = GlassTiltMath.DEFAULT_ANGLE_DEG
            return@DisposableEffect onDispose {}
        }

        val sm = runCatching { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }.getOrNull()
        val rotSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val gravSensor = if (rotSensor == null) sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) else null
        val sensor = rotSensor ?: gravSensor
        if (sm == null || sensor == null) {
            angleState.floatValue = GlassTiltMath.DEFAULT_ANGLE_DEG
            return@DisposableEffect onDispose {}
        }

        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val vals = event.values ?: return
                val target = when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR if vals.size >= 3 ->
                        GlassTiltMath.angleFromRotationVector(vals[0], vals[1], vals[2], vals.getOrNull(3))
                    Sensor.TYPE_GRAVITY if vals.size >= 3 ->
                        GlassTiltMath.angleFromGravity(vals[0], vals[1], vals[2])
                    else -> GlassTiltMath.DEFAULT_ANGLE_DEG
                }
                angleState.floatValue = GlassTiltMath.lowPassStep(angleState.floatValue, target)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun registerIfResumed() {
            if (!registered && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registered = runCatching {
                    sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                }.getOrDefault(false)
            }
        }

        fun unregisterAndReset() {
            if (registered) {
                runCatching { sm.unregisterListener(listener) }
                registered = false
            }
            angleState.floatValue = GlassTiltMath.DEFAULT_ANGLE_DEG
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerIfResumed()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> unregisterAndReset()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        registerIfResumed()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterAndReset()
        }
    }

    return remember(angleState, enabled, reduceMotion) {
        { GlassTiltMath.effectiveAngleDeg(angleState.floatValue, enabled, reduceMotion) }
    }
}
