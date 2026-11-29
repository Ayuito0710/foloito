package com.folioplus.fork.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.core.ForkFeatureFlags
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioMotion
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.LauncherBackgroundCache
import com.mccal.folio.LocalReduceMotion
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.WallpaperTone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Strict optical separation between Home wallpaper glass and full-screen Overlay glass (#Track A4). */
internal enum class GlassSurfaceRole {
    HOME_WALLPAPER_GLASS,
    OVERLAY_FROSTED_GLASS,
}

/**
 * Per-component optical calibration matrix (#Step 5 §2.6).
 * Scales curved meniscus width, Snell displacement, chromatic dispersion, and specular gain per container scale.
 */
internal enum class GlassSurfaceKind(
    val bevelDp: Float,
    val baseRefractDp: Float,
    val maxExtremeRefractDp: Float,
    val chromaMultiplier: Float,
    val specularGain: Float,
    val defaultRole: GlassSurfaceRole,
    val requiresPreBlurredBackdrop: Boolean = false,
) {
    HOME_WIDGET(
        bevelDp = 20.0f,
        baseRefractDp = 34.5f,
        maxExtremeRefractDp = 72.0f,
        chromaMultiplier = 1.00f,
        specularGain = 1.05f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    ),
    LARGE_FOLDER(
        bevelDp = 21.0f,
        baseRefractDp = 34.5f,
        maxExtremeRefractDp = 72.0f,
        chromaMultiplier = 1.00f,
        specularGain = 1.05f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    ),
    SIDE_BAR_CAPSULE(
        bevelDp = 17.5f,
        baseRefractDp = 30.8f,
        maxExtremeRefractDp = 64.0f,
        chromaMultiplier = 0.95f,
        specularGain = 1.00f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    ),
    HOME_PILL(
        bevelDp = 13.5f,
        baseRefractDp = 23.0f,
        maxExtremeRefractDp = 48.0f,
        chromaMultiplier = 0.85f,
        specularGain = 0.96f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    ),
    FOLDER_ICON(
        bevelDp = 14.0f,
        baseRefractDp = 22.1f,
        maxExtremeRefractDp = 46.0f,
        chromaMultiplier = 0.90f,
        specularGain = 1.00f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    ),
    FOLDER_PANEL(
        bevelDp = 22.0f,
        baseRefractDp = 32.6f,
        maxExtremeRefractDp = 68.0f,
        chromaMultiplier = 0.90f,
        specularGain = 1.02f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
        requiresPreBlurredBackdrop = true,
    ),
    SPOTLIGHT_WINDOW(
        bevelDp = 20.0f,
        baseRefractDp = 26.9f,
        maxExtremeRefractDp = 56.0f,
        chromaMultiplier = 0.80f,
        specularGain = 1.00f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
        requiresPreBlurredBackdrop = true,
    ),
    SWITCHER_DRAWER(
        bevelDp = 18.0f,
        baseRefractDp = 28.8f,
        maxExtremeRefractDp = 60.0f,
        chromaMultiplier = 0.90f,
        specularGain = 1.00f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
        requiresPreBlurredBackdrop = true,
    ),
    CONTEXT_MENU(
        bevelDp = 14.0f,
        baseRefractDp = 21.1f,
        maxExtremeRefractDp = 44.0f,
        chromaMultiplier = 0.75f,
        specularGain = 0.95f,
        defaultRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
        requiresPreBlurredBackdrop = true,
    ),
    OVERLAY_PANEL(
        bevelDp = 11.0f,
        baseRefractDp = 0.0f,
        maxExtremeRefractDp = 0.0f,
        chromaMultiplier = 0.0f,
        specularGain = 0.88f,
        defaultRole = GlassSurfaceRole.OVERLAY_FROSTED_GLASS,
    ),
}

/** Complete 5-slider iOS 26 / Figma Liquid Glass user configuration (#Step 6 & #Step 7). */
@Immutable
internal data class OpticalGlassConfig(
    val transparency: Float = 0.08f,
    val blur: Float = 0.14f,
    val refraction: Float = 0.55f,
    val colorSharpness: Float = 0.60f,
    val specularGloss: Float = 0.85f,
    val tone: LiquidGlassTone = LiquidGlassTone.LIGHT,
) {
    companion object {
        val Clear = OpticalGlassConfig(
            transparency = 0.08f,
            blur = 0.14f,
            refraction = 0.55f,
            colorSharpness = 0.60f,
            specularGloss = 0.85f,
            tone = LiquidGlassTone.LIGHT,
        )
        val Tinted = OpticalGlassConfig(
            transparency = 0.60f,
            blur = 0.46f,
            refraction = 0.55f,
            colorSharpness = 0.52f,
            specularGloss = 0.80f,
            tone = LiquidGlassTone.LIGHT,
        )
        val Extreme = OpticalGlassConfig(
            transparency = 0.12f,
            blur = 0.28f,
            refraction = 0.95f,
            colorSharpness = 0.75f,
            specularGloss = 1.00f,
            tone = LiquidGlassTone.LIGHT,
        )

        fun fromLegacyLevel(level: Float, tone: LiquidGlassTone = LiquidGlassTone.LIGHT): OpticalGlassConfig {
            val t = if (level.isFinite()) level.coerceIn(0f, 1f) else 0f
            val transparency = (0.055f + 0.89f * (0.70f * t + 0.30f * t * t)).coerceIn(0f, 1f)
            val blur = ((2.8f + (11.5f - 2.8f) * (t * t * (3f - 2f * t))) / 20.0f).coerceIn(0f, 1f)
            val refraction = (0.55f * (1.0f - 0.14f * t)).coerceIn(0f, 1f)
            val colorSharpness = (0.60f - 0.10f * t).coerceIn(0f, 1f)
            return OpticalGlassConfig(
                transparency = transparency,
                blur = blur,
                refraction = refraction,
                colorSharpness = colorSharpness,
                specularGloss = 0.85f,
                tone = tone,
            )
        }
    }
}

internal val LocalOpticalGlassConfig = staticCompositionLocalOf { OpticalGlassConfig.Clear }

/** Resolved continuous iOS 26/27 optical lens parameters (#Step 5–7). */
@Immutable
internal data class OpticalLiquidGlassParams(
    val tintFactor: Float,
    val blurDp: Float,
    val tintAlpha: Float,
    val refractScale: Float,
    val refractDp: Float,
    val wrapFoldStrength: Float = 0.48f,
    val bevelDp: Float,
    val chromaStrength: Float,
    val specularGain: Float,
    val outlineAlpha: Float,
    val colorSharpness: Float = 0.60f,
    val domeMag: Float = 0.55f,
    val darkModeMix: Float = 0f,
    val tone: LiquidGlassTone = LiquidGlassTone.LIGHT,
    val absorption: Float = 0.085f,
)

internal fun resolveOpticalLiquidGlass(
    config: OpticalGlassConfig,
    outlineStrength: Float,
    regionLuminance: Float,
    surfaceKind: GlassSurfaceKind,
    resolvedTone: LiquidGlassResolvedTone = LiquidGlassToneRegistry.resolveTone(
        mode = if (config.tone == LiquidGlassTone.DARK) LiquidGlassToneMode.DARK else LiquidGlassToneMode.LIGHT,
        systemDark = false,
    ),
): OpticalLiquidGlassParams {
    val transparency = if (config.transparency.isFinite()) config.transparency.coerceIn(0f, 1f) else 0.08f
    val blurNorm = if (config.blur.isFinite()) config.blur.coerceIn(0f, 1f) else 0.14f
    val r = if (config.refraction.isFinite()) config.refraction.coerceIn(0f, 1f) else 0.55f
    val sharpness = if (config.colorSharpness.isFinite()) config.colorSharpness.coerceIn(0f, 1f) else 0.60f
    val gloss = if (config.specularGloss.isFinite()) config.specularGloss.coerceIn(0f, 1f) else 0.85f
    val lum = if (regionLuminance.isFinite()) regionLuminance.coerceIn(0f, 1f) else 0.35f
    val rawOutline = if (outlineStrength.isFinite()) outlineStrength.coerceIn(0.25f, 1.40f) else 1.0f
    val darkMix = resolvedTone.darkModeMix.coerceIn(0f, 1f)

    val blurDp = when (surfaceKind) {
        GlassSurfaceKind.CONTEXT_MENU -> (blurNorm * 20.0f).coerceIn(8.0f, 13.5f)
        GlassSurfaceKind.OVERLAY_PANEL -> 0.0f
        else -> blurNorm * 20.0f
    }

    val lightBaseTint = when (surfaceKind) {
        GlassSurfaceKind.OVERLAY_PANEL -> 0.34f + 0.10f * transparency
        GlassSurfaceKind.FOLDER_PANEL,
        GlassSurfaceKind.SPOTLIGHT_WINDOW,
        GlassSurfaceKind.SWITCHER_DRAWER -> 0.12f + 0.22f * transparency
        else -> 0.02f + 0.36f * transparency
    }
    val darkBaseTint = resolvedTone.minTintAlpha + (resolvedTone.maxTintAlpha - resolvedTone.minTintAlpha) * transparency
    val blendedBaseTint = lightBaseTint + (darkBaseTint - lightBaseTint) * darkMix
    val brightGuard = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL || darkMix > 0.5f) {
        0f
    } else {
        LiquidGlassAdaptiveContrast.brightWallpaperGuard(lum, transparency) * (1f - darkMix)
    }
    val tintAlpha = (blendedBaseTint + brightGuard).coerceAtMost(resolvedTone.maxTintAlpha)

    val refractFactor = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) 0f else r * (0.72f + 0.28f * r)
    val refractDp = surfaceKind.maxExtremeRefractDp * refractFactor
    val wrapFoldStrength = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) {
        0f
    } else {
        ((r - 0.12f) / 0.88f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    }
    val refractScale = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) 0f else (refractFactor / 0.4807f).coerceIn(0f, 2.2f)
    val domeMag = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) 0f else r
    val chromaStrength = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) {
        0f
    } else {
        (r * 1.15f).coerceIn(0f, 1.20f) * surfaceKind.chromaMultiplier * (1.0f - 0.28f * transparency)
    }
    val specularGain = surfaceKind.specularGain * (gloss / 0.85f).coerceIn(0f, 1.45f)

    return OpticalLiquidGlassParams(
        tintFactor = transparency,
        blurDp = blurDp,
        tintAlpha = tintAlpha,
        refractScale = refractScale,
        refractDp = refractDp,
        wrapFoldStrength = wrapFoldStrength,
        bevelDp = surfaceKind.bevelDp,
        chromaStrength = chromaStrength,
        specularGain = specularGain,
        outlineAlpha = rawOutline,
        colorSharpness = sharpness,
        domeMag = domeMag,
        darkModeMix = darkMix,
        tone = if (darkMix >= 0.5f) LiquidGlassTone.DARK else LiquidGlassTone.LIGHT,
        absorption = 0.085f + (0.21f - 0.085f) * darkMix,
    )
}

