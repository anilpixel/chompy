package com.jeffarese.rexmobile.terminal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import com.jeffarese.rexmobile.model.HostConnection
import com.jeffarese.rexmobile.rex.BYTES_SUBPROTOCOL
import com.jeffarese.rexmobile.rex.ControlConnection
import com.jeffarese.rexmobile.rex.DataHandshake
import com.jeffarese.rexmobile.rex.RexJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class DirEntry(
    val name: String,
    @SerialName("file") val isFile: Boolean = false,
    @SerialName("symlink") val isSymlink: Boolean = false,
)

@Serializable
data class DirListing(
    val path: String = "",
    val home: String = "",
    val status: String = "",
    val entries: List<DirEntry>? = null,
    val truncated: Boolean = false,
)

@Serializable
data class DownloadBeginResult(
    val path: String = "",
    val name: String = "",
    val size: Long = 0L,
    @SerialName("modified_at") val modifiedAt: String = "",
    val ticket: String = "",
)

data class DownloadProgress(
    val fileName: String,
    val receivedBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float get() = if (totalBytes > 0) (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

enum class RemoteFileKind { IMAGE, TEXT, OTHER }

object RemoteFiles {
    const val MAX_TEXT_PREVIEW_BYTES = 2L * 1024 * 1024 // 2 MB inline text cap
    const val MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024 // 100 MB safety cap

    private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    private val TEXT_EXTS = setOf(
        "txt", "md", "markdown", "json", "jsonc", "yaml", "yml", "toml", "ini", "cfg", "conf",
        "xml", "html", "htm", "css", "scss", "less", "svg",
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "mjs", "cjs",
        "c", "h", "cpp", "cc", "hpp", "cs", "go", "rs", "swift", "rb", "php", "lua", "r",
        "sh", "bash", "zsh", "fish", "ps1", "bat", "sql", "graphql", "proto", "dockerfile",
        "gradle", "properties", "env", "gitignore", "editorconfig", "csv", "tsv", "log", "diff", "patch",
    )
    private val TEXT_FILENAMES = setOf(
        "makefile", "dockerfile", "cmakelists.txt", "readme", "license", "gemfile", "podfile",
        ".zshrc", ".bashrc", ".gitconfig", ".env", ".gitignore", "build", "workspace",
    )

    suspend fun listDir(
        host: HostConnection,
        sessionId: String,
        blockId: String,
        path: String = "",
    ): DirListing = withContext(Dispatchers.IO) {
        val raw = host.blockMethod(
            sessionId,
            blockId,
            "list_dir",
            buildJsonObject {
                put("path", path)
                put("files", true)
            },
            timeoutMs = 15_000L,
        )
        RexJson.decodeFromJsonElement<DirListing>(raw)
    }

    /**
     * Streams a regular file from the remote Rex host into [destFile] over Rex's native
     * `com.superlogical.terminal.download_begin` + `rex.data.bytes.v1` binary WebSocket stream.
     */
    suspend fun downloadFile(
        http: OkHttpClient,
        host: HostConnection,
        sessionId: String,
        blockId: String,
        remotePath: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadBeginResult = withContext(Dispatchers.IO) {
        val ref = "download:${UUID.randomUUID().toString().lowercase(Locale.US)}"
        val raw = host.blockMethod(
            sessionId,
            blockId,
            "download_begin",
            buildJsonObject {
                put("ref", ref)
                put("path", remotePath)
            },
            timeoutMs = 20_000L,
        )
        val info = RexJson.decodeFromJsonElement<DownloadBeginResult>(raw)
        if (info.ticket.isBlank()) throw IOException("服务端未返回下载凭据")
        if (info.size > MAX_DOWNLOAD_BYTES) {
            throw IOException("文件过大（${formatBytes(info.size)}），超过 100 MB 上限")
        }

        val hello = DataHandshake.hello(info.ticket)
        destFile.parentFile?.mkdirs()
        val tempFile = File(destFile.parentFile, "${destFile.name}.part")
        if (tempFile.exists()) tempFile.delete()

        val wsClient = if (http.pingIntervalMillis == 0) http
        else http.newBuilder().pingInterval(0, TimeUnit.SECONDS).build()

        val request = Request.Builder()
            .url("${ControlConnection.toWs(host.config.url)}/api/data")
            .header("Sec-WebSocket-Protocol", BYTES_SUBPROTOCOL)
            .build()

        onProgress(DownloadProgress(info.name, 0L, info.size))

        try {
            suspendCancellableCoroutine<Unit> { cont ->
                val done = AtomicBoolean(false)
                var welcomed = false
                var received = 0L
                val out = FileOutputStream(tempFile)

                fun finishOk() {
                    if (!done.compareAndSet(false, true)) return
                    runCatching { out.flush() }
                    runCatching { out.close() }
                    if (cont.isActive) cont.resume(Unit)
                }

                fun finishErr(err: Throwable) {
                    if (!done.compareAndSet(false, true)) return
                    runCatching { out.close() }
                    if (cont.isActive) cont.resumeWithException(err)
                }

                val socket = wsClient.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(hello.toByteString())
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        if (done.get()) return
                        val data = bytes.toByteArray()
                        if (!welcomed) {
                            when (val reply = DataHandshake.decode(data)) {
                                null -> return
                                is DataHandshake.Reject -> {
                                    val detail = DataHandshake.rejectReasons[reply.reason] ?: "rejected (${reply.reason})"
                                    webSocket.close(1000, null)
                                    finishErr(IOException("下载被拒绝：$detail"))
                                }
                                is DataHandshake.Welcome -> {
                                    welcomed = true
                                }
                            }
                            return
                        }
                        if (data.isEmpty()) {
                            // 0-length binary frame marks EOF on rex.data.bytes.v1.
                            webSocket.close(1000, null)
                            finishOk()
                            return
                        }
                        try {
                            out.write(data)
                            received += data.size
                            onProgress(DownloadProgress(info.name, received, maxOf(info.size, received)))
                        } catch (e: Exception) {
                            webSocket.close(1000, null)
                            finishErr(e)
                        }
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                        if (code == 1000 && welcomed) finishOk()
                        else finishErr(IOException(reason.ifBlank { "下载中断 ($code)" }))
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (code == 1000 && welcomed) finishOk()
                        else finishErr(IOException(reason.ifBlank { "下载中断 ($code)" }))
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        finishErr(t)
                    }
                })

                cont.invokeOnCancellation {
                    if (done.compareAndSet(false, true)) {
                        runCatching { out.close() }
                    }
                    socket.close(1000, "cancelled")
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            info
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    fun sortEntries(entries: List<DirEntry>, showHidden: Boolean): List<DirEntry> =
        entries
            .filter { showHidden || !it.name.startsWith(".") }
            .sortedWith(compareBy<DirEntry> { it.isFile }.thenBy { it.name.lowercase(Locale.US) })

    fun classifyFileKind(name: String): RemoteFileKind {
        val lower = name.lowercase(Locale.US)
        if (lower in TEXT_FILENAMES) return RemoteFileKind.TEXT
        val ext = lower.substringAfterLast('.', "")
        return when {
            ext in IMAGE_EXTS -> RemoteFileKind.IMAGE
            ext in TEXT_EXTS -> RemoteFileKind.TEXT
            else -> RemoteFileKind.OTHER
        }
    }

    fun mimeTypeFor(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return when (classifyFileKind(name)) {
            RemoteFileKind.IMAGE -> "image/*"
            RemoteFileKind.TEXT -> "text/plain"
            RemoteFileKind.OTHER -> "*/*"
        }
    }

    fun joinRemotePath(dir: String, name: String): String {
        val cleanDir = dir.trimEnd('/')
        return if (cleanDir.isEmpty()) "/$name" else "$cleanDir/$name"
    }

    fun parentPath(path: String): String {
        val trimmed = path.trimEnd('/')
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val idx = trimmed.lastIndexOf('/')
        return if (idx <= 0) "/" else trimmed.substring(0, idx)
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }

    /** Decodes an image file safely with power-of-two downsampling to avoid OOM on large screenshots. */
    fun decodeSampledBitmap(file: File, maxDim: Int = 2048): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }
}
