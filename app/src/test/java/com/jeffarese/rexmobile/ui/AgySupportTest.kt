package com.jeffarese.rexmobile.ui

import android.view.KeyEvent
import com.jeffarese.rexmobile.terminal.RemoteKey
import com.jeffarese.rexmobile.terminal.ScreenReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgySupportTest {
    @Test
    fun parsesAgyFooterWithEscToCancelPrefix() {
        val parsed = ScreenReader.parseAgyFooter("esc to cancel       auto · Gemini 4 Neon · medium")
        assertNotNull(parsed)
        assertEquals("auto", parsed!!.first)
        assertEquals("Gemini 4 Neon", parsed.second)
        assertEquals("medium", parsed.third)
    }

    @Test
    fun parsesAgyFooterWithoutPrefix() {
        val parsed = ScreenReader.parseAgyFooter("plan · Gemini 4 Pro · high")
        assertEquals(Triple("plan", "Gemini 4 Pro", "high"), parsed)
    }

    @Test
    fun ignoresNonAgyFooterLines() {
        assertNull(ScreenReader.parseAgyFooter("some random · log · line"))
        assertNull(ScreenReader.parseAgyFooter("accept edits on (shift+tab to cycle)"))
    }

    @Test
    fun providesAgySlashSuggestions() {
        val all = agySlashSuggestions("/")
        assertNotNull(all)
        assertTrue(all!!.any { it.label == "/goal" && !it.send })
        assertTrue(all.any { it.label == "/compact" && it.send })

        val filtered = agySlashSuggestions("/go")
        assertEquals(listOf(Suggestion("/goal", "/goal ", send = false)), filtered)

        val grill = agySlashSuggestions("/gr")
        assertEquals(listOf(Suggestion("/grill-me", "/grill-me ", send = false)), grill)
    }

    @Test
    fun encodesAltMAsRemoteKeyForAgy() {
        val key = remoteKey(KeyEvent.KEYCODE_M, ctrl = false, alt = true, shift = false)
        assertEquals(RemoteKey("key_m", mods = "alt", text = "", codepoint = 'm'.code), key)
    }
}