/**
 * Compatibility optical curve overload mapping scalar `tintAmount` (`0f` = Clear .. `1f` = Tinted),
 * user `outlineStrength`, regional wallpaper luminance `[0..1]`, and [GlassSurfaceKind].
 */
internal fun resolveOpticalLiquidGlass(
    tintAmount: Float,
    outlineStrength: Float,
    regionLuminance: Float,
    surfaceKind: GlassSurfaceKind,
): OpticalLiquidGlassParams {
    val t = if (tintAmount.isFinite()) tintAmount.coerceIn(0f, 1f) else LiquidGlassLook.DEFAULT_LEVEL
    val lum = if (regionLuminance.isFinite()) regionLuminance.coerceIn(0f, 1f) else 0.35f
    val rawOutline = if (outlineStrength.isFinite()) outlineStrength.coerceIn(0.25f, 1.40f) else 1.0f
    val palette = LiquidGlassToneRegistry.resolve(LiquidGlassTone.LIGHT)

    val blurDp = if (surfaceKind == GlassSurfaceKind.CONTEXT_MENU) {
        10.0f
    } else if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) {
        0.0f
    } else {
        2.0f + (11.5f - 2.0f) * (t * t * (3f - 2f * t))
    }

    val baseTint = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) {
        0.34f + 0.10f * t
    } else {
        0.04f + (0.36f - 0.04f) * (0.70f * t + 0.30f * t * t)
    }
    val brightGuard = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) {
        0f
    } else {
        LiquidGlassAdaptiveContrast.brightWallpaperGuard(lum, t)
    }
    val tintAlpha = (baseTint + brightGuard).coerceAtMost(0.38f)

    val refractScale = 1.0f - 0.28f * t
    val refractDp = surfaceKind.baseRefractDp * refractScale
    val chromaStrength = (1.0f - 0.40f * t) * surfaceKind.chromaMultiplier

    return OpticalLiquidGlassParams(
        tintFactor = t,
        blurDp = blurDp,
        tintAlpha = tintAlpha,
        refractScale = refractScale,
        refractDp = refractDp,
        bevelDp = surfaceKind.bevelDp,
        chromaStrength = chromaStrength,
        specularGain = surfaceKind.specularGain,
        outlineAlpha = rawOutline,
        colorSharpness = 0.60f - 0.12f * t,
        domeMag = refractScale.coerceAtMost(1f),
        tone = LiquidGlassTone.LIGHT,
        absorption = palette.thicknessAbsorption,
    )
}

