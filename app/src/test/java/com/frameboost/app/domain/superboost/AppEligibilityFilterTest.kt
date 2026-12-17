package com.frameboost.app.domain.superboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppEligibilityFilterTest {

    @Test
    fun `excludes protected list, launcher, IME, dialer, SMS, system app, audio, self, Shizuku, FG game, and thrashers`() {
        val candidates = listOf(
            AppCandidate("com.frameboost.app", isUserInstalled = true),
            AppCandidate("moe.shizuku.privileged.api", isUserInstalled = true),
            AppCandidate("com.supercell.clashroyale", isUserInstalled = true),
            AppCandidate("com.sec.android.app.launcher", isUserInstalled = true),
            AppCandidate("com.samsung.android.honeyboard", isUserInstalled = true),
            AppCandidate("com.samsung.android.dialer", isUserInstalled = true),
            AppCandidate("com.samsung.android.messaging", isUserInstalled = true),
            AppCandidate("com.android.systemui", isUserInstalled = false),
            AppCandidate("com.persistent.vendor", isUserInstalled = true, isPersistent = true),
            AppCandidate("com.spotify.music", isUserInstalled = true),
            AppCandidate("com.user.protectedbank", isUserInstalled = true),
            AppCandidate("com.thrashing.tracker", isUserInstalled = true),
            AppCandidate("com.bad;id", isUserInstalled = true),
            AppCandidate("com.eligible.shopping", isUserInstalled = true),
            AppCandidate("com.eligible.social", isUserInstalled = true),
        )

        val result = AppEligibilityFilter.filterEligible(
            candidates = candidates,
            selfPackageName = "com.frameboost.app",
            foregroundGamePackage = "com.supercell.clashroyale",
            userProtectedPackages = setOf("com.user.protectedbank"),
            systemRoles = SystemProtectedRoles(
                defaultLauncher = "com.sec.android.app.launcher",
                enabledImes = setOf("com.samsung.android.honeyboard"),
                defaultDialer = "com.samsung.android.dialer",
                defaultSms = "com.samsung.android.messaging",
                isInCall = false,
                activeAudioPackages = setOf("com.spotify.music"),
            ),
            sessionBlockedPackages = setOf("com.thrashing.tracker"),
        )

        assertEquals(listOf("com.eligible.shopping", "com.eligible.social"), result.eligiblePackages)
        assertEquals(listOf("com.thrashing.tracker"), result.skippedRestartedTooOften)
        assertTrue("com.frameboost.app" in result.skippedProtectedOrSystem)
        assertTrue("moe.shizuku.privileged.api" in result.skippedProtectedOrSystem)
        assertTrue("com.supercell.clashroyale" in result.skippedProtectedOrSystem)
        assertTrue("com.spotify.music" in result.skippedProtectedOrSystem)
        assertTrue("com.user.protectedbank" in result.skippedProtectedOrSystem)
    }
}
