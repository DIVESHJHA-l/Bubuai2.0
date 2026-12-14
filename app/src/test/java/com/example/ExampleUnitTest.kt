package com.example

import com.example.data.BubuSettings
import com.example.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun defaultSettings_keepActivationSoundOff() {
        val defaults = BubuSettings()
        assertFalse(defaults.activationSoundEnabled)
        assertTrue(defaults.bargeInEnabled)
        assertTrue(defaults.backgroundListeningEnabled)
        assertEquals("Divu", defaults.ownerName)
    }

    @Test
    fun wakeWordMatcher_extractsTrailingCommand() {
        val result = WakeWordMatcher.match("Hey Bubu, open YouTube", "hey bubu, bubu")
        assertTrue(result.matched)
        assertEquals("open YouTube", result.trailingCommand)
    }

    @Test
    fun wakeWordMatcher_handlesStandaloneWakeWord() {
        val result = WakeWordMatcher.match("Hey Bubu", "hey bubu, bubu")
        assertTrue(result.matched)
        assertEquals("", result.trailingCommand)
    }

    @Test
    fun wakeWordMatcher_ignoresUnrelatedSpeech() {
        val result = WakeWordMatcher.match("What is the weather outside", "hey bubu, bubu")
        assertFalse(result.matched)
    }

    @Test
    fun confirmationAndSleepDetection_supportsEnglishAndHinglish() {
        assertTrue(WakeWordMatcher.isPositiveConfirmation("Haan"))
        assertTrue(WakeWordMatcher.isPositiveConfirmation("yes send it"))
        assertTrue(WakeWordMatcher.isNegativeConfirmation("Mat bhejo"))
        assertTrue(WakeWordMatcher.isNegativeConfirmation("cancel"))
        assertTrue(WakeWordMatcher.isSleepCommand("Stop listening"))
        assertTrue(WakeWordMatcher.isSleepCommand("bas karo"))
    }
}
