package com.folioplus.fork.glass

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * Off-main-thread Rec. 709 spatial luminance grid (`cols x rows`) sampled from center-cropped
 * Home wallpaper matching `DuneWallpaper` scaling. Allows `HOME_WALLPAPER_GLASS` containers
 * to adapt frosted charcoal contrast locally per region in O(1) lookup time.
 */
@Immutable
class WallpaperLuminanceGrid(
    val cols: Int,
    val rows: Int,
    val values: FloatArray,
) {
    init {
        require(cols > 0 && rows > 0 && values.size == cols * rows)
    }

    /** Returns mean relative luminance `[0f..1f]` inside normalized `[0..1]` root rect. */
    fun averageLuminance(normRect: Rect): Float {
        if (values.isEmpty()) return 0.5f
        val left = normRect.left.coerceIn(0f, 1f)
        val top = normRect.top.coerceIn(0f, 1f)
        val right = normRect.right.coerceIn(left, 1f)
        val bottom = normRect.bottom.coerceIn(top, 1f)

        val c0 = (left * cols).toInt().coerceIn(0, cols - 1)
        val c1 = ((right * cols).toInt()).coerceIn(c0, cols - 1)
        val r0 = (top * rows).toInt().coerceIn(0, rows - 1)
        val r1 = ((bottom * rows).toInt()).coerceIn(r0, rows - 1)

        var sum = 0f
        var count = 0
        for (r in r0..r1) {
            val rowOffset = r * cols
            for (c in c0..c1) {
                sum += values[rowOffset + c]
                count++
            }
        }
        return if (count > 0) (sum / count).coerceIn(0f, 1f) else 0.5f
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is WallpaperLuminanceGrid && cols == other.cols && rows == other.rows && values.contentEquals(other.values))

    override fun hashCode(): Int {
        var result = cols
        result = 31 * result + rows
        result = 31 * result + values.contentHashCode()
        return result
    }

    companion object {
        const val DEFAULT_COLS = 16
        const val DEFAULT_ROWS = 32

        fun fromBitmap(
            bitmap: Bitmap?,
            targetWidthPx: Int = 1080,
            targetHeightPx: Int = 2400,
            cols: Int = DEFAULT_COLS,
            rows: Int = DEFAULT_ROWS,
        ): WallpaperLuminanceGrid? {
            if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
            if (cols <= 0 || rows <= 0) return null
            val readable = if (Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
                runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return null
            } else {
                bitmap
            }
            return try {
                val destW = targetWidthPx.coerceAtLeast(1)
                val destH = targetHeightPx.coerceAtLeast(1)
                val srcW = readable.width
                val srcH = readable.height
                val srcAspect = srcW.toFloat() / srcH.toFloat()
                val dstAspect = destW.toFloat() / destH.toFloat()

                val cropW: Float
                val cropH: Float
                if (srcAspect > dstAspect) {
                    cropH = srcH.toFloat()
                    cropW = cropH * dstAspect
                } else {
                    cropW = srcW.toFloat()
                    cropH = cropW / dstAspect
                }
                val cropLeft = ((srcW - cropW) * 0.5f).coerceAtLeast(0f)
                val cropTop = ((srcH - cropH) * 0.5f).coerceAtLeast(0f)

                val out = FloatArray(cols * rows)
                for (r in 0 until rows) {
                    val v = (r + 0.5f) / rows.toFloat()
                    val py = (cropTop + v * cropH).toInt().coerceIn(0, srcH - 1)
                    val rowOffset = r * cols
                    for (c in 0 until cols) {
                        val u = (c + 0.5f) / cols.toFloat()
                        val px = (cropLeft + u * cropW).toInt().coerceIn(0, srcW - 1)
                        val argb = readable.getPixel(px, py)
                        out[rowOffset + c] = relativeLuminanceArgb(argb)
                    }
                }
                WallpaperLuminanceGrid(cols, rows, out)
            } finally {
                if (readable !== bitmap) readable.recycle()
            }
        }

        fun relativeLuminanceArgb(argb: Int): Float {
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            return (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
        }
    }
}

internal val LocalWallpaperLuminanceGrid = staticCompositionLocalOf<WallpaperLuminanceGrid?> { null }

/** Pure adaptive frost & WCAG contrast helpers (#Track A5 / A6). */
internal object LiquidGlassAdaptiveContrast {
    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Maps local wallpaper region luminance `[0..1]` + slider `level` `[0..1]` to adaptive charcoal
     * frost glaze alpha so white Home/widget ink stays >= 4.5:1 legible over bright anime/pastel patches
     * while dark wallpaper regions stay crystal clear and airy.
     */
    fun adaptiveFrostAlpha(regionLuminance: Float, sliderLevel: Float): Float {
        val lum = if (regionLuminance.isFinite()) regionLuminance.coerceIn(0f, 1f) else 0.5f
        val lvl = if (sliderLevel.isFinite()) sliderLevel.coerceIn(0f, 1f) else LiquidGlassLook.DEFAULT_LEVEL
        val brightRamp = smoothstep(0.30f, 0.75f, lum)
        // Base curves at slider midpoint (0.5): dark = 0.16f, bright pastel = 0.44f.
        val minAtLvl = if (lvl <= 0.5f) {
            0.08f + (0.16f - 0.08f) * (lvl * 2f)
        } else {
            0.16f + (0.36f - 0.16f) * ((lvl - 0.5f) * 2f)
        }
        val maxAtLvl = if (lvl <= 0.5f) {
            0.34f + (0.44f - 0.34f) * (lvl * 2f)
        } else {
            0.44f + (0.64f - 0.44f) * ((lvl - 0.5f) * 2f)
        }
        return (minAtLvl + (maxAtLvl - minAtLvl) * brightRamp).coerceIn(0.06f, 0.85f)
    }

    /**
     * Gentle adaptive micro-veil added ONLY in Clear/Low-Tint mode (`tintAmount < 0.45f`) when underlying
     * wallpaper region luminance exceeds `0.70f` (e.g., pastel sky/anime hair), keeping white text readable
     * without ruining crystal-clear transparency.
     */
    fun brightWallpaperGuard(regionLuminance: Float, tintAmount: Float): Float {
        val lum = if (regionLuminance.isFinite()) regionLuminance.coerceIn(0f, 1f) else 0.5f
        val t = if (tintAmount.isFinite()) tintAmount.coerceIn(0f, 1f) else 0f
        return ((lum - 0.70f) / 0.30f).coerceIn(0f, 1f) * (1f - 0.78f * (t / 0.75f).coerceIn(0f, 1f)) * 0.09f
    }

    /** Exact WCAG 2.1 relative luminance for Compose [Color]. */
    fun relativeLuminance(color: Color): Float {
        fun lin(c: Float): Float = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
    }

    /** Composites translucent [fg] over opaque [bg] and computes WCAG contrast ratio `>= 1f`. */
    fun contrastRatio(fg: Color, bg: Color): Float {
        val a = fg.alpha.coerceIn(0f, 1f)
        val r = fg.red * a + bg.red * (1f - a)
        val g = fg.green * a + bg.green * (1f - a)
        val b = fg.blue * a + bg.blue * (1f - a)
        val l1 = relativeLuminance(Color(r, g, b, 1f))
        val l2 = relativeLuminance(bg.copy(alpha = 1f))
        val bright = maxOf(l1, l2)
        val dark = minOf(l1, l2)
        return (bright + 0.05f) / (dark + 0.05f)
    }
}
