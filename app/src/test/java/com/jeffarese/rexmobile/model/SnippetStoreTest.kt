package com.jeffarese.rexmobile.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnippetStoreTest {
    @Test
    fun roundTripsSnippetsThroughJson() {
        val original = listOf(
            Snippet(id = "1", title = "Build", content = "./gradlew build", sendImmediately = true),
            Snippet(id = "2", title = "中文提示", content = "请检查这段代码", sendImmediately = false),
        )
        val encoded = SnippetStore.encode(original)
        val decoded = SnippetStore.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun fallsBackToDefaultsWhenBlankOrCorrupt() {
        assertTrue(SnippetStore.decode(null).isNotEmpty())
        assertEquals(SnippetStore.DEFAULTS, SnippetStore.decode("not valid json"))
    }
}
