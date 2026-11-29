package com.jeffarese.rexmobile.terminal

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.jeffarese.rexmobile.model.HostConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UploadProgress(
    val fileName: String,
    val sentBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float get() = if (totalBytes > 0) (sentBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

/**
 * Uploads any local Android content [Uri] (image, video, or arbitrary file) to the remote Rex host
 * over the existing Rex connection by spawning a hidden background shell window, streaming wrapped
 * base64 chunks with echo disabled, and closing the temporary window immediately afterward.
 *
 * Works over Tailscale / cellular with zero extra server setup or open ports.
 */
object RemoteUploader {
    const val REMOTE_DIR = "/tmp/chompy-uploads"
    /** Must be a multiple of 3 bytes so every chunk encodes cleanly without mid-stream '=' padding. */
    private const val RAW_CHUNK_BYTES = 6144
    private const val LINE_WRAP = 76
    const val MAX_RECOMMENDED_BYTES = 50L * 1024 * 1024 // 50 MB soft cap

    suspend fun upload(
        resolver: ContentResolver,
        uri: Uri,
        host: HostConnection,
        sessionId: String,
        onProgress: (UploadProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val (rawName, sizeBytes) = queryMeta(resolver, uri)
        if (sizeBytes > MAX_RECOMMENDED_BYTES) {
            throw IOException("文件过大（${sizeBytes / (1024 * 1024)} MB），建议控制在 50 MB 以内")
        }
        val remoteName = buildRemoteFilename(rawName)
        val remotePath = "$REMOTE_DIR/$remoteName"

        val windowId = host.newWindow(sessionId)
            ?: throw IOException("无法创建后台上传通道")
        try {
            val blockId = withTimeoutOrNull(8_000L) {
                host.state.mapNotNull { st ->
                    st.views[sessionId]?.windows?.firstOrNull { it.windowId == windowId }?.blocks?.firstOrNull()?.blockId
                }.first()
            } ?: throw IOException("后台上传通道超时")

            // Give the remote login shell time to finish rc startup (e.g. macOS oh-my-zsh takes ~0.8s).
            delay(1_200)

            suspend fun writeData(s: String) {
                host.blockMethod(sessionId, blockId, "write", buildJsonObject { put("data", s) }, timeoutMs = 20_000L)
            }

            val marker = "__CHOMPY_EOF_${System.currentTimeMillis()}__"
            val header = buildHeaderCommand(remotePath, marker)
            writeData(header)
            delay(250)

            var sent = 0L
            onProgress(UploadProgress(rawName, 0L, sizeBytes))

            val stream = resolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
            stream.use { input ->
                val buf = ByteArray(RAW_CHUNK_BYTES)
                while (true) {
                    val read = readFullChunk(input, buf)
                    if (read <= 0) break
                    val encoded = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                    val wrapped = wrapLines(encoded, LINE_WRAP)
                    writeData(wrapped)
                    sent += read
                    onProgress(UploadProgress(rawName, sent, maxOf(sizeBytes, sent)))
                    // Pace slightly so PTY canonical buffer stays well below backpressure.
                    delay(12)
                }
            }

            writeData("\n$marker\n")
            // Wait until `exec /bin/sh` finishes decoding, flushing, and exits cleanly before closing the window.
            val exited = withTimeoutOrNull(15_000L) {
                host.state.first { st -> st.blocks[blockId]?.exited == true }
            }
            if (exited == null) {
                throw IOException("上传落盘超时，请重试")
            }
            remotePath
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { host.closeWindow(sessionId, windowId) }
        }
    }

    /** Reads up to [buf].size bytes so intermediate chunks remain multiples of 3 bytes until EOF. */
    private fun readFullChunk(input: java.io.InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun queryMeta(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
        var name = "upload.bin"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
        if (size < 0) {
            size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L }.getOrDefault(0L)
        }
        return name to size
    }

    internal fun buildRemoteFilename(rawName: String, now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
        val safe = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifEmpty { "file.bin" }.take(64)
        return "${stamp}_$safe"
    }

    internal fun buildHeaderCommand(remotePath: String, marker: String): String {
        val escapedPath = remotePath.replace("'", "'\\''")
        // exec /bin/sh bypasses interactive zsh zle/syntax-highlighting overhead, reads base64
        // lines until [marker], decodes to [remotePath], and exits immediately (firing child_exited).
        return "stty -echo 2>/dev/null; exec /bin/sh -c 'mkdir -p \"\$1\" && awk -v m=\"\$2\" '\''{sub(/\\r\$/, \"\")} \$0==m{exit} {print}'\'' | (base64 -d 2>/dev/null || base64 -D) > \"\$3\"' _ '$REMOTE_DIR' '$marker' '$escapedPath'\n"
    }

    internal fun wrapLines(text: String, width: Int): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length + text.length / width + 2)
        var i = 0
        while (i < text.length) {
            val end = minOf(i + width, text.length)
            sb.append(text, i, end).append('\n')
            i = end
        }
        return sb.toString()
    }
}
