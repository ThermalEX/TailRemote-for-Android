package dev.thermalex.deskshell

import kotlin.math.abs

/** 屏幕上不能盖住的一块：摄像头开孔、实时信息，或网页自己的按钮。单位是像素。 */
data class Block(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun hits(l: Float, t: Float, r: Float, b: Float) = l < right && r > left && t < bottom && b > top
}

/** 悬浮球能放在哪里：全屏任意位置，只留一点边距，并让开 blocks。 */
data class BallPlacement(val width: Float, val height: Float, val ball: Float, val margin: Float, val blocks: List<Block> = emptyList()) {
    private val maxX = maxOf(margin, width - margin - ball)
    private val maxY = maxOf(margin, height - margin - ball)

    fun fromFraction(fx: Float, fy: Float) = clamp(margin + fx * (maxX - margin), margin + fy * (maxY - margin))

    fun toFraction(x: Float, y: Float) =
        (if (maxX > margin) (x - margin) / (maxX - margin) else 0f) to (if (maxY > margin) (y - margin) / (maxY - margin) else 0f)

    /** 离 (x, y) 最近、在屏幕里、又不盖住任何东西的位置。 */
    fun clamp(x: Float, y: Float): Pair<Float, Float> {
        val cx = x.coerceIn(margin, maxX)
        val cy = y.coerceIn(margin, maxY)
        if (free(cx, cy)) return cx to cy
        // 最近的空位一定贴着某一块的边，所以只需要比较这些边的组合
        val xs = (blocks.flatMap { listOf(it.left - ball, it.right) } + cx).filter { it in margin..maxX }
        val ys = (blocks.flatMap { listOf(it.top - ball, it.bottom) } + cy).filter { it in margin..maxY }
        return xs.flatMap { nx -> ys.map { ny -> nx to ny } }
            .filter { (nx, ny) -> free(nx, ny) }
            .minByOrNull { (nx, ny) -> abs(nx - cx) + abs(ny - cy) } ?: (cx to cy)
    }

    private fun free(x: Float, y: Float) = blocks.none { it.hits(x, y, x + ball, y + ball) }
}

/** 实时信息从屏幕边缘往里让开网页自己的按钮，返回需要移动的距离（往下为正）。 */
fun shiftPast(blocks: List<Block>, left: Float, top: Float, right: Float, bottom: Float, gap: Float, down: Boolean): Float {
    var shift = 0f
    for (block in blocks.sortedBy { if (down) it.top else -it.bottom }) {
        if (block.hits(left, top + shift, right, bottom + shift)) shift = if (down) block.bottom + gap - top else block.top - gap - bottom
    }
    return shift
}
