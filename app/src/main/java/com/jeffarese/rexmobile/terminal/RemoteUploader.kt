package com.jeffarese.rexmobile.terminal

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.jeffarese.rexmobile.model.HostConnection
import com.jeffarese.rexmobile.rex.BYTES_SUBPROTOCOL
import com.jeffarese.rexmobile.rex.ControlConnection
import com.jeffarese.rexmobile.rex.DataHandshake
import com.jeffarese.rexmobile.rex.RexJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class UploadProgress(
    val fileName: String,
    val sentBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float get() = if (totalBytes > 0) (sentBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

@Serializable
private data class UploadBeginResult(
    val ticket: String = "",
)

/**
 * Uploads any local Android content [Uri] (image, video, or arbitrary file) to the remote Rex host
 * over Rex's native `com.superlogical.terminal.upload_begin` + `rex.data.bytes.v1` binary WebSocket
 * stream. Once the upload completes, Rex Server saves the file on the remote host and pastes its
 * path directly into the terminal.
 */
object RemoteUploader {
    const val REMOTE_DIR = "/tmp/chompy-uploads"
    private const val CHUNK_BYTES = 64 * 1024
    private const val MAX_QUEUED_BYTES = 512L * 1024
    const val MAX_RECOMMENDED_BYTES = 100L * 1024 * 1024 // 100 MB cap

    suspend fun upload(
        context: Context,
        http: OkHttpClient,
        uri: Uri,
        host: HostConnection,
        sessionId: String,
        blockId: String,
        onProgress: (UploadProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val rawName = queryDisplayName(context, uri)
        val safeName = sanitizeFilename(rawName)

        // Stage locally first so we always know the exact byte length required by upload_begin
        // (some Android content providers report size = -1 or inaccurate metadata).
        val stageDir = File(context.cacheDir, "rex-uploads").apply { mkdirs() }
        val tempFile = File(stageDir, "${System.currentTimeMillis()}_$safeName")
        try {
            val exactSize = stageToTempFile(context, uri, tempFile)
            if (exactSize <= 0L) throw IOException("所选文件为空")
            if (exactSize > MAX_RECOMMENDED_BYTES) {
                throw IOException("文件过大（${RemoteFiles.formatBytes(exactSize)}），上限 100 MB")
            }

            onProgress(UploadProgress(safeName, 0L, exactSize))

            val ref = "upload:${UUID.randomUUID().toString().lowercase(Locale.US)}"
            val raw = host.blockMethod(
                sessionId,
                blockId,
                "upload_begin",
                buildJsonObject {
                    put("ref", ref)
                    put("name", safeName)
                    put("size", exactSize)
                },
                timeoutMs = 20_000L,
            )
            val ticket = RexJson.decodeFromJsonElement<UploadBeginResult>(raw).ticket
            if (ticket.isBlank()) throw IOException("服务端未返回上传凭据")

            val hello = DataHandshake.hello(ticket)
            val wsClient = if (http.pingIntervalMillis == 0) http
            else http.newBuilder().pingInterval(0, TimeUnit.SECONDS).build()

            val request = Request.Builder()
                .url("${ControlConnection.toWs(host.config.url)}/api/data")
                .header("Sec-WebSocket-Protocol", BYTES_SUBPROTOCOL)
                .build()

            val welcomed = CompletableDeferred<Unit>()
            val completed = CompletableDeferred<Unit>()

            val socket = wsClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(hello.toByteString())
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (welcomed.isCompleted) return
                    when (val reply = DataHandshake.decode(bytes.toByteArray())) {
                        null -> return
                        is DataHandshake.Reject -> {
                            val detail = DataHandshake.rejectReasons[reply.reason] ?: "rejected (${reply.reason})"
                            val err = IOException("上传被拒绝：$detail")
                            welcomed.completeExceptionally(err)
                            completed.completeExceptionally(err)
                            webSocket.close(1000, null)
                        }
                        is DataHandshake.Welcome -> {
                            welcomed.complete(Unit)
                        }
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    if (code == 1000) {
                        completed.complete(Unit)
                    } else {
                        val err = IOException(reason.ifBlank { "上传失败 ($code)" })
                        welcomed.completeExceptionally(err)
                        completed.completeExceptionally(err)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (code == 1000) {
                        completed.complete(Unit)
                    } else {
                        val err = IOException(reason.ifBlank { "上传失败 ($code)" })
                        welcomed.completeExceptionally(err)
                        completed.completeExceptionally(err)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    welcomed.completeExceptionally(t)
                    completed.completeExceptionally(t)
                }
            })

            try {
                welcomed.await()
                var sent = 0L
                val buf = ByteArray(CHUNK_BYTES)
                FileInputStream(tempFile).use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        while (socket.queueSize() > MAX_QUEUED_BYTES && !completed.isCompleted) {
                            delay(10)
                        }
                        if (completed.isCompleted) break
                        if (!socket.send(buf.toByteString(0, n))) {
                            throw IOException("上传连接已断开")
                        }
                        sent += n
                        onProgress(UploadProgress(safeName, sent, exactSize))
                    }
                }
                // 0-length binary frame signals EOF / half-close on rex.data.bytes.v1.
                socket.send(ByteString.EMPTY)
                completed.await()
                safeName
            } catch (e: CancellationException) {
                socket.close(1000, "cancelled")
                throw e
            } catch (e: Exception) {
                socket.close(1000, "failed")
                throw e
            }
        } finally {
            tempFile.delete()
        }
    }

    private fun stageToTempFile(context: Context, uri: Uri, dest: File): Long {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
        var total = 0L
        input.use { src ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_RECOMMENDED_BYTES) {
                        throw IOException("文件超过 100 MB 上限")
                    }
                    out.write(buf, 0, n)
                }
                out.flush()
            }
        }
        return total
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return "upload.bin"
    }

    internal fun sanitizeFilename(rawName: String): String =
        rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\p{Cntrl}]"), "")
            .trim()
            .ifEmpty { "file.bin" }
            .take(120)
}
