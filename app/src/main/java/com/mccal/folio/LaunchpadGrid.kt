@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassSurface
import com.folioplus.fork.glass.LocalLiquidGlassTone
import java.text.Collator
import kotlinx.coroutines.launch

/** App Library browsing mode (#Step 7 Pillar 7). */
enum class AppLibraryStyle(@StringRes val label: Int) {
    IOS_CATEGORIES(R.string.app_library_style_ios),
    MACOS_LAUNCHPAD(R.string.app_library_style_launchpad),
}

/** Pure pagination helper for macOS Launchpad pages (`4x6` portrait, `6x5` expanded). */
internal fun <T> paginateLaunchpadApps(apps: List<T>, columns: Int, rows: Int): List<List<T>> {
    val perPage = (columns.coerceAtLeast(1) * rows.coerceAtLeast(1))
    if (apps.isEmpty()) return listOf(emptyList())
    return apps.chunked(perPage)
}

/**
 * macOS Launchpad Full-Screen Paged Liquid Glass Grid inside App Library (#Step 7 Pillar 7).
 * Preserves 3rd-party Clear icon packs untouched with squishy tap launch, swoop entrance,
 * and clickable Liquid Glass page dots pill.
 */
@Composable
internal fun LaunchpadGrid(
    apps: List<AppEntry>,
    pinned: Set<String>,
    editing: Boolean,
    query: String,
    loading: Boolean,
    drag: HomeDragState?,
    pageIndex: Int?,
    inkColor: Color,
    onLaunchFrom: (AppEntry, android.graphics.Rect?) -> Unit,
    onPin: (String, Boolean) -> Unit,
    onActions: (AppEntry) -> Unit,
    onExitToHome: () -> Unit = {},
    onClearQuery: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = !editing && drag?.active != true) {
        if (query.isNotEmpty()) onClearQuery() else onExitToHome()
    }
    val config = LocalConfiguration.current
    val expanded = config.fitsRegularHomeLayout()
    val columns = if (expanded) 6 else 4
    val rows = if (expanded) 5 else 6
    val collator = remember { Collator.getInstance() }
    val sortedApps = remember(apps) {
        apps.sortedWith(compareBy(collator) { it.label })
    }
    val pages = remember(sortedApps, columns, rows) {
        paginateLaunchpadApps(sortedApps, columns, rows)
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val still = LocalReduceMotion.current
    val glassTone = LocalLiquidGlassTone.current
    val swoopScale = remember { Animatable(if (still) 1f else 1.06f) }
    val swoopAlpha = remember { Animatable(if (still) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (still) {
            swoopScale.snapTo(1f)
            swoopAlpha.snapTo(1f)
        } else {
            launch { swoopScale.animateTo(1f, FolioMotion.spring(FolioMotion.LaunchpadSwoop)) }
            launch { swoopAlpha.animateTo(1f, FolioMotion.spring(FolioMotion.LaunchpadSwoop)) }
        }
    }

    LaunchedEffect(query) {
        if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = swoopScale.value
                scaleY = swoopScale.value
                alpha = swoopAlpha.value
            }
            .testTag("macos-launchpad-grid"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!editing) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = FolioSpace.TINY.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DuolioGlassContainer(
                    surface = DuolioGlassSurface.FLOATING_BUTTON,
                    cornerRadius = FolioRadius.GROUP.dp,
                    modifier = Modifier
                        .size(FolioTouch.MIN.dp)
                        .testTag("launchpad-back-home"),
                    contentPadding = PaddingValues(0.dp),
                    onClick = onExitToHome,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_to_home),
                            tint = glassTone.inkColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        if (sortedApps.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(if (loading) R.string.loading_apps else R.string.no_apps_found),
                    color = inkColor.copy(alpha = 0.72f),
                    fontSize = FolioType.SUBHEAD.sp,
                )
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .liquidGlassScrollStretch(Orientation.Horizontal, maxStretch = 0.045f),
            ) { page ->
                val pageApps = pages[page]
                val pageRows = remember(pageApps, columns) { pageApps.chunked(columns) }
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(top = FolioSpace.SMALL.dp, bottom = FolioSpace.SMALL.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                ) {
                    repeat(rows) { rowIdx ->
                        val rowItems = pageRows.getOrNull(rowIdx).orEmpty()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            for (colIdx in 0 until columns) {
                                val app = rowItems.getOrNull(colIdx)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxSize(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    if (app != null) {
                                        LaunchpadAppTile(
                                            app = app,
                                            isPinned = app.id in pinned,
                                            editing = editing,
                                            drag = drag,
                                            page = pageIndex,
                                            inkColor = inkColor,
                                            onClick = { bounds ->
                                                if (editing) onPin(app.id, app.id !in pinned)
                                                else onLaunchFrom(app, bounds)
                                            },
                                            onLongClick = { onActions(app) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (pages.size > 1) {
            val pageCd = stringResource(R.string.launchpad_page_dot, pagerState.currentPage + 1)
            LiquidGlassSurface(
                role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                surfaceKind = GlassSurfaceKind.HOME_PILL,
                cornerRadius = FolioRadius.PANEL.dp,
                modifier = Modifier
                    .padding(vertical = FolioSpace.SMALL.dp)
                    .semantics { contentDescription = pageCd }
                    .testTag("launchpad-page-dots"),
            ) {
                Row(
                    Modifier.padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SNUG.dp),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(pages.size) { dot ->
                        val active = dot == pagerState.currentPage
                        val dotColor = if (active) glassTone.inkColor else glassTone.secondaryInkColor.copy(alpha = 0.45f)
                        Box(
                            Modifier
                                .size(if (active) 9.dp else 7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .clickable(role = Role.Tab) {
                                    scope.launch { pagerState.animateScrollToPage(dot) }
                                }
                                .testTag("launchpad-dot-$dot"),
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(FolioSpace.MEDIUM.dp))
        }
    }
}

@Composable
private fun LaunchpadAppTile(
    app: AppEntry,
    isPinned: Boolean,
    editing: Boolean,
    drag: HomeDragState?,
    page: Int?,
    inkColor: Color,
    onClick: (android.graphics.Rect) -> Unit,
    onLongClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val bounds = remember { android.graphics.Rect() }
    val dragMod = if (drag != null) Modifier.dropRegion(drag, DropTarget.Library(app.id), app.id, page) else Modifier
    val iconSize = 56.dp
    val cornerDp = 13.dp
    Column(
        Modifier
            .fillMaxWidth()
            .then(dragMod)
            .liquidGlassSquish(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = app.label,
                onClick = { onClick(bounds) },
                onLongClick = onLongClick,
            )
            .padding(horizontal = FolioSpace.HAIR.dp, vertical = FolioSpace.TINY.dp)
            .testTag("launchpad-app-${app.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(iconSize)
                .onGloballyPositioned { bounds.set(it.boundsInWindow().toAndroidBounds()) },
        ) {
            AppIcon(app, null, Modifier.fillMaxSize(), shape = RoundedCornerShape(cornerDp))
            if (editing) {
                Icon(
                    if (isPinned) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isPinned) LocalAccent.current.ink else inkColor.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(FolioSpace.TINY.dp))
        Text(
            text = app.label,
            color = inkColor,
            fontSize = FolioType.CAPTION.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(shadow = LocalHomeInk.current.labelShadow),
        )
    }
}
