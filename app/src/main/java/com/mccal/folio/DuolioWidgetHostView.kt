package com.mccal.folio

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs

/**
 * Fix #11: Legacy RemoteViews widgets must not swallow Home HorizontalPager swipes,
 * Edit Mode drags, or Smart Widget Stack vertical paging.
 */
class DuolioWidgetHostView(context: Context) : AppWidgetHostView(context) {

    var isEditMode: Boolean = false
    var isInMultiWidgetStack: Boolean = false

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f

    /**
     * Release interception in dispatch too: a stubborn scrollable child can call
     * requestDisallowInterceptTouchEvent(true) and block onInterceptTouchEvent entirely.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isEditMode) return true

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                if (absDx > touchSlop && absDx > absDy) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return false
                }

                if (isInMultiWidgetStack && absDy > touchSlop && absDy > absDx) {
                    val scrollDir = if (dy > 0f) -1 else 1
                    val childCanScroll = canDescendantScrollVertically(this, scrollDir)
                    parent?.requestDisallowInterceptTouchEvent(childCanScroll)
                    return false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    private fun canDescendantScrollVertically(view: View, direction: Int): Boolean {
        if (view !== this && view.canScrollVertically(direction)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (canDescendantScrollVertically(view.getChildAt(i), direction)) return true
            }
        }
        return false
    }
}
