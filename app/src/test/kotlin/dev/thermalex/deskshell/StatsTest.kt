package dev.thermalex.deskshell

import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    private val stats = Stats(codec = "H.264", fps = 59.6, mbps = 0.94, roundTrip = 25.2, decode = 21.0, lost = 2018)

    @Test fun showsOneLine() = assertEquals("60 fps  网络 25 ms  解码 21 ms  0.9 Mbps  丢包 +7", stats.line(2011))

    @Test fun hidesLossWhenNothingNew() {
        assertFalse("丢包" in stats.line(2018))
        assertFalse("first sample has nothing to compare with", "丢包" in stats.line(null))
        assertFalse("a new connection starts counting from zero", "丢包" in stats.line(9999))
    }

    @Test fun waitsForPicture() = assertEquals("等待画面…", Stats(state = "connecting").line(null))
}
