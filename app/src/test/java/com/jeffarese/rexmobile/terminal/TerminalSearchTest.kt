package com.jeffarese.rexmobile.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalSearchTest {
    @Test
    fun findsAsciiMatchesCaseInsensitively() {
        val matches = findRowMatches("Error: Failed with ERROR code", "error", row = -5)
        assertEquals(2, matches.size)
        assertEquals(SearchMatch(-5, 0, 5), matches[0])
        assertEquals(SearchMatch(-5, 19, 24), matches[1])
    }

    @Test
    fun mapsCjkWideCharactersToDoubleColumns() {
        // "中文" occupies cols 0..4, "abc" occupies cols 4..7, "测试" occupies cols 7..11
        val line = "中文abc测试"
        val mAscii = findRowMatches(line, "abc", row = 2)
        assertEquals(listOf(SearchMatch(2, 4, 7)), mAscii)

        val mCjk = findRowMatches(line, "测试", row = 2)
        assertEquals(listOf(SearchMatch(2, 7, 11)), mCjk)
    }

    @Test
    fun emptyQueryReturnsEmpty() {
        assertEquals(emptyList<SearchMatch>(), findRowMatches("hello", "", row = 0))
    }
}
