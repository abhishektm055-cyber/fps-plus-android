package com.frameboost.app.data.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRateParsersTest {

    @Test
    fun `ForegroundPackageParser extracts foreground package across Android 7 to 14 and One UI outputs`() {
        // Android 13 / 14 Samsung One UI dumpsys activity activities (topResumedActivity)
        val oneUi14Activities = """
            ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
            Display #0 (activities from top to bottom):
              * Task{a1b2c3 #412 type=standard A=10312:com.tencent.ig U=0 visible=true}
                * Hist  #0: ActivityRecord{d4e5f6 u0 com.tencent.ig/com.epicgames.ue4.GameActivity t412}
              ResumedActivity: ActivityRecord{999999 u0 com.sec.android.app.launcher/.Launcher t1}
              topResumedActivity=ActivityRecord{d4e5f6 u0 com.tencent.ig/com.epicgames.ue4.GameActivity t412}
        """.trimIndent()
        assertEquals(
            "com.tencent.ig",
            ForegroundPackageParser.parseFromActivityActivities(oneUi14Activities),
        )

        // Android 11 mResumedActivity with topResumedActivity=null
        val android11Activities = """
            topResumedActivity=null
            mResumedActivity: ActivityRecord{45ab123 u0 com.activision.callofduty.shooter/com.tencent.tmgp.cod.CODMainActivity t88}
        """.trimIndent()
        assertEquals(
            "com.activision.callofduty.shooter",
            ForegroundPackageParser.parseFromActivityActivities(android11Activities),
        )

        // Android 12 ResumedActivity format with display flag
        val android12Activities = """
              ResumedActivity: ActivityRecord{8765abcd u0 com.miHoYo.GenshinImpact/.MainActivity t55 d0}
        """.trimIndent()
        assertEquals(
            "com.miHoYo.GenshinImpact",
            ForegroundPackageParser.parseFromActivityActivities(android12Activities),
        )

        // Android 7/8 legacy mFocusedActivity
        val android7Activities = """
              mFocusedActivity: ActivityRecord{112233 u0 com.supercell.clashroyale/.GameApp t19}
        """.trimIndent()
        assertEquals(
            "com.supercell.clashroyale",
            ForegroundPackageParser.parseFromActivityActivities(android7Activities),
        )

        // dumpsys window windows: mCurrentFocus vs NotificationShade fallback to mFocusedApp
        val windowDirectFocus = """
            WINDOW MANAGER WINDOWS (dumpsys window windows)
              mCurrentFocus=Window{e7b1234 u0 com.dts.freefireth/com.dts.freefireth.FFMainActivity}
              mFocusedApp=ActivityRecord{a1b2c3 u0 com.other.app/.MainActivity t12}
        """.trimIndent()
        assertEquals(
            "com.dts.freefireth",
            ForegroundPackageParser.parseFromWindowWindows(windowDirectFocus),
        )

        val windowShadeFallback = """
              mCurrentFocus=Window{12345 u0 NotificationShade}
              mFocusedApp=AppWindowToken{abcd token=Token{ef01 ActivityRecord{999 u0 com.pubg.krmobile/.SplashActivity t77}}}
        """.trimIndent()
        assertEquals(
            "com.pubg.krmobile",
            ForegroundPackageParser.parseFromWindowWindows(windowShadeFallback),
        )

        // Combined parse fallback
        assertEquals(
            "com.pubg.krmobile",
            ForegroundPackageParser.parse(activityOutput = "topResumedActivity=null", windowOutput = windowShadeFallback),
        )

        // Empty / malformed
        assertNull(ForegroundPackageParser.parseFromActivityActivities(""))
        assertNull(ForegroundPackageParser.parseFromActivityActivities("topResumedActivity=null\nmResumedActivity: null"))
        assertNull(ForegroundPackageParser.parseFromWindowWindows("mCurrentFocus=null\nmFocusedApp=null"))
    }

    @Test
    fun `SurfaceFlingerParser selectBestLayer ranks SurfaceView and BLAST while ignoring system layers`() {
        val oneUiLayers = """
            Display 0 name="Built-in Screen"
            ActivityRecord{12ab34cd u0 com.tencent.ig/com.epicgames.ue4.GameActivity t412}#0
            SnapshotStartingWindow for taskId=412 - com.tencent.ig/com.epicgames.ue4.GameActivity#0
            Splash Screen com.tencent.ig#0
            Letterbox - left - ActivityRecord{12ab34cd u0 com.tencent.ig/com.epicgames.ue4.GameActivity t412}#0
            Background for -SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0
            com.tencent.ig/com.epicgames.ue4.GameActivity#0
            SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity]#1
            SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0
            SurfaceView[com.tencent.ig.helper/com.tencent.ig.helper.MainActivity](BLAST)#0
        """.trimIndent()

        assertEquals(
            "SurfaceView[com.tencent.ig/com.epicgames.ue4.GameActivity](BLAST)#0",
            SurfaceFlingerParser.selectBestLayer(oneUiLayers, "com.tencent.ig"),
        )

        // Android 11 SurfaceView - <pkg> layer when BLAST is absent
        val android11Layers = """
            Splash Screen com.mobile.legends#0
            com.mobile.legends/com.moba.unityplugin.MobaGameUnityActivity#0
            SurfaceView - com.mobile.legends/com.moba.unityplugin.MobaGameUnityActivity#0
        """.trimIndent()
        assertEquals(
            "SurfaceView - com.mobile.legends/com.moba.unityplugin.MobaGameUnityActivity#0",
            SurfaceFlingerParser.selectBestLayer(android11Layers, "com.mobile.legends"),
        )

        // Main window layer fallback when no SurfaceView exists
        val windowOnlyLayers = """
            ActivityRecord{abcd u0 com.indie.game/.MainActivity t10}#0
            com.indie.game/com.indie.game.MainActivity#0
        """.trimIndent()
        assertEquals(
            "com.indie.game/com.indie.game.MainActivity#0",
            SurfaceFlingerParser.selectBestLayer(windowOnlyLayers, "com.indie.game"),
        )

        // Should never match ignored layers or prefix-colliding package names
        val ignoredOnlyLayers = """
            ActivityRecord{12ab u0 com.game/.MainActivity t1}#0
            SnapshotStartingWindow for taskId=1 - com.game/.MainActivity#0
            Splash Screen com.game#0
            Letterbox - top - com.game/.MainActivity#0
            Background for -SurfaceView[com.game/.MainActivity]#0
            SurfaceView[com.game.overlay/com.game.overlay.Main]#0
        """.trimIndent()
        assertNull(SurfaceFlingerParser.selectBestLayer(ignoredOnlyLayers, "com.game"))
        assertNull(SurfaceFlingerParser.selectBestLayer("", "com.game"))
    }

    @Test
    fun `SurfaceFlingerParser parseLatency handles 60Hz 90Hz 120Hz pending rows and idle gaps`() {
        // 60Hz (16,666,666 ns) with empty 0 rows, pending Long.MAX_VALUE rows, and a 750ms idle gap
        val latency60Hz = buildString {
            appendLine("16666666")
            appendLine("0\t0\t0")
            var ts = 100_000_000_000L
            for (i in 0 until 20) {
                appendLine("${ts - 1_000_000L}\t$ts\t${ts - 500_000L}")
                ts += 16_666_666L
            }
            // Idle gap of 400ms (> 250ms) should be ignored
            ts += 400_000_000L
            for (i in 0 until 10) {
                appendLine("${ts - 1_000_000L}\t$ts\t${ts - 500_000L}")
                ts += 16_666_666L
            }
            // Pending unpresented frames
            appendLine("${ts}\t9223372036854775807\t${ts + 1_000_000L}")
            appendLine("${ts + 16_666_666L}\t${ts + 16_666_666L}\t9223372036854775807")
        }

        val parsed60 = SurfaceFlingerParser.parseLatency(latency60Hz)
        assertNotNull(parsed60)
        assertEquals(60f, parsed60!!.refreshHz, 0.2f)
        assertEquals(60f, parsed60.fps, 0.2f)
        assertEquals(60f, parsed60.onePercentLowFps, 0.2f)
        // 19 intervals before gap + 9 intervals after gap = 28 intervals (gap itself excluded)
        assertEquals(28, parsed60.validFrameIntervalCount)
        assertEquals(28, parsed60.frameTimesMs.size)
        assertTrue(parsed60.frameTimesMs.all { it in 16.5f..16.8f })

        // 90Hz (11,111,111 ns) with a 33.33ms stutter spike in 100 intervals -> 1% low = 30 FPS
        val latency90HzWithSpike = buildString {
            appendLine("11111111")
            var ts = 200_000_000_000L
            appendLine("${ts}\t$ts\t$ts")
            for (i in 1..99) {
                ts += 11_111_111L
                appendLine("${ts}\t$ts\t$ts")
            }
            // 100th interval is a 33.333ms hitch
            ts += 33_333_333L
            appendLine("${ts}\t$ts\t$ts")
        }
        val parsed90 = SurfaceFlingerParser.parseLatency(latency90HzWithSpike, maxFrameTimes = 60)
        assertNotNull(parsed90)
        assertEquals(90f, parsed90!!.refreshHz, 0.2f)
        assertEquals(100, parsed90.validFrameIntervalCount)
        assertEquals(60, parsed90.frameTimesMs.size)
        assertEquals(30f, parsed90.onePercentLowFps, 0.2f)
        assertTrue(parsed90.fps > parsed90.onePercentLowFps)

        // 120Hz (8,333,333 ns)
        val latency120Hz = buildString {
            appendLine("8333333")
            var ts = 300_000_000_000L
            for (i in 0 until 25) {
                appendLine("${ts}\t$ts\t$ts")
                ts += 8_333_333L
            }
        }
        val parsed120 = SurfaceFlingerParser.parseLatency(latency120Hz)
        assertNotNull(parsed120)
        assertEquals(120f, parsed120!!.refreshHz, 0.2f)
        assertEquals(120f, parsed120.fps, 0.2f)
    }

    @Test
    fun `SurfaceFlingerParser parseLatency returns null when fewer than 2 valid intervals or malformed`() {
        // Only 2 valid timestamps = 1 interval -> must return null
        val singleInterval = """
            16666666
            1000000000	1000000000	1000000000
            1016666666	1016666666	1016666666
            0	9223372036854775807	0
        """.trimIndent()
        assertNull(SurfaceFlingerParser.parseLatency(singleInterval))

        // Only 1 valid interval because the second gap is > 250ms
        val idleGapLeavesOneInterval = """
            16666666
            1000000000	1000000000	1000000000
            1016666666	1016666666	1016666666
            1400000000	1400000000	1400000000
        """.trimIndent()
        assertNull(SurfaceFlingerParser.parseLatency(idleGapLeavesOneInterval))

        // All-zero timestamps (real RL2D non-BLAST layer behavior) -> null
        val allZeroRows = buildString {
            appendLine("11111111")
            repeat(20) { appendLine("0\t0\t0") }
        }
        assertNull(SurfaceFlingerParser.parseLatency(allZeroRows))

        // Pending fence rows only -> null
        val pendingFenceOnly = """
            16666667
            294619464880039	9223372036854775807	294619481595270
            294619481183078	9223372036854775807	294619497930308
            294619498728693	9223372036854775807	294619508069270
        """.trimIndent()
        assertNull(SurfaceFlingerParser.parseLatency(pendingFenceOnly))

        assertNull(SurfaceFlingerParser.parseLatency(""))
        assertNull(SurfaceFlingerParser.parseLatency("Layer not found"))
        assertNull(SurfaceFlingerParser.parseLatency("16666666\n0\t0\t0\n"))
        assertNull(SurfaceFlingerParser.parseLatency("16666667\n"))
    }

    @Test
    fun `parses real Android 14 One UI RequestedLayerState list and Clash Royale and RL2D latency samples`() {
        val realClashRoyaleList = """
            RequestedLayerState{75b64b0 ActivityRecordInputSink com.supercell.clashroyale/com.supercell.titan.GameApp#118914 parentId=118905 z=-2147483648}
            RequestedLayerState{Bounds for - com.supercell.clashroyale/com.supercell.titan.GameApp@0#118919 parentId=118916}
            RequestedLayerState{ActivityRecord{a4a42ae u0 com.supercell.clashroyale/com.supercell.titan.GameApp t6384}#118905 parentId=118904}
            RequestedLayerState{Surface(name=b413af0 com.supercell.clashroyale/com.supercell.titan.GameApp)/@0x702a39e - animation-leash of starting_reveal#118923}
            RequestedLayerState{SurfaceView[com.supercell.clashroyale/com.supercell.titan.GameApp]@0#118920 parentId=118919 relativeParentId=118916 z=-2}
            RequestedLayerState{Background for SurfaceView[com.supercell.clashroyale/com.supercell.titan.GameApp]@0#118922 parentId=118920 relativeParentId=118916 z=-2147483648}
            RequestedLayerState{SurfaceView[com.supercell.clashroyale/com.supercell.titan.GameApp]@0(BLAST)#118921 parentId=118920}
            RequestedLayerState{b413af0 com.supercell.clashroyale/com.supercell.titan.GameApp#118915 parentId=118905}
            RequestedLayerState{com.supercell.clashroyale/com.supercell.titan.GameApp${'$'}_18757#118916 parentId=118915}
        """.trimIndent()

        val crBest = SurfaceFlingerParser.selectBestLayer(realClashRoyaleList, "com.supercell.clashroyale")
        assertEquals(
            "SurfaceView[com.supercell.clashroyale/com.supercell.titan.GameApp]@0(BLAST)#118921",
            crBest,
        )

        val realRl2dList = """
            RequestedLayerState{com.Psyonix.RL2D/com.epicgames.ue4.GameActivity${'$'}_21125#118971 parentId=118968}
            RequestedLayerState{Background for SurfaceView[com.Psyonix.RL2D/com.epicgames.ue4.GameActivity]@0#118977 parentId=118975 relativeParentId=118971 z=-2147483648}
            RequestedLayerState{Surface(name=ActivityRecord{adad5a7 u0 com.Psyonix.RL2D/com.epicgames.ue4.GameActivity t6385})/@0x2d4b084 - rotation-leash#118955 z=1}
            RequestedLayerState{47ee6c1 ActivityRecordInputSink com.Psyonix.RL2D/com.epicgames.ue4.GameActivity#118957 parentId=118953 z=-2147483648}
            RequestedLayerState{Bounds for - com.Psyonix.RL2D/com.epicgames.ue4.GameActivity@0#118974 parentId=118971}
            RequestedLayerState{SurfaceView[com.Psyonix.RL2D/com.epicgames.ue4.GameActivity]@0(BLAST)#118976 parentId=118975}
            RequestedLayerState{SurfaceView[com.Psyonix.RL2D/com.epicgames.ue4.GameActivity]@0#118975 parentId=118974 relativeParentId=118971 z=-2}
            RequestedLayerState{20301e9 com.Psyonix.RL2D/com.epicgames.ue4.GameActivity#118968 parentId=118953}
        """.trimIndent()

        val rl2dBest = SurfaceFlingerParser.selectBestLayer(realRl2dList, "com.Psyonix.RL2D")
        assertEquals(
            "SurfaceView[com.Psyonix.RL2D/com.epicgames.ue4.GameActivity]@0(BLAST)#118976",
            rl2dBest,
        )

        val realCrLatency = """
            16666667
            294619464880039	294619493591231	294619481595270
            294619481183078	294619510228962	294619497930308
            294619498728693	294619526896808	294619508069270
            294619515234347	294619543545578	294619523726039
            294619533080962	294619560153539	294619541833385
            294619547201424	294619576799770	294619555925462
            294619565957654	294619593428001	294619574362501
            294619581996039	294619610070462	294619590620462
            294619596457308	294619626707885	294619604758770
            294619613187462	294619643349731	294619623201731
            294619629802347	294619659990116	294619639863308
        """.trimIndent()
        val crParsed = SurfaceFlingerParser.parseLatency(realCrLatency)
        assertNotNull(crParsed)
        assertEquals(60.0f, crParsed!!.fps, 0.5f)
        assertEquals(10, crParsed.validFrameIntervalCount)

        val realRl2dLatency = """
            11111111
            294611756415122	294611783782737	294611774203352
            294611786991352	294611817041929	294611805681160
            294611820071352	294611839226929	294611838737006
            294611853552622	294611883604737	294611872259698
            294611887157468	294611916900968	294611905893583
            294611920337660	294611950155737	294611938994968
            294611954203429	294611983440583	294611972657391
            294611987219814	294612016716737	294612005866891
            294612020529006	294612050008429	294612039110698
        """.trimIndent()
        val rl2dParsed = SurfaceFlingerParser.parseLatency(realRl2dLatency)
        assertNotNull(rl2dParsed)
        assertEquals(90.0f, rl2dParsed!!.refreshHz, 0.3f)
        assertEquals(30.0f, rl2dParsed.fps, 1.5f)
    }

    @Test
    fun `GfxInfoFramestatsParser parses PROFILEDATA blocks, filters Flags!=0, and rejects insufficient data`() {
        val gfxOutput = buildString {
            appendLine("Applications Graphics Acceleration Info:")
            appendLine("Uptime: 12345678 Realtime: 12345678")
            appendLine("---PROFILEDATA---")
            appendLine("Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted,DequeueBufferDuration,QueueBufferDuration,")
            // Empty secondary window block
            appendLine("---PROFILEDATA---")
            appendLine("---PROFILEDATA---")
            appendLine("Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted,DequeueBufferDuration,QueueBufferDuration,")
            // Flagged row (Flags=1) should be ignored
            appendLine("1,5000000000,5000000000,9223372036854775807,0,0,0,0,0,0,0,0,0,5005000000,0,0,")
            var intended = 10_000_000_000L
            for (i in 0 until 20) {
                val completed = intended + 6_000_000L
                appendLine("0,$intended,$intended,9223372036854775807,0,0,0,0,0,0,0,0,0,$completed,1000,1000,")
                intended += 16_666_666L
            }
            // Corrupted row with FrameCompleted == Long.MAX_VALUE
            appendLine("0,$intended,$intended,0,0,0,0,0,0,0,0,0,0,9223372036854775807,0,0,")
            appendLine("---PROFILEDATA---")
        }

        val parsed = GfxInfoFramestatsParser.parse(gfxOutput)
        assertNotNull(parsed)
        assertEquals(19, parsed!!.validFrameIntervalCount)
        assertEquals(60f, parsed.fps, 0.2f)
        assertEquals(60f, parsed.onePercentLowFps, 0.2f)

        // Insufficient valid rows (< 2 intervals)
        val insufficientGfx = """
            ---PROFILEDATA---
            Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted,
            0,1000000000,1000000000,0,0,0,0,0,0,0,0,0,0,1006000000,
            0,1016666666,1016666666,0,0,0,0,0,0,0,0,0,0,1022666666,
            ---PROFILEDATA---
        """.trimIndent()
        assertNull(GfxInfoFramestatsParser.parse(insufficientGfx))
        assertNull(GfxInfoFramestatsParser.parse(""))
        assertNull(GfxInfoFramestatsParser.parse("No profile data found"))
    }
}
