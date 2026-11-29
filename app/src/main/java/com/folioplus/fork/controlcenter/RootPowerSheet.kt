package com.folioplus.fork.controlcenter

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsPower
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.folioplus.fork.root.RootPowerAction
import com.mccal.folio.FolioButton
import com.mccal.folio.FolioButtonStyle
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioDialog
import com.mccal.folio.FolioDialogWindow
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioTouch
import com.mccal.folio.FolioType
import com.mccal.folio.LocalWallpaperTone
import com.mccal.folio.R
import com.mccal.folio.WallpaperTone

/** Pure 2-step confirmation state machine tested cleanly in unit tests (#Task 2.4C). */
internal object RootPowerConfirmGuard {
    /**
     * Returns `null to true` when [action] is safe to run now (either non-destructive or matching [pendingConfirm]),
     * or `action to false` when destructive action needs a second tap confirmation first.
     */
    fun onActionTapped(pendingConfirm: RootPowerAction?, action: RootPowerAction): Pair<RootPowerAction?, Boolean> {
        if (!action.destructive || pendingConfirm == action) {
            return null to true
        }
        return action to false
    }
}

/** Liquid Glass inline Power Sheet opened from Control Center's top-right power button (#Task 2.4C). */
@Composable
internal fun RootPowerSheetDialog(
    rootAvailable: Boolean,
    onDismiss: () -> Unit,
    onActionConfirmed: (RootPowerAction) -> Unit,
    onFallbackSystemMenu: () -> Unit,
) {
    var pendingConfirm by remember { mutableStateOf<RootPowerAction?>(null) }
    LaunchedEffect(pendingConfirm) {
        if (pendingConfirm != null) {
            kotlinx.coroutines.delay(3_000L)
            pendingConfirm = null
        }
    }
    FolioDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FolioDialogWindow(dim = 0.45f, blurRadiusDp = 24)
        Box(
            Modifier
                .fillMaxSize()
                .background(FolioGlass.scrim)
                .clickable(onClick = onDismiss)
                .padding(FolioSpace.LARGE.dp),
            contentAlignment = Alignment.Center,
        ) {
            RootPowerSheetContent(
                rootAvailable = rootAvailable,
                pendingConfirm = pendingConfirm,
                onDismiss = onDismiss,
                onTapAction = { action ->
                    val (nextPending, shouldRun) = RootPowerConfirmGuard.onActionTapped(pendingConfirm, action)
                    pendingConfirm = nextPending
                    if (shouldRun) onActionConfirmed(action)
                },
                onFallbackSystemMenu = onFallbackSystemMenu,
            )
        }
    }
}

