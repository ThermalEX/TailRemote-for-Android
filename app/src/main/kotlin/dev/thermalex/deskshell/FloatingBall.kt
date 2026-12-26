package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/** 可以拖到任意位置的悬浮球。点一下打开设置；几秒不碰就变淡，少挡画面。 */
@SuppressLint("ViewConstructor")
class FloatingBall(context: Context, private val saved: Saved) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fade = Runnable { animate().alpha(IDLE_ALPHA).setDuration(400) }
    var onRest: () -> Unit = {}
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

    private fun settle() {
        val (fx, fy) = saved.ball
        placement?.fromFraction(fx, fy)?.let { moveTo(it) }
        onRest()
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
                if (dragging) placement?.clamp(event.rawX - grabX, event.rawY - grabY)?.let { moveTo(it) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    placement?.let { saved.ball = it.toFraction(translationX, translationY) }
                    onRest()
                } else if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                dragging = false
                wake()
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
