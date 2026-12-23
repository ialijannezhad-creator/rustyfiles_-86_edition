package com.rustyfiles.android

import android.content.ContentResolver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SAF-aware streaming transfer engine.
 *
 * Uses a bounded buffer (never loads a whole file into memory), performs I/O off
 * the main thread, reports progress on the main thread and removes partial output
 * when cancelled or failed. A move deletes the source only after a successful copy.
 */
object FileTransferEngine {
    private const val BUFFER_SIZE = 256 * 1024
    private val worker: ExecutorService = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    data class Progress(
        val fileName: String,
        val bytesCopied: Long,
        val totalBytes: Long,
        val filesCompleted: Int,
        val filesTotal: Int,
        val bytesPerSecond: Long
    ) {
        val fraction: Float
            get() = if (totalBytes <= 0L) 0f else (bytesCopied.toFloat() / totalBytes).coerceIn(0f, 1f)
    }

    data class Result(
        val completed: Int,
        val failed: List<String>,
        val cancelled: Boolean
    )

    class TransferTask internal constructor(
        private val cancelledFlag: AtomicBoolean,
        private val future: Future<*>
    ) {
        fun cancel() {
            cancelledFlag.set(true)
            future.cancel(true)
        }
        val isCancelled: Boolean get() = cancelledFlag.get()
    }

    fun copy(
        resolver: ContentResolver,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        onProgress: (Progress) -> Unit,
        onFinished: (Result) -> Unit
    ): TransferTask = start(resolver, sources, destination, move = false, onProgress, onFinished)

    fun move(
        resolver: ContentResolver,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        onProgress: (Progress) -> Unit,
        onFinished: (Result) -> Unit
    ): TransferTask = start(resolver, sources, destination, move = true, onProgress, onFinished)

    private fun start(
        resolver: ContentResolver,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        move: Boolean,
        onProgress: (Progress) -> Unit,
        onFinished: (Result) -> Unit
    ): TransferTask {
        val cancelled = AtomicBoolean(false)
        val future = worker.submit {
            var completed = 0
            val failed = mutableListOf<String>()
            val totalBytes = sources.sumOf { it.length().coerceAtLeast(0L) }
            var allBytes = 0L
            val startedAt = System.nanoTime()

            for (source in sources) {
                if (cancelled.get() || Thread.currentThread().isInterrupted) break
                val name = source.name ?: "unnamed"
                var output: DocumentFile? = null
                try {
                    if (!source.isFile) throw IOException("Only files can be transferred: $name")
                    if (!destination.isDirectory || !destination.canWrite()) {
                        throw IOException("Destination is not writable")
                    }
                    val mime = resolver.getType(source.uri) ?: "application/octet-stream"
                    output = destination.createFile(mime, name)
                        ?: throw IOException("Could not create destination file: $name")

                    val inputStream = resolver.openInputStream(source.uri)
                        ?: throw IOException("Could not open source: $name")
                    val outputStream = resolver.openOutputStream(output.uri, "w")
                        ?: throw IOException("Could not open destination: $name")

                    inputStream.use { rawIn ->
                        outputStream.use { rawOut ->
                            BufferedInputStream(rawIn, BUFFER_SIZE).use { input ->
                                BufferedOutputStream(rawOut, BUFFER_SIZE).use { out ->
                                    val buffer = ByteArray(BUFFER_SIZE)
                                    var fileBytes = 0L
                                    var lastReport = System.nanoTime()
                                    while (true) {
                                        if (cancelled.get() || Thread.currentThread().isInterrupted) {
                                            throw TransferCancelledException()
                                        }
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        out.write(buffer, 0, count)
                                        fileBytes += count
                                        val now = System.nanoTime()
                                        if (now - lastReport >= 150_000_000L) {
                                            val elapsed = ((now - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                                            val progress = Progress(name, allBytes + fileBytes, totalBytes, completed, sources.size,
                                                ((allBytes + fileBytes) / elapsed).toLong())
                                            main.post { onProgress(progress) }
                                            lastReport = now
                                        }
                                    }
                                    out.flush()
                                    allBytes += fileBytes
                                }
                            }
                        }
                    }

                    if (move && !source.delete()) {
                        throw IOException("Copied, but source could not be deleted: $name")
                    }
                    completed++
                    val elapsed = ((System.nanoTime() - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val progress = Progress(name, allBytes, totalBytes, completed, sources.size,
                        (allBytes / elapsed).toLong())
                    main.post { onProgress(progress) }
                } catch (_: TransferCancelledException) {
                    output?.delete()
                    break
                } catch (e: Exception) {
                    output?.delete()
                    failed += "$name: ${e.message ?: "transfer failed"}"
                }
            }

            val result = Result(completed, failed, cancelled.get() || Thread.currentThread().isInterrupted)
            main.post { onFinished(result) }
        }
        return TransferTask(cancelled, future)
    }

    private class TransferCancelledException : IOException("Transfer cancelled")
}
