package com.folioplus.fork.overlay

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.SettingKeys
import com.mccal.folio.ShadePanel
import com.mccal.folio.WallpaperTone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/** Persisted geometry & preview config for the customizable Top Pull-Down Trigger Zone (#Step 2 & Adjustment). */
internal data class TopTriggerConfig(
    val heightDp: Float = DEFAULT_HEIGHT_DP,
    val splitFraction: Float = DEFAULT_SPLIT_FRACTION,
    val sideInsetDp: Float = DEFAULT_SIDE_INSET_DP,
    val showPreviewGuide: Boolean = false,
    val forceHideStatusBar: Boolean = false,
    val applyOverAppsWithoutPanels: Boolean = false,
) {
    fun sanitized(): TopTriggerConfig = copy(
        heightDp = if (heightDp.isFinite()) heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP) else DEFAULT_HEIGHT_DP,
        splitFraction = if (splitFraction.isFinite()) splitFraction.coerceIn(0f, 1f) else DEFAULT_SPLIT_FRACTION,
        sideInsetDp = if (sideInsetDp.isFinite()) sideInsetDp.coerceIn(MIN_SIDE_INSET_DP, MAX_SIDE_INSET_DP) else DEFAULT_SIDE_INSET_DP,
    )

    companion object {
        const val MIN_HEIGHT_DP: Float = 16f
        const val MAX_HEIGHT_DP: Float = 56f
        const val DEFAULT_HEIGHT_DP: Float = 36f
        const val DEFAULT_SPLIT_FRACTION: Float = 0.50f
        const val MIN_SIDE_INSET_DP: Float = 0f
        const val MAX_SIDE_INSET_DP: Float = 48f
        const val DEFAULT_SIDE_INSET_DP: Float = 0f
    }
}

/** Single-source-of-truth classification for top pull-down gestures across Home and Over-Apps overlays. */
internal sealed interface TopTriggerHit {
    data class Panel(val panel: ShadePanel) : TopTriggerHit
    data object CornerExcluded : TopTriggerHit
    data object BelowStrip : TopTriggerHit
}

/** Pure pixel geometry & hit-testing helpers for the top pull-down overlay & Home top swipe. */
internal object TopTriggerZone {
    fun stripHeightPx(config: TopTriggerConfig, density: Float): Int {
        val safeDensity = density.coerceAtLeast(1f)
        return (config.sanitized().heightDp * safeDensity).roundToInt().coerceAtLeast(1)
    }

    fun stripWidthPx(screenWidthPx: Int, config: TopTriggerConfig, density: Float): Int {
        if (screenWidthPx <= 0) return 0
        val safeDensity = density.coerceAtLeast(1f)
        val insetPx = (config.sanitized().sideInsetDp * safeDensity)
            .coerceAtMost(screenWidthPx * 0.45f)
            .roundToInt()
            .coerceAtLeast(0)
        return (screenWidthPx - 2 * insetPx).coerceIn(1, screenWidthPx)
    }

    /**
     * Exact unified classifier shared between Home (`PageGestures`) and Over-Apps (`PullStrip`).
     * [xPx] and [yPx] are physical root coordinates relative to the top-left corner of the display (`y = 0`).
     */
    fun evaluateTopTrigger(
        xPx: Float,
        yPx: Float,
        widthPx: Float,
        density: Float,
        config: TopTriggerConfig,
    ): TopTriggerHit {
        val safe = config.sanitized()
        val safeDensity = density.coerceAtLeast(1f)
        val safeWidth = widthPx.coerceAtLeast(1f)
        val heightPx = safe.heightDp * safeDensity
        if (yPx > heightPx) return TopTriggerHit.BelowStrip

        val insetPx = (safe.sideInsetDp * safeDensity).coerceAtMost(safeWidth * 0.45f)
        if (insetPx > 0f && (xPx < insetPx || xPx > (safeWidth - insetPx))) {
            return TopTriggerHit.CornerExcluded
        }

        val splitX = safeWidth * safe.splitFraction
        return when {
            safe.splitFraction <= 0.001f -> TopTriggerHit.Panel(ShadePanel.QUICK_SETTINGS)
            safe.splitFraction >= 0.999f -> TopTriggerHit.Panel(ShadePanel.NOTIFICATIONS)
            xPx < splitX -> TopTriggerHit.Panel(ShadePanel.NOTIFICATIONS)
            else -> TopTriggerHit.Panel(ShadePanel.QUICK_SETTINGS)
        }
    }

