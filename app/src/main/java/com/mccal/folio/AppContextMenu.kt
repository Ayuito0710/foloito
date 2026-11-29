package com.mccal.folio

import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.glass.LocalLiquidGlassLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Last on-screen bounds of each app icon, so a long-press menu can lift the icon in place. */
internal object IconBounds {
    private val bounds = HashMap<String, Rect>()
    fun update(id: String, rect: Rect) { if (!rect.isEmpty) bounds[id] = Rect(rect) }
    fun of(id: String): Rect? = bounds[id]
}

internal data class QuickAction(val label: String, val icon: Bitmap?, val info: ShortcutInfo)

/** The app's own shortcuts (Duolio can read them as the default Home app). Call off the main thread. */
internal fun loadQuickActions(context: android.content.Context, app: AppEntry, limit: Int = 4): List<QuickAction> = runCatching {
    if (app.iconFrom != null) return@runCatching emptyList()
    val apps = context.getSystemService(LauncherApps::class.java)
    if (!apps.hasShortcutHostPermission()) return@runCatching emptyList()
    val query = LauncherApps.ShortcutQuery().setPackage(app.component.packageName).setActivity(app.component)
        .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC)
    apps.getShortcuts(query, app.user).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }.take(limit).map { info ->
        QuickAction((info.shortLabel ?: info.longLabel ?: "").toString(),
            runCatching { apps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)?.toBitmap(96, 96) }.getOrNull(), info)
    }
}.getOrDefault(emptyList())

internal fun startQuickAction(context: android.content.Context, app: AppEntry, action: QuickAction) {
    runCatching { context.getSystemService(LauncherApps::class.java).startShortcut(action.info, null, null) }
        .onFailure { IslandEvents.notice(context, context.getString(R.string.app_is_unavailable, action.label.ifBlank { app.label }), app.icon) }
}

/**
 * Synchronized in-window App Context Menu (#Step 5 §3.1-3.2):
 * - NO Dialog window creation and NO RegisterOpenWindow(LauncherSheets) -> eliminates focus theft,
 *   ACTION_CANCEL, and the 1.2-1.6s stacked blur delay permanently.
 * - Drives lifted icon scale, backdrop blur (`<= 10dp`), scrim (`0.22f`), and Liquid Glass card from one [menuProgress].
 * - Dismisses in `<= 135ms` (`75ms` during drag-out handoff).
 */
