package com.mccal.folio

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsPeekPerformanceTest {

    @Test
    fun updatingPeekFraction100TimesNeverFlipsActiveFlag() {
        val peek = SettingsPeekController()
        assertFalse(peek.active)

        peek.start(label = "Glass Tint & Depth", valueLabel = "0%", fraction = 0f, bounds = Rect(0f, 0f, 100f, 40f))
        assertTrue(peek.active)

        for (i in 1..100) {
            val f = i / 100f
            peek.update(valueLabel = "$i%", fraction = f)
            assertTrue("active must remain monotonically true without toggling during drag step $i", peek.active)
            assertEquals("$i%", peek.valueLabel)
            assertEquals(f, peek.fraction, 1e-4f)
        }

        peek.end()
        assertFalse(peek.active)
    }

    @Test
    fun rapidSliderTicksCoalesceAndFlushPendingWritesImmediately() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = app.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(SettingKeys.STATE, """{"schema":2,"liquidGlassLevel":0.25}""").commit()

        val model = LauncherModel(app)
        assertFalse("Seeded state must load cleanly without damaged layout flag", model.layoutDamaged)

        var stateWrites = 0
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SettingKeys.STATE) stateWrites++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        try {
            for (i in 1..50) {
                model.setLiquidGlassLevel(i / 50f)
            }
            assertEquals("50 rapid 120Hz slider updates must not perform synchronous prefs writes", 0, stateWrites)

            model.flushPending()
            assertEquals("flushPending must coalesce the 50 slider ticks into one synchronous commit", 1, stateWrites)
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }

        val afterFlush = prefs.getString(SettingKeys.STATE, null)
        assertNotNull("flushPending must persist the latest slider value immediately", afterFlush)
        val persisted = decodeLauncherState(afterFlush!!, null)
        assertTrue("Flushed state must contain the final slider value 1.0f", abs(1.0f - persisted.liquidGlassLevel) < 0.02f)
    }
}
