package com.jeffarese.rexmobile.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class RemoteUploaderTest {
    @Test
    fun sanitizesUnsafeFilenameCharacters() {
        val name = RemoteUploader.buildRemoteFilename("微信 截图(1) & 'bad'.png", Date(0))
        assertFalse(name.contains(" "))
        assertFalse(name.contains("'"))
        assertFalse(name.contains("&"))
        assertTrue(name.endsWith(".png"))
    }

    @Test
    fun wrapsBase64WithinCanonicalLineLimit() {
        val sample = "A".repeat(200)
        val wrapped = RemoteUploader.wrapLines(sample, 76)
        val lines = wrapped.trimEnd('\n').split('\n')
        assertEquals(3, lines.size)
        assertEquals(76, lines[0].length)
        assertEquals(76, lines[1].length)
        assertEquals(48, lines[2].length)
    }

    @Test
    fun buildsSafeCrossPlatformHeaderCommand() {
        val cmd = RemoteUploader.buildHeaderCommand("/tmp/chompy-uploads/test.png", "__EOF__")
        assertTrue(cmd.startsWith("stty -echo 2>/dev/null; exec /bin/sh -c"))
        assertTrue(cmd.contains("base64 -d 2>/dev/null || base64 -D"))
        assertTrue(cmd.contains("'__EOF__'"))
        assertTrue(cmd.contains("'/tmp/chompy-uploads/test.png'"))
        assertTrue(cmd.endsWith("\n"))
    }
}
