package com.mccal.folio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassAdaptiveContrast
import com.folioplus.fork.glass.LiquidGlassEngine
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.WallpaperLuminanceGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiquidGlassOpticalTest {

    @Test
    fun `wallpaper luminance grid distinguishes pure white pure black and split regions`() {
        val whiteBmp = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.White.toArgb())
        }
        val blackBmp = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.Black.toArgb())
        }
        val splitBmp = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).also { bmp ->
            val black = Color.Black.toArgb()
            val white = Color.White.toArgb()
            for (y in 0 until 240) {
                for (x in 0 until 108) {
                    bmp.setPixel(x, y, if (x < 54) black else white)
                }
            }
        }

        val whiteGrid = WallpaperLuminanceGrid.fromBitmap(whiteBmp, 1080, 2400)
        val blackGrid = WallpaperLuminanceGrid.fromBitmap(blackBmp, 1080, 2400)
        val splitGrid = WallpaperLuminanceGrid.fromBitmap(splitBmp, 1080, 2400)

        assertNotNull(whiteGrid)
        assertNotNull(blackGrid)
        assertNotNull(splitGrid)

        val fullRect = Rect(0f, 0f, 1f, 1f)
        assertEquals(1.0f, whiteGrid!!.averageLuminance(fullRect), 0.02f)
        assertEquals(0.0f, blackGrid!!.averageLuminance(fullRect), 0.02f)

        val leftLum = splitGrid!!.averageLuminance(Rect(0f, 0f, 0.42f, 1f))
        val rightLum = splitGrid.averageLuminance(Rect(0.58f, 0f, 1f, 1f))
        assertTrue("Expected dark left half, got $leftLum", leftLum < 0.05f)
        assertTrue("Expected bright right half, got $rightLum", rightLum > 0.95f)

        val darkAlpha = LiquidGlassAdaptiveContrast.adaptiveFrostAlpha(leftLum, LiquidGlassLook.DEFAULT_LEVEL)
        val brightAlpha = LiquidGlassAdaptiveContrast.adaptiveFrostAlpha(rightLum, LiquidGlassLook.DEFAULT_LEVEL)
        assertTrue(
            "Bright region frost ($brightAlpha) must be significantly stronger than dark region frost ($darkAlpha)",
            brightAlpha - darkAlpha >= 0.24f,
        )
    }

    @Test
    fun `glass optical invariants keep bevel crisp and status dnd badge high contrast`() {
        assertTrue(LiquidGlassEngine.MAX_SPECULAR_BEVEL_DP <= 1.0f)
        assertTrue(LiquidGlassEngine.OUTER_CONTRAST_RIM_DP <= 1.0f)
        assertEquals(
            listOf(GlassSurfaceRole.HOME_WALLPAPER_GLASS, GlassSurfaceRole.OVERLAY_FROSTED_GLASS),
            GlassSurfaceRole.entries,
        )

        // Composite translucent DND fill over Status Capsule dark charcoal surface to check real legibility.
        val capsuleBase = FolioColors.SurfaceCard
        val fill = FolioGlass.statusDndFill
        val a = fill.alpha
        val compositedBg = Color(
            red = fill.red * a + capsuleBase.red * (1f - a),
            green = fill.green * a + capsuleBase.green * (1f - a),
            blue = fill.blue * a + capsuleBase.blue * (1f - a),
            alpha = 1f,
        )
        val ratio = LiquidGlassAdaptiveContrast.contrastRatio(FolioGlass.statusDndInk, compositedBg)
        assertTrue("DND status ink/fill contrast ratio ($ratio) must meet WCAG AA >= 4.5:1", ratio >= 4.5f)
    }
}
