package com.jeffarese.rexmobile.terminal

import com.jeffarese.rexmobile.terminal.emulator.TerminalEmulator

/** A single search match in terminal coordinates ([row] < 0 for scrollback, [startCol] inclusive, [endCol] exclusive). */
data class SearchMatch(val row: Int, val startCol: Int, val endCol: Int) {
    fun toIntArray(): IntArray = intArrayOf(row, startCol, endCol)
}

/**
 * Search the terminal's active scrollback and live screen for [query] (case-insensitive).
 * Maps UTF-16 string offsets accurately back to terminal columns, including 2-column CJK characters.
 */
fun searchTerminal(emulator: TerminalEmulator, query: String): List<SearchMatch> {
    if (query.isBlank()) return emptyList()
    val screen = emulator.screen
    val cols = emulator.mColumns
    val firstRow = -screen.activeTranscriptRows
    val lastRow = emulator.mRows - 1
    val results = ArrayList<SearchMatch>()
    val needle = query.lowercase()

    for (row in firstRow..lastRow) {
        val lineText = screen.getSelectedText(0, row, cols - 1, row)
        if (lineText.isEmpty()) continue
        // Build char-index -> terminal-column mapping using the row's actual wide-char cell widths.
        val matches = findRowMatches(lineText, needle, row)
        results.addAll(matches)
    }
    return results
}

/** Pure helper for searching a single line and mapping UTF-16 indices to terminal columns (CJK = 2 cols). */
internal fun findRowMatches(line: String, needleLower: String, row: Int): List<SearchMatch> {
    if (needleLower.isEmpty() || line.isEmpty()) return emptyList()
    val lower = line.lowercase()
    val out = ArrayList<SearchMatch>()
    var idx = lower.indexOf(needleLower, 0)
    if (idx < 0) return emptyList()

    // Precompute column offset for each UTF-16 index in the line.
    val colAt = IntArray(line.length + 1)
    var col = 0
    var i = 0
    while (i < line.length) {
        colAt[i] = col
        val cp = Character.codePointAt(line, i)
        val count = Character.charCount(cp)
        col += displayWidth(cp)
        if (count == 2 && i + 1 < line.length) {
            colAt[i + 1] = col
        }
        i += count
    }
    colAt[line.length] = col

    while (idx >= 0) {
        val endIdx = idx + needleLower.length
        out.add(SearchMatch(row = row, startCol = colAt[idx], endCol = colAt[endIdx.coerceAtMost(line.length)]))
        idx = lower.indexOf(needleLower, endIdx)
    }
    return out
}

/** Approximate East Asian wide character width for search highlight positioning. */
private fun displayWidth(cp: Int): Int {
    return when {
        cp in 0x1100..0x115F -> 2
        cp in 0x2E80..0x303E -> 2
        cp in 0x3041..0x33FF -> 2
        cp in 0x3400..0x4DBF -> 2
        cp in 0x4E00..0x9FFF -> 2
        cp in 0xA000..0xA4CF -> 2
        cp in 0xAC00..0xD7A3 -> 2
        cp in 0xF900..0xFAFF -> 2
        cp in 0xFE10..0xFE19 -> 2
        cp in 0xFE30..0xFE6F -> 2
        cp in 0xFF01..0xFF60 -> 2
        cp in 0xFFE0..0xFFE6 -> 2
        cp in 0x20000..0x2FFFD -> 2
        cp in 0x30000..0x3FFFD -> 2
        else -> 1
    }
}
