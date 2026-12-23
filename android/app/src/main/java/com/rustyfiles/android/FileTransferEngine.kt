package com.rustyfiles.android

import android.content.ContentResolver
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
 * Bounded-memory SAF transfer engine. Files and directory trees are streamed on
 * background workers; progress is posted to the main thread and cancellation
 * removes the incomplete destination tree.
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

    data class Result(val completed: Int, val failed: List<String>, val cancelled: Boolean)

    class TransferTask internal constructor(
        private val cancelledFlag: AtomicBoolean,
        private val started: AtomicBoolean,
        private val future: Future<*>
    ) {
        fun cancel() {
            cancelledFlag.set(true)
            if (started.get()) future.cancel(true)
        }
        val isCancelled: Boolean get() = cancelledFlag.get()
    }

    fun copy(resolver: ContentResolver, sources: List<DocumentFile>, destination: DocumentFile,
             onProgress: (Progress) -> Unit, onFinished: (Result) -> Unit): TransferTask =
        start(resolver, sources, destination, false, onProgress, onFinished)

    fun move(resolver: ContentResolver, sources: List<DocumentFile>, destination: DocumentFile,
             onProgress: (Progress) -> Unit, onFinished: (Result) -> Unit): TransferTask =
        start(resolver, sources, destination, true, onProgress, onFinished)

    private data class Counter(var bytes: Long = 0L, var files: Int = 0, var lastReport: Long = 0L)

    private fun start(
        resolver: ContentResolver,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        move: Boolean,
        onProgress: (Progress) -> Unit,
        onFinished: (Result) -> Unit
    ): TransferTask {
        val cancelled = AtomicBoolean(false)
        val started = AtomicBoolean(false)
        val future = worker.submit {
            started.set(true)
            var completed = 0
            val failed = mutableListOf<String>()
            val totalBytes = sources.sumOf { measureBytes(it) }
            val totalFiles = sources.sumOf { measureFiles(it) }
            val counter = Counter(lastReport = System.nanoTime())
            val startedAt = System.nanoTime()

            for (source in sources) {
                if (cancelled.get() || Thread.currentThread().isInterrupted) break
                val name = source.name ?: "unnamed"
                var output: DocumentFile? = null
                try {
                    if (!destination.isDirectory || !destination.canWrite()) {
                        throw IOException("Destination is not writable")
                    }
                    output = copyNode(resolver, source, destination, cancelled, counter, totalBytes, totalFiles, startedAt, onProgress)
                    checkCancelled(cancelled)
                    if (move && !source.delete()) throw IOException("Copied, but source could not be deleted: " + name)
                    completed++
                } catch (_: TransferCancelledException) {
                    output?.delete()
                    break
                } catch (e: Exception) {
                    output?.delete()
                    failed.add(name + ": " + (e.message ?: "transfer failed"))
                }
            }

            val result = Result(completed, failed, cancelled.get() || Thread.currentThread().isInterrupted)
            main.post { onFinished(result) }
        }
        return TransferTask(cancelled, started, future)
    }

    private fun measureBytes(node: DocumentFile): Long {
        if (node.isFile) return node.length().coerceAtLeast(0L)
        if (!node.isDirectory) return 0L
        return try { node.listFiles().sumOf { measureBytes(it) } } catch (_: Exception) { 0L }
    }

    private fun measureFiles(node: DocumentFile): Int {
        if (node.isFile) return 1
        if (!node.isDirectory) return 0
        return try { node.listFiles().sumOf { measureFiles(it) } } catch (_: Exception) { 0 }
    }

    private fun checkCancelled(cancelled: AtomicBoolean) {
        if (cancelled.get() || Thread.currentThread().isInterrupted) throw TransferCancelledException()
    }

    private fun uniqueName(parent: DocumentFile, original: String): String {
        if (parent.findFile(original) == null) return original
        val dot = original.lastIndexOf('.')
        val stem = if (dot > 0) original.substring(0, dot) else original
        val extension = if (dot > 0) original.substring(dot) else ""
        var index = 2
        while (parent.findFile(stem + " (" + index + ")" + extension) != null) index++
        return stem + " (" + index + ")" + extension
    }

    private fun copyNode(
        resolver: ContentResolver,
        source: DocumentFile,
        parent: DocumentFile,
        cancelled: AtomicBoolean,
        counter: Counter,
        totalBytes: Long,
        totalFiles: Int,
        startedAt: Long,
        onProgress: (Progress) -> Unit
    ): DocumentFile {
        checkCancelled(cancelled)
        val originalName = source.name ?: "unnamed"
        val name = uniqueName(parent, originalName)

        if (source.isDirectory) {
            val directory = parent.createDirectory(name) ?: throw IOException("Could not create folder: " + name)
            try {
                for (child in source.listFiles()) {
                    checkCancelled(cancelled)
                    copyNode(resolver, child, directory, cancelled, counter, totalBytes, totalFiles, startedAt, onProgress)
                }
                return directory
            } catch (e: Exception) {
                directory.delete()
                throw e
            }
        }

        if (!source.isFile) throw IOException("Unsupported storage item: " + name)
        val mime = resolver.getType(source.uri) ?: "application/octet-stream"
        val output = parent.createFile(mime, name) ?: throw IOException("Could not create file: " + name)
        try {
            val rawInput = resolver.openInputStream(source.uri) ?: throw IOException("Could not open source: " + name)
            val rawOutput = resolver.openOutputStream(output.uri, "w") ?: throw IOException("Could not open destination: " + name)
            BufferedInputStream(rawInput, BUFFER_SIZE).use { input ->
                BufferedOutputStream(rawOutput, BUFFER_SIZE).use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        checkCancelled(cancelled)
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        counter.bytes += count
                        val now = System.nanoTime()
                        if (now - counter.lastReport >= 120_000_000L) {
                            val elapsed = ((now - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                            val p = Progress(name, counter.bytes, totalBytes, counter.files, totalFiles, (counter.bytes / elapsed).toLong())
                            main.post { onProgress(p) }
                            counter.lastReport = now
                        }
                    }
                    out.flush()
                }
            }
            counter.files++
            val elapsed = ((System.nanoTime() - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
            val p = Progress(name, counter.bytes, totalBytes, counter.files, totalFiles, (counter.bytes / elapsed).toLong())
            main.post { onProgress(p) }
            return output
        } catch (e: Exception) {
            output.delete()
            throw e
        }
    }

    private class TransferCancelledException : IOException("Transfer cancelled")
}
