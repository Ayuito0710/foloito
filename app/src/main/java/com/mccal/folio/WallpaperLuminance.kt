package com.mccal.folio

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils

/**
 * Fix #9: Permission-free system wallpaper relative luminance observer.
 *
 * Uses `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` (requires ZERO storage permissions
 * on Android 8.1–16) and listens live via `OnColorsChangedListener` so bright pastel/white
 * wallpapers (`luminance > 0.75f`) automatically engage subtle neutral inner scrims and
 * soft ambient glyph shadows.
 */
internal val LocalWallpaperLuminance = staticCompositionLocalOf { 0.5f }

object WallpaperLuminanceHelper {

    fun computeLuminance(colors: WallpaperColors?): Float {
        if (colors == null) return 0.5f
        val primaryLum = ColorUtils.calculateLuminance(colors.primaryColor.toArgb()).toFloat()
        val secondaryLum = (colors.secondaryColor ?: colors.primaryColor)
            .let { ColorUtils.calculateLuminance(it.toArgb()).toFloat() }
        val tertiaryLum = (colors.tertiaryColor ?: colors.secondaryColor ?: colors.primaryColor)
            .let { ColorUtils.calculateLuminance(it.toArgb()).toFloat() }
        return (0.55f * primaryLum + 0.30f * secondaryLum + 0.15f * tertiaryLum).coerceIn(0f, 1f)
    }

    fun querySystemWallpaperLuminance(context: Context): Float = runCatching {
        val manager = WallpaperManager.getInstance(context) ?: return@runCatching 0.5f
        computeLuminance(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
    }.getOrDefault(0.5f)
}

@Composable
internal fun rememberSystemWallpaperLuminance(
    systemWallpaper: Boolean,
    tone: WallpaperTone = LocalWallpaperTone.current,
): Float {
    val context = LocalContext.current
    var systemLuminance by remember {
        mutableFloatStateOf(WallpaperLuminanceHelper.querySystemWallpaperLuminance(context))
    }

    DisposableEffect(context, systemWallpaper) {
        if (!systemWallpaper) {
            onDispose { }
        } else {
            val manager = runCatching { WallpaperManager.getInstance(context) }.getOrNull()
            systemLuminance = WallpaperLuminanceHelper.computeLuminance(
                runCatching { manager?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull(),
            )
            val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
                if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                    systemLuminance = WallpaperLuminanceHelper.computeLuminance(colors)
                }
            }
            if (manager != null) {
                runCatching {
                    manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
                }
            }
            onDispose {
                if (manager != null) {
                    runCatching { manager.removeOnColorsChangedListener(listener) }
                }
            }
        }
    }

    if (systemWallpaper) return systemLuminance
    val primaryLum = tone.primary?.let { Color(it).luminance() }
    val secondaryLum = tone.secondary?.let { Color(it).luminance() }
    return when {
        primaryLum != null && secondaryLum != null -> (0.65f * primaryLum + 0.35f * secondaryLum).coerceIn(0f, 1f)
        primaryLum != null -> primaryLum.coerceIn(0f, 1f)
        tone.prefersDarkText -> 0.82f
        else -> 0.28f
    }
}
