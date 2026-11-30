package com.mccal.folio

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.folioplus.fork.glass.LiquidGlassToneRegistry
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.PrismalGlass
import com.styropyr0.prismal.depth.PrismalDepthShadow
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.drawPrismalGlassTint
import com.styropyr0.prismal.effects.PrismalAdaptiveTuning
import com.styropyr0.prismal.effects.applyPrismalGlassEffects
import com.styropyr0.prismal.shapes.PrismalCapsule
import com.styropyr0.prismal.shapes.PrismalRoundedRectangle
import com.styropyr0.prismal.specular.PrismalSpecular
import com.styropyr0.prismal.specular.PrismalSpecularStyle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

typealias LiquidGlassToneMode = com.folioplus.fork.glass.LiquidGlassToneMode

/**
 * Single canonical Liquid Glass configuration (`Duolio v0.25` — Section 1.2).
 * Blur (`0dp..24dp`), Tint/Transparency (`0..1`), and Liquid refraction (`0..1`) are 100% decoupled.
 */
@Immutable
data class DuolioLiquidGlassSettings(
    val toneMode: LiquidGlassToneMode = LiquidGlassToneMode.AUTO,
    val blurAmount: Float = 0.25f,          // 0f..1f -> 0dp..24dp (default = 6.0dp crisp crystal)
    val tintAmount: Float = 0.28f,          // 0f (Ultra Clear iOS 27) .. 1f (Tinted Frosted)
    val liquidAmount: Float = 0.65f,        // 0f (flat clean blur) .. 1f (vivid bubbling Liquid rim)
    val gyroSpecularEnabled: Boolean = true,
)

/**
 * Fix #10: Mandatory SDK-Gated Glass Tier Contract (zero RuntimeShader crashes on API < 33).
 */
enum class DuolioGlassTier {
    LIQUID_AGSL,        // API >= 33 (TIRAMISU) && PrismalGlass.supportsAgslEffects
    RENDER_EFFECT_BLUR, // API 31..32 (S..S_V2)
    TRANSLUCENT_SCRIM,  // API < 31
}

data class ResolvedPrismalParams(
    val tier: DuolioGlassTier,
    val blurDp: Float,                 // 0f..24f (default 6.0f)
    val tintColor: Color,              // Pure neutral White (Light) or Obsidian (Dark) — ZERO blue bias!
    val brightWallpaperScrim: Color,   // Fix #9: Auto 8%-15% charcoal scrim when wallpaperLuminance > 0.75f
    val ambientTextShadow: Shadow?,    // Fix #9: Soft 2-4dp ambient drop shadow over bright wallpapers
    val refractionStrength: Float,     // 0f..1.84f (Liquid slider at 1 = full 2x refraction)
    val chromaticAberration: Float,    // 0f..0.08f (strict cap prevents rainbow mud!)
    val rimLightStrength: Float,
    val useLiquidPipeline: Boolean,
)

object DuolioPrismalResolver {

    fun resolveGlassTier(
        apiLevel: Int = Build.VERSION.SDK_INT,
        supportsAgslEffects: Boolean = true,
    ): DuolioGlassTier = when {
        apiLevel >= Build.VERSION_CODES.TIRAMISU && supportsAgslEffects -> DuolioGlassTier.LIQUID_AGSL
        apiLevel >= Build.VERSION_CODES.S -> DuolioGlassTier.RENDER_EFFECT_BLUR
        else -> DuolioGlassTier.TRANSLUCENT_SCRIM
    }