    /** Resolves which panel opens for a pull starting at [downXInStripPx] inside a centered strip of [stripWidthPx]. */
    fun panelForPullX(
        downXInStripPx: Float,
        stripWidthPx: Float,
        screenWidthPx: Float,
        config: TopTriggerConfig,
    ): ShadePanel {
        val safe = config.sanitized()
        if (safe.splitFraction <= 0.001f) return ShadePanel.QUICK_SETTINGS
        if (safe.splitFraction >= 0.999f) return ShadePanel.NOTIFICATIONS
        if (screenWidthPx <= 0f || stripWidthPx <= 0f) {
            return if (downXInStripPx < (stripWidthPx / 2f)) ShadePanel.NOTIFICATIONS else ShadePanel.QUICK_SETTINGS
        }
        val stripStartX = ((screenWidthPx - stripWidthPx) / 2f).coerceAtLeast(0f)
        val screenX = (stripStartX + downXInStripPx).coerceIn(0f, screenWidthPx)
        val boundaryX = screenWidthPx * safe.splitFraction
        return if (screenX < boundaryX) ShadePanel.NOTIFICATIONS else ShadePanel.QUICK_SETTINGS
    }

    fun leftPercent(splitFraction: Float): Int = (splitFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    fun rightPercent(splitFraction: Float): Int = 100 - leftPercent(splitFraction)
}

/** Reactive SharedPreferences store inside `SettingKeys.PREFS` ("folio") for Top Trigger & Status Bar settings. */
internal object TopTriggerStore {
    const val KEY_HEIGHT_DP = "fork_top_trigger_height_dp"
    const val KEY_SPLIT_FRACTION = "fork_top_trigger_split"
    const val KEY_SIDE_INSET_DP = "fork_top_trigger_side_inset_dp"
    const val KEY_PREVIEW_GUIDE = "fork_top_trigger_preview"
    const val KEY_FORCE_HIDE_STATUS = "fork_force_hide_home_status"
    const val KEY_OVER_APPS_NO_PANELS = "fork_top_trigger_over_apps_no_panels"

    private val ALL_KEYS = setOf(
        KEY_HEIGHT_DP,
        KEY_SPLIT_FRACTION,
        KEY_SIDE_INSET_DP,
        KEY_PREVIEW_GUIDE,
        KEY_FORCE_HIDE_STATUS,
        KEY_OVER_APPS_NO_PANELS,
    )

    val version = MutableStateFlow(0)
    val draggingGuide = MutableStateFlow(false)

    fun isTriggerKey(key: String?): Boolean = key != null && key in ALL_KEYS

    fun load(context: Context): TopTriggerConfig {
        val prefs = context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE)
        return TopTriggerConfig(
            heightDp = prefs.getFloat(KEY_HEIGHT_DP, TopTriggerConfig.DEFAULT_HEIGHT_DP),
            splitFraction = prefs.getFloat(KEY_SPLIT_FRACTION, TopTriggerConfig.DEFAULT_SPLIT_FRACTION),
            sideInsetDp = prefs.getFloat(KEY_SIDE_INSET_DP, TopTriggerConfig.DEFAULT_SIDE_INSET_DP),
            showPreviewGuide = prefs.getBoolean(KEY_PREVIEW_GUIDE, false),
            forceHideStatusBar = prefs.getBoolean(KEY_FORCE_HIDE_STATUS, false),
            applyOverAppsWithoutPanels = prefs.getBoolean(KEY_OVER_APPS_NO_PANELS, false),
        ).sanitized()
    }

    fun save(context: Context, config: TopTriggerConfig) {
        val safe = config.sanitized()
        context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).edit {
            putFloat(KEY_HEIGHT_DP, safe.heightDp)
            putFloat(KEY_SPLIT_FRACTION, safe.splitFraction)
            putFloat(KEY_SIDE_INSET_DP, safe.sideInsetDp)
            putBoolean(KEY_PREVIEW_GUIDE, safe.showPreviewGuide)
            putBoolean(KEY_FORCE_HIDE_STATUS, safe.forceHideStatusBar)
            putBoolean(KEY_OVER_APPS_NO_PANELS, safe.applyOverAppsWithoutPanels)
        }
        version.value += 1
    }

    fun setDragging(active: Boolean) {
        draggingGuide.value = active
    }
}

