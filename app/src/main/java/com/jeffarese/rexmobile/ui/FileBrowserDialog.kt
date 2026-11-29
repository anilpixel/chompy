package com.jeffarese.rexmobile.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.jeffarese.rexmobile.model.HostConnection
import com.jeffarese.rexmobile.terminal.DirEntry
import com.jeffarese.rexmobile.terminal.DirListing
import com.jeffarese.rexmobile.terminal.DownloadProgress
import com.jeffarese.rexmobile.terminal.RemoteFileKind
import com.jeffarese.rexmobile.terminal.RemoteFiles
import com.jeffarese.rexmobile.terminal.RemoteUploader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

private sealed interface PreviewState {
    data class Image(val remotePath: String, val name: String, val size: Long, val localFile: File, val bitmap: Bitmap) : PreviewState
    data class TextFile(val remotePath: String, val name: String, val size: Long, val localFile: File, val content: String, val truncated: Boolean) : PreviewState
}

@Composable
fun FileBrowserDialog(
    http: OkHttpClient,
    host: HostConnection,
    sessionId: String,
    blockId: String,
    initialPath: String = "",
    initialFilePath: String? = null,
    onInsertPath: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isZh = LocalStrings.current.isZh

    var currentPath by remember { mutableStateOf(initialPath) }
    var pathInput by remember { mutableStateOf(initialPath) }
    var editingPath by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var listing by remember { mutableStateOf<DirListing?>(null) }
    var loadingDir by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf<DownloadProgress?>(null) }
    var preview by remember { mutableStateOf<PreviewState?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var openedInitialFile by remember(initialFilePath) { mutableStateOf(false) }

    fun loadDirectory(targetPath: String) {
        currentPath = targetPath
        editingPath = false
        refreshTick++
    }

    LaunchedEffect(currentPath, refreshTick) {
        loadingDir = true
        errorMsg = null
        try {
            val res = RemoteFiles.listDir(host, sessionId, blockId, currentPath)
            listing = res
            if (res.path.isNotBlank()) {
                pathInput = res.path
            }
            if (res.status != "ok") {
                errorMsg = when (res.status) {
                    "missing" -> if (isZh) "目录不存在：${res.path}" else "Directory not found: ${res.path}"
                    "not_dir" -> if (isZh) "不是目录：${res.path}" else "Not a directory: ${res.path}"
                    "denied" -> if (isZh) "没有读取权限：${res.path}" else "Permission denied: ${res.path}"
                    else -> if (isZh) "无法读取目录（${res.status}）" else "Cannot read directory (${res.status})"
                }
            }
        } catch (e: Exception) {
            errorMsg = e.message ?: if (isZh) "读取目录失败" else "Failed to list directory"
        } finally {
            loadingDir = false
        }
    }

    fun openRemoteFile(remotePath: String, name: String) {
        if (downloadProgress != null) return
        scope.launch {
            val cacheDir = File(context.cacheDir, "rex-files").apply { mkdirs() }
            val safeLocal = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "file.bin" }
            val dest = File(cacheDir, "${System.currentTimeMillis()}_$safeLocal")
            downloadProgress = DownloadProgress(name, 0L, 0L)
            errorMsg = null
            try {
                val info = RemoteFiles.downloadFile(http, host, sessionId, blockId, remotePath, dest) { p ->
                    downloadProgress = p
                }
                downloadProgress = null
                when (RemoteFiles.classifyFileKind(name)) {
                    RemoteFileKind.IMAGE -> {
                        val bmp = withContext(Dispatchers.IO) { RemoteFiles.decodeSampledBitmap(dest) }
                        if (bmp != null) {
                            preview = PreviewState.Image(info.path.ifBlank { remotePath }, name, info.size, dest, bmp)
                        } else {
                            openFileExternally(context, dest, name, share = false, isZh = isZh)
                        }
                    }
                    RemoteFileKind.TEXT -> {
                        val (text, truncated) = withContext(Dispatchers.IO) {
                            val maxBytes = RemoteFiles.MAX_TEXT_PREVIEW_BYTES.toInt()
                            val bytes = dest.inputStream().use { input ->
                                val buf = ByteArray(minOf(dest.length().toInt().coerceAtLeast(0), maxBytes))
                                var off = 0
                                while (off < buf.size) {
                                    val n = input.read(buf, off, buf.size - off)
                                    if (n < 0) break
                                    off += n
                                }
                                if (off == buf.size) buf else buf.copyOf(off)
                            }
                            String(bytes, Charsets.UTF_8) to (dest.length() > maxBytes)
                        }
                        preview = PreviewState.TextFile(info.path.ifBlank { remotePath }, name, info.size, dest, text, truncated)
                    }
                    RemoteFileKind.OTHER -> {
                        openFileExternally(context, dest, name, share = false, isZh = isZh)
                    }
                }
            } catch (e: Exception) {
                downloadProgress = null
                errorMsg = (if (isZh) "打开失败：" else "Failed to open: ") + (e.message ?: "error")
            }
        }
    }

    LaunchedEffect(initialFilePath) {
        if (!initialFilePath.isNullOrBlank() && !openedInitialFile) {
            openedInitialFile = true
            val name = initialFilePath.substringAfterLast('/').ifBlank { initialFilePath }
            openRemoteFile(initialFilePath, name)
        }
    }

    Dialog(
        onDismissRequest = {
            if (preview != null) preview = null else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val activePreview = preview
        if (activePreview != null) {
            when (activePreview) {
                is PreviewState.Image -> ImagePreviewPane(
                    state = activePreview,
                    isZh = isZh,
                    onBack = { preview = null },
                    onInsertPath = {
                        onInsertPath(activePreview.remotePath)
                        preview = null
                        onDismiss()
                    },
                    onOpenExternal = { openFileExternally(context, activePreview.localFile, activePreview.name, share = false, isZh = isZh) },
                    onShare = { openFileExternally(context, activePreview.localFile, activePreview.name, share = true, isZh = isZh) },
                )
                is PreviewState.TextFile -> TextPreviewPane(
                    state = activePreview,
                    isZh = isZh,
                    onBack = { preview = null },
                    onInsertPath = {
                        onInsertPath(activePreview.remotePath)
                        preview = null
                        onDismiss()
                    },
                    onOpenExternal = { openFileExternally(context, activePreview.localFile, activePreview.name, share = false, isZh = isZh) },
                )
            }
        } else {
            Surface(
                color = Rex.bg,
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            ) {
                Column(Modifier.fillMaxSize()) {
                    // Header bar
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val resolvedPath = listing?.path?.ifBlank { currentPath } ?: currentPath
                        val canGoUp = resolvedPath.isNotBlank() && resolvedPath != "/"
                        IconButton(
                            onClick = { if (canGoUp) loadDirectory(RemoteFiles.parentPath(resolvedPath)) else onDismiss() },
                        ) {
                            Icon(
                                if (canGoUp) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close,
                                contentDescription = if (canGoUp) "Up" else "Close",
                                tint = Rex.text,
                            )
                        }
                        if (editingPath) {
                            BasicTextField(
                                value = pathInput,
                                onValueChange = { pathInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Rex.text, fontSize = 14.sp, fontFamily = Rex.mono),
                                cursorBrush = SolidColor(Rex.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {
                                    val p = pathInput.trim()
                                    if (p.isNotEmpty()) loadDirectory(p)
                                }),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Rex.surface)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                            TextButton(onClick = {
                                val p = pathInput.trim()
                                if (p.isNotEmpty()) loadDirectory(p) else editingPath = false
                            }) {
                                Text(if (isZh) "前往" else "Go", color = Rex.accent)
                            }
                        } else {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        pathInput = resolvedPath.ifBlank { "~" }
                                        editingPath = true
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    if (isZh) "Mac 文件浏览" else "Mac Files",
                                    color = Rex.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                Text(
                                    prettyPath(resolvedPath) ?: resolvedPath.ifBlank { "~" },
                                    color = Rex.textDim,
                                    fontSize = 12.sp,
                                    fontFamily = Rex.mono,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { showHidden = !showHidden }) {
                                Icon(
                                    if (showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    contentDescription = if (isZh) "显示/隐藏隐藏文件" else "Toggle hidden files",
                                    tint = if (showHidden) Rex.accent else Rex.textDim,
                                )
                            }
                            IconButton(onClick = { refreshTick++ }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = Rex.textDim)
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Rex.text)
                            }
                        }
                    }

                    // Quick-jump directory chips
                    val quickDirs = remember(isZh) {
                        listOf(
                            (if (isZh) "当前目录" else "Current") to "",
                            "~" to "~",
                            (if (isZh) "桌面" else "Desktop") to "~/Desktop",
                            (if (isZh) "下载" else "Downloads") to "~/Downloads",
                            (if (isZh) "已上传" else "Uploads") to RemoteUploader.REMOTE_DIR,
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(quickDirs) { (label, target) ->
                            val selected = currentPath == target
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Rex.accent.copy(alpha = 0.2f) else Rex.surface)
                                    .clickable { loadDirectory(target) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    label,
                                    color = if (selected) Rex.accent else Rex.text,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                )
                            }
                        }
                    }

                    // Active download progress banner
                    downloadProgress?.let { prog ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(Rex.surface)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (if (isZh) "正在加载：" else "Loading: ") + prog.fileName,
                                    color = Rex.text,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (prog.totalBytes > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "${RemoteFiles.formatBytes(prog.receivedBytes)} / ${RemoteFiles.formatBytes(prog.totalBytes)}",
                                        color = Rex.textDim,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            if (prog.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { prog.fraction },
                                    color = Rex.accent,
                                    trackColor = Rex.divider,
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = Rex.accent,
                                    trackColor = Rex.divider,
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                )
                            }
                        }
                    }

                    errorMsg?.let { err ->
                        Text(
                            err,
                            color = Rex.error,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    HorizontalDivider(color = Rex.divider, thickness = 0.5.dp)

                    if (loadingDir) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Rex.accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    } else {
                        val baseDir = listing?.path.orEmpty()
                        val entries = remember(listing, showHidden) {
                            RemoteFiles.sortEntries(listing?.entries.orEmpty(), showHidden)
                        }
                        if (entries.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    if (isZh) "空目录" else "Empty directory",
                                    color = Rex.textDim,
                                    fontSize = 14.sp,
                                )
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(entries, key = { "${it.isFile}:${it.name}" }) { entry ->
                                    val fullPath = RemoteFiles.joinRemotePath(baseDir, entry.name)
                                    FileEntryRow(
                                        entry = entry,
                                        isZh = isZh,
                                        onClick = {
                                            if (!entry.isFile) loadDirectory(fullPath)
                                            else openRemoteFile(fullPath, entry.name)
                                        },
                                        onInsertPath = {
                                            onInsertPath(fullPath)
                                            onDismiss()
                                        },
                                    )
                                    HorizontalDivider(
                                        color = Rex.divider,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 52.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileEntryRow(
    entry: DirEntry,
    isZh: Boolean,
    onClick: () -> Unit,
    onInsertPath: () -> Unit,
) {
    val kind = if (entry.isFile) RemoteFiles.classifyFileKind(entry.name) else null
    val icon = when {
        !entry.isFile -> Icons.Outlined.Folder
        kind == RemoteFileKind.IMAGE -> Icons.Outlined.Image
        kind == RemoteFileKind.TEXT -> Icons.Outlined.Description
        else -> Icons.Outlined.InsertDriveFile
    }
    val tint = when {
        !entry.isFile -> Rex.accent
        kind == RemoteFileKind.IMAGE -> Color(0xFF4ADE80)
        kind == RemoteFileKind.TEXT -> Rex.text
        else -> Rex.textDim
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            entry.name + if (entry.isSymlink) " →" else "",
            color = Rex.text,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onInsertPath, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Outlined.SubdirectoryArrowRight,
                contentDescription = if (isZh) "插入路径到输入框" else "Insert path",
                tint = Rex.textDim,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ImagePreviewPane(
    state: PreviewState.Image,
    isZh: Boolean,
    onBack: () -> Unit,
    onInsertPath: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
) {
    var scale by remember(state.localFile) { mutableFloatStateOf(1f) }
    var offset by remember(state.localFile) { mutableStateOf(Offset.Zero) }
    val imageBitmap = remember(state.bitmap) { state.bitmap.asImageBitmap() }

    Surface(
        color = Color.Black,
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).background(Color(0xCC000000)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(state.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${state.bitmap.width}×${state.bitmap.height} · ${RemoteFiles.formatBytes(state.size)}",
                        color = Color(0xFFB0B0B0),
                        fontSize = 11.sp,
                    )
                }
                IconButton(onClick = onInsertPath) {
                    Icon(Icons.Outlined.SubdirectoryArrowRight, contentDescription = if (isZh) "插入路径" else "Insert path", tint = Color.White)
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = if (isZh) "分享" else "Share", tint = Color.White)
                }
                IconButton(onClick = onOpenExternal) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = if (isZh) "其他应用打开" else "Open externally", tint = Color.White)
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(state.localFile) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1.1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        })
                    }
                    .pointerInput(state.localFile) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 6f)
                            scale = next
                            offset = if (next > 1f) offset + pan else Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = state.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            }
        }
    }
}

