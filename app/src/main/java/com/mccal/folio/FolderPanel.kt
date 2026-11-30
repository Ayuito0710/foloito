@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.zIndex
import com.folioplus.fork.core.ForkFeatureFlags
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.glass.LocalLiquidGlassLook
import com.folioplus.fork.glass.LocalLiquidGlassTone
import kotlinx.coroutines.launch

@Composable
internal fun FolderPanel(
    folder: FolderEntry,
    apps: Map<String, AppEntry>,
    drag: HomeDragState,
    page: Int,
    homeDestinations: List<Int>,
    dockVacancies: List<Int>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onMoveOut: (String, DropTarget) -> Unit,
    color: Long? = null,
    onColor: (Long?) -> Unit = {},
    onAddApps: (() -> Unit)? = null,
    size: FolderSize? = null,
    onSize: (FolderSize?) -> Unit = {},
    onReorder: (String, Int) -> Unit = { _, _ -> },
    onSortAlphabetically: (() -> Unit)? = null,
    onAppInfo: (AppEntry) -> Unit = {},
    onToggleLarge: (() -> Unit)? = null,
    editing: Boolean = true,
    onCarryStart: ((AppEntry) -> Unit)? = null,
    onCarryFinish: (cancelled: Boolean) -> Unit = {},
    homeRootOnScreen: () -> Offset = { Offset.Zero },
    openStyle: FolderOpenStyle = FolderOpenStyle.GRID_3X3,
    anchor: FolderPopupAnchor = FolderPopupAnchor.CENTER,
    /** Slides the card clear of the Side Bar when [FolderStyleRules.keepsRail] keeps the rail up. */
    railOffsetDp: Float = 0f,
) {
    LaunchedEffect(Unit) {
        PerfLog.begin(PerfScenario.FOLDER)
        try { kotlinx.coroutines.delay(700) } finally { PerfLog.end(PerfScenario.FOLDER) }
    }
    var title by rememberSaveable(folder.id) { mutableStateOf(folder.title) }
    val appear = remember(folder.id) { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember(folder.id) { mutableStateOf(false) }
    var carrying by remember(folder.id) { mutableStateOf(false) }
    val carryHandled = remember(folder.id) { booleanArrayOf(false) }
    val carryFade by animateFloatAsState(
        if (carrying) 0f else 1f,
        FolioMotion.spring(FolioMotion.Quick),
        label = "folder carry fade", // english-only
    )
    val pass = FolioMotion.v2
    val still = pass && LocalReduceMotion.current
    val entrance = remember(folder.id) {
        mutableStateMapOf<String, androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>>()
    }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                if (pass) entrance.values.forEach { launch { it.animateTo(0f, FolioMotion.spring(FolioMotion.Firm)) } }
                appear.animateTo(0f, FolioMotion.spring(FolioMotion.Firm))
                onDismiss()
            }
        }
    }
    val tile = remember(folder.id) { IconBounds.of(folder.id) }
    var panelBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    DisposableEffect(folder.id) { onDispose { if (title.isNotBlank() && title != folder.title) onRename(title) } }
    DisposableEffect(drag, folder.id) {
        drag.activeSourceScope = folder.id
        onDispose { if (drag.activeSourceScope == folder.id) drag.activeSourceScope = null }
    }
    LaunchedEffect(folder.id) { appear.animateTo(1f, FolioMotion.spring(FolioMotion.Appear)) }
    DisposableEffect(folder.id) {
        FolderOpening.id = folder.id
        onDispose { if (FolderOpening.id == folder.id) { FolderOpening.id = null; FolderOpening.progress = 0f } }
    }
    LaunchedEffect(folder.id) { snapshotFlow { appear.value }.collect { FolderOpening.progress = it } }
    LaunchedEffect(folder.id, pass) {
        if (!pass) return@LaunchedEffect
        folder.appIds.forEachIndexed { i, id ->
            val a = entrance.getOrPut(id) { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
            if (!still) launch {
                kotlinx.coroutines.delay(FolderOpening.FIRST_APP_MS + i * FolderOpening.STAGGER_MS)
                a.animateTo(1f, FolioMotion.spring(FolioMotion.Quick))
            }
        }
    }
    val folderLook = LocalFolderLook.current
    val solidGlass = LocalSolidGlass.current
    val editMode = LocalHomeEdit.current.active
    val glassTone = LocalLiquidGlassTone.current
    // Open Folder sits over a CRYSTAL-CLEAR unblurred Home background so PrismalAGSL bends sharp live wallpaper & Home icons!
    val config = LocalConfiguration.current
    val regular = remember(config) { config.fitsRegularHomeLayout() }
    val minFolderW = 280f
    val minFolderH = 220f
    val maxFolderW = if (regular) 640f else 520f
    val maxFolderH = if (regular) 620f else 560f
    val autoFolderW = (config.screenWidthDp * .86f).coerceIn(minFolderW, 360f.coerceAtMost(maxFolderW))
    var folderW by remember(folder.id) { mutableFloatStateOf(size?.width?.coerceIn(minFolderW, maxFolderW) ?: -1f) }
    var folderH by remember(folder.id) { mutableFloatStateOf(size?.height?.coerceIn(minFolderH, maxFolderH) ?: -1f) }
    val density = LocalDensity.current.density

    Box(Modifier.fillMaxSize().zIndex(42f)) {
        PredictiveBack(
            enabled = !closing,
            onProgress = { p -> scope.launch { appear.snapTo(1f - .35f * p) } },
            onCancel = { scope.launch { appear.animateTo(1f, FolioMotion.spring(FolioMotion.Quick)) } },
            onBack = close,
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) * carryFade }
                .then(
                    if (FolderStyleRules.scrimAlpha(openStyle) > 0f)
                        Modifier.background(FolderBackdrop.scrim(solidGlass))
                    else Modifier,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(R.string.close_folder),
                    onClick = close,
                )
                .testTag("folder-panel"),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                Modifier
                    .windowInsetsPadding(WindowInsets.folioSafeTop)
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                var headerHeightPx by remember { mutableFloatStateOf(0f) }
                val marginDp = FolioSpace.XL.dp
                val availableH = (maxHeight - with(LocalDensity.current) { headerHeightPx.toDp() } - marginDp * 2)
                    .coerceAtLeast(minFolderH.dp)
                val effectiveMaxFolderH = minOf(maxFolderH.dp, availableH).value
                if (folderW < 0f) folderW = autoFolderW
                if (folderH < 0f) {
                    val cols = FolderStyleRules.columns(openStyle, if (folderLook.columns > 0) folderLook.columns else 4)
                    val rows = ((folder.appIds.size + cols - 1) / cols).coerceIn(2, 4)
                    val idealH = (rows * 116f + 44f).coerceIn(minFolderH, effectiveMaxFolderH)
                    folderH = idealH
                }
                LaunchedEffect(minFolderW, maxFolderW, minFolderH, effectiveMaxFolderH) {
                    folderW = folderW.coerceIn(minFolderW, maxFolderW)
                    folderH = folderH.coerceIn(minFolderH, effectiveMaxFolderH)
                }
                val hinge = LocalHinge.current?.takeIf { it.active && it.vertical }
                val targetDisplacementPx = remember(hinge, anchor, tile, config.screenWidthDp, folderW, density) {
                    val screenWidthPx = config.screenWidthDp * density
                    if (hinge != null && hinge.vertical) {
                        val leftHalfCenter = hinge.startPx / 2f
                        val rightHalfCenter = (hinge.endPx + screenWidthPx) / 2f
                        val isLeft = (tile?.exactCenterX() ?: (screenWidthPx / 2f)) < (hinge.startPx + hinge.endPx) / 2f
                        val center = if (isLeft) leftHalfCenter else rightHalfCenter
                        center - (screenWidthPx / 2f)
                    } else FolderStyleRules.cardOffsetDp(
                        anchor = anchor,
                        tileCenterXDp = tile?.exactCenterX(),
                        screenWidthDp = config.screenWidthDp.toFloat(),
                        folderWidthDp = folderW,
                    ) * density
                }
                val animatedDisplacementDp by animateDpAsState(
                    targetValue = folderDisplacementDp(targetDisplacementPx / density, config.screenWidthDp.toFloat(), folderW).dp,
                    animationSpec = FolioMotion.spring(FolioMotion.Settle),
                    label = "folder fold displacement", // english-only
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset(x = animatedDisplacementDp + railOffsetDp.dp)
                        .onGloballyPositioned { panelBounds = it.boundsInWindow() }
                        .graphicsLayer {
                            val p = appear.value
                            if (still) {
                                alpha = p.coerceIn(0f, 1f)
                            } else if (tile != null && panelBounds.width > 0f) {
                                val start = (tile.width() / panelBounds.width).coerceIn(.08f, 1f)
                                val s = start + (1f - start) * p
                                scaleX = s
                                scaleY = s
                                translationX = (tile.exactCenterX() - panelBounds.center.x) * (1f - p)
                                translationY = (tile.exactCenterY() - panelBounds.center.y) * (1f - p)
                                alpha = if (pass) (p / FolderOpening.HANDOVER).coerceIn(0f, 1f) else (p * 1.8f).coerceIn(0f, 1f)
                            } else {
                                val s = .86f + .14f * p
                                scaleX = s
                                scaleY = s
                            }
                        },
                ) {
                    var folderMenu by remember { mutableStateOf(false) }
                    val hapticHeader = LocalHapticFeedback.current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .padding(bottom = FolioSpace.COMFY.dp)
                            .onGloballyPositioned { headerHeightPx = it.size.height.toFloat() }
                            .graphicsLayer { if (pass) alpha = FolderOpening.contentAlpha(appear.value) },
                    ) {
                        Box(
                            Modifier
                                .combinedClickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                    onLongClick = {
                                        hapticHeader.performHapticFeedback(HapticFeedbackType.LongPress)
                                        folderMenu = true
                                    },
                                ),
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                modifier = Modifier
                                    .widthIn(max = 320.dp)
                                    .testTag("folder-name"),
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = glassTone.inkColor,
                                    fontSize = FolioType.TITLE.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    shadow = Shadow(
                                        color = Color.Black.copy(alpha = 0.42f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 8f,
                                    ),
                                ),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onDone = { if (title.isNotBlank()) onRename(title) },
                                ),
                            )
                        }
                        if (editMode) {
                            Spacer(Modifier.width(FolioSpace.SMALL.dp))
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .border(FolioSpace.HAIR.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                    .clickable { folderMenu = true }
                                    .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.TINY.dp)
                                    .testTag("folder-options"),
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    stringResource(R.string.folder_options),
                                    tint = glassTone.inkColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Box {
                            FolioMenuPopup(folderMenu, onDismiss = { folderMenu = false }, tag = "folder-options") {
                                Row(
                                    Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SNUG.dp),
                                ) {
                                    (listOf<Long?>(null) + FolderSwatches).forEach { swatch ->
                                        val selected = swatch == color
                                        Box(
                                            Modifier
                                                .width(40.dp)
                                                .height(FolioTouch.MIN.dp)
                                                .clickable(
                                                    onClickLabel = stringResource(
                                                        if (swatch == null) R.string.no_folder_color else R.string.folder_color,
                                                    ),
                                                ) { onColor(swatch) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(swatch?.let { Color(it) } ?: Color.White.copy(alpha = .18f))
                                                    .then(
                                                        if (selected) Modifier.border(2.5.dp, Color.White, CircleShape)
                                                        else Modifier,
                                                    ),
                                            )
                                        }
                                    }
                                }
                                if (onToggleLarge != null) {
                                    MenuDivider()
                                    MenuRow(
                                        stringResource(if (folder.large) R.string.folder_shrink_1x1 else R.string.folder_enlarge_2x2),
                                        icon = if (folder.large) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                        tag = "folder-toggle-large",
                                    ) {
                                        folderMenu = false
                                        onToggleLarge()
                                    }
                                }
                                if (editing && onSortAlphabetically != null) {
                                    MenuDivider()
                                    MenuRow(
                                        stringResource(R.string.sort_a_to_z),
                                        icon = Icons.Rounded.SortByAlpha,
                                        tag = "folder-sort",
                                    ) {
                                        folderMenu = false
                                        onSortAlphabetically()
                                    }
                                }
                                if (onAddApps != null) {
                                    MenuDivider()
                                    MenuRow(
                                        stringResource(R.string.add_apps),
                                        icon = Icons.Rounded.AddCircle,
                                        tag = "folder-add-apps",
                                    ) {
                                        folderMenu = false
                                        onAddApps()
                                    }
                                }
                            }
                        }
                    }

                    Box {
                        val order = remember(folder.id) { mutableStateListOf<String>().apply { addAll(folder.appIds) } }
                        var draggingAppId by remember(folder.id) { mutableStateOf<String?>(null) }
                        var dragOffset by remember(folder.id) { mutableStateOf(Offset.Zero) }
                        var dragStart by remember(folder.id) { mutableStateOf(Offset.Zero) }
                        var pulledOut by remember(folder.id) { mutableStateOf(false) }
                        var cardBounds by remember(folder.id) { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
                        val childBounds = remember(folder.id) { mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }
                        LaunchedEffect(folder.appIds) {
                            if (draggingAppId == null) {
                                order.clear()
                                order.addAll(folder.appIds)
                            }
                        }
                        val haptic = LocalHapticFeedback.current
                        val latestFolder by rememberUpdatedState(folder)
                        val latestDestinations by rememberUpdatedState(homeDestinations)
                        val latestOnReorder by rememberUpdatedState(onReorder)
                        val latestOnMoveOut by rememberUpdatedState(onMoveOut)
                        val latestCarryStart by rememberUpdatedState(onCarryStart)
                        val latestCarryFinish by rememberUpdatedState(onCarryFinish)
                        val latestHomeOrigin by rememberUpdatedState(homeRootOnScreen)
                        val folderPanelView = androidx.compose.ui.platform.LocalView.current
                        fun toHome(windowPoint: Offset): Offset {
                            val onScreen = IntArray(2)
                            val inWindow = IntArray(2)
                            folderPanelView.getLocationOnScreen(onScreen)
                            folderPanelView.getLocationInWindow(inWindow)
                            return Offset((onScreen[0] - inWindow[0]).toFloat(), (onScreen[1] - inWindow[1]).toFloat()) +
                                windowPoint - latestHomeOrigin()
                        }

                        val folderCardMod = Modifier
                            .width(folderW.dp)
                            .height(folderH.dp)
                            .onGloballyPositioned { cardBounds = it.boundsInWindow() }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .testTag("folder-panel-content")

                        val renderFolderBody: @Composable () -> Unit = {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .padding(FolioSpace.XL.dp),
                            ) {
                                val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                                LazyVerticalGrid(
                                    columns = FolderStyleRules.columns(openStyle, folderLook.columns).let {
                                        if (it > 0) FolderColumns(it) else GridCells.Adaptive(84.dp)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .liquidGlassScrollStretch(Orientation.Vertical, maxStretch = 0.055f)
                                        .edgeFade(gridState),
                                    state = gridState,
                                    contentPadding = PaddingValues(bottom = FolioSpace.MEDIUM.dp),
                                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                                    verticalArrangement = Arrangement.spacedBy(FolioSpace.COMPACT.dp),
                                ) {
                                    items(order, key = { it }) { appId ->
                                        apps[appId]?.let { app ->
                                            Box(
                                                Modifier.graphicsLayer {
                                                    if (!pass) return@graphicsLayer
                                                    val q = if (still) FolderOpening.contentAlpha(appear.value) else entrance[appId]?.value ?: 1f
                                                    alpha = q.coerceIn(0f, 1f)
                                                    if (!still) {
                                                        val s = .8f + .2f * q
                                                        scaleX = s
                                                        scaleY = s
                                                    }
                                                },
                                            ) {
                                                val isDragging = appId == draggingAppId
                                                FolderChild(
                                                    app = app,
                                                    folderId = folder.id,
                                                    drag = drag,
                                                    page = page,
                                                    homeDestinations = homeDestinations,
                                                    dockVacancies = dockVacancies,
                                                    editing = editing,
                                                    onLaunch = onLaunch,
                                                    onMoveOut = onMoveOut,
                                                    onAppInfo = onAppInfo,
                                                    onDragStart = {
                                                        draggingAppId = appId
                                                        dragOffset = Offset.Zero
                                                        dragStart = childBounds[appId]?.center ?: Offset.Zero
                                                        pulledOut = false
                                                    },
                                                    onDragDelta = { amount ->
                                                        dragOffset += amount
                                                        val anchor = childBounds[appId] ?: return@FolderChild
                                                        val point = dragStart + dragOffset
                                                        val nowOut = cardBounds != androidx.compose.ui.geometry.Rect.Zero && !cardBounds.contains(point)
                                                        if (carrying) {
                                                            drag.pointer = toHome(point)
                                                            return@FolderChild
                                                        }
                                                        if (nowOut != pulledOut) {
                                                            pulledOut = nowOut
                                                            haptic.perform(FolioHaptic.Step)
                                                        }
                                                        val carry = latestCarryStart
                                                        if (nowOut && carry != null) {
                                                            val root = toHome(point)
                                                            val chip = toHome(anchor.topLeft)
                                                            drag.source = DragRegion(
                                                                DropTarget.Library(appId),
                                                                androidx.compose.ui.geometry.Rect(chip, anchor.size),
                                                                appId,
                                                                page,
                                                                folderId = latestFolder.id,
                                                                scope = latestFolder.id,
                                                            )
                                                            drag.origin = root
                                                            drag.pointer = root
                                                            drag.originPage = page
                                                            drag.moved = true
                                                            carrying = true
                                                            apps[appId]?.let(carry)
                                                            return@FolderChild
                                                        }
                                                        if (!nowOut) {
                                                            val target = childBounds.entries
                                                                .firstOrNull { (id, b) -> id != appId && b.contains(point) }
                                                                ?.key
                                                            if (target != null) {
                                                                val from = order.indexOf(appId)
                                                                val to = order.indexOf(target)
                                                                if (from >= 0 && to >= 0 && from != to) {
                                                                    order.removeAt(from)
                                                                    order.add(to, appId)
                                                                    haptic.perform(FolioHaptic.Step)
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val wasCarrying = carrying
                                                        if (wasCarrying) {
                                                            carryHandled[0] = true
                                                            latestCarryFinish(false)
                                                        }
                                                        val wasOut = pulledOut
                                                        val finalIndex = order.indexOf(appId)
                                                        draggingAppId = null
                                                        dragOffset = Offset.Zero
                                                        pulledOut = false
                                                        if (wasCarrying) {
                                                            // Home already took the drop.
                                                        } else if (wasOut) {
                                                            val destination = latestDestinations.firstOrNull()
                                                            if (destination != null) {
                                                                latestOnMoveOut(appId, DropTarget.Home(destination))
                                                                haptic.perform(FolioHaptic.Commit)
                                                            } else {
                                                                haptic.perform(FolioHaptic.Refuse)
                                                            }
                                                        } else if (finalIndex >= 0 && finalIndex != latestFolder.appIds.indexOf(appId)) {
                                                            latestOnReorder(appId, finalIndex)
                                                            haptic.perform(FolioHaptic.Commit)
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        if (carrying) {
                                                            if (!carryHandled[0]) {
                                                                carryHandled[0] = true
                                                                latestCarryFinish(true)
                                                            }
                                                        } else if (draggingAppId == appId) {
                                                            order.clear()
                                                            order.addAll(latestFolder.appIds)
                                                            draggingAppId = null
                                                            dragOffset = Offset.Zero
                                                            pulledOut = false
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .onGloballyPositioned { childBounds[appId] = it.boundsInWindow() }
                                                        .graphicsLayer {
                                                            if (isDragging) {
                                                                val cell = childBounds[appId]?.center ?: dragStart
                                                                translationX = dragStart.x + dragOffset.x - cell.x
                                                                translationY = dragStart.y + dragOffset.y - cell.y
                                                                val s = if (pulledOut) .78f else 1.06f
                                                                scaleX = s
                                                                scaleY = s
                                                                alpha = if (pulledOut) .7f else 1f
                                                                shadowElevation = 12f
                                                            }
                                                        }
                                                        .zIndex(if (isDragging) 1f else 0f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (folderLook.background == FolderBackground.GLASS && ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE) { // [FOLIO+]
                            val activeLook = LocalLiquidGlassLook.current
                            val resolvedFolderLook = remember(activeLook, solidGlass, color) {
                                LiquidGlassLook.resolve(
                                    level = activeLook.level,
                                    onLight = activeLook.onLight,
                                    solid = solidGlass,
                                    baseTintColor = color?.let(::Color),
                                    surfaceKind = GlassSurfaceKind.FOLDER_PANEL,
                                )
                            }
                            DuolioGlassContainer(
                                surface = DuolioGlassSurface.OPEN_FOLDER_CARD,
                                cornerRadius = FolioRadius.OPEN_FOLDER.dp,
                                tintOverride = color?.let(::Color),
                                reduceMotion = still,
                                modifier = folderCardMod,
                            ) {
                                val gConfig = LocalDuolioGlassConfig.current
                                val gDark = com.folioplus.fork.glass.LiquidGlassToneRegistry.isDarkActive(
                                    gConfig.toneMode,
                                    androidx.compose.foundation.isSystemInDarkTheme(),
                                )
                                val adaptiveFolderInk = DuolioGlassWcagContrast.adaptiveInk(gConfig.overLight, gDark)
                                CompositionLocalProvider(LocalContentColor provides adaptiveFolderInk) {
                                    renderFolderBody()
                                }
                            }
                        } else {
                            Surface(
                                folderCardMod,
                                color = when (folderLook.background) {
                                    FolderBackground.GLASS -> FolderBackdrop.card(solidGlass)
                                    FolderBackground.SOLID -> FolioColors.SecondaryBackground
                                    FolderBackground.CLEAR -> Color.Transparent
                                },
                                contentColor = glassTone.inkColor,
                                shape = RoundedCornerShape(FolioRadius.FOLDER_PANEL.dp),
                                border = if (folderLook.background == FolderBackground.CLEAR) null else FolioGlass.edge,
                            ) {
                                renderFolderBody()
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class FolderColumns(val columns: Int) : GridCells {
    override fun androidx.compose.ui.unit.Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = columns.coerceAtMost(((availableSize + spacing) / (76.dp.roundToPx() + spacing)).coerceAtLeast(1))
        val cells = availableSize - spacing * (count - 1)
        return List(count) { cells / count + if (it < cells % count) 1 else 0 }
    }
}

@Composable
private fun FolderChild(
    app: AppEntry,
    folderId: String,
    drag: HomeDragState,
    page: Int,
    homeDestinations: List<Int>,
    dockVacancies: List<Int>,
    editing: Boolean,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onMoveOut: (String, DropTarget) -> Unit,
    onAppInfo: (AppEntry) -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember(app.id) { mutableStateOf(false) }
    var pressing by remember(app.id) { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = when {
            menuOpen -> 1.06f
            pressing -> 0.90f
            else -> 1.00f
        },
        animationSpec = FolioMotion.spring(FolioMotion.SquishPress),
        label = "folder-child-scale", // english-only
    )
    val iconBounds = remember { android.graphics.Rect() }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slopPx = with(density) { HoldGestureTransitions.ANTICIPATION_SLOP_DP.dp.toPx() }
    val handoffSlopPx = with(density) { HoldGestureTransitions.MENU_DRAG_OUT_SLOP_DP.dp.toPx() }
    val glassTone = LocalLiquidGlassTone.current
    val cardCorner = FolioRadius.CARD.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .dropRegion(drag, DropTarget.Library(app.id), app.id, page, folderId = folderId, scope = folderId)
            .testTag("folder-child-${app.id}")
            .pointerInput(app.id, editing) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downTime = down.uptimeMillis
                    pressing = true
                    var enteredDrag = false
                    var openedMenu = false

                    // Phase 0 -> Path 3 (Fast Drag) or Path 1 (340ms Hold -> Menu)
                    while (true) {
                        val elapsed = currentEvent.changes.firstOrNull()?.uptimeMillis?.minus(downTime) ?: 0L
                        val remaining = (HoldGestureTransitions.DEFAULT_MENU_HOLD_MS - elapsed).coerceAtLeast(1L)
                        val event = withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        }
                        if (event == null) {
                            openedMenu = true
                            menuOpen = true
                            haptic.perform(FolioHaptic.PickedUp)
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            pressing = false
                            val dist = change?.position?.minus(down.position)?.getDistance() ?: 0f
                            if (dist <= slopPx) {
                                onLaunch(app, iconBounds)
                            }
                            return@awaitEachGesture
                        }
                        val dist = (change.position - down.position).getDistance()
                        val heldMs = change.uptimeMillis - downTime
                        if (dist > slopPx) {
                            if (heldMs >= HoldGestureTransitions.FAST_DRAG_MIN_HOLD_MS && editing) {
                                enteredDrag = true
                                change.consume()
                                haptic.perform(FolioHaptic.PickedUp)
                                onDragStart()
                                break
                            } else {
                                pressing = false
                                return@awaitEachGesture
                            }
                        }
                    }

                    // Path 1 / Path 2 while menu is open & finger still down
                    if (openedMenu) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                // Consume release UP cleanly so Path 1 never launches the app!
                                change?.consume()
                                pressing = false
                                return@awaitEachGesture
                            }
                            change.consume()
                            if (editing && (change.position - down.position).getDistance() > handoffSlopPx) {
                                menuOpen = false
                                enteredDrag = true
                                haptic.perform(FolioHaptic.PickedUp)
                                onDragStart()
                                break
                            }
                        }
                    }

                    if (enteredDrag) {
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    change?.consume()
                                    pressing = false
                                    onDragEnd()
                                    break
                                }
                                val delta = change.position - change.previousPosition
                                change.consume()
                                onDragDelta(delta)
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            pressing = false
                            onDragCancel()
                            throw ce
                        }
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .padding(horizontal = FolioSpace.SNUG.dp, vertical = FolioSpace.COMPACT.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(
                app = app,
                contentDescription = null,
                modifier = Modifier
                    .size(FolderBadge.ICON.dp)
                    .onGloballyPositioned { iconBounds.set(it.boundsInWindow().toAndroidBounds()) },
                shape = RoundedCornerShape(cardCorner),
                badgePlacement = BadgePlacement(FolderBadge.CORNER, FolderBadge.ICON),
            )
            Text(
                text = app.label,
                modifier = Modifier.padding(top = FolioSpace.SNUG.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = glassTone.inkColor,
                style = MaterialTheme.typography.labelMedium,
            )
            if (app.isWork || !app.available) {
                Text(
                    if (app.available) profileName(app) else stringResource(R.string.text_1_s_unavailable, profileName(app)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = glassTone.secondaryInkColor,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }

        FolioMenuPopup(menuOpen, onDismiss = { menuOpen = false }, tag = "folder-options-${app.id}") {
            homeDestinations.distinctBy(::homeCellPage).forEachIndexed { index, destination ->
                val destinationPage = homeCellPage(destination)
                val label = if (destinationPage == -1) stringResource(R.string.move_to_the_unfolded_only_page)
                    else stringResource(R.string.move_to_page_1_d, destinationPage + 1)
                if (index > 0) MenuDivider()
                MenuRow(label, tag = "folder-move-${app.id}-page-$destinationPage") {
                    menuOpen = false
                    onMoveOut(app.id, DropTarget.Home(destination))
                }
            }
            dockVacancies.firstOrNull()?.let { dock ->
                MenuDivider()
                MenuRow(stringResource(R.string.move_to_dock), tag = "folder-move-${app.id}-dock") {
                    menuOpen = false
                    onMoveOut(app.id, DropTarget.Dock(dock))
                }
            }
            MenuDivider()
            MenuRow(stringResource(R.string.app_info), tag = "folder-info-${app.id}") {
                menuOpen = false
                onAppInfo(app)
            }
            MenuDivider()
            MenuRow(stringResource(R.string.remove_shortcut), destructive = true, tag = "folder-remove-${app.id}") {
                menuOpen = false
                onMoveOut(app.id, DropTarget.Remove)
            }
        }
    }
}

/** Standard iOS-pure badge placement on open folder icons (top-right corner, no 3-dot clash). */
internal object FolderBadge {
    val CORNER = BadgeCorner.TOP_END
    const val ICON = 58f
    const val BUTTON = 0f

    fun endLimit(cellWidth: Float, icon: Float = ICON, button: Float = BUTTON) = (cellWidth - icon) / 2f + icon

    fun placement(cellWidth: Float, corner: BadgeCorner = CORNER) = BadgePlacement(corner, endLimit(cellWidth))
}

private val FolderSwatches = listOf(0xFFFF6B63, 0xFFFFA94D, 0xFFFFD84D, 0xFF63D98B, 0xFF4DB8FF, 0xFF8E7CFF, 0xFFFF7EB9)

internal object FolderOpening {
    var id by mutableStateOf<String?>(null)
    var progress by mutableFloatStateOf(0f)
    const val HANDOVER = .2f
    const val STEP_BACK = .06f
    const val FIRST_APP_MS = 80L
    const val STAGGER_MS = 30L

    fun tileAlpha(folderId: String, openId: String?, progress: Float) =
        if (folderId != openId) 1f else 1f - (progress / HANDOVER).coerceIn(0f, 1f)

    fun contentAlpha(progress: Float) = ((progress - .35f) / .5f).coerceIn(0f, 1f)

    fun homeScale(progress: Float) = 1f - STEP_BACK * progress.coerceIn(0f, 1f)
}

internal fun folderDisplacementDp(wantedDp: Float, screenWidthDp: Float, folderWidthDp: Float, marginDp: Float = 16f): Float {
    val slack = ((screenWidthDp - folderWidthDp) / 2f - marginDp).coerceAtLeast(0f)
    return wantedDp.coerceIn(-slack, slack)
}
