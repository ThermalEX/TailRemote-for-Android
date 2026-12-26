package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView

/** 浮在画面一角的实时信息。不接收触摸，点它等于点下面的桌面。 */
@SuppressLint("ViewConstructor")
class StatsOverlay(context: Context, private val saved: Saved) : TextView(context) {
    private val dp = resources.displayMetrics.density
    private var lost: Long? = null

    init {
        setBackgroundResource(R.drawable.stats)
        setTextColor(context.getColor(R.color.text))
        textSize = 12f
        fontFeatureSettings = "tnum"
        maxLines = 1
        val (h, v) = (10 * dp).toInt() to (5 * dp).toInt()
        setPadding(h, v, h, v)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = GONE
    }

    fun show(stats: Stats) {
        text = stats.line(lost)
        lost = stats.lost
    }

    /** 按设置显示或隐藏，并放到选中的角；挡住悬浮球时沿竖直方向让开。 */
    fun arrange(insets: WindowInsets?, ball: View) {
        visibility = if (saved.stats) VISIBLE else GONE
        if (!saved.stats) {
            lost = null
            text = Stats().line(null)
            return
        }
        val top = saved.statsCorner < 2
        val left = saved.statsCorner % 2 == 0
        val gap = (16 * dp).toInt()
        val cutout = insets?.displayCutout
        val params = layoutParams as FrameLayout.LayoutParams
        params.gravity = (if (top) Gravity.TOP else Gravity.BOTTOM) or (if (left) Gravity.LEFT else Gravity.RIGHT)
        params.setMargins(gap, gap + (cutout?.safeInsetTop ?: 0), gap, gap + (cutout?.safeInsetBottom ?: 0))
        layoutParams = params
        post { avoid(ball, top) }
    }

    private fun avoid(ball: View, top: Boolean) {
        val size = ball.layoutParams.width
        val hits = ball.translationX < right && ball.translationX + size > left &&
            ball.translationY < bottom && ball.translationY + size > this.top
        val gap = 8 * dp
        translationY = when {
            !hits -> 0f
            top -> ball.translationY + size + gap - this.top
            else -> ball.translationY - gap - bottom
        }
    }
}
