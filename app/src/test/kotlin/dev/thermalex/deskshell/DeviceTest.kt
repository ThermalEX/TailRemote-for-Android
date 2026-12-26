package dev.thermalex.deskshell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceTest {
    private val a = "https://desk.example.ts.net:7443"
    private val b = "https://laptop.example.ts.net:7443"

    @Test
    fun `adding uses the first part of the address as the name and ignores repeats`() {
        val list = emptyList<Device>().adding(a).adding(b)
        assertEquals(listOf("desk", "laptop"), list.map { it.name })
        val renamed = list.renamed(a, " 书房 ")
        assertEquals("书房", renamed.first().name)
        assertEquals(renamed, renamed.adding(a))
        assertEquals("desk", renamed.renamed(a, "  ").first().name)
    }

    @Test
    fun `only a chosen default connects directly`() {
        val one = emptyList<Device>().adding(a)
        assertNull(emptyList<Device>().startWith())
        assertNull(one.startWith())
        assertEquals(a, one.connectingTo(a).startWith()?.origin)
        val two = one.adding(b)
        assertNull(two.startWith())
        assertEquals(b, two.connectingTo(b).startWith()?.origin)
        assertEquals(1, two.connectingTo(a).connectingTo(b).count { it.auto })
        assertNull(two.connectingTo(b).connectingTo(null).startWith())
        assertNull(two.adding("https://third.example.ts.net").connectingTo(b).without(b).startWith())
    }
}
