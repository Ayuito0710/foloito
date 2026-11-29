package com.folioplus.fork.overlay

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Pure policy & hardening controller for keeping Android's native top status bar hidden on AOSP slab Home (#Task 2.2A).
 * Respects Folio's preference while re-enforcing transient-swipe hiding whenever focus resumes or insets leak.
 */
internal object HomeStatusBarEnforcer {
    /**
     * Determines whether Android's native top status bar should be hidden right now on Home.
     * - [verticalStatus]: Folio's built-in "Show status in the rail" preference (main driver for hiding OS status bar).
     * - [forceHideAlways]: Optional user toggle to also hide the OS status bar on Home in Classic Dock layout.
     * - [isFinishingOrDestroyed]: Never mutate window bars on tearing-down activities.
     * - [modalDialogOpen]: Avoid overriding dialogs or full-screen pages that manage their own system bar state.
     */
    fun shouldHideStatusBar(
        verticalStatus: Boolean,
        forceHideAlways: Boolean,
        isFinishingOrDestroyed: Boolean = false,
        modalDialogOpen: Boolean = false,
    ): Boolean {
        if (isFinishingOrDestroyed || modalDialogOpen) return false
        return verticalStatus || forceHideAlways
    }

    /** Applies or clears status bar hiding cleanly using transient swipe reveal behavior. */
    fun apply(activity: Activity, hideStatusBar: Boolean) {
        if (activity.isFinishing || activity.isDestroyed) return
        val window = activity.window ?: return
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideStatusBar) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    /**
     * Attaches a non-consuming decorView insets listener so if AOSP leaks the status bar visible
     * after returning from apps or recent-apps gestures while Home is focused, it is immediately hidden again.
     */
    fun installInsetsReassert(
        decorView: View,
        shouldHide: () -> Boolean,
        hasWindowFocus: () -> Boolean,
        onReassert: () -> Unit,
    ) {
        ViewCompat.setOnApplyWindowInsetsListener(decorView) { view, insets ->
            if (hasWindowFocus() && shouldHide() && insets.isVisible(WindowInsetsCompat.Type.statusBars())) {
                view.post {
                    if (hasWindowFocus() && shouldHide()) onReassert()
                }
            }
            ViewCompat.onApplyWindowInsets(view, insets)
        }
    }
}
