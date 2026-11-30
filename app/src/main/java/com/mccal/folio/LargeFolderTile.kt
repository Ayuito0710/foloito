package com.mccal.folio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.core.ForkFeatureFlags
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.glass.LocalLiquidGlassTone
import kotlinx.coroutines.delay

/**
 * Expandable 2x2 Large Liquid Glass Folder directly tappable on the Home Screen (#Step 7 Pillar 4).
 * Renders up to 3 direct-tap full-size app icons + 4th-corner 2x2 mini-cluster opening [FolderPanel],
 * or 4 direct-tap icons when `folder.appIds.size <= 4`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LargeFolderTile(
    folder: FolderEntry,
    apps: Map<String, AppEntry>,
    width: Dp,
    height: Dp,
    iconSize: Float,
    labels: Boolean,
    drag: HomeDragState,
    page: Int,
    anchorIndex: Int? = null,
    modifier: Modifier = Modifier,
    onLaunchApp: (AppEntry, android.graphics.Rect?) -> Unit,
    onOpenFolder: () -> Unit,
    onLongPressFolder: (() -> Unit)? = null,
    onShrink: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val editActive = LocalHomeEdit.current.active
    val cardInteraction = remember { MutableInteractionSource() }
    val cardPressed by cardInteraction.collectIsPressedAsState()
    val bounds = remember { android.graphics.Rect() }
    val hovered = drag.moved && drag.source?.appId?.let { !isFolderId(it) } == true &&
        drag.destination(drag.pointer, setOf(page))?.target == DropTarget.Folder(folder.id)
    val lift by animateFloatAsState(
        targetValue = if (hovered) 1.04f else 1f,
        animationSpec = FolioMotion.spring(FolioMotion.Quick),
        label = "large-folder-hover", // english-only
    )
    val tint = LocalFolderColors.current[folder.id]?.let(::Color)
    val glassTone = LocalLiquidGlassTone.current
    val folderGlass = LocalFolderLook.current.background == FolderBackground.GLASS &&
        ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE
    val folderCorner = FolioRadius.LARGE_FOLDER.dp
    val clusterCorner = FolioRadius.MINI_CLUSTER.dp
    val slots = remember(folder.appIds) { buildLargeFolderSlots(folder.appIds) }

    val counts = LocalBadgeCounts.current
    val dots = LocalBadgeDots.current
    val keys = remember(folder.appIds, apps) { folder.appIds.mapNotNull { apps[it]?.let(BadgeKey::of) }.distinct() }
    val badgeLook = LocalIconLook.current
    val totalUnread = if (badgeLook.badges == BadgeStyle.OFF) 0 else keys.sumOf { counts[it] ?: 0 }
    val folderAppsDesc = pluralStringResource(R.plurals.folder_apps, folder.appIds.size, folder.title, folder.appIds.size)
    val folderDesc = if (totalUnread > 0) pluralStringResource(R.plurals.folder_unread, totalUnread, folderAppsDesc, totalUnread) else folderAppsDesc
    val shrinkLabel = stringResource(R.string.folder_shrink_1x1)

    Column(
        modifier = modifier
            .size(width = width, height = height)
            .semantics(mergeDescendants = false) {
                contentDescription = folderDesc
                if (onLongPressFolder != null) {
                    onLongClick(shrinkLabel) { onLongPressFolder(); true }
                }
            }
            .testTag("large-folder-${folder.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val cardWeightHeight = if (labels) (height - 20.dp).coerceAtLeast(88.dp) else height
        Box(
            Modifier
                .fillMaxWidth()
                .height(cardWeightHeight)
                .graphicsLayer {
                    scaleX = lift
                    scaleY = lift
                    if (FolioMotion.v2) {
                        alpha = FolderOpening.tileAlpha(folder.id, FolderOpening.id, FolderOpening.progress)
                    }
                }
                .onGloballyPositioned {
                    bounds.set(it.boundsInWindow().toAndroidBounds())
                    IconBounds.update(folder.id, bounds)
                }
                .jiggle(folder.id)
                .foldMotionIcon()
                .liquidGlassSquish(cardInteraction),
        ) {
            val containerMod = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(folderCorner))
                .then(
                    if (anchorIndex != null) Modifier.dropRegion(drag, DropTarget.Home(anchorIndex), appId = folder.id, page = page)
                    else Modifier,
                )
                .dropRegion(drag, DropTarget.Folder(folder.id), page = page, folderId = folder.id)
                .combinedClickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = folderAppsDesc,
                    onClick = onOpenFolder,
                    onLongClick = onLongPressFolder,
                )
                .testTag("folder-drop-${folder.id}")

            val directIconDp = (minOf(width.value, cardWeightHeight.value) * 0.34f)
                .coerceIn(iconSize * 0.72f, iconSize * 0.96f).dp
            val slotItemCorner = (directIconDp.value * 0.24f).dp

            val cardContent: @Composable () -> Unit = {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(FolioSpace.MEDIUM.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                ) {
                    for (r in 0..1) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (c in 0..1) {
                                val slotIdx = r * 2 + c
                                val slot = slots.getOrNull(slotIdx)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when (slot) {
                                        is LargeFolderSlot.DirectApp -> {
                                            val app = apps[slot.appId]
                                            if (app != null) {
                                                LargeFolderDirectApp(
                                                    app = app,
                                                    iconDp = directIconDp,
                                                    cornerDp = slotItemCorner,
                                                    editActive = editActive,
                                                    onLaunch = { appBounds ->
                                                        if (editActive) onOpenFolder() else onLaunchApp(app, appBounds)
                                                    },
                                                    onLongPress = onLongPressFolder,
                                                )
                                            }
                                        }
                                        is LargeFolderSlot.MiniCluster -> {
                                            LargeFolderMiniCluster(
                                                appIds = slot.appIds,
                                                apps = apps,
                                                clusterSize = directIconDp,
                                                corner = clusterCorner,
                                                darkModeMix = glassTone.darkModeMix,
                                                onClick = onOpenFolder,
                                            )
                                        }
                                        null -> Spacer(Modifier.size(directIconDp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (folderGlass) {
                LiquidGlassSurface(
                    role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                    surfaceKind = GlassSurfaceKind.LARGE_FOLDER,
                    cornerRadius = folderCorner,
                    tintColor = tint,
                    pressAlpha = if (cardPressed) 0.08f else 0f,
                    modifier = containerMod,
                ) {
                    cardContent()
                }
            } else {
                Box(
                    containerMod
                        .background(tint?.copy(alpha = 0.78f) ?: Glass.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(folderCorner)),
                ) {
                    cardContent()
                }
            }

            val pop = rememberBadgeAppeared(totalUnread)
            if (totalUnread > 0) {
                val badgeShape = badgeShape(badgeLook.badges, keys.any { it in dots && (counts[it] ?: 0) > 0 })
                IconBadge(
                    totalUnread,
                    badgeShape,
                    badgeLook.badgeColor.fixed?.let(::Color) ?: BadgeRed,
                    badgeLook.badgeLook,
                    badgeLook.badgeSize.scale,
                    pop = pop,
                )
            }

            if (onRemove != null) {
                val removedIcons = LocalRemovedIcons.current
                JiggleRemoveButton(
                    stringResource(R.string.remove_folder_from_home, folder.title),
                    onRemove = {
                        removedIcons?.launchFolder(
                            RemovedFolder(folder.title, tint, folder.appIds.take(4).mapNotNull { apps[it] }),
                            bounds,
                            iconSize.dp,
                            labels,
                        )
                        onRemove()
                    },
                )
            }

            if (editActive && onShrink != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(FolioSpace.SNUG.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(FolioGlass.card)
                        .border(FolioSpace.HAIR.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable(onClickLabel = shrinkLabel, role = Role.Button, onClick = onShrink)
                        .testTag("shrink-folder-${folder.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.CloseFullscreen, shrinkLabel, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }

        if (labels) {
            val labelFactor = glanceFontFactor(LocalDensity.current.fontScale)
            val labelAlpha = if (FolderOpening.id == folder.id) 1f - (FolderOpening.progress / FolderOpening.HANDOVER).coerceIn(0f, 1f) else 1f
            Text(
                text = folder.title,
                color = LocalHomeInk.current.primary,
                fontSize = (LocalLabelSize.current.sp * labelFactor).sp,
                lineHeight = (LocalLabelSize.current.lineSp * labelFactor).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = FolioSpace.TINY.dp).graphicsLayer { alpha = labelAlpha },
                style = TextStyle(shadow = LocalHomeInk.current.labelShadow),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LargeFolderDirectApp(
    app: AppEntry,
    iconDp: Dp,
    cornerDp: Dp,
    editActive: Boolean,
    onLaunch: (android.graphics.Rect) -> Unit,
    onLongPress: (() -> Unit)?,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var launching by remember { mutableStateOf(false) }
    LaunchedEffect(launching) {
        if (launching) {
            delay(PressFeedback.HOLD_MS)
            launching = false
        }
    }
    val appBounds = remember { android.graphics.Rect() }
    Box(
        Modifier
            .size(iconDp)
            .onGloballyPositioned { appBounds.set(it.boundsInWindow().toAndroidBounds()) }
            .liquidGlassSquish(interaction)
            .pressFeedback(pressed || launching, false, cornerDp.value, kind = PressFeedback.Kind.APP)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = app.label,
                onClick = {
                    if (!editActive && FolioMotion.v2) launching = true
                    onLaunch(appBounds)
                },
                onLongClick = onLongPress,
            )
            .testTag("large-folder-app-${app.id}"),
    ) {
        AppIcon(app, null, Modifier.fillMaxSize(), shape = RoundedCornerShape(cornerDp))
    }
}

@Composable
private fun LargeFolderMiniCluster(
    appIds: List<String>,
    apps: Map<String, AppEntry>,
    clusterSize: Dp,
    corner: Dp,
    darkModeMix: Float,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val miniIconSize = ((clusterSize.value - 12f) / 2f).coerceAtLeast(10f).dp
    val miniCorner = (miniIconSize.value * 0.24f).dp
    val bgAlpha = if (darkModeMix >= 0.5f) 0.10f else 0.16f
    Box(
        Modifier
            .size(clusterSize)
            .liquidGlassSquish(interaction)
            .clip(RoundedCornerShape(corner))
            .background(Color.White.copy(alpha = bgAlpha))
            .border(FolioSpace.HAIR.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(corner))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(4.dp)
            .testTag("large-folder-cluster"),
    ) {
        appIds.take(4).forEachIndexed { index, id ->
            apps[id]?.let { miniApp ->
                AppIcon(
                    miniApp,
                    null,
                    Modifier
                        .align(
                            when (index) {
                                0 -> Alignment.TopStart
                                1 -> Alignment.TopEnd
                                2 -> Alignment.BottomStart
                                else -> Alignment.BottomEnd
                            },
                        )
                        .size(miniIconSize),
                    shape = RoundedCornerShape(miniCorner),
                )
            }
        }
    }
}