    /**
     * Single canonical resolver used across Dock, Side Bar, Widgets, Folders, Spotlight, Quick Look, & Launchpad.
     */
    fun resolve(
        settings: DuolioLiquidGlassSettings,
        darkTheme: Boolean,
        reduceMotion: Boolean,
        wallpaperLuminance: Float = 0.5f,
        surfaceEmphasis: Float = 1f, // 1.0f Dock/SideBar/Widgets, 1.12f Spotlight/QuickLook
        apiLevel: Int = Build.VERSION.SDK_INT,
        supportsAgslEffects: Boolean = true,
        surface: DuolioGlassSurface? = null,
    ): ResolvedPrismalParams {
        val tier = resolveGlassTier(apiLevel = apiLevel, supportsAgslEffects = supportsAgslEffects)
        val b = settings.blurAmount.coerceIn(0f, 1f)
        val t = settings.tintAmount.coerceIn(0f, 1f)
        val l = if (reduceMotion || tier != DuolioGlassTier.LIQUID_AGSL) 0f else settings.liquidAmount.coerceIn(0f, 1f)

        // Spotlight & Open Folder sample the full scene: they keep a 2.4dp blur at the 25% slider default
        // so the sharp Home and wallpaper underneath still feed vivid Prismal liquid edge refraction.
        val blurDp = b * 24f * if (surface == DuolioGlassSurface.SPOTLIGHT_MODAL ||
            surface == DuolioGlassSurface.OPEN_FOLDER_CARD) 0.4f else 1f

        val baseTintAlpha = if (darkTheme) {
            ((0.12f + t * 0.50f) * surfaceEmphasis).coerceIn(0.12f, 0.72f)
        } else {
            ((0.04f + t * 0.38f) * surfaceEmphasis).coerceIn(0.04f, 0.55f)
        }
        val effectiveAlpha = if (tier == DuolioGlassTier.TRANSLUCENT_SCRIM) {
            (baseTintAlpha + 0.12f).coerceAtMost(0.78f)
        } else {
            baseTintAlpha
        }
        val tintColor = if (darkTheme) {
            Color(0xFF0A0A0D).copy(alpha = effectiveAlpha)
        } else {
            Color.White.copy(alpha = effectiveAlpha)
        }

        // Fix #9: Bright-Wallpaper Adaptive Contrast Safeguard (luminance > 0.75f)
        val brightMode = wallpaperLuminance > 0.75f
        val brightScrimAlpha = if (brightMode) {
            val excess = ((wallpaperLuminance - 0.75f) / 0.25f).coerceIn(0f, 1f)
            0.08f + excess * 0.07f // 8%..15% subtle neutral charcoal scrim
        } else {
            0f
        }
        val brightScrim = if (brightScrimAlpha > 0f) {
            Color(0xFF0A0A0D).copy(alpha = brightScrimAlpha)
        } else {
            Color.Transparent
        }
        val ambientShadow = if (brightMode) {
            Shadow(
                color = Color.Black.copy(alpha = 0.14f),
                offset = Offset(0f, 1.5f),
                blurRadius = 6f,
            )
        } else {
            null
        }

        // Refraction is linear in the Liquid slider so 0 means flat and 1 means the full 2x rim.
        val refraction = (l * 1.84f).coerceAtMost(1.84f)
        val chromatic = if (l <= 0.05f) 0f else (l * 0.08f).coerceAtMost(0.08f)

        return ResolvedPrismalParams(
            tier = tier,
            blurDp = blurDp,
            tintColor = tintColor,
            brightWallpaperScrim = brightScrim,
            ambientTextShadow = ambientShadow,
            refractionStrength = refraction,
            chromaticAberration = chromatic,
            rimLightStrength = 0.22f + l * 0.50f,
            useLiquidPipeline = tier == DuolioGlassTier.LIQUID_AGSL && l > 0.02f,
        )
    }

    /**
     * Fix #8: Zero-Nested-Refraction helper for child surfaces inside an active Prismal glass container
     * (Dock icon slots, Spotlight Suggestions card, Quick Look action buttons, Open Folder pills).
     */
    fun nestedChildFillAndBorder(darkTheme: Boolean): Pair<Color, Color> =
        if (darkTheme) {
            Color.White.copy(alpha = 0.07f) to Color.White.copy(alpha = 0.12f)
        } else {
            Color.White.copy(alpha = 0.10f) to Color.White.copy(alpha = 0.18f)
        }
}

/**
 * Fix #2 & #7: Single canonical gyroscope vector + stable non-recomp lambda provider.
 * NEVER read `GyroSpecularVector` inside a Composable body — read `provider()` ONLY inside
 * `drawWithContent` / `graphicsLayer`!
 */
data class GyroSpecularVector(
    val tiltX: Float = 0f,     // -1f..1f
    val tiltY: Float = 0f,     // -1f..1f
    val angleDeg: Float = 315f, // 0f..360f
    val intensity: Float = 0.35f,
)

val LocalGyroSpecularProvider = staticCompositionLocalOf<() -> GyroSpecularVector> {
    { GyroSpecularVector() }
}