/**
 * Live translucent non-touch-intercepting top-edge boundary overlay visualizing Corner Safe Insets,
 * Notification (left) vs Control Center (right) split divider, and exact height in dp (#Track B5).
 */
@Composable
internal fun TopTriggerBoundaryGuideOverlay(
    config: TopTriggerConfig,
    modifier: Modifier = Modifier,
) {
    val safe = config.sanitized()
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(safe.heightDp.dp)
            .testTag("top-trigger-boundary-overlay"),
    ) {
        val totalDp = maxWidth.value.coerceAtLeast(1f)
        val insetDp = safe.sideInsetDp.coerceAtMost(totalDp * 0.45f)
        val activeStart = insetDp
        val activeEnd = (totalDp - insetDp).coerceAtLeast(activeStart + 1f)
        val splitX = (totalDp * safe.splitFraction).coerceIn(activeStart, activeEnd)
        val notifSpan = (splitX - activeStart).coerceAtLeast(0f)
        val ccSpan = (activeEnd - splitX).coerceAtLeast(0f)
        val leftPct = TopTriggerZone.leftPercent(safe.splitFraction)
        val rightPct = TopTriggerZone.rightPercent(safe.splitFraction)

        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                if (insetDp > 0.5f) {
                    Box(
                        Modifier
                            .width(insetDp.dp)
                            .fillMaxHeight()
                            .background(FolioGlass.triggerPreviewCornerCap),
                    )
                }
                if (notifSpan > 0f) {
                    Box(
                        Modifier
                            .weight(notifSpan.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(FolioGlass.triggerPreviewLeft),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (notifSpan >= 44f) {
                            Text(
                                text = stringResource(R.string.top_trigger_notif_zone_short, leftPct),
                                color = Color.White,
                                fontSize = FolioType.GROUP_LABEL.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (notifSpan > 0.5f && ccSpan > 0.5f) {
                    Box(
                        Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .background(FolioGlass.specularTop),
                    )
                }
                if (ccSpan > 0f) {
                    Box(
                        Modifier
                            .weight(ccSpan.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(FolioGlass.triggerPreviewRight),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ccSpan >= 44f) {
                            Text(
                                text = stringResource(R.string.top_trigger_cc_zone_short, rightPct),
                                color = Color.White,
                                fontSize = FolioType.GROUP_LABEL.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (insetDp > 0.5f) {
                    Box(
                        Modifier
                            .width(insetDp.dp)
                            .fillMaxHeight()
                            .background(FolioGlass.triggerPreviewCornerCap),
                    )
                }
            }
            // Crisp bottom edge hairline marking exact trigger floor in dp.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(FolioGlass.specularTop.copy(alpha = .72f)),
            )
        }
    }
}

/** Compact in-card Liquid Glass visualizer placed inside Notifications & Control Center Settings. */
@Composable
internal fun TopTriggerInlineBoundaryCard(config: TopTriggerConfig, modifier: Modifier = Modifier) {
    val safe = config.sanitized()
    val darkText = LocalWallpaperTone.current.prefersDarkText
    val surface = if (darkText) FolioColors.CyanLight.copy(alpha = .24f) else FolioColors.SecondaryBackground.copy(alpha = .55f)
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = FolioSpace.SMALL.dp)
            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
            .background(surface)
            .border(FolioSpace.HAIR.dp, FolioColors.Outline.copy(alpha = .35f), RoundedCornerShape(FolioRadius.CARD.dp))
            .padding(FolioSpace.MEDIUM.dp)
            .testTag("top-trigger-inline-preview"),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
    ) {
        TopTriggerBoundaryGuideOverlay(
            safe,
            modifier = Modifier.clip(RoundedCornerShape(FolioRadius.CONTROL.dp)),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.dp_value, safe.heightDp.roundToInt()),
                color = Color.White,
                fontSize = FolioType.CAPTION.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(
                    R.string.top_trigger_split_value,
                    TopTriggerZone.leftPercent(safe.splitFraction),
                    TopTriggerZone.rightPercent(safe.splitFraction),
                ),
                color = FolioGlass.secondary,
                fontSize = FolioType.CAPTION.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
