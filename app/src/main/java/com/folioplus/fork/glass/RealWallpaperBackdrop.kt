package com.folioplus.fork.glass

import android.content.Context
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.folioplus.fork.root.RootPrivilegeStatus
import com.folioplus.fork.root.RootSystemBridge
import com.mccal.folio.FolioCapability
import com.mccal.folio.WallpaperPlacement
import com.mccal.folio.hasWallpaperAccess
import com.mccal.folio.rememberPhoneWallpaper
import com.mccal.folio.rememberWallpaperAccess
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hardware Wallpaper Backdrop & SurfaceFlinger Window Blur bridge (#Step 6 Pillar 2):
 * - Feeds real Android System Wallpaper pixels (via WallpaperManager + All files access / root appops)
 *   into [HomeBackdropHost.layer] using SurfaceFlinger's exact center-crop & parallax geometry,
 *   without occluding Android's live system wallpaper behind clear icons.
 * - Drives API 31+ cross-window background blur (`setBackgroundBlurRadius`) for floating overlays.
 */
internal fun hasRealWallpaperAccess(): Boolean = hasWallpaperAccess()

@Composable
internal fun rememberRealWallpaperAccess(): Boolean = rememberWallpaperAccess()

internal suspend fun grantWallpaperAccessViaRoot(context: Context): Boolean {
    if (hasRealWallpaperAccess()) return true
    val ready = RootSystemBridge.isRootReadyNow(context) || withContext(Dispatchers.IO) {
        RootSystemBridge.engine.probeSync(context) == RootPrivilegeStatus.GRANTED
    }
    if (!ready) return false
    RootSystemBridge.engine.execute(
        context = context,
        command = "appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow",
        capability = FolioCapability.SYSTEM_ACTIONS,
        timeoutMs = 4000L,
    )
    return hasRealWallpaperAccess()
}

internal fun applyWindowBackgroundBlur(window: Window?, blurRadiusPx: Int) {
    if (window == null || Build.VERSION.SDK_INT < 31) return
    val clamped = blurRadiusPx.coerceAtLeast(0)
    runCatching {
        val wm = window.context.getSystemService(WindowManager::class.java)
        if (wm != null && wm.isCrossWindowBlurEnabled) {
            window.setBackgroundBlurRadius(clamped)
            if ((window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0 || clamped > 0) {
                if (clamped > 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = clamped }
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = 0 }
                }
            }
        } else if (clamped == 0) {
            window.setBackgroundBlurRadius(0)
        }
    }
}

/**
 * Populates [host.layer] with the real Android System Wallpaper bitmap (scaled 1:1 with SurfaceFlinger
 * center-crop + parallax) while keeping on-screen draw transparent so the live OS wallpaper shows natively.
 * Returns `true` when real wallpaper pixels are actively supplying [host].
 */
@Composable
internal fun RealSystemWallpaperFeed(
    systemWallpaper: Boolean,
    dim: Float,
    pagerBucket: Int,
    host: HomeBackdropHost,
    onLuminanceGrid: (WallpaperLuminanceGrid?) -> Unit,
    skipRecording: () -> Boolean = { false },
    modifier: Modifier = Modifier,
): Boolean {
    val context = LocalContext.current
    val folderBlurPx = with(LocalDensity.current) { 22.dp.toPx() }
    val wallpaperImage = rememberPhoneWallpaper(use = systemWallpaper)
    LaunchedEffect(systemWallpaper, wallpaperImage) {
        if (!systemWallpaper) return@LaunchedEffect
        val image = wallpaperImage
        if (image == null) {
            onLuminanceGrid(null)
            return@LaunchedEffect
        }
        val dm = context.resources.displayMetrics
        val grid = withContext(Dispatchers.Default) {
            runCatching {
                WallpaperLuminanceGrid.fromBitmap(image.asAndroidBitmap(), dm.widthPixels, dm.heightPixels)
            }.getOrNull()
        }
        onLuminanceGrid(grid)
    }

    if (!systemWallpaper || wallpaperImage == null) return false

    Box(
        modifier
            .fillMaxSize()
            .drawWithContent {
                val targetSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                val signature = (wallpaperImage.hashCode() * 31 + pagerBucket) * 31 + (dim * 100f).toInt()
                val needsRecord = !host.hasContent ||
                    host.lastRecordedSize != targetSize ||
                    host.lastRecordedSignature != signature
                if (!host.isRecording && !skipRecording() && needsRecord && size.width >= 1f && size.height >= 1f) {
                    host.isRecording = true
                    try {
                        host.layer.record(size = targetSize) {
                            val w = size.width
                            val h = size.height
                            val s = max(w / wallpaperImage.width.toFloat(), h / wallpaperImage.height.toFloat())
                            val dw = wallpaperImage.width * s
                            val dh = wallpaperImage.height * s
                            val dx = -(dw - w) * (if (dw > w + 1f) WallpaperPlacement.fraction.coerceIn(0f, 1f) else 0.5f)
                            val dy = -(dh - h) / 2f
                            drawImage(
                                image = wallpaperImage,
                                dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()),
                                dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                            )
                            if (dim > 0.005f) {
                                drawRect(Color.Black.copy(alpha = dim.coerceIn(0f, 0.85f)))
                            }
                        }
                        host.lastRecordedSize = targetSize
                        host.lastRecordedSignature = signature
                        if (!host.hasContent) host.hasContent = true
                        host.syncBlurredFolderBackdrop(folderBlurPx)
                    } finally {
                        host.isRecording = false
                    }
                }
                // Intentionally omit drawContent(): Android SurfaceFlinger draws the real OS wallpaper natively behind Home.
            },
    )
    return true
}
