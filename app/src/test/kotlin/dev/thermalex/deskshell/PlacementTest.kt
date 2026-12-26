package dev.thermalex.deskshell

import org.junit.Assert.*
import org.junit.Test

class PlacementTest {
    // 接近 Pixel 11 Pro 横屏的像素尺寸，摄像头在左边缘中间
    private val hole = Block(0f, 585f, 204f, 694f)
    private val land = BallPlacement(2856f, 1280f, 144f, 36f, listOf(hole))

    private fun overlaps(p: Pair<Float, Float>) =
        p.first < hole.right && p.first + 144f > hole.left && p.second < hole.bottom && p.second + 144f > hole.top

    @Test fun startsTopLeft() = assertEquals(36f to 36f, land.fromFraction(0f, 0f))

    @Test fun staysOnScreen() {
        assertEquals(36f to 36f, land.clamp(-500f, -500f))
        assertEquals(2676f to 1100f, land.clamp(9999f, 9999f))
    }

    @Test fun neverCoversCamera() {
        for (y in 0..1280 step 7) for (x in 0..400 step 7) {
            val p = land.clamp(x.toFloat(), y.toFloat())
            assertFalse("$x,$y -> $p", overlaps(p))
        }
    }

    @Test fun keepsRelativePlaceAfterRotation() {
        val portrait = BallPlacement(1280f, 2856f, 144f, 36f)
        val (fx, fy) = land.toFraction(2676f, 568f)
        val p = portrait.fromFraction(fx, fy)
        assertEquals(1100f, p.first, 0.5f)
        assertEquals(1356f, p.second, 0.5f)
    }

    @Test fun roundTrips() {
        val (fx, fy) = land.toFraction(1000f, 300f)
        val p = land.fromFraction(fx, fy)
        assertEquals(1000f, p.first, 0.5f)
        assertEquals(300f, p.second, 0.5f)
    }

    @Test fun ballNeverCoversLiveInfo() {
        // 六个位置上的实时信息，悬浮球拖到哪里都不重叠
        for (x in listOf(24f, 1050f, 2050f)) for (y in listOf(24f, 1140f)) {
            val info = Block(x, y, x + 780f, y + 120f)
            val p = BallPlacement(2856f, 1280f, 144f, 48f, listOf(hole, info))
            for (bx in 0..2856 step 68) for (by in 0..1280 step 32) {
                val (px, py) = p.clamp(bx.toFloat(), by.toFloat())
                for (b in listOf(hole, info)) assertFalse("$x,$y: $bx,$by -> $px,$py", b.hits(px, py, px + 144f, py + 144f))
            }
        }
    }

    @Test fun liveInfoClearsPageToolbar() {
        val toolbar = Block(1100f, 36f, 1750f, 186f)
        assertEquals(162f, shiftPast(listOf(toolbar), 1050f, 48f, 1800f, 131f, 24f, true), 0.1f)
        assertEquals(0f, shiftPast(listOf(toolbar), 48f, 48f, 800f, 131f, 24f, true), 0.1f)
        val dock = Block(1150f, 980f, 1700f, 1280f)
        assertEquals(-276f, shiftPast(listOf(dock), 1050f, 1149f, 1800f, 1232f, 24f, false), 0.1f)
    }
}
