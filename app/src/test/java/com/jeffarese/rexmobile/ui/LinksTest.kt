package com.jeffarese.rexmobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    @Test
    fun detectsFileUrlWithLineRange() {
        val line = "See file:///Users/eziosnone/github/chompy/app/src/RemoteTerminal.kt#L89-L93 for details"
        val target = detectTargetAt(line, line.indexOf("RemoteTerminal"))
        assertEquals(ScreenTarget.FilePath("/Users/eziosnone/github/chompy/app/src/RemoteTerminal.kt", 89), target)
    }

    @Test
    fun detectsAbsoluteMacImagePath() {
        val line = "Saved screenshot to /tmp/chompy-uploads/20261129_shot.jpg."
        val target = detectTargetAt(line, line.indexOf("20261129"))
        assertEquals(ScreenTarget.FilePath("/tmp/chompy-uploads/20261129_shot.jpg", null), target)
    }

    @Test
    fun detectsHomeRelativeAndProjectRelativePaths() {
        val homeLine = "Open ~/Desktop/demo.png now"
        assertEquals(ScreenTarget.FilePath("~/Desktop/demo.png", null), detectTargetAt(homeLine, homeLine.indexOf("demo")))

        val relLine = "Error at app/src/main/TerminalScreen.kt:489"
        assertEquals(ScreenTarget.FilePath("app/src/main/TerminalScreen.kt", 489), detectTargetAt(relLine, relLine.indexOf("TerminalScreen")))
    }

    @Test
    fun detectsWebUrlAndIgnoresPlainWords() {
        val line = "Release https://github.com/anilpixel/chompy/releases/tag/v0.4.18 done"
        assertEquals(
            ScreenTarget.WebUrl("https://github.com/anilpixel/chompy/releases/tag/v0.4.18"),
            detectTargetAt(line, line.indexOf("anilpixel")),
        )
        assertNull(detectTargetAt(line, 2))
    }

    @Test
    fun findScreenTargetsIncludesBothWebUrlsAndMacFiles() {
        val lines = listOf(
            "Image: /Users/eziosnone/Desktop/test.png",
            "Link: https://example.com/docs",
            "File: file:///Users/eziosnone/notes.md#L12",
        )
        val targets = findScreenTargets(lines, columns = 80)
        assertTrue(targets.contains(ScreenTarget.FilePath("/Users/eziosnone/Desktop/test.png", null)))
        assertTrue(targets.contains(ScreenTarget.WebUrl("https://example.com/docs")))
        assertTrue(targets.contains(ScreenTarget.FilePath("/Users/eziosnone/notes.md", 12)))
    }
}
