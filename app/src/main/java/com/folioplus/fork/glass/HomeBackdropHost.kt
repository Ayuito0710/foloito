package com.folioplus.fork.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * Captures strictly the Home wallpaper/scrim/dim background layer into GPU [GraphicsLayer]s:
 * - [layer]: sharp 1:1 Home wallpaper backdrop for Home widgets, Dock, Status capsule, and 1x1/2x2 folders.
 * - [blurredLayer]: hardware-preblurred 22dp GPU backdrop for Open Folders, Spotlight Window, and Quick Switcher
 *   so floating overlays NEVER show a raw unblurred wallpaper cutout inside.
 */
@Stable
internal class HomeBackdropHost(
    val layer: GraphicsLayer,
    val blurredLayer: GraphicsLayer,
) {
    var originInRoot by mutableStateOf(Offset.Zero)
    var originOnScreen by mutableStateOf(Offset.Zero)
    var sizePx by mutableStateOf(IntSize.Zero)
    var isRecording by mutableStateOf(false)
    var hasContent by mutableStateOf(false)
    var hasBlurredContent by mutableStateOf(false)
    internal var lastRecordedSignature: Int = Int.MIN_VALUE
    internal var lastRecordedSize: IntSize = IntSize.Zero
    internal var lastBlurredSignature: Int = Int.MIN_VALUE
    internal var lastBlurredSize: IntSize = IntSize.Zero
}

@Composable
internal fun rememberHomeBackdropHost(): HomeBackdropHost {
    val layer = rememberGraphicsLayer()
    val blurredLayer = rememberGraphicsLayer()
    return remember(layer, blurredLayer) { HomeBackdropHost(layer, blurredLayer) }
}

internal val LocalHomeBackdrop = staticCompositionLocalOf<HomeBackdropHost?> { null }

/**
 * Populates [HomeBackdropHost.blurredLayer] with a uniform 22dp GPU Gaussian blur of [HomeBackdropHost.layer]
 * whenever sharp content size/signature changed. Runs zero work on static frames.
 */
internal fun HomeBackdropHost.syncBlurredFolderBackdrop(blurRadiusPx: Float) {
    if (!hasContent || lastRecordedSize.width <= 0 || lastRecordedSize.height <= 0) return
    if (hasBlurredContent &&
        lastBlurredSize == lastRecordedSize &&
        lastBlurredSignature == lastRecordedSignature
    ) {
        return
    }
    blurredLayer.renderEffect = if (Build.VERSION.SDK_INT >= 31 && blurRadiusPx >= 1f) {
        RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.MIRROR).asComposeRenderEffect()
    } else null
    blurredLayer.record(
        density = Density(1f, 1f),
        layoutDirection = LayoutDirection.Ltr,
        size = lastRecordedSize,
    ) {
        drawLayer(layer)
    }
    lastBlurredSize = lastRecordedSize
    lastBlurredSignature = lastRecordedSignature
    hasBlurredContent = true
}

/**
 * Records ONLY the attached background composable into [host] during draw while drawing it normally
 * onto the screen. Skips redundant re-records when [signature] & pixel size are unchanged or [skipRecording] is true.
 */
internal fun Modifier.captureHomeBackdrop(
    host: HomeBackdropHost,
    signature: Int = 0,
    folderBlurPx: Float = 66f,
    skipRecording: () -> Boolean = { false },
): Modifier = this
    .onGloballyPositioned { coords ->
        val p = coords.positionInRoot()
        if (host.originInRoot != p) host.originInRoot = p
        val s = coords.positionOnScreen()
        if (host.originOnScreen != s) host.originOnScreen = s
        if (host.sizePx != coords.size) host.sizePx = coords.size
    }
    .drawWithContent {
        val targetSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
        val needsRecord = !host.hasContent || host.lastRecordedSize != targetSize || (signature != 0 && host.lastRecordedSignature != signature)
        if (!host.isRecording && !skipRecording() && needsRecord && size.width >= 1f && size.height >= 1f) {
            host.isRecording = true
            try {
                host.layer.record(size = targetSize) {
                    this@drawWithContent.drawContent()
                }
                host.lastRecordedSize = targetSize
                host.lastRecordedSignature = signature
                if (!host.hasContent) host.hasContent = true
                host.syncBlurredFolderBackdrop(folderBlurPx)
            } finally {
                host.isRecording = false
            }
        }
        drawContent()
    }
