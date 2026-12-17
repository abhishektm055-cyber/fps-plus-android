package com.frameboost.app.domain.superboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageNameSanitizerTest {

    @Test
    fun `accepts standard android package names`() {
        val valid = listOf(
            "com.supercell.clashroyale",
            "com.Psyonix.RL2D",
            "org.example.app_123",
            "com.whatsapp",
        )
        valid.forEach { pkg ->
            assertTrue("Expected valid package: $pkg", PackageNameSanitizer.isValidPackageName(pkg))
            assertEquals(pkg, PackageNameSanitizer.sanitizeOrNull(pkg))
            assertEquals("am force-stop $pkg", PackageNameSanitizer.buildForceStopCommand(pkg))
        }
    }

    @Test
    fun `rejects hostile shell injection and malformed inputs`() {
        val hostile = listOf(
            "",
            "   ",
            "com.bad;rm -rf /",
            "com.bad && id",
            "com.bad | sh",
            "com.bad$(id)",
            "com.bad`whoami`",
            "com.bad\nid",
            "com.bad app",
            "com.bad'quote",
            "com.bad\"quote",
            "com.bad/sub",
            "com.bad\\sub",
            "com.bad>out",
            "com..traversal",
            ".leadingdot",
            "trailingdot.",
            "a".repeat(257),
        )
        hostile.forEach { input ->
            assertFalse("Hostile input accepted: $input", PackageNameSanitizer.isValidPackageName(input))
            assertNull("Expected null command for: $input", PackageNameSanitizer.buildForceStopCommand(input))
        }
        assertNull(PackageNameSanitizer.buildForceStopCommand(null))
    }
}