object GyroSpecularMath {
    fun tiltToSpecular(
        prev: GyroSpecularVector,
        rawRollRad: Float,
        rawPitchRad: Float,
        alpha: Float = 0.16f,
    ): GyroSpecularVector {
        val targetX = (rawRollRad / 0.65f).coerceIn(-1f, 1f)
        val targetY = (rawPitchRad / 0.65f).coerceIn(-1f, 1f)
        val sx = prev.tiltX + (targetX - prev.tiltX) * alpha
        val sy = prev.tiltY + (targetY - prev.tiltY) * alpha
        val mag = hypot(sx.toDouble(), sy.toDouble()).toFloat().coerceIn(0f, 1f)
        val rawDeg = Math.toDegrees(atan2(sy.toDouble(), sx.toDouble())).toFloat()
        val wrappedDeg = ((rawDeg % 360f) + 360f) % 360f
        return GyroSpecularVector(
            tiltX = sx,
            tiltY = sy,
            angleDeg = if (mag < 0.03f) prev.angleDeg else wrappedDeg,
            intensity = (0.26f + mag * 0.44f).coerceIn(0.24f, 0.72f),
        )
    }
}

/**
 * Fixes #5 & #7: Squircle-locked gyroscope specular rim using `drawWithCache` + `drawOutline`.
 * - Caches `Outline` ONLY when `size` or `shape` changes (zero per-frame Path allocations!).
 * - Reads `specularProvider()` strictly in the Draw phase (0 recompositions/sec at 120Hz!).
 */
fun Modifier.duolioGyroSpecularRim(
    shape: Shape,
    specularProvider: () -> GyroSpecularVector,
    enabled: Boolean,
    darkTheme: Boolean,
): Modifier = if (!enabled) {
    this
} else {
    drawWithCache {
        val cachedOutline = shape.createOutline(size, layoutDirection, this)
        val strokeWidthPx = 1.15.dp.toPx()
        val radius = maxOf(size.width, size.height) * 0.62f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        onDrawWithContent {
            drawContent()
            val specular = specularProvider()
            val rad = specular.angleDeg * (PI.toFloat() / 180f)
            val dx = cos(rad) * radius
            val dy = sin(rad) * radius
            val peakAlpha = (if (darkTheme) 0.44f else 0.62f) * specular.intensity
            val subtleAlpha = peakAlpha * 0.22f
            val brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = peakAlpha),
                    0.28f to Color.White.copy(alpha = subtleAlpha),
                    0.72f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = subtleAlpha * 0.85f),
                ),
                start = Offset(cx - dx, cy - dy),
                end = Offset(cx + dx, cy + dy),
            )
            drawOutline(
                outline = cachedOutline,
                brush = brush,
                style = Stroke(width = strokeWidthPx),
            )
        }
    }
}

/**
 * Exhaustive allow-list of floating control & navigation surfaces permitted to render
 * PrismalAGSL Liquid Glass in Duolio (strictly aligned with Apple iOS 26 HIG).
 *
 * FORBIDDEN SURFACES (NEVER apply Prismal Liquid Glass here):
 *  - Settings rows, grouped lists, data tables, & preference cards -> solid high-contrast surfaces
 *  - Long-form text articles, changelogs, diagnostics logs
 *  - Main form inputs & multiline editors
 *  - Individual App Icons (3rd-party Clear Liquid Glass icon packs remain 100% untouched)
 *  - Nested children inside an active Prismal surface (Zero-Nested-Refraction Rule)
 */