/** Resolved iOS 27 Liquid Glass surface look tokens. */
@Immutable
internal data class LiquidGlassLook(
    val level: Float,
    val onLight: Boolean,
    val solid: Boolean,
    val baseFillAlpha: Float,
    val baseColor: Color,
    val darkOuterRimAlpha: Float,
    val peakSpecularAlpha: Float,
    val midSpecularAlpha: Float,
    val waistSpecularAlpha: Float,
    val lowBounceAlpha: Float,
    val counterBounceAlpha: Float,
    val topGlazeAlpha: Float,
    val bottomGlazeAlpha: Float,
    val lensingStrength: Float,
    val maxDispPx: Float,
    val dispersionPx: Float,
    val outlineMultiplier: Float = 1.0f,
    val blurDp: Float = 2.0f,
    val bevelDp: Float = 15.5f,
    val specularGain: Float = 1.05f,
) {
    companion object {
        const val PRESET_CLEAR = 0.00f
        const val PRESET_TINTED = 0.65f
        const val DEFAULT_LEVEL = PRESET_CLEAR

        private fun piecewise(t: Float, clear: Float, balanced: Float, dense: Float): Float {
            val c = t.coerceIn(0f, 1f)
            return if (c <= 0.5f) {
                clear + (balanced - clear) * (c * 2f)
            } else {
                balanced + (dense - balanced) * ((c - 0.5f) * 2f)
            }
        }

        fun resolve(
            level: Float,
            onLight: Boolean,
            solid: Boolean,
            baseTintColor: Color? = null,
            outlineAlphaOverride: Float? = null,
            surfaceKind: GlassSurfaceKind = GlassSurfaceKind.HOME_WIDGET,
        ): LiquidGlassLook {
            val t = if (level.isFinite()) level.coerceIn(0f, 1f) else DEFAULT_LEVEL
            if (solid) {
                return LiquidGlassLook(
                    level = t,
                    onLight = onLight,
                    solid = true,
                    baseFillAlpha = if (onLight) 0.94f else 0.92f,
                    baseColor = baseTintColor?.let { lerp(FolioColors.SurfaceCard, it, 0.25f) } ?: FolioColors.SurfaceCard,
                    darkOuterRimAlpha = outlineAlphaOverride ?: 0.36f,
                    peakSpecularAlpha = 0.18f,
                    midSpecularAlpha = 0.06f,
                    waistSpecularAlpha = 0f,
                    lowBounceAlpha = 0f,
                    counterBounceAlpha = 0f,
                    topGlazeAlpha = 0f,
                    bottomGlazeAlpha = 0f,
                    lensingStrength = 0f,
                    maxDispPx = 0f,
                    dispersionPx = 0f,
                    outlineMultiplier = 0.35f,
                    blurDp = 0f,
                    bevelDp = surfaceKind.bevelDp,
                    specularGain = 0.35f,
                )
            }

            val outlineMultiplier = if (outlineAlphaOverride != null) {
                // Map legacy 0..0.50 Glass Outline slider smoothly into 0.25..1.40 shader gain
                (0.25f + (outlineAlphaOverride.coerceIn(0f, 0.60f) / 0.50f) * 1.15f).coerceIn(0.25f, 1.40f)
            } else {
                1.0f
            }

            val sampleLum = if (onLight) 0.86f else 0.28f
            val optical = resolveOpticalLiquidGlass(
                tintAmount = t,
                outlineStrength = outlineMultiplier,
                regionLuminance = sampleLum,
                surfaceKind = surfaceKind,
            )

            val neutralFrost = if (onLight) {
                lerp(FolioColors.FrostBase, FolioColors.SurfaceCard, 0.55f + 0.45f * t)
            } else {
                lerp(FolioColors.FrostBase, FolioColors.SecondaryBackground, 0.35f + 0.65f * t)
            }
            val resolvedBase = if (baseTintColor != null) {
                lerp(neutralFrost, baseTintColor, 0.24f + 0.20f * t)
            } else {
                neutralFrost
            }
            val rimAlpha = if (outlineAlphaOverride != null) {
                outlineAlphaOverride.coerceIn(0.06f, 0.45f)
            } else if (onLight) {
                piecewise(t, 0.16f, 0.22f, 0.24f)
            } else {
                piecewise(t, 0.12f, 0.16f, 0.18f)
            }

            return LiquidGlassLook(
                level = t,
                onLight = onLight,
                solid = false,
                baseFillAlpha = optical.tintAlpha,
                baseColor = resolvedBase,
                darkOuterRimAlpha = rimAlpha,
                peakSpecularAlpha = piecewise(t, 0.58f, 0.48f, 0.36f),
                midSpecularAlpha = piecewise(t, 0.22f, 0.16f, 0.10f),
                waistSpecularAlpha = 0.03f,
                lowBounceAlpha = piecewise(t, 0.12f, 0.09f, 0.05f),
                counterBounceAlpha = piecewise(t, 0.28f, 0.22f, 0.14f),
                topGlazeAlpha = piecewise(t, 0.06f, 0.05f, 0.03f),
                bottomGlazeAlpha = piecewise(t, 0.02f, 0.02f, 0.01f),
                lensingStrength = optical.refractScale,
                maxDispPx = optical.refractDp,
                dispersionPx = optical.chromaStrength,
                outlineMultiplier = outlineMultiplier,
                blurDp = optical.blurDp,
                bevelDp = optical.bevelDp,
                specularGain = optical.specularGain,
            )
        }

        fun syncedFrostValue(level: Float): Float {
            val t = if (level.isFinite()) level.coerceIn(0f, 1f) else DEFAULT_LEVEL
            return 0.04f + (0.36f - 0.04f) * (0.70f * t + 0.30f * t * t)
        }

        fun levelFromFrost(frost: Float): Float {
            val f = frost.coerceIn(0.04f, 0.85f)
            val norm = ((f - 0.04f) / (0.36f - 0.04f)).coerceIn(0f, 1f)
            // Inverse approximation of 0.70*t + 0.30*t*t
            val disc = 0.70f * 0.70f + 4f * 0.30f * norm
            return ((-0.70f + sqrt(disc)) / (2f * 0.30f)).coerceIn(0f, 1f)
        }

        fun concentricRadiusDp(outerRadiusDp: Dp, insetDp: Dp): Dp =
            (outerRadiusDp - insetDp).coerceAtLeast(0.dp)

        @StringRes
        fun readoutLabelRes(level: Float): Int? = when {
            level <= 0.04f -> R.string.liquid_glass_ultra_clear
            level in 0.46f..0.54f -> R.string.liquid_glass_balanced
            level >= 0.96f -> R.string.liquid_glass_tinted
            else -> null
        }

        fun readoutPercent(level: Float): Int = (level.coerceIn(0f, 1f) * 100f).toInt()
    }
}

internal val LocalLiquidGlassLook = staticCompositionLocalOf {
    LiquidGlassLook.resolve(LiquidGlassLook.DEFAULT_LEVEL, onLight = false, solid = false)
}

/** Quantized cache key ensuring `RenderEffect` & shader uniforms rebuild ONLY on real bucket transitions. */
@Immutable
internal data class GlassEffectKey(
    val wBucket: Int,
    val hBucket: Int,
    val rBucket: Int,
    val blurBucket: Int,
    val tintBucket: Int,
    val outlineBucket: Int,
    val lumBucket: Int,
    val lightAngleBucket: Int,
    val refractBucket: Int = 0,
    val sharpnessBucket: Int = 0,
    val specularBucket: Int = 0,
    val toneOrd: Int = 0,
    val darkMixBucket: Int = 0,
)

/**
 * Holds a single compiled [RuntimeShader] and quantized [RenderEffect] cache per composable instance,
 * preventing per-frame shader allocations on 120Hz displays (#Step 5 §2.8).
 */
@Stable
internal class OpticalGlassCacheHolder(
    private val runtimeShader: RuntimeShader?,
) {
    private var lastKey: GlassEffectKey? = null
    private var lastKind: GlassSurfaceKind? = null
    private var lastTintRgb: Int = 0
    private var cachedEffect: ComposeRenderEffect? = null

    fun getOrBuildEffect(
        sizePx: Size,
        cornerRadiusPx: Float,
        density: Float,
        params: OpticalLiquidGlassParams,
        tintColor: Color,
        regionLuminance: Float,
        lightAngleDeg: Float,
        surfaceKind: GlassSurfaceKind,
    ): ComposeRenderEffect? {
        if (sizePx.width < 2f || sizePx.height < 2f) return null
        val blurPx = params.blurDp * density
        val key = GlassEffectKey(
            wBucket = (sizePx.width / 2f).roundToInt(),
            hBucket = (sizePx.height / 2f).roundToInt(),
            rBucket = cornerRadiusPx.roundToInt(),
            blurBucket = (blurPx * 2f).roundToInt(),
            tintBucket = (params.tintAlpha * 100f).roundToInt(),
            refractBucket = (params.refractDp * 2f).roundToInt(),
            sharpnessBucket = (params.colorSharpness * 100f).roundToInt(),
            specularBucket = (params.specularGain * 100f).roundToInt(),
            outlineBucket = (params.outlineAlpha * 100f).roundToInt(),
            lumBucket = (regionLuminance * 100f).roundToInt(),
            lightAngleBucket = (lightAngleDeg * 2f).roundToInt(),
            toneOrd = params.tone.ordinal,
            darkMixBucket = (params.darkModeMix * 100f).roundToInt(),
        )
        val tintRgb = ((tintColor.red * 255f).roundToInt() shl 16) or
            ((tintColor.green * 255f).roundToInt() shl 8) or
            (tintColor.blue * 255f).roundToInt()
        if (key == lastKey && lastKind == surfaceKind && lastTintRgb == tintRgb && cachedEffect != null) {
            return cachedEffect
        }

        val effectiveBlurPx = if (surfaceKind.requiresPreBlurredBackdrop) 0f else blurPx
        val built = LiquidGlassEngine.buildComposeRenderEffect(
            sizePx = sizePx,
            cornerRadiusPx = cornerRadiusPx,
            density = density,
            blurRadiusPx = effectiveBlurPx,
            params = params,
            tintColor = tintColor,
            specularTint = if (params.darkModeMix > 0.5f) FolioColors.GlassRimTintDark else Color.White,
            lightAngleDeg = lightAngleDeg,
            runtimeShader = runtimeShader,
        )
        lastKey = key
        lastKind = surfaceKind
        lastTintRgb = tintRgb
        cachedEffect = built
        return built
    }
}

