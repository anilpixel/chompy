package com.jeffarese.rexmobile.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RemoteUploaderTest {
    @Test
    fun sanitizesPathSeparatorsAndControlChars() {
        assertEquals("photo.png", RemoteUploader.sanitizeFilename("/foo/bar/photo.png"))
        assertEquals("bad.jpg", RemoteUploader.sanitizeFilename("a\\b\\bad\n\r.jpg"))
        assertEquals("file.bin", RemoteUploader.sanitizeFilename("   "))
        assertFalse(RemoteUploader.sanitizeFilename("中文截图 1.png").contains("/"))
    }
}