enum class DuolioGlassSurface(
    val defaultCornerDp: Float,
    val refractiveWhenEnabled: Boolean,
    val allowsPointerSpecular: Boolean,
    val baseBlurDp: Float,
    val samplesFullScene: Boolean = false,
    val surfaceEmphasis: Float = 1f,
) {
    /** Flush right/left Side Bar Dock capsule & bottom Dock bar — reacts immediately to Liquid Refraction. */
    DOCK_CAPSULE(defaultCornerDp = 28f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 6f),

    /** Side Bar vertical Status capsule (Clock / Battery / DND). */
    STATUS_CAPSULE(defaultCornerDp = 28f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 6f),

    /** Floating Home Search pill, Launchpad back/search pill, & page dots capsule. */
    FLOATING_PILL(defaultCornerDp = 999f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 6f),

    /** Floating Edit Mode circular buttons (+, Edit, Undo, Redo, Done) & Stack Edit +/- controls. */
    FLOATING_BUTTON(defaultCornerDp = 999f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 6f),

    /** Open Home Folder & Open Category Folder card (sits over CLEAR unblurred Home background!). 2.4dp default blur for thick liquid lensing. */
    OPEN_FOLDER_CARD(defaultCornerDp = 36f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 2.4f, samplesFullScene = true),

    /** 2x2 Expandable Large Folder container on Home Screen. */
    LARGE_FOLDER_TILE(defaultCornerDp = 28f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 6f),

    /** Built-in Duolio Home Widgets (Clock, Date, Up Next, Search, Info). */
    WIDGET_FRAME(defaultCornerDp = 24f, refractiveWhenEnabled = true, allowsPointerSpecular = false, baseBlurDp = 6f),

    /** macOS-style floating Spotlight Command Palette shell. 2.4dp default blur: sharp Home behind the dim for liquid refraction. */
    SPOTLIGHT_MODAL(defaultCornerDp = 26f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 2.4f, samplesFullScene = true, surfaceEmphasis = 1.12f),

    /** iOS Duo Quick App Switcher floating drawer from Side Bar edge. */
    QUICK_SWITCHER_DRAWER(defaultCornerDp = 28f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 8f, samplesFullScene = true, surfaceEmphasis = 1.08f),

    /** Floating Context Menus (AppContextMenu, WidgetContextMenu, Folder long-press menu). */
    CONTEXT_POPOVER(defaultCornerDp = 20f, refractiveWhenEnabled = true, allowsPointerSpecular = true, baseBlurDp = 8f, samplesFullScene = true, surfaceEmphasis = 1.12f),

    /** Transient floating Toast / Undo pill banner. */
    FLOATING_TOAST(defaultCornerDp = 999f, refractiveWhenEnabled = true, allowsPointerSpecular = false, baseBlurDp = 6f),
}

enum class DuolioGlassFinish(@StringRes val label: Int) {
    CLEAR(R.string.glass_finish_clear),
    FROSTED(R.string.glass_finish_frosted);

    companion object {
        fun parse(raw: String?): DuolioGlassFinish = entries.firstOrNull { it.name == raw } ?: CLEAR
    }
}

@Immutable
data class DuolioGlassConfig(
    val refractionEnabled: Boolean = true,
    val toneMode: LiquidGlassToneMode = LiquidGlassToneMode.AUTO,
    val finish: DuolioGlassFinish = DuolioGlassFinish.CLEAR,
    val overLight: Boolean = false,
)

internal val LocalPrismalWallpaperBackdrop = staticCompositionLocalOf<PrismalBackdrop?> { null }
internal val LocalPrismalSceneBackdrop = staticCompositionLocalOf<PrismalBackdrop?> { null }
internal val LocalDuolioGlassConfig = staticCompositionLocalOf { DuolioGlassConfig() }
internal val LocalDuolioLiquidGlassSettings = staticCompositionLocalOf { DuolioLiquidGlassSettings() }
internal val LocalDuolioLiquidGlassSettingsProvider = staticCompositionLocalOf<() -> DuolioLiquidGlassSettings> {
    { DuolioLiquidGlassSettings() }
}

internal object DuolioGlassMotion {
    /** Canonical Liquid Glass spring (equivalent to Framer Motion stiffness=350, damping=25, mass=0.8). */
    const val STIFFNESS = 350f
    const val DAMPING_RATIO = 0.75f
    const val PRESS_SCALE = 0.97f

    fun <T> liquidSpring(visibilityThreshold: T? = null): androidx.compose.animation.core.SpringSpec<T> =
        FolioMotion.spring(DAMPING_RATIO to STIFFNESS, visibilityThreshold)
}

