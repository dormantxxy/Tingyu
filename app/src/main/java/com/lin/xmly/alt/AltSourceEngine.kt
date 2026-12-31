package com.lin.xmly.alt

import android.content.Context
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import com.lin.xmly.alt.crypto.CryptoOps
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.util.Base64
import java.util.concurrent.Executors

/**
 * 备用音源沙箱：在 QuickJS 里跑 Timbre 的 .jdr 接口源脚本，
 * 让听屿能播放喜马拉雅账号无权限的付费/VIP 集。
 *
 * 内置两个源：
 * - fanqie_pro（番茄畅听）：无登录、无频控，主力源
 * - l（懒人听书）：降级源，同 IP 30 秒只能取一次音频
 *
 * 宿主绑定与 Timbre 的 JsSourceEngine 完全对齐（prelude.js 也直接取自 Timbre），
 * 这样源脚本里的字节系签名头（x-ladon / x-argus）由脚本自己计算，
 * 平台改版时只需替换 assets 里的脚本，不用重翻签名算法。
 */
class AltSourceEngine private constructor(
    private val quickJs: QuickJs,
    private val dispatcher: CoroutineDispatcher,
) : Closeable {

    /** 统一的三阶段调用，sourceId 与脚本 registerSource 的 id 一致。 */
    suspend fun invokeStage(
        sourceId: String,
        stage: String,
        params: String,
    ): String = withContext(dispatcher) {
        quickJs.evaluate<String>("await __invoke(${jsString(sourceId)}, ${jsString(stage)}, ${jsString(params)})")
    }

    override fun close() {
        runCatching { quickJs.close() }
    }

    companion object {
        private const val FANQIE_ASSET = "fanqie.js"
        private const val FANQIE_ID = "fanqie_pro"
        private val EXTRA_SOURCES = listOf("lanren.js" to "l")
        private const val PRELUDE_ASSET = "prelude.js"
        private const val MEMORY_LIMIT = 96L * 1024 * 1024

        @Volatile
        private var instance: AltSourceEngine? = null
        private val initLock = Mutex()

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
            val http = OkHttpSandboxHttp(OkHttpClient())
            withContext(dispatcher) {
                defineBindings(quickJs, http)
                quickJs.evaluate<Unit>(readAsset(context, PRELUDE_ASSET), PRELUDE_ASSET)
                android.util.Log.d("AltSource", "prelude 加载完成")
                // 每个源运行在独立的作用域里：包一层 IIFE，避免多个脚本的顶层变量互相污染，
                // 同时在注册时把源对象收进 prelude 的 __sources 表。
                for ((asset, expectedId) in listOf(FANQIE_ASSET to FANQIE_ID) + EXTRA_SOURCES) {
                    val source = readAsset(context, asset)
                    quickJs.evaluate<Unit>(
                        "(function(){\n$source\n})();\nundefined;",
                        asset,
                    )
                    val info = quickJs.evaluate<String?>("__sourceInfo('$expectedId')")
                        ?: throw IllegalStateException("备用音源 $asset 未注册 $expectedId")
                    android.util.Log.d("AltSource", "源 $asset 注册检查: $info")
                    if (JSONObject(info).optString("id") != expectedId) {
                        throw IllegalStateException("备用音源 $asset 注册 id 不匹配")
                    }
                }
            }
            return AltSourceEngine(quickJs, dispatcher)
        }

        private fun readAsset(context: Context, name: String): String =
            context.assets.open(name).use { it.readBytes().toString(Charsets.UTF_8) }

        /** 与 Timbre JsSourceEngine.defineBindings 完全一致的宿主能力。 */
        private fun defineBindings(quickJs: QuickJs, http: OkHttpSandboxHttp) {
            quickJs.function("__md5Hex") { args -> CryptoOps.md5Hex(args.string(0)) }
            quickJs.function("__sha256Hex") { args -> CryptoOps.sha256Hex(args.string(0)) }
            quickJs.function("__hmacSha256Hex") { args ->
                CryptoOps.hmacSha256Hex(args.string(0), args.string(1))
            }
            quickJs.function("__aesEcbEncryptB64") { args ->
                b64(CryptoOps.aesEcbEncrypt(unb64(args.string(0)), unb64(args.string(1))))
            }
            quickJs.function("__aesEcbDecryptB64") { args ->
                b64(CryptoOps.aesEcbDecrypt(unb64(args.string(0)), unb64(args.string(1))))
            }
            quickJs.function("__aesCbcEncryptB64") { args ->
                b64(CryptoOps.aesCbcEncrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2))))
            }
            quickJs.function("__aesCbcDecryptB64") { args ->
                b64(CryptoOps.aesCbcDecrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2))))
            }
            quickJs.function("__rsaEncryptB64") { args ->
                b64(CryptoOps.rsaEncryptNoPadding(
                    unb64(args.string(0)), args.string(1), args.string(2),
                ))
            }
            quickJs.function("__aesGcmEncryptB64") { args ->
                b64(CryptoOps.aesGcmEncrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2)), null))
            }
            quickJs.function("__aesGcmDecryptB64") { args ->
                b64(CryptoOps.aesGcmDecrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2)), null))
            }
            quickJs.function("__chacha20Poly1305EncryptB64") { args ->
                b64(CryptoOps.chacha20Encrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2)), null))
            }
            quickJs.function("__chacha20Poly1305DecryptB64") { args ->
                b64(CryptoOps.chacha20Decrypt(unb64(args.string(0)), unb64(args.string(1)), unb64(args.string(2)), null))
            }
            quickJs.function("__sm4EcbEncryptB64") { args ->
                b64(CryptoOps.sm4EcbEncrypt(unb64(args.string(0)), unb64(args.string(1))))
            }
            quickJs.function("__sm4EcbDecryptB64") { args ->
                b64(CryptoOps.sm4EcbDecrypt(unb64(args.string(0)), unb64(args.string(1))))
            }
            quickJs.function("__randomBytesB64") { args ->
                b64(CryptoOps.randomBytes(args.int(0)))
            }
            quickJs.function("__timestamp") { _ -> System.currentTimeMillis() / 1000 }
            quickJs.function("__timestampMs") { _ -> System.currentTimeMillis() }
            quickJs.function("__urlEncode") { args -> CryptoOps.urlEncode(args.string(0)) }
            quickJs.function("__urlDecode") { args -> CryptoOps.urlDecode(args.string(0)) }
            quickJs.function("__log") { args ->
                android.util.Log.d("AltSource", args.string(0))
            }
            quickJs.asyncFunction("__sleep") { args ->
                delay(args.int(0).coerceIn(0, 5000).toLong())
                ""
            }
            quickJs.asyncFunction("__httpRequest") { args ->
                http.request(args.string(0), args.string(1), args.string(2))
            }
        }

        private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

        /** 容忍 URL-safe 字母表与缺省 padding。 */
        private fun unb64(value: String): ByteArray {
            val normalized = value.replace('-', '+').replace('_', '/')
            val padded = when (normalized.length % 4) {
                2 -> "$normalized=="
                3 -> "$normalized="
                else -> normalized
            }
            return Base64.getDecoder().decode(padded)
        }

        private fun Array<Any?>.string(index: Int): String =
            (getOrNull(index) as? String)
                ?: throw IllegalArgumentException("第${index + 1}个参数必须是字符串")

        private fun Array<Any?>.int(index: Int): Int =
            (getOrNull(index) as? Number)?.toInt()
                ?: throw IllegalArgumentException("第${index + 1}个参数必须是数字")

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
