package com.folioplus.fork.status

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.LiquidGlassSurface
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioHaptic
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.StatusStyle
import com.mccal.folio.WallpaperTone
import com.mccal.folio.edgeFade
import com.mccal.folio.glanceFontFactor
import com.mccal.folio.perform

/** Crown Privacy Dot rendered at top of the Status Capsule (`0.dp` height when idle, `8.dp` when active). */
@Composable
internal fun PrivacyDotCrown(
    sensors: Set<PrivacySensorKind>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val dots = remember(sensors) { StatusModulesPolicy.privacyDotPriority(sensors) }
    if (dots.isEmpty()) return
    val dotSize = if (dots.size > 1) 4.dp else 5.dp
    Row(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .testTag("status-privacy-crown"),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dots.forEach { sensor ->
            Box(
                Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(sensorColor(sensor)),
            )
        }
    }
}

/** Adaptive hairline divider separating Zone A pinned core and Zone B 2-column mini-grid. */
@Composable
internal fun StatusAdaptiveDivider(
    onLight: Boolean,
    ink: Color,
) {
    Box(
        Modifier
            .fillMaxWidth(0.68f)
            .height(0.75.dp)
            .background(ink.copy(alpha = if (onLight) 0.22f else 0.14f)),
    )
}

private data class StatusMicroTileSpec(
    val key: String,
    val icon: ImageVector,
    val label: String,
    val tint: Color,
    val badgeDotColor: Color? = null,
    val activePillTint: Color? = null,
    val activeBorderTint: Color? = null,
    val bold: Boolean = false,
    val onTapConsume: (() -> Unit)? = null,
)

/**
 * Zone B: Compact 2-column scrollable mini-grid inside the vertical Status Capsule (#Step 3 Pillar 3).
 * Respects NO Glass-on-Glass rule, caps height dynamically with `edgeFade(.soft)`, and hosts dedicated Ringer cycling.
 */
