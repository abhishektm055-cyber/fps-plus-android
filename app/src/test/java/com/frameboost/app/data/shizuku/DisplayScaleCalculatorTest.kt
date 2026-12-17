package com.frameboost.app.data.shizuku

import com.frameboost.app.domain.shizuku.ShellCommandResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [DisplayScaleCalculator], [AnimationScaleCommands], and [GameModeShellCommands].
 */
class DisplayScaleCalculatorTest {

    @Test
    fun `computeTarget scales Exynos 1330 1080x2408 cleanly at 0_8x and 0_75x`() {
        val target80 = DisplayScaleCalculator.computeTarget(
            physicalWidth = 1080,
            physicalHeight = 2408,
            physicalDensity = 450,
            requestedScale = 0.80f,
        )
        assertEquals(864, target80.width)
        assertEquals(1926, target80.height)
        assertEquals(360, target80.density)
        assertFalse(target80.clampedToMinShortSide)
        assertEquals(0, target80.width % 2)
        assertEquals(0, target80.height % 2)

        val target75 = DisplayScaleCalculator.computeTarget(
            physicalWidth = 1080,
            physicalHeight = 2408,
            physicalDensity = 450,
            requestedScale = 0.75f,
        )
        assertEquals(810, target75.width)
        assertEquals(1806, target75.height)
        assertEquals(338, target75.density)
        assertFalse(target75.clampedToMinShortSide)
        assertEquals(0, target75.width % 2)
        assertEquals(0, target75.height % 2)
    }

    @Test
    fun `computeTarget clamps 0_5x on 1080x2408 to 720px minimum short side`() {
        val target50 = DisplayScaleCalculator.computeTarget(
            physicalWidth = 1080,
            physicalHeight = 2408,
            physicalDensity = 450,
            requestedScale = 0.50f,
        )
        assertEquals(720, target50.width)
        assertEquals(1606, target50.height)
        assertEquals(300, target50.density)
        assertTrue(target50.clampedToMinShortSide)
        assertEquals(720f / 1080f, target50.scaleFactor, 0.0001f)
    }

    @Test
    fun `computeTarget preserves landscape orientation and enforces minimum density`() {
        val target = DisplayScaleCalculator.computeTarget(
            physicalWidth = 2408,
            physicalHeight = 1080,
            physicalDensity = 150,
            requestedScale = 0.50f,
        )
        assertEquals(1606, target.width)
        assertEquals(720, target.height)
        assertEquals(120, target.density)
        assertTrue(target.clampedToMinShortSide)
    }

    @Test
    fun `parseWmSize and parseWmDensity handle physical and override outputs`() {
        val physicalOnlySize = DisplayScaleCalculator.parseWmSize("Physical size: 1080x2408\n")
        assertNotNull(physicalOnlySize)
        assertEquals(1080, physicalOnlySize!!.physicalWidth)
        assertEquals(2408, physicalOnlySize.physicalHeight)
        assertFalse(physicalOnlySize.hasOverride)
        assertEquals(1080, physicalOnlySize.activeWidth)
        assertEquals(2408, physicalOnlySize.activeHeight)

        val overrideSize = DisplayScaleCalculator.parseWmSize(
            """
            Physical size: 1080x2408
            Override size: 864x1926
            """.trimIndent(),
        )
        assertNotNull(overrideSize)
        assertTrue(overrideSize!!.hasOverride)
        assertEquals(864, overrideSize.activeWidth)
        assertEquals(1926, overrideSize.activeHeight)
        assertEquals("864x1926", overrideSize.activeSizeArg)

        val overrideDensity = DisplayScaleCalculator.parseWmDensity(
            """
            Physical density: 450
            Override density: 360
            """.trimIndent(),
        )
        assertNotNull(overrideDensity)
        assertEquals(450, overrideDensity!!.physicalDensity)
        assertEquals(360, overrideDensity.activeDensity)
        assertTrue(overrideDensity.hasOverride)

        val metrics = DisplayScaleCalculator.parseDisplayMetrics(
            wmSizeStdout = "Physical size: 1080x2408\nOverride size: 864x1926",
            wmDensityStdout = "Physical density: 450\nOverride density: 360",
        )
        assertNotNull(metrics)
        assertEquals(864, metrics!!.activeWidth)
        assertEquals(360, metrics.activeDensity)
        assertTrue(metrics.hasOverrideSize)
        assertTrue(metrics.hasOverrideDensity)

        assertNull(DisplayScaleCalculator.parseWmSize("unexpected output"))
        assertNull(DisplayScaleCalculator.parseWmDensity(""))
    }

    @Test
    fun `display and animation command builders produce expected shell syntax`() {
        assertEquals("wm size 864x1926", DisplayScaleCalculator.buildWmSizeCommand(864, 1926))
        assertEquals("wm density 360", DisplayScaleCalculator.buildWmDensityCommand(360))
        assertEquals("wm size reset && wm density reset", DisplayScaleCalculator.buildResetDisplayCommand())

        assertEquals(1.0f, AnimationScaleCommands.parseScaleOutput("null\n"), 0.0001f)
        assertEquals(1.0f, AnimationScaleCommands.parseScaleOutput("   "), 0.0001f)
        assertEquals(0.5f, AnimationScaleCommands.parseScaleOutput("0.5"), 0.0001f)
        assertEquals(2.0f, AnimationScaleCommands.parseScaleOutput("3.5"), 0.0001f)
        assertEquals(0.0f, AnimationScaleCommands.parseScaleOutput("-1.0"), 0.0001f)

        assertEquals(
            "settings put global window_animation_scale 0.5 && " +
                "settings put global transition_animation_scale 0.5 && " +
                "settings put global animator_duration_scale 0.5",
            AnimationScaleCommands.buildApplyCommand(0.5f),
        )
        assertEquals(
            "settings put global window_animation_scale 1.0 && " +
                "settings put global transition_animation_scale 0.5 && " +
                "settings put global animator_duration_scale 1.5",
            AnimationScaleCommands.buildRestoreCommand(1.0f, 0.5f, 1.5f),
        )
    }

    @Test
    fun `game mode interpreter reports One UI failure honestly without boost claims`() {
        val cmd = GameModeShellCommands.buildSetGameModeCommand("performance", "com.example.game")
        assertEquals("cmd game mode performance com.example.game", cmd)

        val oneUiRejected = GameModeShellCommands.interpretOutcome(
            requestedMode = "performance",
            packageName = "com.example.game",
            result = ShellCommandResult(
                exitCode = 0,
                stdout = "Game mode performance not supported by com.example.game",
                stderr = "",
            ),
        )
        assertFalse(oneUiRejected.succeeded)
        assertFalse(oneUiRejected.honestNote.contains("boost", ignoreCase = true))
        assertTrue(oneUiRejected.honestNote.contains("not applied", ignoreCase = true))
    }
}
