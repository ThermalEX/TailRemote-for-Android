package dev.thermalex.deskshell

import kotlin.math.abs

/** 悬浮球停下时不能盖住的一块：摄像头开孔或实时信息。单位是像素。 */
data class Block(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** 悬浮球能放在哪里：拖动时跟手，松手后贴着左边或右边，并上下让开 blocks。 */
data class BallPlacement(
    val width: Float, val height: Float, val ball: Float,
    val side: Float, val margin: Float, val blocks: List<Block> = emptyList(),
) {
    private val maxX = maxOf(side, width - side - ball)
    private val maxY = maxOf(margin, height - margin - ball)

    fun drag(x: Float, y: Float) = x.coerceIn(side, maxX) to y.coerceIn(margin, maxY)

    fun nearerRight(x: Float) = x + ball / 2 > width / 2

    fun fraction(y: Float) = if (maxY > margin) (y - margin) / (maxY - margin) else 0f

    /** 贴边后的位置。fraction 是高度的比例，0 在最上面；被挡住时移到最近的空处。 */
    fun rest(right: Boolean, fraction: Float): Pair<Float, Float> {
        val x = if (right) maxX else side
        val y = (margin + fraction * (maxY - margin)).coerceIn(margin, maxY)
        // 最近的空位要么是原处，要么紧贴某一块的上沿或下沿
        val best = (blocks.flatMap { listOf(it.top - ball, it.bottom) } + y)
            .filter { it in margin..maxY && free(x, it) }
            .minByOrNull { abs(it - y) }
        return x to (best ?: y)
    }

    private fun free(x: Float, y: Float) = blocks.none { x < it.right && x + ball > it.left && y < it.bottom && y + ball > it.top }
}
