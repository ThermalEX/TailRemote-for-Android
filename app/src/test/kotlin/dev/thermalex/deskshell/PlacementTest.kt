package dev.thermalex.deskshell

import org.junit.Assert.*
import org.junit.Test

class PlacementTest {
    // 接近 Pixel 11 Pro 横屏的像素尺寸，摄像头在左边缘中间
    private val hole = Block(0f, 585f, 204f, 694f)
    private val land = placement(listOf(hole))

    private fun placement(blocks: List<Block>) = BallPlacement(2856f, 1280f, 144f, 18f, 48f, blocks)
    private fun hits(p: Pair<Float, Float>, b: Block) =
        p.first < b.right && p.first + 144f > b.left && p.second < b.bottom && p.second + 144f > b.top

    @Test fun startsTopLeft() = assertEquals(18f to 48f, land.rest(false, 0f))

    @Test fun dragStaysOnScreen() {
        assertEquals(18f to 48f, land.drag(-500f, -500f))
        assertEquals(2694f to 1088f, land.drag(9999f, 9999f))
        assertEquals(1000f to 300f, land.drag(1000f, 300f))
    }

    @Test fun picksNearerSide() {
        assertFalse(land.nearerRight(1300f))
        assertTrue(land.nearerRight(1400f))
    }

    @Test fun alwaysRestsOnAnEdgeAndCoversNothing() {
        // 六个位置上的实时信息
        for (x in listOf(24f, 1050f, 2050f)) for (y in listOf(24f, 1140f)) {
            val info = Block(x, y, x + 780f, y + 120f)
            val p = placement(listOf(hole, info))
            for (right in listOf(false, true)) for (step in 0..100) {
                val at = p.rest(right, step / 100f)
                assertEquals(if (right) 2694f else 18f, at.first)
                assertTrue(at.second in 48f..1088f)
                for (b in listOf(hole, info)) assertFalse("$x,$y $right $step -> $at", hits(at, b))
            }
        }
    }

    @Test fun keepsHeight() {
        val at = land.rest(true, land.fraction(300f))
        assertEquals(300f, at.second, 0.5f)
    }
}
