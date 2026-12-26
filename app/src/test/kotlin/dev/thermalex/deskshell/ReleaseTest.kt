package dev.thermalex.deskshell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test
    fun `compares versions number by number`() {
        assertTrue(Release.isNewer("0.10.0", "0.9.9"))
        assertTrue(Release.isNewer("1.0", "0.9.9"))
        assertTrue(Release.isNewer("0.6.1", "0.6.0-test"))
        assertFalse(Release.isNewer("0.6.0", "0.6.0-test"))
        assertFalse(Release.isNewer("0.6.0", "0.6"))
        assertFalse(Release.isNewer("0.5.9", "0.6.0"))
        assertFalse(Release.isNewer("nonsense", "0.6.0"))
    }
}
