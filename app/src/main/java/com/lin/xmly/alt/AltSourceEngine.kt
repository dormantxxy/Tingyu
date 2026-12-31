package com.lin.xmly.alt

import android.content.Context
import android.util.Base64
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备用音源沙箱：在 QuickJS 里跑 .jdr 接口源脚本（番茄畅听），
 * 让听屿能播放喜马拉雅账号无权限的付费/VIP 集。
 *
 * 为什么用 QuickJS 而不是把接口翻译成 Kotlin：
 * 番茄音频接口带 `x-ladon` / `x-argus` 两个字节系签名头，算法庞大且会随
 * 版本变化；源脚本内部自己算这两个头，跟着脚本升级即可，翻译成 Kotlin
 * 就等于把这个签名算法钉死在包里，平台一改版立刻失效。
 *
 * 沙箱只暴露脚本需要的宿主能力（http / 摘要 / 编码 / AES），
 * 所有跨边界值都是字符串，不依赖 QuickJS 的类型映射。
 */
class AltSourceEngine private constructor(
    private val quickJs: QuickJs,
    private val dispatcher: CoroutineDispatcher,
) : Closeable {

    /** 调用脚本的 search 阶段，返回书目数组。 */
    suspend fun search(keyword: String, page: Int = 1, limit: Int = 20): List<AltBook> {
        val params = JSONObject()
            .put("keyword", keyword)
            .put("page", page)
            .put("limit", limit)
        val raw = invoke("search", params.toString())
        return parseBooks(raw)
    }

    /** 调用 chapters 阶段，返回章节数组（size=0 表示一次拉完）。 */
    suspend fun chapters(bookId: String): List<AltChapter> {
        val params = JSONObject().put("bookId", bookId).put("page", 1).put("size", 0)
        return parseChapters(invoke("chapters", params.toString()))
    }

    /** 调用 audio 阶段，返回可播放直链。 */
    suspend fun audio(bookId: String, chapterId: String, order: Int): String {
        val params = JSONObject()
            .put("bookId", bookId)
            .put("chapterId", chapterId)
            .put("order", order)
        return parseAudio(invoke("audio", params.toString()))
    }

    private suspend fun invoke(stage: String, paramsJson: String): String =
        withContext(dispatcher) {
            quickJs.evaluate("await __invoke(${jsString(stage)}, ${jsString(paramsJson)})")
        }

    override fun close() {
        runCatching { quickJs.close() }
    }

    companion object {
        private const val SCRIPT_ASSET = "fanqie.js"
        private const val PRELUDE_ASSET = "prelude.js"
        private const val MEMORY_LIMIT = 64L * 1024 * 1024

        /** 全局单例：脚本加载一次复用，避免每集都新建沙箱。 */
        @Volatile
        private var instance: AltSourceEngine? = null
        private val initLock = kotlinx.coroutines.sync.Mutex()

        suspend fun get(context: Context): AltSourceEngine {
            instance?.let { return it }
            initLock.lock()
            try {
                instance?.let { return it }
                val created = create(context.applicationContext)
                instance = created
                return created
            } finally {
                initLock.unlock()
            }
        }

        private suspend fun create(context: Context): AltSourceEngine {
            val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "alt-source-js") }
            val dispatcher = executor.asCoroutineDispatcher()
            val quickJs = QuickJs.create(jobDispatcher = dispatcher)
            quickJs.memoryLimit = MEMORY_LIMIT
            withContext(dispatcher) {
                defineBindings(quickJs)
                quickJs.evaluate<Unit>(readAsset(context, PRELUDE_ASSET), PRELUDE_ASSET)
                quickJs.evaluate<Unit>(readAsset(context, SCRIPT_ASSET), SCRIPT_ASSET)
            }
            return AltSourceEngine(quickJs, dispatcher)
        }

        private fun readAsset(context: Context, name: String): String =
            context.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) }

        /** 注册宿主能力：脚本里用 globalThis.__xxx 调用。 */
        private fun defineBindings(quickJs: QuickJs) {
            quickJs.function("__md5Hex") { args ->
                MessageDigest.getInstance("MD5").digest(args.string(0).toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
            quickJs.function("__sha256Hex") { args ->
                MessageDigest.getInstance("SHA-256").digest(args.string(0).toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
            quickJs.function("__hmacSha256Hex") { args ->
                Mac.getInstance("HmacSHA256")
                    .apply { init(SecretKeySpec(args.string(0).toByteArray(), "HmacSHA256")) }
                    .doFinal(args.string(1).toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
            quickJs.function("__aesEcbEncryptB64") { args ->
                val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(unb64(args.string(1)), "AES"))
                b64(cipher.doFinal(unb64(args.string(0))))
            }
            quickJs.function("__aesEcbDecryptB64") { args ->
                val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(unb64(args.string(1)), "AES"))
                b64(cipher.doFinal(unb64(args.string(0))))
            }
            quickJs.function("__aesCbcEncryptB64") { args ->
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(unb64(args.string(1)), "AES"),
                    IvParameterSpec(unb64(args.string(2))),
                )
                b64(cipher.doFinal(unb64(args.string(0))))
            }
            quickJs.function("__aesCbcDecryptB64") { args ->
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(unb64(args.string(1)), "AES"),
                    IvParameterSpec(unb64(args.string(2))),
                )
                b64(cipher.doFinal(unb64(args.string(0))))
            }
            quickJs.function("__log") { args ->
                android.util.Log.d("AltSource", args.string(0))
            }
            quickJs.asyncFunction("__httpRequest") { args ->
                httpRequest(
                    args.string(0),
                    args.string(1),
                    args.string(2),
                    (args.getOrNull(3) as? String).orEmpty(),
                )
            }
        }

        private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

        /** 容忍 URL-safe 字母表与缺省 padding。 */
        private fun unb64(value: String): ByteArray {
            val normalized = value.replace('-', '+').replace('_', '/')
            val padded = when (normalized.length % 4) {
                2 -> "$normalized=="
                3 -> "$normalized="
                else -> normalized
            }
            return Base64.decode(padded, Base64.DEFAULT)
        }

        /** 宿主 HTTP：脚本的 http.get / http.post 最终落到这里。 */
        private fun httpRequest(
            method: String,
            url: String,
            headersJson: String,
            body: String,
        ): String {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
            }
            runCatching {
                JSONObject(headersJson).let { h ->
                    for (k in h.keys()) conn.setRequestProperty(k, h.optString(k))
                }
            }
            if (body.isNotEmpty() && method != "GET") {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > 10 * 1024 * 1024) break
                    out.write(buf, 0, n)
                }
                out.toByteArray().toString(Charsets.UTF_8)
            } ?: ""
            val headers = JSONObject()
            conn.headerFields.forEach { (k, v) ->
                if (k != null && v != null) headers.put(k.lowercase(), v.joinToString(", "))
            }
            conn.disconnect()
            return JSONObject()
                .put("status", code)
                .put("headers", headers)
                .put("body", text)
                .toString()
        }

        private fun Array<Any?>.string(index: Int): String =
            (getOrNull(index) as? String)
                ?: throw IllegalArgumentException("第${index + 1}个参数必须是字符串")

        /** JS 字符串字面量：用 JSON 转义，避免引号/换行破坏表达式。 */
        private fun jsString(s: String): String = JSONObject.quote(s)

        private fun parseBooks(raw: String): List<AltBook> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    add(
                        AltBook(
                            id = id,
                            title = o.optString("bookTitle"),
                            anchor = o.optString("bookAnchor"),
                            image = o.optString("bookImage"),
                            desc = o.optString("bookDesc"),
                            count = o.optString("count").toIntOrNull() ?: 0,
                        )
                    )
                }
            }
        }

        private fun parseChapters(raw: String): List<AltChapter> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("chapter_id")
                    if (id.isBlank()) continue
                    add(
                        AltChapter(
                            id = id,
                            title = o.optString("title"),
                            order = o.optInt("order", i + 1),
                            durationSec = o.optInt("duration", 0),
                        )
                    )
                }
            }
        }

        private fun parseAudio(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                val o = JSONObject(trimmed)
                return o.optString("url").takeIf { it.startsWith("http") }
                    ?: throw IllegalStateException("备用音源未返回音频地址")
            }
            val s = if (trimmed.startsWith("\"")) {
                JSONArray("[$trimmed]").optString(0)
            } else trimmed
            if (!s.startsWith("http")) throw IllegalStateException("备用音源未返回音频地址")
            return s
        }
    }
}

/** 备用音源书目（番茄畅听）。 */
data class AltBook(
    val id: String,
    val title: String,
    val anchor: String,
    val image: String,
    val desc: String,
    val count: Int,
)

/** 备用音源章节。 */
data class AltChapter(
    val id: String,
    val title: String,
    val order: Int,
    val durationSec: Int,
)
