package com.folioplus.fork.controlcenter

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.mccal.folio.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Preset durations for the Caffeine (Keep Screen On) tile (#Task 2.5). */
internal enum class CaffeineDuration(val minutes: Int?) {
    OFF(0),
    FIVE_MIN(5),
    FIFTEEN_MIN(15),
    THIRTY_MIN(30),
    INFINITE(null);

    fun next(): CaffeineDuration = entries[(ordinal + 1) % entries.size]
}

internal data class CaffeineState(
    val duration: CaffeineDuration = CaffeineDuration.OFF,
    val remainingSeconds: Int = 0,
) {
    val active: Boolean get() = duration != CaffeineDuration.OFF
}

/**
 * Pure, permission-free Caffeine wake controller:
 * - Zero `WAKE_LOCK` manifest permission required: signals `EverywhereOverlay` / active `MainActivity` window
 *   to attach a `FLAG_KEEP_SCREEN_ON` flag while active, and clears itself automatically on screen lock (`ACTION_SCREEN_OFF`).
 */
internal object CaffeineController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(CaffeineState())
    val state = _state.asStateFlow()

    private var timerJob: Job? = null
    private var receiverRegistered = false
    private var registeredContext: Context? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) disable()
        }
    }

    fun cycle(context: Context) {
        val next = _state.value.duration.next()
        set(context, next)
    }

    fun set(context: Context, duration: CaffeineDuration) {
        timerJob?.cancel()
        if (duration == CaffeineDuration.OFF) {
            disable()
            return
        }
        ensureReceiver(context.applicationContext)
        val totalSeconds = (duration.minutes ?: 0) * 60
        _state.value = CaffeineState(duration, totalSeconds)
        if (duration.minutes != null) {
            timerJob = scope.launch {
                var left = totalSeconds
                while (left > 0) {
                    delay(1_000L)
                    left -= 1
                    _state.value = CaffeineState(duration, left)
                }
                disable()
            }
        }
    }

    fun disable() {
        timerJob?.cancel()
        timerJob = null
        _state.value = CaffeineState(CaffeineDuration.OFF, 0)
        registeredContext?.let { ctx ->
            if (receiverRegistered) {
                runCatching { ctx.unregisterReceiver(screenOffReceiver) }
                receiverRegistered = false
            }
        }
    }

    fun formatBadge(context: Context, state: CaffeineState): String? = when {
        !state.active -> null
        state.duration == CaffeineDuration.INFINITE -> context.getString(R.string.cc_caffeine_inf)
        state.remainingSeconds >= 60 -> "${(state.remainingSeconds + 59) / 60}m"
        else -> "${state.remainingSeconds.coerceAtLeast(1)}s"
    }

    private fun ensureReceiver(appContext: Context) {
        if (receiverRegistered) return
        registeredContext = appContext
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }
}