internal object DuolioGlassWcagContrast {
    fun relativeLuminance(color: Color): Float {
        fun channel(v: Float): Float =
            if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        val r = channel(color.red)
        val g = channel(color.green)
        val b = channel(color.blue)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun contrastRatio(foreground: Color, background: Color): Float {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    fun adaptiveInk(overLight: Boolean, darkGlass: Boolean): Color = when {
        darkGlass -> Color.White
        overLight -> FolioColors.DuolioDarkInk
        else -> Color.White
    }

    fun adaptiveSecondaryInk(overLight: Boolean, darkGlass: Boolean): Color = when {
        darkGlass -> Color.White.copy(alpha = 0.78f)
        overLight -> FolioColors.DuolioDarkInk.copy(alpha = 0.74f)
        else -> Color.White.copy(alpha = 0.78f)
    }

    /**
     * Pure neutral tint color + alpha (zero blue bias).
     */
    fun resolveTint(overLight: Boolean, darkGlass: Boolean, finish: DuolioGlassFinish): Pair<Color, Float> = when {
        darkGlass -> Color(0xFF0A0A0D) to if (finish == DuolioGlassFinish.CLEAR) 0.26f else 0.50f
        overLight -> Color.White to if (finish == DuolioGlassFinish.CLEAR) 0.14f else 0.30f
        else -> Color.White to if (finish == DuolioGlassFinish.CLEAR) 0.12f else 0.28f
    }

    /** Resolves effective refraction height and amount in px for policy & shader binding. */
    fun resolveRefractionPx(
        surface: DuolioGlassSurface,
        refractionEnabled: Boolean,
        density: Float,
    ): Pair<Float, Float> {
        if (!refractionEnabled || !surface.refractiveWhenEnabled) return 0f to 0f
        return (16f * density) to (28f * density)
    }
}

@Composable
internal fun DuolioGlassContainer(
    surface: DuolioGlassSurface,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = surface.defaultCornerDp.dp,
    tintOverride: Color? = null,
    overLightOverride: Boolean? = null,
    interactive: Boolean = surface.allowsPointerSpecular,
    reduceMotion: Boolean = LocalReduceMotion.current,
    solidFallback: Boolean = LocalSolidGlass.current,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    settingsOverride: DuolioLiquidGlassSettings? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val settings = settingsOverride ?: LocalDuolioLiquidGlassSettings.current
    val wallpaperLuminance = LocalWallpaperLuminance.current
    val overLight = overLightOverride ?: (wallpaperLuminance > 0.75f || LocalDuolioGlassConfig.current.overLight)
    val darkGlass = LiquidGlassToneRegistry.isDarkActive(settings.toneMode, isSystemInDarkTheme())
    val sceneBackdrop = LocalPrismalSceneBackdrop.current
    val wallpaperBackdrop = LocalPrismalWallpaperBackdrop.current
    val backdrop = if (surface.samplesFullScene) {
        sceneBackdrop ?: wallpaperBackdrop
    } else {
        wallpaperBackdrop ?: sceneBackdrop
    }

    val params = remember(settings, darkGlass, reduceMotion, wallpaperLuminance, surface) {
        DuolioPrismalResolver.resolve(
            settings = settings,
            darkTheme = darkGlass,
            reduceMotion = reduceMotion,
            wallpaperLuminance = wallpaperLuminance,
            surfaceEmphasis = surface.surfaceEmphasis,
            apiLevel = Build.VERSION.SDK_INT,
            supportsAgslEffects = PrismalGlass.supportsAgslEffects,
            surface = surface,
        )
    }

    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(false) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var pointerNorm by remember { mutableStateOf(Offset.Zero) }

    val motionEnabled = interactive && !reduceMotion && !solidFallback
    val animScale by animateFloatAsState(
        targetValue = if (motionEnabled && pressed) DuolioGlassMotion.PRESS_SCALE else 1f,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap() else DuolioGlassMotion.liquidSpring(),
        label = "duolio-glass-press-scale", // english-only
    )
    val targetAngleDeg = remember(pointerNorm, motionEnabled) {
        if (!motionEnabled || (pointerNorm.x == 0f && pointerNorm.y == 0f)) {
            315f
        } else {
            val rad = atan2(pointerNorm.y, pointerNorm.x)
            (rad * 180f / PI.toFloat()).let { deg ->
                val dist = hypot(pointerNorm.x, pointerNorm.y).coerceIn(0f, 1f)
                315f + (deg - 315f) * (0.45f * dist)
            }
        }
    }
    val animAngle by animateFloatAsState(
        targetValue = targetAngleDeg,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap() else DuolioGlassMotion.liquidSpring(),
        label = "duolio-glass-specular-angle", // english-only
    )

    val pointerModifier = if (motionEnabled) {
        Modifier
            .onSizeChanged { sizePx = it }
            .pointerInput(surface) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val downChange = event.changes.firstOrNull { it.pressed }
                        pressed = downChange != null
                        if (downChange != null && sizePx.width > 0 && sizePx.height > 0) {
                            val cx = sizePx.width * 0.5f
                            val cy = sizePx.height * 0.5f
                            val nx = ((downChange.position.x - cx) / cx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                            val ny = ((downChange.position.y - cy) / cy.coerceAtLeast(1f)).coerceIn(-1f, 1f)
                            pointerNorm = Offset(nx, ny)
                        } else if (downChange == null) {
                            pointerNorm = Offset.Zero
                        }
                    }
                }
            }
    } else {
        Modifier
    }

