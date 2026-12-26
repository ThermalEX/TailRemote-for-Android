package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView

/** 浮在画面边上的实时信息。位置由设置决定，悬浮球让它；它只让开网页自己的按钮。不接收触摸。 */
@SuppressLint("ViewConstructor")
class StatsOverlay(context: Context, private val saved: Saved) : TextView(context) {
    var onMoved: () -> Unit = {}
    private val dp = resources.displayMetrics.density
    private var lost: Long? = null
    private var widest = 0
    private var bars = emptyList<Block>()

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

    fun show(stats: Stats, bars: List<Block>) {
        text = stats.line(lost)
        lost = stats.lost
        this.bars = bars
        settle()
    }

    /** 按设置显示或隐藏，并放到选中的位置。 */
    fun arrange(insets: WindowInsets?) {
        visibility = if (saved.stats) VISIBLE else GONE
        if (!saved.stats) {
            lost = null
            text = Stats().line(null)
            onMoved()
            return
        }
        val gap = (16 * dp).toInt()
        val cutout = insets?.displayCutout
        val side = when (saved.statsSpot % 3) { 0 -> Gravity.LEFT; 1 -> Gravity.CENTER_HORIZONTAL; else -> Gravity.RIGHT }
        gravity = side
        val params = layoutParams as FrameLayout.LayoutParams
        params.gravity = (if (atTop()) Gravity.TOP else Gravity.BOTTOM) or side
        params.setMargins(gap, gap + (cutout?.safeInsetTop ?: 0), gap, gap + (cutout?.safeInsetBottom ?: 0))
        layoutParams = params
    }

    /** 现在占的地方，四周留一点空，给悬浮球避让用。 */
    fun block(): Block? {
        if (visibility != VISIBLE || width == 0) return null
        val gap = 8 * dp
        return Block(left - gap, top + translationY - gap, right + gap, bottom + translationY + gap)
    }

    // 数字变长变短时宽度只增不减，免得悬浮球跟着来回挪
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        widest = minOf(maxOf(widest, measuredWidth), MeasureSpec.getSize(widthMeasureSpec))
        if (measuredWidth < widest) super.onMeasure(MeasureSpec.makeMeasureSpec(widest, MeasureSpec.EXACTLY), heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) settle()
    }

    private fun settle() {
        translationY = shiftPast(bars, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), 8 * dp, atTop())
        onMoved()
    }

    private fun atTop() = saved.statsSpot < 3
}
