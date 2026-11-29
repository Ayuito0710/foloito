package com.mccal.folio

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.folioplus.fork.core.ForkFeatureFlags
import com.folioplus.fork.overlay.TopTriggerConfig
import com.folioplus.fork.overlay.TopTriggerHit
import com.folioplus.fork.overlay.TopTriggerStore
import com.folioplus.fork.overlay.TopTriggerZone

/**
 * Over-apps top-edge pull strip that translates downward swipes into Folio's Notification Center / Control Center
 * or Android's own panels via [onPull], governed by [TopTriggerConfig] and live [WindowManager.updateViewLayout] (#Track B4).
 */
internal class PullStrip(private val service: AccessibilityService, private val wm: WindowManager, private val onPull: (ShadePanel) -> Unit) {
    private var view: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentConfig: TopTriggerConfig = TopTriggerConfig()
    private var currentScreenWidthPx: Int = 0
    val showing get() = view != null
    private val density get() = service.resources.displayMetrics.density

    fun add() = showOrUpdate(
        if (ForkFeatureFlags.TOP_TRIGGER_CUSTOM_ZONE) TopTriggerStore.load(service) else TopTriggerConfig(),
    )

    /** Creates the overlay window once or live-updates its WindowManager layout bounds & guide canvas cleanly. */
    fun showOrUpdate(config: TopTriggerConfig) {
        val safeConfig = config.sanitized()
        currentConfig = safeConfig
        val screenWidthPx = runCatching { wm.currentWindowMetrics.bounds.width() }.getOrDefault(0)
        currentScreenWidthPx = screenWidthPx
        val useCustom = ForkFeatureFlags.TOP_TRIGGER_CUSTOM_ZONE
        val statusBar = runCatching { wm.currentWindowMetrics.windowInsets.getInsets(android.view.WindowInsets.Type.statusBars()).top }.getOrDefault(0)
        val stripHeight = if (useCustom) TopTriggerZone.stripHeightPx(safeConfig, density) else pullStripHeight(statusBar, density)
        val stripWidth = if (useCustom && screenWidthPx > 0) TopTriggerZone.stripWidthPx(screenWidthPx, safeConfig, density) else WindowManager.LayoutParams.MATCH_PARENT

        val existing = view
        val lp = layoutParams
        if (existing != null && lp != null) {
            if (lp.height != stripHeight || lp.width != stripWidth) {
                lp.height = stripHeight
                lp.width = stripWidth
                runCatching { wm.updateViewLayout(existing, lp) }
            }
            existing.invalidate()
            return
        }

        val slop = ViewConfiguration.get(service).scaledTouchSlop.toFloat()
        val strip = object : View(service) {
            private var downX = 0f
            private var downY = 0f
            private var pendingPanel: ShadePanel? = null
            private var fired = false

            private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FolioGlass.triggerPreviewLeft.toArgb() }
            private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FolioGlass.triggerPreviewRight.toArgb() }
            private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.White.toArgb() }
            private val bottomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FolioGlass.specularTop.copy(alpha = 0.72f).toArgb() }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cfg = currentConfig
                if (!useCustom || !cfg.showPreviewGuide || width <= 0 || height <= 0) return
                val fullW = if (currentScreenWidthPx > 0) currentScreenWidthPx.toFloat() else width.toFloat()
                val stripStart = ((fullW - width.toFloat()) / 2f).coerceAtLeast(0f)
                val splitLocalX = ((fullW * cfg.splitFraction) - stripStart).coerceIn(0f, width.toFloat())
                val h = height.toFloat()
                if (splitLocalX > 0f) {
                    canvas.drawRect(0f, 0f, splitLocalX, h, leftPaint)
                }
                if (splitLocalX < width.toFloat()) {
                    canvas.drawRect(splitLocalX, 0f, width.toFloat(), h, rightPaint)
                }
                if (splitLocalX in 1f..(width.toFloat() - 1f)) {
                    val divHalf = (1.5f * density) * 0.5f
                    canvas.drawRect(splitLocalX - divHalf, 0f, splitLocalX + divHalf, h, dividerPaint)
                }
                val edgeH = 1.0f * density
                canvas.drawRect(0f, (h - edgeH).coerceAtLeast(0f), width.toFloat(), h, bottomPaint)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val cfg = currentConfig
                val fullW = if (currentScreenWidthPx > 0) currentScreenWidthPx.toFloat() else width.toFloat()
                val stripStart = ((fullW - width.toFloat()) / 2f).coerceAtLeast(0f)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        fired = false
                        pendingPanel = if (useCustom) {
                            when (val hit = TopTriggerZone.evaluateTopTrigger(
                                xPx = downX + stripStart,
                                yPx = downY,
                                widthPx = fullW,
                                density = density,
                                config = cfg,
                            )) {
                                is TopTriggerHit.Panel -> hit.panel
                                TopTriggerHit.CornerExcluded, TopTriggerHit.BelowStrip -> {
                                    return false
                                }
                            }
                        } else {
                            pullPanel(downX, width.toFloat())
                        }
                    }
                    MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                        val panel = pendingPanel ?: return false
                        if (!fired && isPullDown(event.x - downX, event.y - downY, slop)) {
                            fired = true
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onPull(panel)
                        }
                    }
                }
                return true
            }
        }.apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setWillNotDraw(false)
        }
        val params = WindowManager.LayoutParams(
            stripWidth,
            stripHeight,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        if (runCatching { wm.addView(strip, params) }.isSuccess) {
            view = strip
            layoutParams = params
        }
    }

    fun remove() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        layoutParams = null
    }
}