@Composable
private fun TextPreviewPane(
    state: PreviewState.TextFile,
    isZh: Boolean,
    onBack: () -> Unit,
    onInsertPath: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val context = LocalContext.current
    var wrapLines by remember { mutableStateOf(true) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    Surface(
        color = Rex.bg,
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Rex.text)
                }
                Column(Modifier.weight(1f)) {
                    Text(state.name, color = Rex.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        RemoteFiles.formatBytes(state.size) + if (state.truncated) (if (isZh) "（仅显示前 2 MB）" else " (first 2 MB)") else "",
                        color = Rex.textDim,
                        fontSize = 11.sp,
                    )
                }
                TextButton(onClick = { wrapLines = !wrapLines }) {
                    Text(if (wrapLines) (if (isZh) "不换行" else "No wrap") else (if (isZh) "换行" else "Wrap"), color = Rex.accent, fontSize = 12.sp)
                }
                IconButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(state.name, state.content))
                    Toast.makeText(context, if (isZh) "已复制内容" else "Copied", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = Rex.text)
                }
                IconButton(onClick = onInsertPath) {
                    Icon(Icons.Outlined.SubdirectoryArrowRight, contentDescription = if (isZh) "插入路径" else "Insert path", tint = Rex.text)
                }
                IconButton(onClick = onOpenExternal) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = if (isZh) "其他应用打开" else "Open externally", tint = Rex.text)
                }
            }
            HorizontalDivider(color = Rex.divider, thickness = 0.5.dp)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
                    .then(if (wrapLines) Modifier else Modifier.horizontalScroll(hScroll))
                    .padding(12.dp),
            ) {
                Text(
                    text = state.content,
                    color = Rex.text,
                    fontFamily = Rex.mono,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    softWrap = wrapLines,
                )
            }
        }
    }
}

private fun openFileExternally(context: Context, file: File, name: String, share: Boolean, isZh: Boolean) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val mime = RemoteFiles.mimeTypeFor(name)
    val intent = if (share) {
        Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    try {
        context.startActivity(if (share) Intent.createChooser(intent, name) else intent)
    } catch (_: Exception) {
        if (!share) {
            openFileExternally(context, file, name, share = true, isZh = isZh)
        } else {
            Toast.makeText(context, if (isZh) "没有可打开此文件的应用" else "No app available to open this file", Toast.LENGTH_SHORT).show()
        }
    }
}
