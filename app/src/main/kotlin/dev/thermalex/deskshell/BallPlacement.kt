package dev.thermalex.deskshell

/** 悬浮球能放在哪里：全屏任意位置，只留一点边距，并让开摄像头开孔。 */
data class BallPlacement(val width: Float, val height: Float, val ball: Float, val margin: Float, val holes: List<Hole> = emptyList()) {
    data class Hole(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private val maxX = maxOf(margin, width - margin - ball)
    private val maxY = maxOf(margin, height - margin - ball)

    fun fromFraction(fx: Float, fy: Float) = clamp(margin + fx * (maxX - margin), margin + fy * (maxY - margin))

    fun toFraction(x: Float, y: Float) =
        (if (maxX > margin) (x - margin) / (maxX - margin) else 0f) to (if (maxY > margin) (y - margin) / (maxY - margin) else 0f)

    fun clamp(x: Float, y: Float): Pair<Float, Float> {
        val inside = x.coerceIn(margin, maxX) to y.coerceIn(margin, maxY)
        val hole = holes.firstOrNull { inside.hits(it) } ?: return inside
        // 往上下左右四个方向各推到刚好不挡，取移动最少且仍在屏幕里的那个
        val (cx, cy) = inside
        return listOf(hole.left - ball to cy, hole.right to cy, cx to hole.top - ball, cx to hole.bottom)
            .filter { (nx, ny) -> nx in margin..maxX && ny in margin..maxY && holes.none { (nx to ny).hits(it) } }
            .minByOrNull { (nx, ny) -> kotlin.math.abs(nx - cx) + kotlin.math.abs(ny - cy) } ?: inside
    }

    private fun Pair<Float, Float>.hits(h: Hole) = first < h.right && first + ball > h.left && second < h.bottom && second + ball > h.top
}