@Composable
internal fun rememberOpticalGlassCache(
    needsShader: Boolean,
): OpticalGlassCacheHolder {
    val shader = remember(needsShader) {
        if (Build.VERSION.SDK_INT >= 33 && needsShader) {
            LiquidGlassEngine.createLiquidLensShaderOrNull()
        } else null
    }
    return remember(shader) { OpticalGlassCacheHolder(shader) }
}

internal object LiquidGlassEngine {
    const val MAX_SPECULAR_BEVEL_DP = 1.0f
    const val OUTER_CONTRAST_RIM_DP = 0.65f
    const val SPECULAR_INSET_DP = 0.5f

    /**
     * Complete Apple iOS 27 Optical Liquid Glass AGSL `RuntimeShader` (#Step 5 §2.4):
     * - 3-zone physical glass slab (Zone 1 optical flat core with ZERO distortion/chroma on text,
     *   Zone 2 convex meniscus bevel with true Snell's Law refraction eta = 1/1.48 & edge chroma,
     *   Zone 3 Beer-Lambert thickness absorption, environment-tinted Schlick Fresnel, dual opposing
     *   diagonal gyroscope caustics, and micro dark outer separation edge).
     * - Guaranteed mirror-fold UV sampling (`mirrorCoord`) eliminating 1px scanlines/streaks permanently.
     * - Transparent system-wallpaper pass-through when `backdrop` coverage is < 1.0 so Android live
     *   system wallpapers remain crystal clear behind translucent glazing & optical highlights.
     */
    internal const val OPTICAL_LIQUID_GLASS_AGSL = """
        uniform shader backdrop;
        uniform float2 uSize;
        uniform float uCornerRadius;
        uniform float uBevelPx;
        uniform float uRefractPx;
        uniform float uDomeMag;
        uniform float uChromaStrength;
        uniform float uColorSharpness;
        uniform float uTintAlpha;
        uniform float uTintFactor;
        uniform float4 uTintColor;
        uniform float uLightAngleRad;
        uniform float uSpecularGain;
        uniform float uOutlineAlpha;
        uniform float uAbsorption;

        float2 mirrorCoord(float2 p, float2 size) {
            float2 safeMax = max(size - float2(1.5), float2(2.0));
            float2 span = max(safeMax - float2(1.5), float2(1.0));
            float2 rel = p - float2(1.5);
            float2 period = span * 2.0;
            float2 m = mod(rel, period);
            m = m + step(m, float2(0.0)) * period;
            float2 folded = min(m, period - m);
            return clamp(folded + float2(1.5), float2(1.5), safeMax);
        }

        float sdRoundedBox(float2 p, float2 halfSize, float radius) {
            float r = min(radius, min(halfSize.x, halfSize.y) - 0.5);
            float2 q = abs(p) - halfSize + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
        }

        float2 sdRoundedBoxGrad(float2 p, float2 halfSize, float radius) {
            float eps = 1.0;
            float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, radius)
                     - sdRoundedBox(p - float2(eps, 0.0), halfSize, radius);
            float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, radius)
                     - sdRoundedBox(p - float2(0.0, eps), halfSize, radius);
            float2 g = float2(dx, dy);
            float len = length(g);
            return (len > 1e-4) ? (g / len) : float2(0.0, -1.0);
        }

        half3 applyColorSharpness(half3 rgb, float sharpness) {
            float luma = dot(float3(rgb), float3(0.2126, 0.7152, 0.0722));
            float sat = mix(0.85, 1.50, sharpness);
            float3 saturated = mix(float3(luma), float3(rgb), sat);
            float contrast = mix(1.00, 1.18, sharpness);
            float3 contrasted = (saturated - float3(0.5)) * contrast + float3(0.5);
            return half3(clamp(contrasted, 0.0, 1.0));
        }

        half4 main(float2 fragCoord) {
            float2 halfSize = uSize * 0.5;
            float2 p = fragCoord - halfSize;
            float r = min(uCornerRadius, min(halfSize.x, halfSize.y) - 0.5);

            float d = sdRoundedBox(p, halfSize, r);
            float aaAlpha = 1.0 - smoothstep(-0.75, 0.75, d);
            if (aaAlpha <= 0.001) {
                return half4(0.0);
            }

            float bevel = max(uBevelPx, 4.0);
            float rawT = clamp(1.0 + (d / bevel), 0.0, 1.0);
            float smoothT = rawT * rawT * (3.0 - 2.0 * rawT);
            float curve = mix(smoothT, pow(rawT, 1.70), 0.52);

            float2 gradDir = sdRoundedBoxGrad(p, halfSize, r);
            float tilt = curve * 0.90;
            float3 normal = normalize(float3(gradDir * tilt, max(0.24, sqrt(max(0.01, 1.0 - tilt * tilt)))));

            float3 incident = float3(0.0, 0.0, -1.0);
            float eta = 1.0 / 1.48;
            float3 refracted = refract(incident, normal, eta);

            float cornerBoost = 1.0 + 0.34 * (abs(gradDir.x) * abs(gradDir.y) * 2.0) * curve;
            float2 normCenter = p / max(halfSize, float2(1.0));
            float2 domeShift = -normCenter * (uDomeMag * min(uSize.x, uSize.y) * 0.025 * (1.0 - curve * 0.65));
            float2 refractDisp = refracted.xy * (uRefractPx * curve * cornerBoost) + domeShift;

            float dispMask = curve * curve * step(0.35, curve);
            float chromaOffset = 0.095 * dispMask * uChromaStrength;
            float2 uvR = mirrorCoord(fragCoord + refractDisp * (1.0 + chromaOffset), uSize);
            float2 uvG = mirrorCoord(fragCoord + refractDisp, uSize);
            float2 uvB = mirrorCoord(fragCoord + refractDisp * (1.0 - chromaOffset), uSize);

            half4 centerSample = backdrop.eval(uvG);
            float backdropCoverage = clamp(centerSample.a, 0.0, 1.0);
            half3 glassRgb = half3(
                backdrop.eval(uvR).r,
                centerSample.g,
                backdrop.eval(uvB).b
            );

            glassRgb = applyColorSharpness(glassRgb, uColorSharpness);

            float ndotv = clamp(normal.z, 0.0, 1.0);
            float innerBand = smoothstep(0.18, 0.65, rawT) * (1.0 - smoothstep(0.78, 0.99, rawT));
            float thicknessDarken = innerBand * mix(uAbsorption, uAbsorption * 0.55, uTintFactor);
            glassRgb *= half(1.0 - thicknessDarken);

            float localTintAlpha = clamp(uTintAlpha * (1.0 - 0.18 * curve), 0.0, 0.38);
            glassRgb = mix(glassRgb, half3(uTintColor.rgb), half(localTintAlpha));

            float innerCatch = pow(sin(rawT * 3.14159265), 2.0) * smoothstep(0.45, 0.95, rawT) * 0.18 * uSpecularGain;
            float fresnel = 0.04 + 0.96 * pow(1.0 - ndotv, 3.4);
            float rimMask = smoothstep(0.50, 1.0, rawT);
            half3 sampleOrTint = mix(half3(uTintColor.rgb), glassRgb, half(backdropCoverage));
            half3 envLightColor = mix(clamp(sampleOrTint * half(1.38) + half3(0.12), half3(0.0), half3(1.0)), half3(1.0), half(0.65));
            float fresnelAmt = fresnel * rimMask * mix(0.46, 0.32, uTintFactor) * uSpecularGain * uOutlineAlpha;
            glassRgb = mix(glassRgb, envLightColor, half(clamp(fresnelAmt + innerCatch, 0.0, 0.76)));

            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 light1 = normalize(float3(cos(uLightAngleRad), -sin(uLightAngleRad), 0.70));
            float3 half1 = normalize(light1 + viewDir);
            float spec1 = pow(max(dot(normal, half1), 0.0), 24.0) * smoothstep(0.25, 0.96, rawT);

            float3 light2 = normalize(float3(-cos(uLightAngleRad), sin(uLightAngleRad), 0.66));
            float3 half2 = normalize(light2 + viewDir);
            float spec2 = pow(max(dot(normal, half2), 0.0), 28.0) * smoothstep(0.30, 0.98, rawT) * 0.64;

            float microRim = smoothstep(-2.4, -0.35, d) * (1.0 - smoothstep(-0.35, 0.35, d));
            float dirRimCatch = (0.34 + 0.70 * max(0.0, dot(gradDir, light1.xy))
                               + 0.46 * max(0.0, dot(gradDir, light2.xy)));
            float totalSpecular = (spec1 * 0.68 + spec2 * 0.56 + microRim * dirRimCatch * 0.54) * uSpecularGain * uOutlineAlpha;
            glassRgb = clamp(glassRgb + half3(totalSpecular), half3(0.0), half3(1.0));

            float outerContrast = smoothstep(-1.35, -0.15, d) * (1.0 - smoothstep(-0.15, 0.55, d));
            glassRgb = mix(glassRgb, glassRgb * half(0.74), half(outerContrast * mix(0.48, 0.28, uTintFactor)));

            if (backdropCoverage < 0.98) {
                float translucentAlpha = clamp(
                    localTintAlpha + thicknessDarken * 0.65 + fresnelAmt * 0.55 + totalSpecular * 0.74 + outerContrast * 0.16,
                    0.0,
                    0.90
                );
                float outAlpha = mix(translucentAlpha, 1.0, backdropCoverage) * aaAlpha;
                half3 overlayRgb = mix(uTintColor.rgb, envLightColor, half(clamp(fresnelAmt * 0.75 + totalSpecular, 0.0, 1.0)));
                half3 finalRgb = mix(overlayRgb, glassRgb, half(backdropCoverage));
                return half4(finalRgb * half(outAlpha), half(outAlpha));
            }

            return half4(glassRgb * half(aaAlpha), half(aaAlpha));
        }
    """