@Composable
internal fun AppContextMenu(
    app: AppEntry, onHome: Boolean, hidden: Boolean,
    lockedBy: String? = null,
    onDismiss: () -> Unit, onMove: () -> Unit, onAddOrRemove: () -> Unit, onCreateFolder: () -> Unit, hasFolders: Boolean = false,
    onWidgets: (() -> Unit)?, onToggleHidden: () -> Unit, onInfo: () -> Unit, onRename: () -> Unit,
    onEditIcon: (() -> Unit)? = null,
    onStack: (() -> Unit)? = null,
    onMoveToCategory: (() -> Unit)? = null,
    onRemoveApp: (() -> Unit)? = null,
    onDeleteApp: (() -> Unit)? = null,
    iconActions: List<Pair<String, () -> Unit>> = emptyList(),
    fastDissolve: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val openPanel = LocalAppPanel.current
    val menuProgress = remember { Animatable(0f) }
    var more by remember { mutableStateOf(false) }
    val still = FolioMotion.v2 && LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        menuProgress.animateTo(
            1f,
            if (still) tween(MENU_OPEN_FADE_MS) else FolioMotion.spring(FolioMotion.MenuOpen),
        )
    }

    LaunchedEffect(fastDissolve) {
        if (fastDissolve && !closing) {
            closing = true
            menuProgress.animateTo(
                0f,
                if (still) snap() else tween(durationMillis = MENU_DRAG_HANDOFF_MS, easing = LinearOutSlowInEasing),
            )
            onDismiss()
        }
    }

    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                menuProgress.animateTo(
                    0f,
                    if (still) snap() else tween(durationMillis = MENU_DISMISS_MS, easing = FastOutLinearInEasing),
                )
                onDismiss()
            }
        }
    }

    RegisterMenuBlur { if (still) 0f else menuProgress.value }
    OverlayBackHandler(open = !closing && !fastDissolve, onClose = dismiss)

    val actions by produceState(emptyList<QuickAction>(), app.id, app.iconFrom) {
        if (!app.isShortcut) value = withContext(Dispatchers.IO) { loadQuickActions(context, app) }
    }

    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .zIndex(50f)
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        // Z-Layer 2: Scrim + detectTapGestures so release of the hold-to-open finger NEVER dismisses or clicks through.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val p = menuProgress.value.coerceIn(0f, 1f)
                    if (p > 0.002f) drawRect(Color.Black.copy(alpha = 0.24f * p))
                }
                .then(
                    if (fastDissolve || closing) Modifier
                    else Modifier.pointerInput(app.id) { detectTapGestures { dismiss() } },
                ),
        )

        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val icon = IconBounds.of(app.id) ?: Rect((screenW / 2 - 80).toInt(), (screenH / 3).toInt(), (screenW / 2 + 80).toInt(), (screenH / 3 + 160).toInt())
        val iconLeft = icon.left - origin.x
        val iconTop = icon.top - origin.y
        val iconSize = icon.width().toFloat()

        // Z-Layer 3: Unblurred floating focus icon (0.90 -> 1.08) + Liquid Glass Context Menu card
        if (!fastDissolve) {
            val iconShape = RoundedCornerShape(with(density) { (iconSize * .24f).toDp() })
            AppIcon(
                app,
                null,
                Modifier
                    .offset { IntOffset(iconLeft.roundToInt(), iconTop.roundToInt()) }
                    .size(with(density) { iconSize.toDp() })
                    .graphicsLayer {
                        val p = menuProgress.value.coerceIn(0f, 1f)
                        if (!still) {
                            val s = HoldGestureTransitions.ANTICIPATION_SCALE +
                                (HoldGestureTransitions.MENU_ICON_SCALE - HoldGestureTransitions.ANTICIPATION_SCALE) * p
                            scaleX = s
                            scaleY = s
                        }
                        shadowElevation = 14.dp.toPx() * p
                        shape = iconShape
                        alpha = if (closing) p else 1f
                    },
                shape = iconShape,
            )
        }

        val menuW = with(density) { 260.dp.toPx() }
        val gap = with(density) { 14.dp.toPx() }
        val safeTop = with(density) { 56.dp.toPx() }
        val safeBottom = with(density) { 32.dp.toPx() }
        val spaceBelow = screenH - (iconTop + iconSize * 1.1f + gap) - safeBottom
        val spaceAbove = iconTop - gap - safeTop
        val folioRows = 3 + iconActions.size + (if (openPanel != null) 1 else 0) + if ((LocalBadgeCounts.current[BadgeKey.of(app)] ?: 0) > 0 && LocalIconLook.current.badges != BadgeStyle.OFF && lockedBy == null) 1 else 0
        val estimatedH = with(density) { (49.dp * (actions.size + folioRows) + 8.dp).toPx() }
        val below = estimatedH <= spaceBelow || spaceBelow >= spaceAbove
        val maxMenuH = with(density) { (if (below) spaceBelow else spaceAbove).coerceAtLeast(120f).toDp() }
        val rowPx = with(density) { 49.dp.toPx() }
        val shownActions = if (more) emptyList() else actions.take((((if (below) spaceBelow else spaceAbove) - with(density) { 8.dp.toPx() }) / rowPx - folioRows).toInt().coerceAtLeast(0))
        val menuLeft = popupLeft(iconLeft + iconSize / 2, menuW, screenW, gap)
        val origX = ((iconLeft + iconSize / 2 - menuLeft) / menuW).coerceIn(0f, 1f)
        var menuH by remember { mutableIntStateOf(0) }
        val lift = iconSize * .06f
        val appAccent = rememberAccent(app.icon)
        val tintMenu = LocalTintOptions.current.appMenu && appAccent != null
        val activeConfig = com.folioplus.fork.glass.LocalOpticalGlassConfig.current
        val activeLiquid = LocalLiquidGlassLook.current
        val menuGlassLook = remember(activeLiquid, activeConfig, tintMenu, appAccent) {
            LiquidGlassLook.resolve(
                level = maxOf(activeConfig.transparency, activeLiquid.level, 0.35f),
                onLight = false,
                solid = false,
                baseTintColor = if (tintMenu) appAccent else null,
                surfaceKind = GlassSurfaceKind.CONTEXT_MENU,
            )
        }

        LiquidGlassSurface(
            role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
            surfaceKind = GlassSurfaceKind.CONTEXT_MENU,
            cornerRadius = FolioRadius.FLOATING.dp,
            look = menuGlassLook,
            reduceMotion = still,
            modifier = Modifier
                .offset {
                    val rawY = if (below) (iconTop + iconSize + lift + gap).roundToInt() else (iconTop - lift - gap - menuH).roundToInt()
                    val clampedY = rawY.coerceIn(safeTop.roundToInt(), (screenH - safeBottom - menuH).roundToInt().coerceAtLeast(safeTop.roundToInt()))
                    IntOffset(menuLeft.roundToInt(), clampedY)
                }
                .onSizeChanged { menuH = it.height }
                .width(260.dp)
                .heightIn(max = maxMenuH)
                .graphicsLayer {
                    val p = menuProgress.value.coerceIn(0f, 1f)
                    if (!still) {
                        val s = 0.76f + 0.24f * p
                        scaleX = s
                        scaleY = s
                    }
                    transformOrigin = TransformOrigin(origX, if (below) 0f else 1f)
                    alpha = p
                }
                .clip(RoundedCornerShape(FolioRadius.FLOATING.dp))
                .clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            Column(Modifier.fillMaxWidth().fadingVerticalScroll()) {
                shownActions.forEachIndexed { i, action ->
                    MenuRow(action.label, bitmap = action.icon) {
                        onDismiss()
                        startQuickAction(context, app, action)
                    }
                    if (i == shownActions.lastIndex) Box(Modifier.fillMaxWidth().height(8.dp).background(Color.Black.copy(alpha = if (tintMenu) .35f else .25f)))
                    else MenuDivider()
                }
                openPanel?.let { open ->
                    MenuRow(stringResource(R.string.app_panel), Icons.Rounded.ViewAgenda, tag = "menu-app-panel") { onDismiss(); open(app) }
                    MenuDivider()
                }
                if (!more) iconActions.forEachIndexed { i, (label, run) ->
                    MenuRow(label, Icons.Rounded.TouchApp) { onDismiss(); run() }
                    if (i == iconActions.lastIndex) Box(Modifier.fillMaxWidth().height(8.dp).background(Color.Black.copy(alpha = .25f)))
                    else MenuDivider()
                }
                if (lockedBy != null) {
                    Text(lockedBy, color = Color.White.copy(alpha = .55f), fontSize = FolioType.FOOTNOTE.sp,
                        modifier = Modifier.padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp))
                    MenuDivider()
                } else {
                    MenuRow(stringResource(R.string.edit_home_screen), Icons.Rounded.AppRegistration) { onMove() }
                    MenuDivider()
                    if ((LocalBadgeCounts.current[BadgeKey.of(app)] ?: 0) > 0 && LocalIconLook.current.badges != BadgeStyle.OFF) {
                        val activity = androidx.activity.compose.LocalActivity.current as? MainActivity
                        MenuRow(stringResource(R.string.clear_badge), Icons.Rounded.NotificationsOff) {
                            activity?.let { BadgeClears.clear(app.packageName, it.latestNotifications, app.user) }; onDismiss()
                        }
                        MenuDivider()
                    }
                    val removeApp = onRemoveApp.takeIf { onHome && !app.isShortcut }
                    MenuRow(when { app.isShortcut -> stringResource(R.string.delete_shortcut); removeApp != null -> stringResource(R.string.remove_app)
                        onHome -> stringResource(R.string.remove_from_home); else -> stringResource(R.string.add_to_home) },
                        if (onHome || app.isShortcut) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline,
                        destructive = onHome || app.isShortcut, tag = "menu-remove-or-add") { removeApp?.invoke() ?: onAddOrRemove() }
                    MenuDivider()
                    onDeleteApp?.takeIf { !onHome && !app.isShortcut }?.let {
                        MenuRow(stringResource(R.string.delete_app), Icons.Rounded.DeleteOutline, destructive = true, tag = "menu-delete-app") { it() }
                        MenuDivider()
                    }
                }
                if (!more) MenuRow(stringResource(R.string.more), Icons.Rounded.MoreHoriz) { more = true }
                else {
                    if (lockedBy == null) MenuRow(if (hasFolders) stringResource(R.string.add_to_folder) else stringResource(R.string.create_folder), Icons.Rounded.CreateNewFolder) { onCreateFolder() }
                    onMoveToCategory?.let { MenuDivider(); MenuRow(stringResource(R.string.move_to_category), Icons.Rounded.DriveFileMove, tag = "menu-move-category") { it() } }
                    onWidgets?.let { MenuDivider(); MenuRow(stringResource(R.string.widgets), Icons.Rounded.Widgets) { it() } }
                    onStack?.let { MenuDivider(); MenuRow(stringResource(R.string.stack_apps), Icons.Rounded.Layers) { it() } }
                    if (app.iconFrom == null) {
                        MenuDivider()
                        MenuRow(stringResource(R.string.rename), Icons.Rounded.DriveFileRenameOutline) { onRename() }
                        onEditIcon?.let { MenuDivider(); MenuRow(stringResource(R.string.edit_icon), Icons.Rounded.Palette) { it() } }
                    }
                    MenuDivider()
                    MenuRow(if (hidden) stringResource(R.string.show_in_app_library) else stringResource(R.string.hide_from_app_library), if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff) { onToggleHidden() }
                    MenuDivider()
                    MenuRow(if (app.isShortcut) stringResource(R.string.info_for_app) else stringResource(R.string.app_info), Icons.Rounded.Info) { onInfo() }
                }
            }
        }
    }
}

