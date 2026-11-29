@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.glass.LocalLiquidGlassTone
import com.folioplus.fork.root.RootSystemBridge

/**
 * iOS Duo Quick App Switcher Glass Drawer sliding smoothly inward from the Side Bar edge (#Step 7 Pillar 6).
 */
@Composable
internal fun QuickSwitcherDrawer(
    visible: Boolean,
    leftHanded: Boolean,
    sideBarWidth: Dp,
    installedApps: List<AppEntry>,
    hiddenAppIds: Set<String>,
    onDismiss: () -> Unit,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onActions: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val glassTone = LocalLiquidGlassTone.current
    val drawerWidth = 264.dp
    val swipeDismissThresholdPx = with(density) { 36.dp.toPx() }
    val still = LocalReduceMotion.current

    OverlayBackHandler(visible, onClose = onDismiss)

    val items by produceState<List<QuickSwitchItem>>(emptyList(), visible, installedApps, hiddenAppIds) {
        if (!visible) return@produceState
        value = QuickSwitcherRepository.loadRecentApps(context, installedApps, hiddenAppIds)
    }

    val needsUsageHint = visible &&
        !Suggestions.hasUsageAccess(context) &&
        !RootSystemBridge.isRootReadyNow(context)

    AnimatedVisibility(
        visible = visible,
        enter = if (still) fadeIn(tween(150)) else {
            slideInHorizontally(
                animationSpec = FolioMotion.spring(FolioMotion.QuickSwitcherSpring),
                initialOffsetX = { fullWidth -> if (leftHanded) -fullWidth else fullWidth },
            ) + scaleIn(
                animationSpec = FolioMotion.spring(FolioMotion.QuickSwitcherSpring),
                initialScale = 0.92f,
            ) + fadeIn(tween(160))
        },
        exit = if (still) fadeOut(tween(120)) else {
            slideOutHorizontally(
                animationSpec = tween(135, easing = FastOutLinearInEasing),
                targetOffsetX = { fullWidth -> if (leftHanded) -fullWidth else fullWidth },
            ) + scaleOut(
                animationSpec = tween(135, easing = FastOutLinearInEasing),
                targetScale = 0.94f,
            ) + fadeOut(tween(135))
        },
    ) {
        var outwardDrag by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .fillMaxSize()
                .background(FolioColors.SwitcherScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .pointerInput(leftHanded) {
                    detectHorizontalDragGestures(
                        onDragStart = { outwardDrag = 0f },
                        onDragCancel = { outwardDrag = 0f },
                        onDragEnd = { outwardDrag = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        outwardDrag += dragAmount
                        val dismissedOutward = if (leftHanded) outwardDrag < -swipeDismissThresholdPx else outwardDrag > swipeDismissThresholdPx
                        if (dismissedOutward) onDismiss()
                    }
                }
                .windowInsetsPadding(WindowInsets.folioSafeTop)
                .navigationBarsPadding()
                .testTag("quick-switcher-overlay"),
        ) {
            LiquidGlassSurface(
                role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                surfaceKind = GlassSurfaceKind.SWITCHER_DRAWER,
                cornerRadius = FolioRadius.SHEET_TOP.dp,
                modifier = Modifier
                    .align(if (leftHanded) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(
                        start = if (leftHanded) sideBarWidth + FolioSpace.MEDIUM.dp else FolioSpace.LARGE.dp,
                        end = if (leftHanded) FolioSpace.LARGE.dp else sideBarWidth + FolioSpace.MEDIUM.dp,
                        top = FolioSpace.XXL.dp,
                        bottom = FolioSpace.XXL.dp,
                    )
                    .width(drawerWidth)
                    .heightIn(min = 180.dp, max = 460.dp)
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .testTag("quick-switcher-drawer"),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(FolioSpace.LARGE.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.quick_switcher_open_label).uppercase(),
                            color = glassTone.secondaryInkColor,
                            fontSize = FolioType.GROUP_LABEL.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(32.dp).testTag("quick-switcher-close"),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.close),
                                tint = glassTone.secondaryInkColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    val previousItem = items.firstOrNull()
                    if (previousItem != null) {
                        val bounceInteraction = remember { MutableInteractionSource() }
                        val bounceBounds = remember { android.graphics.Rect() }
                        val ageLabel = rememberRelativeAgeLabel(previousItem.lastUsedEpochMs)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = FolioSpace.SMALL.dp)
                                .liquidGlassSquish(bounceInteraction)
                                .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                .background(LocalAccent.current.fill.copy(alpha = 0.28f))
                                .border(FolioSpace.HAIR.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(FolioRadius.CARD.dp))
                                .combinedClickable(
                                    interactionSource = bounceInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDismiss()
                                        onLaunch(previousItem.app, bounceBounds)
                                    },
                                    onLongClick = {
                                        onDismiss()
                                        onActions(previousItem.app)
                                    },
                                )
                                .padding(FolioSpace.MEDIUM.dp)
                                .testTag("quick-switcher-previous"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .onGloballyPositioned { bounceBounds.set(it.boundsInWindow().toAndroidBounds()) },
                            ) {
                                AppIcon(
                                    previousItem.app,
                                    null,
                                    Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(FolioRadius.CONTROL.dp),
                                )
                            }
                            Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.quick_switcher_previous_app),
                                    color = glassTone.inkColor,
                                    fontSize = FolioType.COMPACT.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${previousItem.app.label} · $ageLabel",
                                    color = glassTone.secondaryInkColor,
                                    fontSize = FolioType.CAPTION.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = glassTone.inkColor,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = FolioSpace.MEDIUM.dp),
                        color = Color.White.copy(alpha = 0.14f),
                    )

                    if (items.isEmpty()) {
                        Text(
                            text = stringResource(R.string.quick_switcher_empty),
                            color = glassTone.secondaryInkColor,
                            fontSize = FolioType.SUBHEAD.sp,
                            modifier = Modifier.padding(vertical = FolioSpace.MEDIUM.dp),
                        )
                    } else {
                        val remaining = if (items.size > 1) items.drop(1) else items
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .liquidGlassScrollStretch(Orientation.Vertical, maxStretch = 0.06f),
                            verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                            contentPadding = PaddingValues(bottom = FolioSpace.TINY.dp),
                        ) {
                            items(remaining, key = { it.app.id }) { item ->
                                val rowInteraction = remember { MutableInteractionSource() }
                                val rowBounds = remember { android.graphics.Rect() }
                                val ageText = rememberRelativeAgeLabel(item.lastUsedEpochMs)
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .liquidGlassSquish(rowInteraction)
                                        .clip(RoundedCornerShape(FolioRadius.ROW.dp))
                                        .combinedClickable(
                                            interactionSource = rowInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClick = {
                                                onDismiss()
                                                onLaunch(item.app, rowBounds)
                                            },
                                            onLongClick = {
                                                onDismiss()
                                                onActions(item.app)
                                            },
                                        )
                                        .padding(horizontal = FolioSpace.SNUG.dp, vertical = FolioSpace.TINY.dp)
                                        .testTag("quick-switcher-row-${item.app.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .onGloballyPositioned { rowBounds.set(it.boundsInWindow().toAndroidBounds()) },
                                    ) {
                                        AppIcon(
                                            item.app,
                                            null,
                                            Modifier.fillMaxSize(),
                                            shape = RoundedCornerShape(FolioRadius.CONTROL.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                                    Text(
                                        text = item.app.label,
                                        color = glassTone.inkColor,
                                        fontSize = FolioType.SUBHEAD.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(FolioSpace.SMALL.dp))
                                    Text(
                                        text = ageText,
                                        color = glassTone.secondaryInkColor,
                                        fontSize = FolioType.CAPTION.sp,
                                    )
                                }
                            }
                        }
                    }

                    if (needsUsageHint) {
                        Spacer(Modifier.size(FolioSpace.SMALL.dp))
                        Text(
                            text = stringResource(R.string.quick_switcher_usage_hint),
                            color = LocalAccent.current.ink,
                            fontSize = FolioType.CAPTION.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onDismiss()
                                    runCatching {
                                        context.startActivity(
                                            Suggestions.usageAccessIntent(context)
                                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                                .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.TINY.dp)
                                .testTag("quick-switcher-usage-hint"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberRelativeAgeLabel(lastUsedEpochMs: Long): String {
    val now = remember(lastUsedEpochMs) { System.currentTimeMillis() }
    return when (val age = QuickSwitcherRepository.formatRelativeAge(lastUsedEpochMs, now)) {
        QuickSwitcherRepository.RelativeAge.JustNow -> stringResource(R.string.quick_switcher_just_now)
        is QuickSwitcherRepository.RelativeAge.Minutes -> stringResource(R.string.quick_switcher_minutes_ago, age.count)
        is QuickSwitcherRepository.RelativeAge.Hours -> stringResource(R.string.quick_switcher_hours_ago, age.count)
        QuickSwitcherRepository.RelativeAge.Recent -> stringResource(R.string.quick_switcher_recent)
    }
}