    internal fun mirrorCoordMath(px: Float, py: Float, width: Float, height: Float): Offset =
        OpticalLiquidGlassShader.mirrorCoordMath(px, py, width, height)

    /** Pure JVM-testable mirror of AGSL `sdRoundedBox`. */
    internal fun sdRoundedBoxMath(px: Float, py: Float, halfW: Float, halfH: Float, radius: Float): Float =
        OpticalLiquidGlassShader.sdRoundedBoxMath(px, py, halfW, halfH, radius)

    /** Pure JVM-testable mirror of AGSL `sdRoundedBoxGrad`, guaranteed unit-length and zero-NaN. */
    internal fun sdRoundedBoxGradMath(px: Float, py: Float, halfW: Float, halfH: Float, radius: Float): Offset =
        OpticalLiquidGlassShader.sdRoundedBoxGradMath(px, py, halfW, halfH, radius)

    @RequiresApi(33)
    fun createLiquidLensShaderOrNull(): RuntimeShader? = OpticalLiquidGlassShader.createOrNull()

    fun buildComposeRenderEffect(
        sizePx: Size,
        cornerRadiusPx: Float,
        density: Float,
        blurRadiusPx: Float,
        params: OpticalLiquidGlassParams,
        tintColor: Color,
        lightAngleDeg: Float,
        runtimeShader: RuntimeShader?,
        specularTint: Color = if (params.darkModeMix > 0.5f) FolioColors.GlassRimTintDark else Color.White,
        squishScaleX: Float = 1f,
        squishScaleY: Float = 1f,
    ): ComposeRenderEffect? {
        if (sizePx.width < 2f || sizePx.height < 2f) return null
        val blur = if (blurRadiusPx >= 0.5f) {
            runCatching {
                AndroidRenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.MIRROR)
            }.getOrNull()
        } else {
            null
        }

        if (Build.VERSION.SDK_INT >= 33 && runtimeShader != null && (params.refractDp > 0.05f || params.wrapFoldStrength > 0.01f || params.specularGain > 0.01f)) {
            val clampedAngleDeg = if (lightAngleDeg.isFinite()) lightAngleDeg.coerceIn(GlassTiltMath.MIN_ANGLE_DEG, GlassTiltMath.MAX_ANGLE_DEG) else GlassTiltMath.DEFAULT_ANGLE_DEG
            val lightAngleRad = (clampedAngleDeg * PI / 180.0).toFloat()
            val effect = runCatching {
                runtimeShader.setFloatUniform("uSize", sizePx.width, sizePx.height)
                runtimeShader.setFloatUniform("uCornerRadius", cornerRadiusPx)
                runtimeShader.setFloatUniform("uBevelPx", params.bevelDp * density)
                runtimeShader.setFloatUniform("uRefractPx", params.refractDp * density)
                runtimeShader.setFloatUniform("uWrapFoldStrength", params.wrapFoldStrength)
                runtimeShader.setFloatUniform("uChromaStrength", params.chromaStrength)
                runtimeShader.setFloatUniform("uTintAlpha", params.tintAlpha)
                runtimeShader.setFloatUniform("uTintFactor", params.tintFactor)
                runtimeShader.setFloatUniform("uTintColor", tintColor.red, tintColor.green, tintColor.blue, 1f)
                runtimeShader.setFloatUniform("uSpecularTint", specularTint.red, specularTint.green, specularTint.blue, 1f)
                runtimeShader.setFloatUniform("uColorSharpness", params.colorSharpness)
                runtimeShader.setFloatUniform("uLightAngleRad", lightAngleRad)
                runtimeShader.setFloatUniform("uSpecularGain", params.specularGain)
                runtimeShader.setFloatUniform("uDarkModeMix", params.darkModeMix)
                runtimeShader.setFloatUniform("uSquishStretch", squishScaleX, squishScaleY)
                val refraction = AndroidRenderEffect.createRuntimeShaderEffect(runtimeShader, "backdrop")
                // Stage 1 (blur) executes first uniformly across center & edges; Stage 2 (refraction) runs on top.
                if (blur != null) AndroidRenderEffect.createChainEffect(refraction, blur) else refraction
            }.getOrNull()
            if (effect != null) return effect.asComposeRenderEffect()
        }
        return blur?.asComposeRenderEffect()
    }
}

/** Draws subtle exterior ground contact shadow behind floating glass slabs without darkening crystal centers. */
internal fun Modifier.drawGlassContactShadow(
    cornerRadius: Dp,
    tintFactor: Float,
    enabled: Boolean,
): Modifier = if (!enabled) this else drawWithCache {
    val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val cardPath = Path().apply {
        addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radiusPx, radiusPx)))
    }
    val offsetY = 2.dp.toPx()
    val maxAlpha = 0.14f + (0.22f - 0.14f) * tintFactor.coerceIn(0f, 1f)
    val step1 = 3.dp.toPx()
    val step2 = 6.dp.toPx()
    val step3 = 10.dp.toPx()
    onDrawBehind {
        if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
        clipPath(cardPath, clipOp = ClipOp.Difference) {
            drawRoundRect(
                color = FolioGlass.groundShadow.copy(alpha = maxAlpha * 0.25f),
                topLeft = Offset(-step3 * 0.35f, offsetY - step3 * 0.15f),
                size = Size(size.width + step3 * 0.7f, size.height + step3 * 0.7f),
                cornerRadius = CornerRadius(radiusPx + step3 * 0.35f, radiusPx + step3 * 0.35f),
            )
            drawRoundRect(
                color = FolioGlass.groundShadow.copy(alpha = maxAlpha * 0.45f),
                topLeft = Offset(-step2 * 0.25f, offsetY),
                size = Size(size.width + step2 * 0.5f, size.height + step2 * 0.5f),
                cornerRadius = CornerRadius(radiusPx + step2 * 0.25f, radiusPx + step2 * 0.25f),
            )
            drawRoundRect(
                color = FolioGlass.groundShadow.copy(alpha = maxAlpha * 0.72f),
                topLeft = Offset(-step1 * 0.15f, offsetY * 0.85f),
                size = Size(size.width + step1 * 0.3f, size.height + step1 * 0.3f),
                cornerRadius = CornerRadius(radiusPx + step1 * 0.15f, radiusPx + step1 * 0.15f),
            )
        }
    }
}