    val resolvedTint = tintOverride?.copy(alpha = params.tintColor.alpha.coerceAtLeast(0.20f)) ?: params.tintColor
    val resolvedCorner = cornerRadius
    val prismalShape: () -> Shape = remember(resolvedCorner) {
        {
            if (resolvedCorner.value >= 500f) PrismalCapsule()
            else PrismalRoundedRectangle(resolvedCorner)
        }
    }
    val clipShape = remember(resolvedCorner) {
        RoundedCornerShape(if (resolvedCorner.value >= 500f) 999.dp else resolvedCorner)
    }
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val gyroProvider = LocalGyroSpecularProvider.current

    if (solidFallback) {
        val solidColor = when {
            tintOverride != null -> tintOverride.copy(alpha = 0.94f)
            darkGlass -> Color(0xFF0A0A0D).copy(alpha = 0.94f)
            else -> Color.White.copy(alpha = 0.92f)
        }
        Box(
            modifier = modifier
                .then(pointerModifier)
                .graphicsLayer {
                    scaleX = animScale
                    scaleY = animScale
                }
                .clip(clipShape)
                .then(clickModifier)
                .background(solidColor, clipShape)
                .border(0.75.dp, Color.White.copy(alpha = if (overLight && !darkGlass) 0.45f else 0.24f), clipShape)
                .padding(contentPadding),
            contentAlignment = contentAlignment,
            content = content,
        )
        return
    }

    // Tier 2 (API 31-32 RenderEffect) & Tier 3 (API < 31 / missing backdrop) safe glass path
    if (params.tier != DuolioGlassTier.LIQUID_AGSL || backdrop == null) {
        val blurPx = with(density) { params.blurDp.dp.toPx() }
        val fallbackTint = if (tintOverride != null) {
            tintOverride.copy(alpha = (params.tintColor.alpha + 0.10f).coerceAtMost(0.78f))
        } else {
            params.tintColor.copy(alpha = (params.tintColor.alpha + 0.08f).coerceAtMost(0.78f))
        }
        val bgPlateModifier = if (params.tier == DuolioGlassTier.RENDER_EFFECT_BLUR &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blurPx > 0.5f
        ) {
            Modifier.graphicsLayer {
                renderEffect = android.graphics.RenderEffect
                    .createBlurEffect(blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            }
        } else {
            Modifier
        }
        Box(
            modifier = modifier
                .then(pointerModifier)
                .graphicsLayer {
                    scaleX = animScale
                    scaleY = animScale
                }
                .clip(clipShape)
                .then(clickModifier)
                .duolioGyroSpecularRim(
                    shape = clipShape,
                    specularProvider = gyroProvider,
                    enabled = settings.gyroSpecularEnabled && !reduceMotion,
                    darkTheme = darkGlass,
                ),
            contentAlignment = contentAlignment,
            propagateMinConstraints = true,
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .then(bgPlateModifier)
                    .background(fallbackTint, clipShape)
                    .then(
                        if (params.brightWallpaperScrim.alpha > 0f) {
                            Modifier.background(params.brightWallpaperScrim, clipShape)
                        } else Modifier,
                    ),
            )
            Box(
                Modifier.padding(contentPadding),
                contentAlignment = contentAlignment,
                content = content,
            )
        }
        return
    }

    // Tier 1 (API 33+): Full PrismalAGSL Liquid Pipeline with decoupled Blur (0..24dp),
    // pure neutral Tint, and Liquid refraction + capped Chromatic Aberration (<= 0.08f).
    val blurPx = with(density) { params.blurDp.dp.toPx() }
    val activeLiquid = params.useLiquidPipeline && surface.refractiveWhenEnabled
    val fullScene = surface == DuolioGlassSurface.SPOTLIGHT_MODAL || surface == DuolioGlassSurface.OPEN_FOLDER_CARD
    val refractionZoom = if (fullScene) 1.35f else 1f
    val refractHeightPx = if (activeLiquid) with(density) { (18f * refractionZoom * params.refractionStrength).dp.toPx() } else 0f
    val refractAmountPx = if (activeLiquid) with(density) { (32f * refractionZoom * params.refractionStrength).dp.toPx() } else 0f
    val chroma = if (activeLiquid) params.chromaticAberration else 0f
    val meniscusAlpha = if (activeLiquid) (0.28f + params.rimLightStrength * 0.35f).coerceIn(0.22f, 0.60f) else 0.22f

