package dev.thermalex.deskshell

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView

/** 单独一层的实时信息，固定在设置选中的位置，不随其他东西移动。不接收触摸，点它等于点下面。 */
@SuppressLint("ViewConstructor")
class StatsOverlay(context: Context, private val saved: Saved) : TextView(context) {
    var onMoved: () -> Unit = {}
    private val dp = resources.displayMetrics.density
    private var lost: Long? = null

    init {
        setBackgroundResource(R.drawable.stats)
        setTextColor(0xE6FFFFFF.toInt())
        // 背景很淡，靠阴影保证在白色窗口上也能看清
        setShadowLayer(3 * dp, 0f, 0f, 0xE6000000.toInt())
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
        return Block(left - gap, top - gap, right + gap, bottom + gap)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) onMoved()
    }

    private fun atTop() = saved.statsSpot < 3
}
