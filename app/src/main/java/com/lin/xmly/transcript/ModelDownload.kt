package com.lin.xmly.transcript

import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicInteger

internal const val MODEL_BYTES = 43898754L
private const val PART_BYTES = 4_000_000L
private class NoRange : IOException()

internal suspend fun fetchModel(
    archive: File,
    status: (String) -> Unit,
    url: URL = URL("https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip"),
    size: Long = MODEL_BYTES,
    checkNetwork: () -> Unit = {},
) = withContext(Dispatchers.IO) {
    checkNetwork()
    val prefix = archive.length()
    val parts = File(archive.parentFile, "${archive.name}.parts")
    check(parts.mkdirs() || parts.isDirectory)
    val starts = (prefix until size step PART_BYTES).toList()
    fun part(start: Long) = File(parts, start.toString())
    fun limit(start: Long) = minOf(size, start + PART_BYTES)
    val total = AtomicLong(prefix + starts.sumOf {
        if (part(it).length() > limit(it) - it) check(part(it).delete())
        part(it).length()
    })
    val percent = AtomicInteger(-1)
    val lastCheck = AtomicLong(System.nanoTime())
    fun report(n: Long) {
        val previous = lastCheck.get()
        val nanos = System.nanoTime()
        if (nanos - previous > 1_000_000_000 && lastCheck.compareAndSet(previous, nanos)) checkNetwork()
        val now = total.addAndGet(n)
        val current = (now * 100 / size).toInt().coerceIn(0, 100)
        if (percent.getAndUpdate { maxOf(it, current) } < current)
            status("下载中文模型  $current%")
    }
    report(0)
    try {
        coroutineScope {
            val dispatcher = Dispatchers.IO.limitedParallelism(6)
            starts.forEach { start ->
                launch(dispatcher) {
                    val file = part(start)
                    val end = limit(start)
                    for (attempt in 0..2) {
                        val offset = start + file.length()
                        if (offset == end) break
                        try {
                            checkNetwork()
                            val ctx = currentCoroutineContext()
                            transfer(url, file, offset, end, size, true) {
                                ctx.ensureActive()
                                report(it)
                            }
                            break
                        } catch (e: IOException) {
                            if (e is NoRange || attempt == 2) throw e
                            delay(350L shl attempt)
                        }
                    }
                }
            }
        }
        // Always assemble into a new file. Interrupted merges keep the old prefix valid.
        val merged = File(parts, "merged")
        merged.outputStream().buffered().use { output ->
            if (prefix > 0) archive.inputStream().use { it.copyTo(output) }
            starts.forEach { start ->
                ensureActive()
                check(part(start).length() == limit(start) - start)
                part(start).inputStream().use { it.copyTo(output) }
            }
        }
        check(merged.length() == size)
        java.nio.file.Files.move(merged.toPath(), archive.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    } catch (_: NoRange) {
        // Some networks strip Range. Never append a full response to a partial file.
        parts.deleteRecursively()
        status("正在使用普通下载")
        for (attempt in 0..2) {
            total.set(0)
            percent.set(-1)
            checkNetwork()
            try {
                transfer(url, archive, 0, size, size, false) {
                    ensureActive()
                    report(it)
                }
                break
            } catch (e: IOException) {
                if (attempt == 2) throw e
                delay(500L shl attempt)
            }
        }
    }
    parts.deleteRecursively()
    Unit
}

private fun transfer(
    url: URL, target: File, start: Long, end: Long, size: Long,
    ranged: Boolean, progress: (Long) -> Unit,
) {
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (ranged) connection.setRequestProperty("Range", "bytes=$start-${end - 1}")
        val code = connection.responseCode
        if (ranged && code in listOf(200, 416)) throw NoRange()
        if (code != (if (ranged) 206 else 200)) throw IOException("Model HTTP $code")
        if (ranged && connection.getHeaderField("Content-Range") != "bytes $start-${end - 1}/$size")
            throw NoRange()
        connection.inputStream.use { input ->
            java.io.FileOutputStream(target, ranged).use { output ->
                val buffer = ByteArray(65536)
                var left = end - start
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n < 0) throw IOException("Incomplete model")
                    output.write(buffer, 0, n)
                    left -= n
                    progress(n.toLong())
                }
            }
        }
    } finally {
        connection.disconnect()
    }
}
