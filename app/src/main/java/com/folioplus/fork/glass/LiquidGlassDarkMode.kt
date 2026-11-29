package com.folioplus.fork.glass

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.mccal.folio.FolioColors
import com.mccal.folio.LocalReduceMotion
import com.mccal.folio.R

/**
 * Legacy tone enum retained for existing Step 6 state fields & tests.
 */
enum class LiquidGlassTone {
    LIGHT,
    DARK,
}

/**
 * User-selectable Liquid Glass appearance mode (#Step 7 Pillar 1): Light crystal,
 * Dark obsidian crystal, or Auto (tracks system dark theme dynamically).
 */
enum class LiquidGlassToneMode(@StringRes val label: Int) {
    LIGHT(R.string.glass_tone_light),
    DARK(R.string.glass_tone_dark),
    AUTO(R.string.glass_tone_auto),
}

@Immutable
internal data class LiquidGlassTonePalette(
    val baseTintRgb: Color,
    val specularTintRgb: Color,
    val outerHairlineAlpha: Float,
    val thicknessAbsorption: Float,
)

@Immutable
internal data class LiquidGlassResolvedTone(
    val darkModeMix: Float,
    val baseTintRgb: Color,
    val specularTintRgb: Color,
    val minTintAlpha: Float,
    val maxTintAlpha: Float,
    val contactShadowAlpha: Float,
    val inkColor: Color,
    val secondaryInkColor: Color,
) {
    companion object {
        val Light = LiquidGlassResolvedTone(
            darkModeMix = 0f,
            baseTintRgb = FolioColors.GlassBaseTintLight,
            specularTintRgb = Color.White,
            minTintAlpha = 0.04f,
            maxTintAlpha = 0.38f,
            contactShadowAlpha = 0.16f,
            inkColor = Color.White,
            secondaryInkColor = Color.White.copy(alpha = 0.72f),
        )

        val Dark = LiquidGlassResolvedTone(
            darkModeMix = 1f,
            baseTintRgb = FolioColors.GlassBaseTintDark,
            specularTintRgb = FolioColors.GlassRimTintDark,
            minTintAlpha = 0.24f,
            maxTintAlpha = 0.54f,
            contactShadowAlpha = 0.34f,
            inkColor = Color.White.copy(alpha = 0.96f),
            secondaryInkColor = Color.White.copy(alpha = 0.68f),
        )

        fun interpolate(darkModeMix: Float): LiquidGlassResolvedTone {
            val m = if (darkModeMix.isFinite()) darkModeMix.coerceIn(0f, 1f) else 0f
            if (m <= 0.001f) return Light
            if (m >= 0.999f) return Dark
            return LiquidGlassResolvedTone(
                darkModeMix = m,
                baseTintRgb = lerp(Light.baseTintRgb, Dark.baseTintRgb, m),
                specularTintRgb = lerp(Light.specularTintRgb, Dark.specularTintRgb, m),
                minTintAlpha = Light.minTintAlpha + (Dark.minTintAlpha - Light.minTintAlpha) * m,
                maxTintAlpha = Light.maxTintAlpha + (Dark.maxTintAlpha - Light.maxTintAlpha) * m,
                contactShadowAlpha = Light.contactShadowAlpha + (Dark.contactShadowAlpha - Light.contactShadowAlpha) * m,
                inkColor = lerp(Light.inkColor, Dark.inkColor, m),
                secondaryInkColor = lerp(Light.secondaryInkColor, Dark.secondaryInkColor, m),
            )
        }
    }
}

internal val LocalLiquidGlassTone = staticCompositionLocalOf { LiquidGlassResolvedTone.Light }

@Composable
internal fun rememberResolvedLiquidGlassPalette(
    mode: LiquidGlassToneMode,
    reduceMotion: Boolean = LocalReduceMotion.current,
): LiquidGlassResolvedTone {
    val systemDark = isSystemInDarkTheme()
    val targetDark = LiquidGlassToneRegistry.isDarkActive(mode, systemDark)
    val darkModeMix by animateFloatAsState(
        targetValue = if (targetDark) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "liquid-glass-dark-mix", // english-only
    )
    return remember(darkModeMix) {
        LiquidGlassResolvedTone.interpolate(darkModeMix)
    }
}

internal object LiquidGlassToneRegistry {
    fun isDarkActive(mode: LiquidGlassToneMode, systemDark: Boolean): Boolean = when (mode) {
        LiquidGlassToneMode.LIGHT -> false
        LiquidGlassToneMode.DARK -> true
        LiquidGlassToneMode.AUTO -> systemDark
    }

    fun resolveTone(mode: LiquidGlassToneMode, systemDark: Boolean): LiquidGlassResolvedTone =
        if (isDarkActive(mode, systemDark)) LiquidGlassResolvedTone.Dark else LiquidGlassResolvedTone.Light

    fun resolve(tone: LiquidGlassTone): LiquidGlassTonePalette = when (tone) {
        LiquidGlassTone.LIGHT -> LiquidGlassTonePalette(
            baseTintRgb = FolioColors.GlassBaseTintLight,
            specularTintRgb = Color.White,
            outerHairlineAlpha = 0.42f,
            thicknessAbsorption = 0.085f,
        )
        LiquidGlassTone.DARK -> LiquidGlassTonePalette(
            baseTintRgb = FolioColors.GlassBaseTintDark,
            specularTintRgb = FolioColors.GlassRimTintDark,
            outerHairlineAlpha = 0.48f,
            thicknessAbsorption = 0.21f,
        )
    }
}
