package com.lin.xmly.data

import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal val audioLimitsMb = listOf(0, 256, 512, 1024, 2048, 5120, 10240)
internal const val MIB = 1024L * 1024

internal data class StorageUsage(val audio: Long, val model: Long, val documents: Long) {
    val total get() = audio + model + documents
}

internal class CacheFull : IllegalStateException("已达音频缓存上限，请清理缓存或在设置中提高上限")

// Resolutions and transfers may overlap. A reservation belongs to one attempt,
// never to the track ID (a cancelled track can be queued again immediately).
internal class AudioBudget {
    private var limit = 0L
    private var stored = 0L
    private val pending = mutableMapOf<Long, Long>()

    @Synchronized fun configure(bytes: Long, existing: Long) {
        limit = bytes
        stored = existing
    }

    @Synchronized fun reserve(token: Long, bytes: Long) {
        if (limit > 0 && bytes > limit - stored - (pending.values.sum() - (pending[token] ?: 0L))) {
            throw CacheFull()
        }
        pending[token] = bytes
    }

    @Synchronized fun release(token: Long) {
        pending.remove(token)
    }

    @Synchronized fun commit(token: Long, bytes: Long, publish: () -> Unit) {
        reserve(token, bytes)
        publish()
        pending.remove(token)
        stored += bytes
    }
}

internal class CacheHttpError(val code: Int) : IOException("音频下载失败（HTTP $code）")

internal fun retryableHttp(status: Int) = status == 408 || status == 500 || status in 502..504

internal fun isTemporaryFailure(error: Exception): Boolean = when (error) {
    is CacheHttpError -> retryableHttp(error.code)
    is SocketTimeoutException, is SocketException, is UnknownHostException, is EOFException -> true
    else -> false
}

internal suspend fun <T> retryCacheDownload(
    retryable: (Exception) -> Boolean,
    onRetry: (Int) -> Unit,
    wait: suspend (Long) -> Unit = { delay(it) },
    attempt: suspend () -> T,
): T {
    var retries = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        try {
            return attempt()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e is kotlinx.coroutines.CancellationException || retries >= 2 || !retryable(e)) throw e
            onRetry(++retries)
            wait(if (retries == 1) 1000L else 3000L)
        }
    }
}
