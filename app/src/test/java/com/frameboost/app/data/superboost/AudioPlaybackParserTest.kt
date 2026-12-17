package com.frameboost.app.data.superboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlaybackParserTest {

    @Test
    fun `parses active audio playback and focus packages from dumpsys output`() {
        val mediaDump = """
            Session com.spotify.music/SpotifySession (userId=0)
              ownerPid=1234, ownerUid=10221, package=com.spotify.music
              active=true
              state=PlaybackState {state=3, position=41020, buffered position=0, speed=1.0}
            Session com.paused.player/Player (userId=0)
              package=com.paused.player
              state=PlaybackState {state=2, position=100, buffered position=0, speed=1.0}
        """.trimIndent()

        val audioDump = """
            AudioPlaybackConfiguration piid:15 type:android.media.SoundPool u/pid:10250/9012 state:started attr:USAGE_GAME pack:com.supercell.clashroyale
            Audio Focus stack entries (last is top of stack):
              source:android.os.BinderProxy@abc pack:com.discord clientId:abc gain:GAIN
        """.trimIndent()

        val active = AudioPlaybackParser.parseActiveAudioPackages(audioDump, mediaDump)
        assertTrue("com.spotify.music" in active)
        assertTrue("com.supercell.clashroyale" in active)
        assertTrue("com.discord" in active)
        assertTrue("com.paused.player" !in active)
    }

    @Test
    fun `parses running packages from ps -A -o NAME output`() {
        val psOut = """
            NAME
            com.whatsapp
            com.supercell.clashroyale
            com.instagram.android:push
            /system/bin/surfaceflinger
        """.trimIndent()

        val pkgs = AudioPlaybackParser.parseRunningPackagesFromShell(psOut)
        assertEquals(setOf("com.whatsapp", "com.supercell.clashroyale", "com.instagram.android"), pkgs)
    }
}
