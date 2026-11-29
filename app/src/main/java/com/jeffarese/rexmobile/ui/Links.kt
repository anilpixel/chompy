package com.jeffarese.rexmobile.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jeffarese.rexmobile.terminal.RemoteFileKind
import com.jeffarese.rexmobile.terminal.RemoteFiles

private val URL = Regex("""https?://[^\s<>"'`─-╿]+""")
private val FILE_URL = Regex("""file:///[^\s<>"'`─-╿]+""")
private val URL_CHARS = Regex("""^[^\s<>"'`─-╿]+""")
private val ABS_OR_HOME_PATH = Regex("""(?:~|/Users|/tmp|/private/tmp|/var|/opt|/etc|/Volumes|/Applications)/[^\s<>"'`()\[\]{}─-╿]+""")
private val REL_FILE_PATH = Regex("""(?:\.\.?/)?[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)+\.[A-Za-z0-9]{1,10}(?::\d+(?::\d+)?)?(?:#L\d+(?:-L\d+)?)?""")
private val LINE_SUFFIX = Regex("""(?::(\d+)(?::\d+)?|#L(\d+)(?:-L?\d+)?)$""")

sealed interface ScreenTarget {
    data class WebUrl(val url: String) : ScreenTarget
    data class FilePath(val path: String, val line: Int? = null) : ScreenTarget
}

/**
 * Web links in a terminal's text, newest first, without repeats.
 *
 * Programs such as Claude Code wrap long lines themselves, so a link that runs to the right edge
 * continues on the next line after its indent; those pieces are joined back together.
 *
 * @param lines the terminal's lines, top to bottom, with lines the terminal itself wrapped already joined.
 * @param columns the terminal's width.
 */
fun findLinks(lines: List<String>, columns: Int, max: Int = 10): List<String> {
    val found = LinkedHashSet<String>()
    for ((i, line) in lines.withIndex()) {
        for (m in URL.findAll(line)) {
            var url = m.value
            var row = i
            var endsLine = m.range.last == line.trimEnd().lastIndex
            while (endsLine && reachesEdge(lines[row], columns)) {
                val next = lines.getOrNull(row + 1)?.trimStart(*INDENT)?.trimEnd() ?: break
                val piece = URL_CHARS.find(next)?.value ?: break
                if (piece.startsWith("http")) break
                url += piece
                row++
                endsLine = piece.length == next.length
            }
            // Seen again lower down: it is newer there.
            trimLink(url).let { found -= it; found += it }
        }
    }
    return found.reversed().take(max)
}

/**
 * Web links AND Mac file/image paths in a terminal's text, newest first, without repeats.
 */
fun findScreenTargets(lines: List<String>, columns: Int, max: Int = 15): List<ScreenTarget> {
    val found = LinkedHashSet<ScreenTarget>()
    for ((i, line) in lines.withIndex()) {
        val joined = joinIfWrapped(lines, i, columns)
        for (m in URL.findAll(joined)) {
            val target = ScreenTarget.WebUrl(trimLink(m.value))
            found -= target
            found += target
        }
        for (m in FILE_URL.findAll(joined)) {
            parseFileTarget(trimLink(m.value))?.let { target ->
                found -= target
                found += target
            }
        }
        for (m in ABS_OR_HOME_PATH.findAll(line)) {
            if (isPartOfUrl(line, m.range.first)) continue
            parseFileTarget(trimLink(m.value))?.let { target ->
                found -= target
                found += target
            }
        }
        for (m in REL_FILE_PATH.findAll(line)) {
            if (isPartOfUrl(line, m.range.first)) continue
            if (m.range.first > 0 && line[m.range.first - 1] == '/') continue
            parseFileTarget(trimLink(m.value))?.let { target ->
                found -= target
                found += target
            }
        }
    }
    return found.reversed().take(max)
}

/**
 * Detects a clickable web URL or Mac file/image path at [charOffset] within a logical terminal [line].
 */