@Composable
internal fun MenuRow(label: String, icon: ImageVector? = null, bitmap: Bitmap? = null, destructive: Boolean = false,
    tag: String? = null,
    enabled: Boolean = true,
    checked: Boolean? = null,
    maxLines: Int = 1,
    onClick: () -> Unit) {
    val tint = (if (destructive) FolioColors.RedOnDark else Color.White).let { if (enabled) it else it.copy(alpha = .35f) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick)
        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
        .then(if (checked != null) Modifier.semantics { selected = checked } else Modifier)
        .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (checked != null) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.CenterStart) {
                if (checked) Icon(Icons.Rounded.Check, null, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
        Text(label, color = tint, fontSize = FolioType.CALLOUT.sp, fontWeight = FontWeight.Normal, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), null, Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)))
            icon != null -> Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun MenuDivider() = HorizontalDivider(color = Color.White.copy(alpha = .1f), thickness = .5.dp)

@Composable
internal fun RenameAppAlert(app: AppEntry, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember(app.id) { mutableStateOf(if (app.label == app.systemLabel) "" else app.label) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(app.id) { runCatching { focus.requestFocus() } }
    val ink = Color.White
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_app)) },
        text = {
            Column {
                Text(stringResource(R.string.leave_it_empty_to_use_s_again, app.systemLabel), fontSize = FolioType.FOOTNOTE.sp)
                androidx.compose.foundation.text.BasicTextField(name, { name = it.takeAppName() },
                    Modifier.padding(top = FolioSpace.MEDIUM.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(ink.copy(alpha = .08f)).padding(horizontal = FolioSpace.COMPACT.dp, vertical = FolioSpace.COMPACT.dp)
                        .focusRequester(focus).testTag("app-name"),
                    singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = ink, fontSize = FolioType.BODY.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ink),
                    decorationBox = { field ->
                        Box {
                            if (name.isEmpty()) Text(app.systemLabel, color = ink.copy(alpha = .4f), fontSize = FolioType.BODY.sp)
                            field()
                        }
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onRename(name) }))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onRename(name) }) { Text(stringResource(R.string.done)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

private const val MENU_OPEN_FADE_MS = 120
private const val MENU_DISMISS_MS = 130
private const val MENU_DRAG_HANDOFF_MS = 70
