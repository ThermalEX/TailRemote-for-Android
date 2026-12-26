package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.hypot

/** 悬浮球。可以拖动，松手后吸附到较近的左边或右边；点一下打开设置，几秒不碰就变淡。 */
@SuppressLint("ViewConstructor")
class FloatingBall(context: Context, private val saved: Saved) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fade = Runnable { animate().alpha(IDLE_ALPHA).setDuration(400) }
    private var placement: BallPlacement? = null
    private var downX = 0f
    private var downY = 0f
    private var grabX = 0f
    private var grabY = 0f
    private var dragging = false

    init {
        setBackgroundResource(R.drawable.ball)
        contentDescription = context.getString(R.string.open_menu)
        isClickable = true
        // 实体键盘的 Tab 等按键应该留给网页
        isFocusable = false
        wake()
    }

    fun place(value: BallPlacement) {
        placement = value
        if (!dragging) settle()
    }

    fun reset() {
        saved.ball = 0f to 0f
        settle()
        wake()
    }

    private fun settle(animated: Boolean = false) {
        val (side, height) = saved.ball
        val (x, y) = placement?.rest(side >= 0.5f, height) ?: return
        if (x == translationX && y == translationY) return
        if (animated) animate().translationX(x).translationY(y).setDuration(220).setInterpolator(DecelerateInterpolator())
        else moveTo(x to y)
    }

    private fun moveTo(position: Pair<Float, Float>) {
        translationX = position.first
        translationY = position.second
    }

    private fun wake() {
        removeCallbacks(fade)
        animate().cancel()
        alpha = 1f
        postDelayed(fade, 3000)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // 贴边时从球上开始的滑动是拖动，不是系统返回
        systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                wake()
                removeCallbacks(fade)
                dragging = false
                downX = event.rawX
                downY = event.rawY
                grabX = event.rawX - translationX
                grabY = event.rawY - translationY
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downX, event.rawY - downY) > slop) dragging = true
                if (dragging) placement?.drag(event.rawX - grabX, event.rawY - grabY)?.let { moveTo(it) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dragged = dragging
                dragging = false
                wake()
                if (dragged) {
                    placement?.let { saved.ball = (if (it.nearerRight(translationX)) 1f else 0f) to it.fraction(translationY) }
                    settle(animated = true)
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDetachedFromWindow() {
        removeCallbacks(fade)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val IDLE_ALPHA = 0.5f
    }
}