fun detectTargetAt(line: String, charOffset: Int): ScreenTarget? {
    if (line.isEmpty() || charOffset < 0 || charOffset >= line.length) return null
    val candidates = buildList {
        for (m in URL.findAll(line)) add(m.range to ScreenTarget.WebUrl(trimLink(m.value)))
        for (m in FILE_URL.findAll(line)) {
            parseFileTarget(trimLink(m.value))?.let { add(m.range to it) }
        }
        for (m in ABS_OR_HOME_PATH.findAll(line)) {
            if (!isPartOfUrl(line, m.range.first)) {
                parseFileTarget(trimLink(m.value))?.let { add(m.range to it) }
            }
        }
        for (m in REL_FILE_PATH.findAll(line)) {
            if (!isPartOfUrl(line, m.range.first) && (m.range.first == 0 || line[m.range.first - 1] != '/')) {
                parseFileTarget(trimLink(m.value))?.let { add(m.range to it) }
            }
        }
    }
    // Prefer an exact hit (with ±1 char slop for comfortable finger tapping on phones).
    return candidates.firstOrNull { (range, _) -> charOffset in range }?.second
        ?: candidates.firstOrNull { (range, _) -> charOffset in (range.first - 1)..(range.last + 1) }?.second
}

private fun isPartOfUrl(line: String, start: Int): Boolean {
    if (start <= 0) return false
    val prefix = line.substring(maxOf(0, start - 10), start)
    return prefix.endsWith("file://") || prefix.endsWith("://") || prefix.contains("://") && !prefix.substringAfterLast("://").any { it.isWhitespace() }
}

private fun joinIfWrapped(lines: List<String>, startRow: Int, columns: Int): String {
    var row = startRow
    val sb = StringBuilder(lines[row])
    while (reachesEdge(lines[row], columns)) {
        val next = lines.getOrNull(row + 1)?.trimStart(*INDENT)?.trimEnd() ?: break
        if (next.isEmpty() || next.startsWith("http")) break
        val piece = URL_CHARS.find(next)?.value ?: break
        sb.append(piece)
        row++
        if (piece.length < next.length) break
    }
    return sb.toString()
}

internal fun parseFileTarget(raw: String): ScreenTarget.FilePath? {
    val cleaned = raw.trim().trim('`', '\'', '"', '<', '>')
    if (cleaned.isEmpty()) return null
    val withoutScheme = if (cleaned.startsWith("file://")) {
        percentDecode(cleaned.removePrefix("file://"))
    } else {
        cleaned
    }
    val lineMatch = LINE_SUFFIX.find(withoutScheme)
    val line = lineMatch?.let { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull() }
    val path = if (lineMatch != null) withoutScheme.substring(0, lineMatch.range.first) else withoutScheme
    val finalPath = path.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')
    if (finalPath.length < 2 || finalPath == "/") return null
    return ScreenTarget.FilePath(finalPath, line)
}

private val INDENT = charArrayOf(' ', '\t', '│', '⎿')

private fun reachesEdge(line: String, columns: Int): Boolean {
    val n = line.trimEnd().length
    return columns > 0 && n > 0 && (n % columns == 0 || n % columns >= columns - 4)
}

/** Drops punctuation that ends the sentence around a link rather than the link. */
private fun trimLink(url: String): String {
    val u = url.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"')
    return if (u.endsWith(')') && '(' !in u) u.dropLast(1) else u
}

/** Lets the user pick one of [targets] to open in the browser or preview from the Mac. */
@Composable
fun LinksDialog(
    targets: List<ScreenTarget>,
    context: Context,
    onOpenFile: (ScreenTarget.FilePath) -> Unit,
    onDismiss: () -> Unit,
) {
    val isZh = LocalStrings.current.isZh
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isZh) "打开链接与文件" else "Open link or file") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                targets.forEach { target ->
                    when (target) {
                        is ScreenTarget.WebUrl -> {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    onDismiss()
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.Language, null, tint = Rex.unseen, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    target.url.removePrefix("https://").removePrefix("http://"),
                                    color = Rex.unseen,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        is ScreenTarget.FilePath -> {
                            val isImage = RemoteFiles.classifyFileKind(target.path) == RemoteFileKind.IMAGE
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    onDismiss()
                                    onOpenFile(target)
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (isImage) Icons.Outlined.Image else Icons.Outlined.Description,
                                    null,
                                    tint = Rex.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    (prettyPath(target.path) ?: target.path) + (target.line?.let { ":$it" } ?: ""),
                                    color = Rex.text,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (isZh) "取消" else "Cancel") } },
    )
}
