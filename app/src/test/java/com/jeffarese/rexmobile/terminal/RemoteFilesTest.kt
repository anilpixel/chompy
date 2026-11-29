package com.jeffarese.rexmobile.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteFilesTest {
    @Test
    fun classifiesImageTextAndOtherFiles() {
        assertEquals(RemoteFileKind.IMAGE, RemoteFiles.classifyFileKind("Screenshot.PNG"))
        assertEquals(RemoteFileKind.IMAGE, RemoteFiles.classifyFileKind("photo.webp"))
        assertEquals(RemoteFileKind.TEXT, RemoteFiles.classifyFileKind("RemoteTerminal.kt"))
        assertEquals(RemoteFileKind.TEXT, RemoteFiles.classifyFileKind("Makefile"))
        assertEquals(RemoteFileKind.TEXT, RemoteFiles.classifyFileKind("README.md"))
        assertEquals(RemoteFileKind.OTHER, RemoteFiles.classifyFileKind("video.mp4"))
        assertEquals(RemoteFileKind.OTHER, RemoteFiles.classifyFileKind("report.pdf"))
    }

    @Test
    fun sortsDirectoriesBeforeFilesAndFiltersHidden() {
        val entries = listOf(
            DirEntry("z.txt", isFile = true),
            DirEntry(".env", isFile = true),
            DirEntry("src", isFile = false),
            DirEntry(".git", isFile = false),
            DirEntry("App.kt", isFile = true),
        )
        assertEquals(
            listOf("src", "App.kt", "z.txt"),
            RemoteFiles.sortEntries(entries, showHidden = false).map { it.name },
        )
        assertEquals(
            listOf(".git", "src", ".env", "App.kt", "z.txt"),
            RemoteFiles.sortEntries(entries, showHidden = true).map { it.name },
        )
    }

    @Test
    fun joinsAndNavigatesRemotePaths() {
        assertEquals("/Users/alex/a.png", RemoteFiles.joinRemotePath("/Users/alex", "a.png"))
        assertEquals("/a.png", RemoteFiles.joinRemotePath("/", "a.png"))
        assertEquals("/Users", RemoteFiles.parentPath("/Users/alex"))
        assertEquals("/", RemoteFiles.parentPath("/Users"))
        assertEquals("/", RemoteFiles.parentPath("/"))
    }

    @Test
    fun formatsBytesReadable() {
        assertEquals("512 B", RemoteFiles.formatBytes(512))
        assertEquals("2.0 KB", RemoteFiles.formatBytes(2048))
        assertEquals("1.5 MB", RemoteFiles.formatBytes(1572864))
    }
}
