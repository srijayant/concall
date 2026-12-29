package com.aiconference.app.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SharedPlaybackTest {
    @Test
    fun mixingManagerIgnoresAFocusLossSoAnotherTileCanKeepTalking() {
        val source = sequenceOf(
            File("src/hidden/java/com/aiconference/app/audio/MixingAudioManager.java"),
            File("app/src/hidden/java/com/aiconference/app/audio/MixingAudioManager.java"),
        ).first { it.isFile }.readText()
        assertTrue(source.contains("AUDIOFOCUS_REQUEST_GRANTED"))
        assertTrue(source.contains("setOnAudioFocusChangeListener"))
        // The replacement listener does not call pause, duck, or the original listener.
        assertFalse(source.contains("onAudioFocusChange(change)"))
        assertFalse(source.contains("AUDIOFOCUS_LOSS"))
    }
}