/**
 * Draws the fallback Compose optical glaze + dual opposing diagonal corner specular highlights +
 * micro `0.65dp` outer separation rim for Overlay Panels, Solid Accessibility mode, or API 31-32 fallback.
 */
internal fun Modifier.drawLiquidGlassRimAndGlaze(
    role: GlassSurfaceRole,
    cornerRadius: Dp,
    look: LiquidGlassLook,
    adaptiveHomeFrostAlpha: Float,
    pressAlpha: Float = 0f,
    pressCenter: Offset? = null,
    reduceMotion: Boolean = false,
    lightAngleProvider: () -> Float = { GlassTiltMath.DEFAULT_ANGLE_DEG },
    drawInteriorGlaze: Boolean = true,
): Modifier = drawWithCache {
    val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val corner = CornerRadius(radiusPx, radiusPx)
    val clipRoundedPath = Path().apply {
        addRoundRect(RoundRect(Rect(Offset.Zero, size), corner))
    }

    val outerRimStroke = LiquidGlassEngine.OUTER_CONTRAST_RIM_DP.dp.toPx()
    val innerInsetPx = LiquidGlassEngine.SPECULAR_INSET_DP.dp.toPx().coerceAtMost(minOf(size.width, size.height) / 4f)
    val innerCornerPx = (radiusPx - innerInsetPx).coerceAtLeast(0f)
    val innerCorner = CornerRadius(innerCornerPx, innerCornerPx)
    val innerRectSize = Size(
        (size.width - innerInsetPx * 2f).coerceAtLeast(0f),
        (size.height - innerInsetPx * 2f).coerceAtLeast(0f),
    )
    val bevelStroke = 0.90.dp.toPx()

    val glazeColor = when {
        look.solid -> look.baseColor.copy(alpha = 0.94f)
        role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS ->
            FolioGlass.overlaySurface.copy(alpha = (0.34f + 0.10f * look.level).coerceIn(0.32f, 0.44f))
        else -> look.baseColor.copy(alpha = adaptiveHomeFrostAlpha.coerceIn(0.03f, 0.42f))
    }

    val topSheenAlpha = if (role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS) 0.06f else look.topGlazeAlpha
    val bottomSheenAlpha = if (role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS) 0.02f else look.bottomGlazeAlpha
    val skylightBrush = if (!look.solid && drawInteriorGlaze && topSheenAlpha > 0f) {
        Brush.verticalGradient(
            0.00f to FolioGlass.specularTop.copy(alpha = topSheenAlpha),
            0.40f to Color.Transparent,
            1.00f to FolioGlass.specularTop.copy(alpha = bottomSheenAlpha),
            startY = 0f,
            endY = size.height,
        )
    } else null

    val specularStops = if (look.peakSpecularAlpha > 0f) {
        arrayOf(
            0.00f to FolioGlass.specularTop.copy(alpha = (look.peakSpecularAlpha * look.outlineMultiplier.coerceIn(0.4f, 1.3f)).coerceAtMost(0.85f)),
            0.26f to FolioGlass.specularTop.copy(alpha = look.midSpecularAlpha),
            0.50f to FolioGlass.specularTop.copy(alpha = look.waistSpecularAlpha),
            0.78f to FolioGlass.specularTop.copy(alpha = look.lowBounceAlpha),
            1.00f to FolioGlass.specularTop.copy(alpha = (look.counterBounceAlpha * look.outlineMultiplier.coerceIn(0.4f, 1.3f)).coerceAtMost(0.55f)),
        )
    } else null
    val defaultSpecularBrush = specularStops?.let { stops ->
        Brush.linearGradient(
            *stops,
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
    }

    val rimAlpha = if (role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS) {
        look.darkOuterRimAlpha.coerceIn(0.14f, 0.24f)
    } else {
        look.darkOuterRimAlpha
    }
    val outerRimColor = FolioGlass.outerContrastRim.copy(alpha = rimAlpha)

    onDrawBehind {
        if (size.width <= 0f || size.height <= 0f) return@onDrawBehind

        if (drawInteriorGlaze) {
            drawRoundRect(
                color = glazeColor,
                cornerRadius = corner,
            )
            if (skylightBrush != null) {
                clipPath(clipRoundedPath) {
                    drawRect(brush = skylightBrush)
                }
            }
        }

        val activePress = if (reduceMotion) 0f else pressAlpha.coerceIn(0f, 0.20f)
        if (activePress > 0.002f) {
            val center = pressCenter ?: Offset(size.width * 0.5f, size.height * 0.5f)
            val glowR = maxOf(size.width, size.height) * 0.72f
            val glowBrush = Brush.radialGradient(
                0f to FolioGlass.specularTop.copy(alpha = activePress),
                1f to Color.Transparent,
                center = center,
                radius = glowR.coerceAtLeast(1f),
            )
            clipPath(clipRoundedPath) {
                drawRect(brush = glowBrush, blendMode = BlendMode.Screen)
            }
        }

        if (rimAlpha > 0f && drawInteriorGlaze) {
            drawRoundRect(
                color = outerRimColor,
                cornerRadius = corner,
                style = Stroke(width = outerRimStroke),
            )
        }

        // Dual opposing diagonal specular rim (explicitly rendered on overlay/fallback/API 31-32 paths)
        if (drawInteriorGlaze && specularStops != null && innerRectSize.width > 1f && innerRectSize.height > 1f) {
            val angleDeg = lightAngleProvider()
            val activeBrush = if (abs(angleDeg - GlassTiltMath.DEFAULT_ANGLE_DEG) < 0.05f && defaultSpecularBrush != null) {
                defaultSpecularBrush
            } else {
                val (s, e) = GlassTiltMath.specularGradientEndpoints(size.width, size.height, angleDeg)
                Brush.linearGradient(*specularStops, start = s, end = e)
            }
            drawRoundRect(
                brush = activeBrush,
                topLeft = Offset(innerInsetPx, innerInsetPx),
                size = innerRectSize,
                cornerRadius = innerCorner,
                style = Stroke(width = bevelStroke),
                blendMode = BlendMode.Screen,
            )
        }
    }
}

/**
 * Primary sibling-layered iOS 27 Optical Liquid Glass container (#Step 5):
 * - Layer A (Sibling behind children): translates captured [LocalHomeBackdrop] pixels and runs chained
 *   `RenderEffect` (`BlurEffect(MIRROR)` -> AGSL `OPTICAL_LIQUID_GLASS_AGSL`) on API 33+, or blur fallback on API 31–32.
 * - Layer B (Ground shadow + Overlay / Fallback Glaze / Touch Glow).
 * - Layer C (Foreground `content()`): 100% razor-sharp unblurred Text, Icons, and 3rd-party icon packs.
 */
@Composable
internal fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    role: GlassSurfaceRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    surfaceKind: GlassSurfaceKind = if (role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS) GlassSurfaceKind.OVERLAY_PANEL else GlassSurfaceKind.HOME_WIDGET,
    cornerRadius: Dp = FolioRadius.RAIL.dp,
    look: LiquidGlassLook? = null,
    pressAlpha: Float = 0f,
    pressCenter: Offset? = null,
    tintColor: Color? = null,
    reduceMotion: Boolean = LocalReduceMotion.current,
    drawBackground: Boolean = true,
    enabled: Boolean = ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE,
    screenAlignedWindowCoords: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!enabled || !drawBackground) {
        Box(modifier, contentAlignment = contentAlignment, content = content)
        return
    }
    // Route all live surfaces directly through PrismalAGSL when backdrop layers are provided (#Step 8).
    val prismalAvailable = com.mccal.folio.LocalPrismalWallpaperBackdrop.current != null ||
        com.mccal.folio.LocalPrismalSceneBackdrop.current != null
    if (prismalAvailable) {
        com.mccal.folio.DuolioGlassContainer(
            surface = com.mccal.folio.mapLegacyKindToDuolioSurface(surfaceKind),
            modifier = modifier,
            cornerRadius = cornerRadius,
            tintOverride = tintColor,
            reduceMotion = reduceMotion,
            solidFallback = com.mccal.folio.LocalSolidGlass.current,
            contentAlignment = contentAlignment,
            content = content,
        )
        return
    }
    val activeLook = look ?: LocalLiquidGlassLook.current
    val activeConfig = LocalOpticalGlassConfig.current
    val glassTone = LocalLiquidGlassTone.current
    val resolvedConfig = remember(look, activeLook, activeConfig) {
        if (look == null) activeConfig
        else if (kotlin.math.abs(look.level - activeLook.level) < 0.02f) activeConfig
        else OpticalGlassConfig.fromLegacyLevel(look.level, activeConfig.tone)
    }
    val resolvedLook = remember(activeLook, tintColor, surfaceKind, glassTone) {
        val customOrToneColor = tintColor
            ?: if (glassTone.darkModeMix >= 0.05f) {
                lerp(
                    activeLook.baseColor.takeIf { it != FolioColors.SurfaceCard && it != FolioColors.SecondaryBackground && it != FolioColors.FrostBase }
                        ?: glassTone.baseTintRgb,
                    glassTone.baseTintRgb,
                    glassTone.darkModeMix,
                )
            } else {
                activeLook.baseColor.takeIf { it != FolioColors.SurfaceCard && it != FolioColors.SecondaryBackground && it != FolioColors.FrostBase }
            }
        LiquidGlassLook.resolve(
            level = activeLook.level,
            onLight = if (glassTone.darkModeMix >= 0.5f) false else activeLook.onLight,
            solid = activeLook.solid,
            baseTintColor = customOrToneColor,
            outlineAlphaOverride = null,
            surfaceKind = surfaceKind,
        ).let { base ->
            val withToneColor = if (tintColor == null && glassTone.darkModeMix >= 0.05f) {
                base.copy(baseColor = lerp(base.baseColor, glassTone.baseTintRgb, glassTone.darkModeMix))
            } else if (tintColor != null && glassTone.darkModeMix >= 0.05f) {
                base.copy(baseColor = lerp(tintColor, glassTone.baseTintRgb, 0.55f * glassTone.darkModeMix))
            } else base
            if (kotlin.math.abs(activeLook.outlineMultiplier - 1.0f) < 0.01f) withToneColor
            else withToneColor.copy(outlineMultiplier = activeLook.outlineMultiplier, darkOuterRimAlpha = activeLook.darkOuterRimAlpha)
        }
    }

    val effectiveRole = if (surfaceKind == GlassSurfaceKind.OVERLAY_PANEL) GlassSurfaceRole.OVERLAY_FROSTED_GLASS else role
    val backdropHost = if (effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS) LocalHomeBackdrop.current else null
    val luminanceGrid = if (effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS) LocalWallpaperLuminanceGrid.current else null
    val fallbackLight = LocalWallpaperTone.current.prefersDarkText
    val density = LocalDensity.current.density
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val needsAgsl = effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS && !resolvedLook.solid && backdropHost != null
    val glassCache = rememberOpticalGlassCache(needsShader = needsAgsl)

    var cardOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var cardOriginOnScreen by remember { mutableStateOf(Offset.Zero) }
    var cardSizePx by remember { mutableStateOf(Size.Zero) }

    val targetRegionLuminance = if (effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS) {
        val rootW = backdropHost?.sizePx?.width?.takeIf { it > 0 }?.toFloat()
        val rootH = backdropHost?.sizePx?.height?.takeIf { it > 0 }?.toFloat()
        val relOrigin = if (screenAlignedWindowCoords) (cardOriginOnScreen - (backdropHost?.originOnScreen ?: Offset.Zero))
        else (cardOriginInRoot - (backdropHost?.originInRoot ?: Offset.Zero))
        if (luminanceGrid != null && rootW != null && rootH != null && cardSizePx.width > 0f && cardSizePx.height > 0f) {
            val relL = relOrigin.x / rootW
            val relT = relOrigin.y / rootH
            val relR = (relOrigin.x + cardSizePx.width) / rootW
            val relB = (relOrigin.y + cardSizePx.height) / rootH
            luminanceGrid.averageLuminance(Rect(relL, relT, relR, relB))
        } else {
            if (fallbackLight) 0.78f else 0.26f
        }
    } else {
        0f
    }
    val smoothLuminance by animateFloatAsState(
        targetValue = targetRegionLuminance,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 180),
        label = "liquid glass region luminance", // english-only
    )
    val opticalParams = remember(
        resolvedConfig,
        resolvedLook.outlineMultiplier,
        smoothLuminance,
        surfaceKind,
        glassTone,
    ) {
        resolveOpticalLiquidGlass(
            config = resolvedConfig,
            outlineStrength = resolvedLook.outlineMultiplier,
            regionLuminance = smoothLuminance,
            surfaceKind = surfaceKind,
            resolvedTone = glassTone,
        )
    }

    val lightAngleProvider = LocalGlassLightAngleProvider.current
    val hasLiveAgslBackdrop = effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS &&
        !resolvedLook.solid &&
        backdropHost != null &&
        backdropHost.hasContent
    val agslActive = Build.VERSION.SDK_INT >= 33 && hasLiveAgslBackdrop

    Box(
        modifier
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                val scr = coords.positionOnScreen()
                val s = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                if (cardOriginInRoot != p) cardOriginInRoot = p
                if (cardOriginOnScreen != scr) cardOriginOnScreen = scr
                if (cardSizePx != s) cardSizePx = s
            }
            .drawGlassContactShadow(
                cornerRadius = cornerRadius,
                tintFactor = maxOf(opticalParams.tintFactor, glassTone.darkModeMix * 0.65f),
                enabled = effectiveRole == GlassSurfaceRole.HOME_WALLPAPER_GLASS && !resolvedLook.solid,
            ),
        contentAlignment = contentAlignment,
    ) {
        // LAYER A: GPU-captured Screen-Space Backdrop -> Stage 1 Uniform Blur -> Stage 2 Optical Folded-Meniscus AGSL
        if (hasLiveAgslBackdrop && backdropHost != null) {
            val cornerPx = with(LocalDensity.current) { cornerRadius.toPx().coerceAtMost(minOf(cardSizePx.width, cardSizePx.height) / 2f) }
            val useBlurred = surfaceKind.requiresPreBlurredBackdrop && backdropHost.hasBlurredContent
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        val angleDeg = lightAngleProvider()
                        renderEffect = glassCache.getOrBuildEffect(
                            sizePx = cardSizePx,
                            cornerRadiusPx = cornerPx,
                            density = density,
                            params = opticalParams,
                            tintColor = resolvedLook.baseColor,
                            regionLuminance = smoothLuminance,
                            lightAngleDeg = angleDeg,
                            surfaceKind = surfaceKind,
                        )
                    }
                    .drawBehind {
                        val dx = if (screenAlignedWindowCoords) {
                            backdropHost.originOnScreen.x - cardOriginOnScreen.x
                        } else {
                            backdropHost.originInRoot.x - cardOriginInRoot.x
                        }
                        val dy = if (screenAlignedWindowCoords) {
                            backdropHost.originOnScreen.y - cardOriginOnScreen.y
                        } else {
                            backdropHost.originInRoot.y - cardOriginInRoot.y
                        }
                        translate(dx, dy) {
                            drawLayer(if (useBlurred) backdropHost.blurredLayer else backdropHost.layer)
                        }
                    },
            )
        }

        // LAYER B: Fallback Interior Glaze + Specular Rim (API 31-32 / Overlay / Solid) + Press Glow
        Box(
            Modifier
                .matchParentSize()
                .drawLiquidGlassRimAndGlaze(
                    role = effectiveRole,
                    cornerRadius = cornerRadius,
                    look = resolvedLook,
                    adaptiveHomeFrostAlpha = opticalParams.tintAlpha,
                    pressAlpha = pressAlpha,
                    pressCenter = pressCenter,
                    reduceMotion = reduceMotion,
                    lightAngleProvider = lightAngleProvider,
                    drawInteriorGlaze = !agslActive,
                ),
        )

        // LAYER C: Crisp Foreground Children (NEVER wrapped inside renderEffect)
        content()
    }
}

