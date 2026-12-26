package dev.thermalex.deskshell

import org.junit.Assert.*
import org.junit.Test

class BallPlacementTest {
    // 接近 Pixel 11 Pro 横屏的像素尺寸，摄像头在左边缘中间
    private val hole = BallPlacement.Hole(0f, 585f, 204f, 694f)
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
}
