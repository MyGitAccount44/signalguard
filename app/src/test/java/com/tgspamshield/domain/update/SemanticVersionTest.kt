package com.tgspamshield.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVersionTest {

    @Test
    fun comparesStandardAndMultiDigitVersionsCorrectly() {
        assertTrue(isNewerVersion("1.7.0", "1.8.0"))
        assertTrue(compareVersions("1.8.0", "1.7.0") > 0)
        assertFalse(isNewerVersion("1.8.0", "1.7.0"))

        assertTrue(isNewerVersion("1.9.0", "1.10.0"))
        assertTrue(compareVersions("1.10.0", "1.9.0") > 0)
        assertFalse(isNewerVersion("1.10.0", "1.9.0"))

        assertTrue(isNewerVersion("1.8.0", "2.0.0"))
        assertFalse(isNewerVersion("2.0.0", "1.99.99"))
    }

    @Test
    fun normalizesVPrefixSuffixesAndMissingPatchSegments() {
        assertEquals(0, compareVersions("v1.8.0", "1.8.0"))
        assertEquals(0, compareVersions("V1.8.0", "1.8.0"))
        assertFalse(isNewerVersion("v1.8.0", "1.8.0"))
        assertFalse(isNewerVersion("1.8.0", "v1.8.0"))

        assertEquals(0, compareVersions("1.8", "1.8.0"))
        assertEquals(0, compareVersions("1", "1.0.0"))
        assertTrue(isNewerVersion("1.8", "1.8.1"))

        assertEquals(0, compareVersions("1.8.0-debug", "1.8.0"))
        assertEquals(0, compareVersions("v1.8.0-rc1", "1.8.0+build42"))
        assertTrue(isNewerVersion("1.8.0-debug", "1.8.1-rc1"))
    }

    @Test
    fun handlesMalformedAndBlankInputsSafelyWithoutThrowing() {
        val malformedInputs = listOf(
            "",
            "   ",
            "v",
            "V",
            "abc",
            "1..2",
            "1.2.",
            ".1.2",
            "-debug",
            "v-rc1",
            "1.a.0",
            "99999999999999999999.0.0",
        )

        for (bad in malformedInputs) {
            assertNull("Expected null parse for '$bad'", SemanticVersion.parse(bad))
            assertEquals(0, compareVersions(bad, "1.8.0"))
            assertEquals(0, compareVersions("1.8.0", bad))
            assertFalse(isNewerVersion(bad, "1.8.0"))
            assertFalse(isNewerVersion("1.8.0", bad))
        }
    }
}
