package com.jeffarese.rexmobile.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class Snippet(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val sendImmediately: Boolean = false,
)

object SnippetStore {
    private val json = Json { ignoreUnknownKeys = true }

    val DEFAULTS: List<Snippet> = listOf(
        Snippet(id = "default-continue", title = "继续执行", content = "继续，按方案执行", sendImmediately = true),
        Snippet(id = "default-fix", title = "排查并修复", content = "查看最新报错并直接修复", sendImmediately = true),
        Snippet(id = "default-compact", title = "压缩上下文", content = "/compact", sendImmediately = true),
        Snippet(id = "default-git-status", title = "Git 状态", content = "git status", sendImmediately = true),
        Snippet(id = "default-git-diff", title = "Git 变更概览", content = "git diff --stat", sendImmediately = true),
    )

    fun decode(raw: String?): List<Snippet> {
        if (raw.isNullOrBlank()) return DEFAULTS
        return runCatching { json.decodeFromString<List<Snippet>>(raw) }.getOrElse { DEFAULTS }
    }

    fun encode(list: List<Snippet>): String = json.encodeToString(list)
}
