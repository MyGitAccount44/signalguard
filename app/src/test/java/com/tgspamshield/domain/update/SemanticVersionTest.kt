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

        assertTrue(compareVersions("1.8.0-debug", "1.8.0") < 0)
        assertTrue(compareVersions("v1.8.0-rc1", "1.8.0+build42") < 0)
        assertEquals(0, compareVersions("1.8.0+build42", "1.8.0"))
        assertTrue(isNewerVersion("1.8.0-debug", "1.8.1-rc1"))
    }

    @Test
    fun comparesBetaAndPrereleaseVersionsPerSemVerSpec() {
        assertTrue(isNewerVersion("1.8.3", "1.9.0-beta.1"))
        assertTrue(compareVersions("1.9.0-beta.1", "1.8.3") > 0)

        assertTrue(isNewerVersion("1.9.0-beta.1", "1.9.0-beta.2"))
        assertTrue(compareVersions("1.9.0-beta.2", "1.9.0-beta.1") > 0)

        assertTrue(isNewerVersion("1.9.0-beta.2", "1.9.0-beta.10"))
        assertTrue(compareVersions("1.9.0-beta.10", "1.9.0-beta.2") > 0)

        assertTrue(isNewerVersion("1.9.0-beta.2", "1.9.0"))
        assertFalse(isNewerVersion("1.9.0", "1.9.0-beta.2"))
        assertTrue(compareVersions("1.9.0", "1.9.0-beta.2") > 0)

        assertEquals(
            SemanticVersion.parse("v1.9.0-beta.1"),
            SemanticVersion.parse("1.9.0-beta.1"),
        )
        assertEquals(0, compareVersions("v1.9.0-beta.1", "1.9.0-beta.1"))

        // SemVer 2.0.0 precedence rules:
        // numeric < alphanumeric; shorter < longer on prefix match; lexicographical strings; build ignored
        assertTrue(isNewerVersion("1.0.0-alpha", "1.0.0-alpha.1"))
        assertTrue(isNewerVersion("1.0.0-alpha.1", "1.0.0-alpha.beta"))
        assertTrue(isNewerVersion("1.0.0-alpha.beta", "1.0.0-beta"))
        assertTrue(isNewerVersion("1.0.0-beta", "1.0.0-beta.2"))
        assertTrue(isNewerVersion("1.0.0-beta.2", "1.0.0-beta.11"))
        assertTrue(isNewerVersion("1.0.0-beta.11", "1.0.0-rc.1"))
        assertTrue(isNewerVersion("1.0.0-rc.1", "1.0.0"))
        assertTrue(isNewerVersion("1.0.0-1", "1.0.0-alpha"))
        assertEquals(0, compareVersions("1.9.0-beta.1+exp.sha", "1.9.0-beta.1+other"))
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
            "1.9.0-",
            "1.9.0-beta..1",
            "1.9.0-.beta",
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
