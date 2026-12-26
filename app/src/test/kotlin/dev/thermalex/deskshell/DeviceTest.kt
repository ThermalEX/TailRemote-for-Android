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
    fun `without groups the offline ones are listed separately`() {
        val list = emptyList<Device>().adding(a).adding(b)
        assertEquals(listOf("ready" to 1, "offline" to 1), list.sections(emptyList()) { it.origin == b }.map { it.key to it.devices.size })
        assertEquals(listOf("ready"), list.sections(emptyList()) { false }.map { it.key })
    }

    @Test
    fun `groups keep their devices online or not and survive renaming and deletion`() {
        val list = emptyList<Device>().adding(a).adding(b).movedTo(a, "家里")
        val sections = list.sections(listOf("家里", "公司")) { true }
        assertEquals(listOf("家里" to 1, "公司" to 0, "未分组" to 1), sections.map { it.title to it.devices.size })
        assertEquals("书房", list.groupRenamed("家里", "书房").first().group)
        val removed = list.groupRenamed("家里", null)
        assertEquals(2, removed.size)
        assertEquals(listOf("公司" to 0, "未分组" to 2), removed.sections(listOf("公司")) { false }.map { it.title to it.devices.size })
        assertEquals("a device in an unknown group is still shown", 2, list.sections(listOf("公司")) { false }.last().devices.size)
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