    Box(
        modifier = modifier
            .then(pointerModifier)
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
            }
            .drawPrismalGlass(
                backdrop = backdrop,
                shape = prismalShape,
                effects = {
                    applyPrismalGlassEffects(
                        density = density,
                        adaptiveLuminance = false,
                        luminance = wallpaperLuminance,
                        blurRadiusPx = blurPx,
                        refractionHeightPx = refractHeightPx,
                        refractionAmountPx = refractAmountPx,
                        brightness = 0f,
                        saturation = if (activeLiquid) 1.16f else 1.0f,
                        depthEffect = activeLiquid,
                        chromaticAberration = chroma,
                        useVibrancy = false,
                        adaptiveTuning = PrismalAdaptiveTuning.Subtle,
                    )
                },
                specular = {
                    if (reduceMotion || !activeLiquid || !surface.allowsPointerSpecular) {
                        PrismalSpecular(
                            width = 0.75.dp,
                            alpha = meniscusAlpha,
                            style = PrismalSpecularStyle.Plain,
                        )
                    } else {
                        PrismalSpecular(
                            width = 1.dp,
                            alpha = meniscusAlpha,
                            style = PrismalSpecularStyle.Default(
                                color = Color.White.copy(alpha = meniscusAlpha),
                                angle = animAngle,
                                falloff = 1.15f,
                            ),
                        )
                    }
                },
                depthShadow = {
                    if (surface == DuolioGlassSurface.OPEN_FOLDER_CARD ||
                        surface == DuolioGlassSurface.SPOTLIGHT_MODAL ||
                        surface == DuolioGlassSurface.CONTEXT_POPOVER
                    ) {
                        PrismalDepthShadow(
                            radius = 18.dp,
                            color = Color.Black.copy(alpha = if (darkGlass) 0.34f else 0.16f),
                        )
                    } else {
                        null
                    }
                },
                onDrawSurface = {
                    drawPrismalGlassTint(resolvedTint, resolvedTint.alpha)
                    if (params.brightWallpaperScrim.alpha > 0f) {
                        drawRect(params.brightWallpaperScrim)
                    }
                },
            )
            .clip(clipShape)
            .duolioGyroSpecularRim(
                shape = clipShape,
                specularProvider = gyroProvider,
                enabled = settings.gyroSpecularEnabled && !reduceMotion,
                darkTheme = darkGlass,
            )
            .then(clickModifier)
            .padding(contentPadding),
        contentAlignment = contentAlignment,
        content = content,
    )
}

internal fun mapLegacyKindToDuolioSurface(kind: com.folioplus.fork.glass.GlassSurfaceKind): DuolioGlassSurface = when (kind) {
    com.folioplus.fork.glass.GlassSurfaceKind.SIDE_BAR_CAPSULE -> DuolioGlassSurface.DOCK_CAPSULE
    com.folioplus.fork.glass.GlassSurfaceKind.HOME_PILL -> DuolioGlassSurface.FLOATING_PILL
    com.folioplus.fork.glass.GlassSurfaceKind.HOME_WIDGET -> DuolioGlassSurface.WIDGET_FRAME
    com.folioplus.fork.glass.GlassSurfaceKind.LARGE_FOLDER -> DuolioGlassSurface.LARGE_FOLDER_TILE
    com.folioplus.fork.glass.GlassSurfaceKind.FOLDER_ICON -> DuolioGlassSurface.LARGE_FOLDER_TILE
    com.folioplus.fork.glass.GlassSurfaceKind.FOLDER_PANEL -> DuolioGlassSurface.OPEN_FOLDER_CARD
    com.folioplus.fork.glass.GlassSurfaceKind.SPOTLIGHT_WINDOW -> DuolioGlassSurface.SPOTLIGHT_MODAL
    com.folioplus.fork.glass.GlassSurfaceKind.SWITCHER_DRAWER -> DuolioGlassSurface.QUICK_SWITCHER_DRAWER
    com.folioplus.fork.glass.GlassSurfaceKind.CONTEXT_MENU -> DuolioGlassSurface.CONTEXT_POPOVER
    com.folioplus.fork.glass.GlassSurfaceKind.OVERLAY_PANEL -> DuolioGlassSurface.FLOATING_TOAST
}