/**
 * Modifier fallback for leaf/empty plates without children.
 * For any container holding Text/Icons, use [LiquidGlassSurface] so children sit in unblurred Layer C.
 */
internal fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = FolioRadius.RAIL.dp,
    look: LiquidGlassLook? = null,
    pressAlpha: Float = 0f,
    pressCenter: Offset? = null,
    tintColor: Color? = null,
    reduceMotion: Boolean = false,
    drawBackground: Boolean = true,
    enabled: Boolean = ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE,
    role: GlassSurfaceRole = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
    surfaceKind: GlassSurfaceKind = if (role == GlassSurfaceRole.OVERLAY_FROSTED_GLASS) GlassSurfaceKind.OVERLAY_PANEL else GlassSurfaceKind.SIDE_BAR_CAPSULE,
): Modifier = if (!enabled || !drawBackground) {
    this
} else composed {
    val activeLook = look ?: LocalLiquidGlassLook.current
    val resolvedLook = remember(activeLook, tintColor, surfaceKind) {
        LiquidGlassLook.resolve(
            level = activeLook.level,
            onLight = activeLook.onLight,
            solid = activeLook.solid,
            baseTintColor = tintColor,
            surfaceKind = surfaceKind,
        )
    }
    val fallbackLight = LocalWallpaperTone.current.prefersDarkText
    val lum = if (fallbackLight) 0.78f else 0.26f
    val optical = remember(resolvedLook.level, resolvedLook.outlineMultiplier, lum, surfaceKind) {
        resolveOpticalLiquidGlass(resolvedLook.level, resolvedLook.outlineMultiplier, lum, surfaceKind)
    }
    val angleProvider = LocalGlassLightAngleProvider.current
    drawLiquidGlassRimAndGlaze(
        role = role,
        cornerRadius = cornerRadius,
        look = resolvedLook,
        adaptiveHomeFrostAlpha = optical.tintAlpha,
        pressAlpha = pressAlpha,
        pressCenter = pressCenter,
        reduceMotion = reduceMotion,
        lightAngleProvider = angleProvider,
        drawInteriorGlaze = true,
    )
}

