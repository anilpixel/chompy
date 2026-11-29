package com.jeffarese.rexmobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jeffarese.rexmobile.model.Snippet

@Composable
fun SnippetsDialog(
    snippets: List<Snippet>,
    onSaveList: (List<Snippet>) -> Unit,
    onInsert: (String) -> Unit,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var editing by remember { mutableStateOf<Snippet?>(null) }
    var adding by remember { mutableStateOf(false) }

    if (adding || editing != null) {
        SnippetEditorDialog(
            initial = editing,
            onSave = { updated ->
                val next = if (editing != null) {
                    snippets.map { if (it.id == updated.id) updated else it }
                } else {
                    snippets + updated
                }
                onSaveList(next)
                adding = false
                editing = null
            },
            onDelete = editing?.let { target ->
                {
                    onSaveList(snippets.filterNot { it.id == target.id })
                    editing = null
                }
            },
            onDismiss = {
                adding = false
                editing = null
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Rex.surface,
        titleContentColor = Rex.text,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(s.snippets, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { adding = true }) {
                    Icon(Icons.Outlined.Add, s.addSnippet, tint = Rex.accent)
                }
            }
        },
        text = {
            if (snippets.isEmpty()) {
                Text(s.noSnippets, color = Rex.textDim, fontSize = 14.sp)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(snippets, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Rex.bg)
                                .clickable {
                                    if (item.sendImmediately) onSend(item.content) else onInsert(item.content)
                                    onDismiss()
                                }
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, color = Rex.text, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(item.content, color = Rex.textDim, fontFamily = Rex.mono, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { editing = item }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Outlined.Edit, s.editSnippet, tint = Rex.textDim, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    onSend(item.content)
                                    onDismiss()
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Send, s.send, tint = Rex.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel, color = Rex.textDim) }
        },
    )
}

@Composable
private fun SnippetEditorDialog(
    initial: Snippet?,
    onSave: (Snippet) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }
    var sendImmediately by remember { mutableStateOf(initial?.sendImmediately ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Rex.surface,
        titleContentColor = Rex.text,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (initial == null) s.addSnippet else s.editSnippet, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.Delete, s.delete, tint = Rex.error)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(s.snippetTitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(s.snippetContent) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider(color = Rex.divider)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.snippetSendNow, color = Rex.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = sendImmediately, onCheckedChange = { sendImmediately = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = content.isNotBlank(),
                onClick = {
                    val trimmedContent = content.trim()
                    val trimmedTitle = title.trim().ifEmpty { trimmedContent.take(20) }
                    onSave(
                        initial?.copy(title = trimmedTitle, content = trimmedContent, sendImmediately = sendImmediately)
                            ?: Snippet(title = trimmedTitle, content = trimmedContent, sendImmediately = sendImmediately),
                    )
                },
            ) { Text(s.save, color = Rex.accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel, color = Rex.textDim) }
        },
    )
}
