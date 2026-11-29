package com.jeffarese.rexmobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Antigravity CLI (`agy`) slash commands. */
val AGY_COMMANDS = listOf(
    SlashCommand("goal", takesArgs = true),
    SlashCommand("plan", takesArgs = true),
    SlashCommand("compact", takesArgs = false),
    SlashCommand("grill-me", takesArgs = true),
    SlashCommand("boost", takesArgs = true),
    SlashCommand("teamwork", takesArgs = true),
    SlashCommand("browser", takesArgs = true),
    SlashCommand("schedule", takesArgs = true),
    SlashCommand("learn", takesArgs = true),
    SlashCommand("model", takesArgs = false),
    SlashCommand("clear", takesArgs = false),
    SlashCommand("resume", takesArgs = false),
    SlashCommand("rewind", takesArgs = false),
    SlashCommand("status", takesArgs = false),
    SlashCommand("help", takesArgs = false),
    SlashCommand("exit", takesArgs = false),
)

private val AGY_STRIP_COMMANDS = listOf(
    SlashCommand("goal", takesArgs = true),
    SlashCommand("plan", takesArgs = true),
    SlashCommand("compact", takesArgs = false),
    SlashCommand("boost", takesArgs = true),
    SlashCommand("grill-me", takesArgs = true),
    SlashCommand("teamwork", takesArgs = true),
    SlashCommand("model", takesArgs = false),
    SlashCommand("clear", takesArgs = false),
)

private fun SlashCommand.toSuggestion() =
    Suggestion("/$name", if (takesArgs) "/$name " else "/$name", send = !takesArgs)

/** Slash command suggestions for Antigravity CLI (`agy`) panes. */
fun agySlashSuggestions(text: String): List<Suggestion>? {
    if (!text.startsWith("/")) return null
    val body = text.substring(1)
    if (body.any { it.isWhitespace() }) return null
    val q = body.lowercase()
    val starts = AGY_COMMANDS.filter { it.name.startsWith(q) }
    val contains = if (q.isEmpty()) emptyList() else AGY_COMMANDS.filter { q in it.name && it !in starts }
    return (starts + contains).map { it.toSuggestion() }.takeIf { it.isNotEmpty() }
}

/**
 * Antigravity CLI (`agy`) quick-control strip shown above the key bar:
 * - Shows parsed mode (e.g. `auto`, tap to cycle with Shift+Tab), model name, and effort level
 * - One-tap chips for high-frequency `agy` slash commands (`/goal`, `/plan`, `/compact`, `/boost`, etc.)
 */
@Composable
fun AgyBar(
    mode: String?,
    modelName: String?,
    effort: String?,
    onCycleMode: () -> Unit,
    onAltM: () -> Unit,
    onCommand: (Suggestion) -> Unit,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Direct Alt+M send/steer shortcut for agy
        AgyChip(
            label = "Alt+M",
            accent = true,
            enabled = enabled,
            mono = true,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onAltM()
            },
        )
        // Permission / execution mode chip (tap sends Shift+Tab to cycle agy mode)
        if (!mode.isNullOrBlank()) {
            AgyChip(
                label = mode,
                accent = true,
                enabled = enabled,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCycleMode()
                },
            )
        }
        // Active model & effort badge (tap opens /model)
        if (!modelName.isNullOrBlank()) {
            val badge = if (!effort.isNullOrBlank()) "$modelName · $effort" else modelName
            AgyChip(
                label = badge,
                accent = false,
                enabled = enabled,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCommand(Suggestion("/model", "/model", send = true))
                },
            )
        }
        if (!mode.isNullOrBlank() || !modelName.isNullOrBlank()) {
            Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(18.dp).background(Rex.divider))
        }
        AGY_STRIP_COMMANDS.forEach { cmd ->
            val sug = cmd.toSuggestion()
            AgyChip(
                label = sug.label,
                accent = false,
                enabled = enabled,
                mono = true,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCommand(sug)
                },
            )
        }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun AgyChip(
    label: String,
    accent: Boolean,
    enabled: Boolean,
    mono: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bg = if (accent) Rex.accent.copy(alpha = 0.16f) else Rex.keyBg
    val border = if (accent) Rex.accent.copy(alpha = 0.45f) else Rex.divider
    val fg = if (accent) Rex.accent else Rex.text
    Box(
        Modifier
            .clip(shape)
            .background(bg)
            .border(0.5.dp, border, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = if (mono) Rex.mono else null,
            fontSize = 12.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