/** Live interactive Liquid Glass preview card displayed inside Settings › Wallpaper & Appearance › Glass. */
@Composable
internal fun LiquidGlassInteractivePreviewCard(
    level: Float,
    tintColor: Color?,
    solid: Boolean,
    opticalConfig: OpticalGlassConfig = LocalOpticalGlassConfig.current,
    duolioConfig: com.mccal.folio.DuolioGlassConfig = com.mccal.folio.LocalDuolioGlassConfig.current,
    liquidSettings: com.mccal.folio.DuolioLiquidGlassSettings = com.mccal.folio.LocalDuolioLiquidGlassSettings.current,
    modifier: Modifier = Modifier,
) {
    val tone = LocalWallpaperTone.current
    val phoneBg = com.mccal.folio.rememberPhoneWallpaper(use = true)
    val bgBitmap = remember(LauncherBackgroundCache.revision.intValue) {
        LauncherBackgroundCache.bitmap?.takeUnless { it.isRecycled }
    }
    val lumGrid = LocalWallpaperLuminanceGrid.current
    val wallpaperLuminance = com.mccal.folio.LocalWallpaperLuminance.current
    val previewBackdrop = rememberHomeBackdropHost()
    val prismalPreviewBackdrop = rememberPrismalGlassLayer()
    val previewOnLight = tone.prefersDarkText
    val widgetLook = remember(level, previewOnLight, solid, tintColor) {
        LiquidGlassLook.resolve(level, onLight = previewOnLight, solid = solid, baseTintColor = tintColor, surfaceKind = GlassSurfaceKind.HOME_WIDGET)
    }
    val railDarkLook = remember(level, solid, tintColor) {
        LiquidGlassLook.resolve(level, onLight = false, solid = solid, baseTintColor = tintColor, surfaceKind = GlassSurfaceKind.SIDE_BAR_CAPSULE)
    }
    val railLightLook = remember(level, solid, tintColor) {
        LiquidGlassLook.resolve(level, onLight = true, solid = solid, baseTintColor = tintColor, surfaceKind = GlassSurfaceKind.SIDE_BAR_CAPSULE)
    }
    val groupShape = RoundedCornerShape(FolioRadius.GROUP.dp)
    val previewHeight = 116.dp
    val microRailTextSize = (FolioType.CAPTION.toFloat() * 0.85f).sp
    val previewSignature = ((LauncherBackgroundCache.revision.intValue * 31 + (phoneBg?.hashCode() ?: 0)) * 31 + liquidSettings.hashCode())

    Box(
        modifier
            .fillMaxWidth()
            .height(previewHeight)
            .clip(groupShape)
            .border(FolioSpace.HAIR.dp, FolioColors.OutlineVariant, groupShape)
            .testTag("liquid-glass-live-preview"),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .prismalGlassLayer(prismalPreviewBackdrop)
                .captureHomeBackdrop(previewBackdrop, signature = previewSignature),
        ) {
            if (bgBitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bgBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else if (phoneBg != null) {
                androidx.compose.foundation.Image(
                    bitmap = phoneBg,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                val c1 = tone.primary?.let(::Color) ?: Color(0xFF4B5563)
                val c2 = tone.secondary?.let(::Color) ?: Color(0xFF1F2937)
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                0.00f to c1,
                                0.55f to c2,
                                1.00f to Color(0xFF111827),
                            ),
                        ),
                )
            }
        }

        CompositionLocalProvider(
            LocalHomeBackdrop provides previewBackdrop,
            com.mccal.folio.LocalPrismalWallpaperBackdrop provides prismalPreviewBackdrop,
            com.mccal.folio.LocalPrismalSceneBackdrop provides prismalPreviewBackdrop,
            LocalWallpaperLuminanceGrid provides lumGrid,
            com.mccal.folio.LocalWallpaperLuminance provides wallpaperLuminance,
            LocalOpticalGlassConfig provides opticalConfig,
            com.mccal.folio.LocalDuolioGlassConfig provides duolioConfig,
            com.mccal.folio.LocalDuolioLiquidGlassSettings provides liquidSettings,
            LocalLiquidGlassTone provides LocalLiquidGlassTone.current,
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(FolioSpace.MEDIUM.dp),
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassSurface(
                    role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                    surfaceKind = GlassSurfaceKind.HOME_WIDGET,
                    cornerRadius = FolioRadius.PANEL.dp,
                    look = railDarkLook,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp)) {
                            Icon(Icons.Rounded.WbSunny, null, tint = FolioColors.Yellow, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.liquid_glass_preview_status),
                                color = Color.White,
                                fontSize = FolioType.CAPTION.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "09:41", // english-only
                            color = Color.White,
                            fontSize = FolioType.TITLE3.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            text = stringResource(R.string.liquid_glass_preview_subtitle),
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = FolioType.CAPTION.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                LiquidGlassSurface(
                    role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                    surfaceKind = GlassSurfaceKind.SIDE_BAR_CAPSULE,
                    cornerRadius = FolioRadius.RAIL.dp,
                    look = if (bgBitmap == null) railLightLook else widgetLook,
                    modifier = Modifier.width(56.dp).fillMaxHeight(),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(vertical = FolioSpace.SMALL.dp, horizontal = FolioSpace.SNUG.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.Rounded.BatteryFull, null, tint = FolioColors.Green, modifier = Modifier.size(12.dp))
                            Text(
                                text = "84%", // english-only
                                color = Color.White,
                                fontSize = microRailTextSize,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth(0.75f)
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.25f)),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(LiquidGlassLook.concentricRadiusDp(FolioRadius.RAIL.dp, FolioSpace.LARGE.dp)))
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Apps, null, tint = Color.White, modifier = Modifier.size(11.dp))
                            }
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Spacer(Modifier.size(6.dp).clip(CircleShape).background(FolioColors.Green))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Spacer(modifier: Modifier) = androidx.compose.foundation.layout.Spacer(modifier)