@Composable
internal fun StatusModulesTray(
    style: StatusStyle,
    snapshot: StatusModulesSnapshot,
    ink: Color,
    onLight: Boolean,
    fontScale: Float,
    maxTrayHeightDp: Float,
    onCycleRinger: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val microFontSize = (9.0f * glanceFontFactor(fontScale)).sp

    val tiles = buildList {
        if (style.showSot) {
            add(
                StatusMicroTileSpec(
                    key = "sot",
                    icon = Icons.Rounded.Schedule,
                    label = StatusModulesPolicy.formatSotCompact(snapshot.sotMinutes, stringResource(R.string.status_val_under_min)),
                    tint = ink.copy(alpha = 0.90f),
                ),
            )
        }
        if (style.showVpnDns) {
            val label = when {
                snapshot.vpnActive && snapshot.privateDnsActive -> stringResource(R.string.status_val_vpn_dns)
                snapshot.vpnActive -> stringResource(R.string.status_val_vpn)
                snapshot.privateDnsActive -> stringResource(R.string.status_val_dns)
                else -> stringResource(R.string.status_val_off)
            }
            val icon = if (snapshot.vpnActive) Icons.Rounded.VpnKey else Icons.Rounded.Dns
            val active = snapshot.vpnActive || snapshot.privateDnsActive
            val activeTint = if (onLight) FolioColors.GreenLight else FolioColors.Green
            add(
                StatusMicroTileSpec(
                    key = "vpndns",
                    icon = icon,
                    label = label,
                    tint = if (active) activeTint else ink.copy(alpha = 0.42f),
                ),
            )
        }
        if (style.showTwsBattery) {
            val pct = snapshot.twsBatteryPercent
            val label = if (snapshot.twsConnected && pct != null) "${pct}%" else stringResource(R.string.status_val_dash)
            val tint = when {
                !snapshot.twsConnected || pct == null -> ink.copy(alpha = 0.36f)
                pct <= 20 -> if (onLight) FolioColors.RedLight else FolioColors.Orange
                else -> ink.copy(alpha = 0.90f)
            }
            add(
                StatusMicroTileSpec(
                    key = "tws",
                    icon = Icons.Rounded.Headphones,
                    label = label,
                    tint = tint,
                ),
            )
        }
        if (style.showRingerModule) {
            val (icon, label, tint) = when (snapshot.ringerMode) {
                RingerCycleMode.NORMAL -> Triple(Icons.Rounded.NotificationsActive, stringResource(R.string.status_val_ring), ink)
                RingerCycleMode.VIBRATE -> Triple(Icons.Rounded.Vibration, stringResource(R.string.status_val_vib), if (onLight) FolioColors.CyanLight else FolioColors.Cyan)
                RingerCycleMode.SILENT -> Triple(Icons.Rounded.NotificationsOff, stringResource(R.string.status_val_mute), if (onLight) FolioColors.RedLight else FolioColors.RedSoft)
                RingerCycleMode.DND -> Triple(Icons.Rounded.DoNotDisturbOn, stringResource(R.string.status_val_dnd), FolioGlass.statusDndInk)
            }
            val pillTint = when (snapshot.ringerMode) {
                RingerCycleMode.NORMAL -> ink.copy(alpha = 0.08f)
                RingerCycleMode.DND -> FolioGlass.statusDndFill
                else -> tint.copy(alpha = 0.16f)
            }
            val pillBorder = if (snapshot.ringerMode == RingerCycleMode.DND) FolioGlass.statusDndRim else null
            add(
                StatusMicroTileSpec(
                    key = "ringer",
                    icon = icon,
                    label = label,
                    tint = tint,
                    activePillTint = pillTint,
                    activeBorderTint = pillBorder,
                    bold = snapshot.ringerMode != RingerCycleMode.NORMAL,
                    onTapConsume = {
                        haptic.perform(FolioHaptic.Step)
                        onCycleRinger()
                    },
                ),
            )
        }
        if (style.showPrivacyDot) {
            val topSensor = StatusModulesPolicy.privacyDotPriority(snapshot.activePrivacySensors).firstOrNull()
            val (icon, label, tint) = when (topSensor) {
                PrivacySensorKind.CAMERA -> Triple(Icons.Rounded.Videocam, stringResource(R.string.status_val_cam), sensorColor(topSensor))
                PrivacySensorKind.MIC -> Triple(Icons.Rounded.Mic, stringResource(R.string.status_val_mic), sensorColor(topSensor))
                PrivacySensorKind.GPS -> Triple(Icons.Rounded.LocationOn, stringResource(R.string.status_val_gps), sensorColor(topSensor))
                null -> Triple(Icons.Rounded.PrivacyTip, stringResource(R.string.status_val_idle), ink.copy(alpha = 0.38f))
            }
            add(
                StatusMicroTileSpec(
                    key = "privacy",
                    icon = icon,
                    label = label,
                    tint = tint,
                    bold = topSensor != null,
                ),
            )
        }
        if (style.showUnreadCount) {
            val label = StatusModulesPolicy.formatUnreadCount(
                count = snapshot.unreadCount,
                hasAccess = snapshot.notificationAccessGranted,
                overflowText = stringResource(R.string.status_val_99_plus),
                dashText = stringResource(R.string.status_val_dash),
            )
            val hasUnread = snapshot.notificationAccessGranted && snapshot.unreadCount > 0
            add(
                StatusMicroTileSpec(
                    key = "unread",
                    icon = Icons.Rounded.Notifications,
                    label = label,
                    tint = if (hasUnread) ink else ink.copy(alpha = 0.50f),
                    badgeDotColor = if (hasUnread) FolioColors.RedLight else null,
                    bold = hasUnread,
                ),
            )
        }
    }

    if (tiles.isEmpty()) return

    val trayScroll = rememberScrollState()
    val rows = tiles.chunked(2)

    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = maxTrayHeightDp.dp)
            .padding(horizontal = FolioSpace.TINY.dp)
            .edgeFade(
                top = { px -> if (px > 0f && trayScroll.value > 0) (trayScroll.value / px).coerceIn(0f, 1f) else 0f },
                bottom = { px -> if (px > 0f && trayScroll.maxValue > trayScroll.value && trayScroll.maxValue != Int.MAX_VALUE) ((trayScroll.maxValue - trayScroll.value) / px).coerceIn(0f, 1f) else 0f },
                size = 14.dp,
            )
            .verticalScroll(trayScroll)
            .testTag("status-modules-tray"),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        rows.forEach { pair ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pair.forEach { spec ->
                    StatusMicroTile(
                        spec = spec,
                        fontSize = microFontSize,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatusMicroTile(
    spec: StatusMicroTileSpec,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(FolioRadius.CONTROL.dp)
    val clickMod = spec.onTapConsume?.let { onTap ->
        val src = remember { MutableInteractionSource() }
        Modifier.clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onTap)
    } ?: Modifier

    Column(
        modifier
            .heightIn(min = 28.dp, max = 34.dp)
            .clip(pillShape)
            .then(if (spec.activePillTint != null) Modifier.background(spec.activePillTint, pillShape) else Modifier)
            .then(if (spec.activeBorderTint != null) Modifier.border(0.75.dp, spec.activeBorderTint, pillShape) else Modifier)
            .then(clickMod)
            .padding(vertical = 2.dp, horizontal = 1.dp)
            .testTag("status-tile-${spec.key}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.tint,
                modifier = Modifier.size(12.5.dp),
            )
            if (spec.badgeDotColor != null) {
                Box(
                    Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(spec.badgeDotColor),
                )
            }
        }
        Text(
            text = spec.label,
            color = spec.tint,
            fontSize = fontSize,
            fontWeight = if (spec.bold) FontWeight.Bold else FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

private fun sensorColor(sensor: PrivacySensorKind): Color = when (sensor) {
    PrivacySensorKind.CAMERA -> FolioColors.Green
    PrivacySensorKind.MIC -> FolioColors.Orange
    PrivacySensorKind.GPS -> FolioColors.Cyan
}