@Composable
internal fun RootPowerSheetContent(
    rootAvailable: Boolean,
    pendingConfirm: RootPowerAction?,
    onDismiss: () -> Unit,
    onTapAction: (RootPowerAction) -> Unit,
    onFallbackSystemMenu: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 360.dp)
            .clip(RoundedCornerShape(FolioRadius.PANEL.dp))
            .background(FolioGlass.overlaySurface)
            .border(0.75.dp, FolioGlass.specularTop.copy(alpha = .24f), RoundedCornerShape(FolioRadius.PANEL.dp))
            .clickable(enabled = false) {}
            .verticalScroll(rememberScrollState())
            .padding(FolioSpace.LARGE.dp)
            .testTag("root-power-sheet"),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.HAIR.dp)) {
            Text(
                text = stringResource(R.string.power_sheet_title),
                color = Color.White,
                fontSize = FolioType.TITLE3.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(if (rootAvailable) R.string.power_sheet_subtitle_root else R.string.power_sheet_subtitle_fallback),
                color = if (rootAvailable) FolioColors.Green else FolioGlass.secondary,
                fontSize = FolioType.FOOTNOTE.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
            if (rootAvailable) {
                PowerActionRow(
                    icon = Icons.Rounded.Lock,
                    label = stringResource(R.string.power_action_lock),
                    accent = FolioColors.Blue,
                    confirming = false,
                    tag = "power-lock",
                ) { onTapAction(RootPowerAction.LOCK_SCREEN) }

                PowerActionRow(
                    icon = Icons.Rounded.Refresh,
                    label = stringResource(R.string.power_action_restart_ui),
                    accent = FolioColors.Cyan,
                    confirming = pendingConfirm == RootPowerAction.RESTART_SYSTEM_UI,
                    tag = "power-restart-ui",
                ) { onTapAction(RootPowerAction.RESTART_SYSTEM_UI) }

                PowerActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    label = stringResource(R.string.power_action_soft_reboot),
                    accent = FolioColors.Orange,
                    confirming = pendingConfirm == RootPowerAction.SOFT_REBOOT,
                    tag = "power-soft-reboot",
                ) { onTapAction(RootPowerAction.SOFT_REBOOT) }

                PowerActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    label = stringResource(R.string.power_action_reboot),
                    accent = FolioColors.Orange,
                    confirming = pendingConfirm == RootPowerAction.REBOOT,
                    tag = "power-reboot",
                ) { onTapAction(RootPowerAction.REBOOT) }

                PowerActionRow(
                    icon = Icons.Rounded.Build,
                    label = stringResource(R.string.power_action_recovery),
                    accent = FolioColors.Purple,
                    confirming = pendingConfirm == RootPowerAction.RECOVERY,
                    tag = "power-recovery",
                ) { onTapAction(RootPowerAction.RECOVERY) }

                PowerActionRow(
                    icon = Icons.Rounded.DeveloperMode,
                    label = stringResource(R.string.power_action_bootloader),
                    accent = FolioColors.Purple,
                    confirming = pendingConfirm == RootPowerAction.BOOTLOADER,
                    tag = "power-bootloader",
                ) { onTapAction(RootPowerAction.BOOTLOADER) }

                PowerActionRow(
                    icon = Icons.Rounded.PowerSettingsNew,
                    label = stringResource(R.string.power_action_shutdown),
                    accent = FolioColors.Red,
                    confirming = pendingConfirm == RootPowerAction.POWER_OFF,
                    tag = "power-shutdown",
                ) { onTapAction(RootPowerAction.POWER_OFF) }
            } else {
                PowerActionRow(
                    icon = Icons.Rounded.Lock,
                    label = stringResource(R.string.power_action_lock),
                    accent = FolioColors.Blue,
                    confirming = false,
                    tag = "power-lock-fallback",
                ) { onTapAction(RootPowerAction.LOCK_SCREEN) }

                PowerActionRow(
                    icon = Icons.Rounded.SettingsPower,
                    label = stringResource(R.string.power_fallback_system_dialog),
                    accent = FolioColors.Orange,
                    confirming = false,
                    tag = "power-system-fallback",
                    onClick = onFallbackSystemMenu,
                )
            }
        }

        FolioButton(
            text = stringResource(R.string.cancel),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            style = FolioButtonStyle.TONAL,
            tag = "power-cancel",
        )
    }
}

@Composable
private fun PowerActionRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    confirming: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val rowBg by animateColorAsState(
        targetValue = if (confirming) FolioColors.Red.copy(alpha = .32f) else FolioGlass.raised,
        label = "power-row-bg",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = FolioTouch.MIN.dp)
            .clip(RoundedCornerShape(FolioRadius.ROW.dp))
            .background(rowBg)
            .border(FolioSpace.HAIR.dp, if (confirming) FolioColors.Red.copy(alpha = .7f) else Color.White.copy(alpha = .12f), RoundedCornerShape(FolioRadius.ROW.dp))
            .clickable(role = Role.Button, onClickLabel = label) {
                haptic.performHapticFeedback(if (confirming) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SNUG.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = .24f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (confirming) Color.White else accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = FolioType.SUBHEAD.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (confirming) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(FolioColors.Red)
                    .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.TINY.dp),
            ) {
                Text(
                    text = stringResource(R.string.power_tap_to_confirm),
                    color = Color.White,
                    fontSize = FolioType.GROUP_LABEL.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
