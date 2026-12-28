package dev.midonav.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun `parses major minor patch`() {
        val v = Version.parse("1.2.3")
        assertEquals(1, v.major)
        assertEquals(2, v.minor)
        assertEquals(3, v.patch)
        assertEquals("1.2.3", v.name)
    }

    @Test
    fun `missing components default to zero`() {
        assertEquals(Version(1, 0, 0, null), Version.parse("1"))
        assertEquals(Version(1, 2, 0, null), Version.parse("1.2"))
    }

    @Test
    fun `suffix is parsed and lower than release`() {
        val rc = Version.parse("1.0.0-rc1")
        val rel = Version.parse("1.0.0")
        assertTrue(rc < rel)
        assertFalse(rc.isNewerThan(rel))
        assertTrue(rel.isNewerThan(rc))
    }

    @Test
    fun `compareTo orders correctly`() {
        val versions = listOf("1.0.0", "1.2.0", "1.10.0", "2.0.0", "1.2.3")
        val sorted = versions.map { Version.parse(it) }.sorted()
        assertEquals(
            listOf("1.0.0", "1.2.0", "1.2.3", "1.10.0", "2.0.0"),
            sorted.map { it.name },
        )
    }

    @Test
    fun `newer than respects numeric comparison`() {
        assertTrue(Version.parse("1.10.0").isNewerThan(Version.parse("1.9.0")))
        assertFalse(Version.parse("1.9.0").isNewerThan(Version.parse("1.10.0")))
    }
}
