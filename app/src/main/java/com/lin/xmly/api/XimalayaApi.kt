package com.lin.xmly.api

import com.lin.xmly.feedback.DiagnosticsLog
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * 喜马拉雅网页端接口层（个人学习测试，只访问用户账号有权使用的内容）。
 *
 * 2026-12-26 实测修正：
 * - 搜索必须走 /revision/search?device=web；旧 /search/main 会被风控。
 * - 曲目走网页播放器 /revision/play/v1/show?ptype=0，并带现行 xm-sign；
 *   旧 /revision/play/album 未登录返回空数组。
 * - 播放地址走 baseInfo（device=web、不带 xm-sign；带签名或 device=www2
 *   会换一套加密/直接报繁忙）。playUrlList[].url 是 AES-128-ECB 加密串，
 *   不是明文地址，必须解密后才是带 sign 的 CDN 地址；服务端按账号权限
 *   决定 isAuthorized 与是否只给 _preview_ 试听片段，解密不绕过付费墙。
 *   免费集另有 m.ximalaya.com/tracks/{id}.json 明文地址作兜底。
 * - 扫码登录、当前用户、订阅、喜欢、关注均走网页端同款接口。
 * - 云端收听历史走 /revision/track/history/listen（2026-12-26 实测：
 *   未登录 ret=401 need login，带扫码 Cookie 可读今天/昨天/更早分组
 *   与 breakSecond 云端断点；只读）。
 *   回写调查（2026-12-26）：网页端无历史上报接口，同路径 POST/PUT
 *   及 update/report 等变体均 404，历史由官方 App 私有签名接口写入；
 *   伪造 App 签名有账号风控风险，不做。详见 README「断点云端回写调查」。
 *   本机播放另由 HistoryStore 保存断点。
 */
class XimalayaApi(
    private val cookieProvider: () -> String?,
    /** 设置页音质偏好：只决定下发地址的挑选顺序，不绕过账号权限。 */
    private val qualityProvider: () -> com.lin.xmly.data.AudioQuality =
        { com.lin.xmly.data.AudioQuality.HIGH },
) {

    suspend fun searchAlbums(keyword: String, page: Int = 1, rows: Int = 30): List<Album> {
        val kw = URLEncoder.encode(keyword.trim(), "UTF-8")
        val json = getJson(
            "$BASE/revision/search?core=album&kw=$kw&page=$page&rows=$rows" +
                "&spellchecker=true&condition=relation&device=web",
            referer = "$BASE/search/$kw",
        )
        checkRet(json, "搜索")
        val data = json.optJSONObject("data")
        if (data?.optString("reason") == "risk invalid") {
            throw ApiException("搜索被平台风控拦住了。先扫码登录，或稍后再试", 429)
        }
        val docs = data?.optJSONObject("result")?.optJSONObject("response")?.optJSONArray("docs")
            ?: data?.optJSONObject("album")?.optJSONArray("docs")
            ?: data?.optJSONArray("docs")
            ?: throw ApiException("搜索结果异常，平台接口可能已变更。稍后再试")
        return buildList {
            for (i in 0 until docs.length()) {
                val o = docs.optJSONObject(i) ?: continue
                add(
                    Album(
                        id = o.optLong("id", o.optLong("albumId")),
                        title = cleanText(firstNonBlank(o, "title", "albumTitle").orEmpty()),
                        coverUrl = extractCoverUrl(o),
                        anchorName = firstNonBlank(o, "nickname", "anchorName"),
                        intro = stripHtml(firstNonBlank(o, "intro", "shortIntro").orEmpty()),
                        playCount = o.optLong("play", o.optLong("playCount")),
                        trackCount = o.optInt("tracks", o.optInt("trackCount")),
                        isPaid = o.optBoolean("is_paid", o.optBoolean("isPaid", false)),
                        anchorUid = o.optLong("uid", o.optLong("anchorId")),
                    )
                )
            }
        }.filter { it.id > 0 && it.title.isNotBlank() }
    }

    // ---- 首页真推荐流 / 真分类（2026-12-26 实测匿名可通）----
    // 旧首页是写死示例专辑 + 频道词搜索；现在走官网同款接口：
    // guessYouLike（带登录 Cookie 时按账号口味推）、allCategory、
    // category/v2/albums（sort=1 官网默认排序）。

    /** 猜你喜欢推荐流。登录后带 Cookie，服务端按账号历史个性化。 */
    suspend fun recommendedAlbums(page: Int = 1, pageSize: Int = 30): List<Album> {
        val json = getJson(
            "$BASE/revision/explore/guessYouLike?page=$page&pageSize=$pageSize",
            referer = "$BASE/",
        )
        checkRet(json, "加载推荐")
        val arr = json.optJSONObject("data")?.optJSONArray("recommendInfoList")
            ?: throw ApiException("推荐加载异常，平台接口可能已变更。稍后再试")
        return parseExploreAlbums(arr)
    }

    /** 官网首页分类推荐卡（getRecommend）：guessYouLike 空/失败时的真数据兜底。 */
    suspend fun exploreRecommendAlbums(): List<Album> {
        val json = getJson("$BASE/revision/explore/v2/getRecommend", referer = "$BASE/")
        checkRet(json, "加载推荐")
        val cards = json.optJSONObject("data")?.optJSONArray("cards")
            ?: throw ApiException("推荐加载异常，平台接口可能已变更。稍后再试")
        val all = mutableListOf<Album>()
        for (i in 0 until cards.length()) {
            val list = cards.optJSONObject(i)?.optJSONArray("albumList") ?: continue
            all += parseExploreAlbums(list)
        }
        return all.distinctBy { it.id }
    }

    /** 官网全部一级分类，按 orderNum 排，只留 isDisplay 的。 */
    suspend fun categories(): List<Category> {
        val json = getJson("$BASE/revision/category/v2/allCategory", referer = "$BASE/category/")
        checkRet(json, "加载分类")
        val arr = json.optJSONObject("data")?.optJSONArray("categories")
            ?: throw ApiException("分类加载异常，平台接口可能已变更。稍后再试")
        return parseCategories(arr)
    }

    /** 真分类专辑列表（官网分类页同款，sort=1 默认排序）。 */
    suspend fun categoryAlbums(
        categoryId: Long,
        page: Int = 1,
        pageSize: Int = 30,
        sort: Int = 1,
    ): List<Album> {
        val json = getJson(
            "$BASE/revision/category/v2/albums?pageNum=$page&pageSize=$pageSize" +
                "&sort=$sort&categoryId=$categoryId",
            referer = "$BASE/category/",
        )
        checkRet(json, "加载分类专辑")
        val arr = json.optJSONObject("data")?.optJSONArray("albums")
            ?: throw ApiException("分类专辑加载异常，平台接口可能已变更。稍后再试")
        return parseExploreAlbums(arr)
    }

    internal fun parseCategories(arr: JSONArray): List<Category> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optBoolean("isDisplay", true)) continue
            val title = cleanText(o.optString("title"))
            val id = o.optLong("id")
            if (id <= 0 || title.isBlank()) continue
            add(Category(id, title, o.optString("name"), o.optInt("orderNum", Int.MAX_VALUE)))
        }
    }.distinctBy { it.id }.sortedBy { it.orderNum }

    /** guessYouLike / getRecommend / category albums 三处专辑字段同构。 */
    internal fun parseExploreAlbums(arr: JSONArray): List<Album> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("isDeleted", false)) continue
            add(
                Album(
                    id = o.optLong("albumId", o.optLong("id")),
                    title = cleanText(firstNonBlank(o, "albumTitle", "title").orEmpty()),
                    coverUrl = extractCoverUrl(o),
                    anchorName = firstNonBlank(o, "albumUserNickName", "anchorName", "nickname"),
                    intro = stripHtml(o.optString("intro")),
                    playCount = o.optLong("albumPlayCount", o.optLong("playCount")),
                    trackCount = o.optInt("albumTrackCount", o.optInt("trackCount")),
                    isPaid = o.optBoolean("isPaid", false),
                    anchorUid = o.optLong("anchorId"),
                )
            )
        }
    }.filter { it.id > 0 && it.title.isNotBlank() }.distinctBy { it.id }

    suspend fun albumDetail(albumId: Long): Album {
        val json = getJson("$BASE/revision/album?albumId=$albumId", referer = "$BASE/album/$albumId")
        checkRet(json, "打开专辑")
        val data = json.optJSONObject("data") ?: throw ApiException("专辑详情为空，可能已下架")
        val main = data.optJSONObject("mainInfo") ?: throw ApiException("专辑详情为空，可能已下架")
        val anchor = data.optJSONObject("anchorInfo")
        return Album(
            id = albumId,
            title = cleanText(main.optString("albumTitle")),
            coverUrl = extractCoverUrl(main),
            anchorName = anchor?.optString("anchorName")?.ifBlank { null },
            intro = stripHtml(main.optString("shortIntro").ifBlank { main.optString("richIntro") }),
            playCount = main.optLong("playCount"),
            trackCount = main.optInt("trackCount"),
            isPaid = main.optBoolean("isPaid", false),
            anchorUid = anchor?.optLong("anchorId", anchor.optLong("uid")) ?: 0,
        )
    }

    suspend fun albumTracks(
        albumId: Long,
        page: Int = 1,
        pageSize: Int = 100,
        sortAsc: Boolean = true,
    ): List<Track> {
        val sort = if (sortAsc) 0 else 1
        val json = getJson(
            "$BASE/revision/play/v1/show?id=$albumId&num=$page&sort=$sort&size=$pageSize&ptype=0",
            referer = "$BASE/album/$albumId",
            signed = true,
        )
        checkRet(json, "加载曲目")
        val arr = json.optJSONObject("data")?.optJSONArray("tracksAudioPlay")
            ?: throw ApiException("曲目列表异常，平台接口可能已变更。稍后再试")
        return parseShowTracks(arr, albumId)
    }

    suspend fun resolvePlayUrl(track: Track): String {
        // 列表自带 src 码率未知，不能抢在音质挑选前面（省流量档会被绕过）；
        // 只在 baseInfo 与 m 站都失败时作最后兜底，见函数末尾。

        var baseInfoError: ApiException? = null
        try {
            return resolveFromBaseInfo(track)
        } catch (e: ApiException) {
            baseInfoError = e
            // 试听/地区/下架是明确结论，不再拿免费接口碰运气掩盖原因。
            if (e.ret == RET_PREVIEW_ONLY || e.ret == 927 || e.ret == 924) throw e
        }

        // 免费集兜底：m 站明文地址。
        try {
            val json = getJson(
                "https://m.ximalaya.com/tracks/${track.id}.json",
                referer = "https://m.ximalaya.com/sound/${track.id}",
                sendCookie = false,
            )
            val ret = json.optInt("ret", 0)
            if (ret != 0 && ret != 200) throw humanError(ret, json.optString("msg"), "播放")
            when (qualityProvider()) {
                com.lin.xmly.data.AudioQuality.DATA_SAVER ->
                    listOf("play_path_32", "play_path_64", "play_path")
                else -> listOf("play_path_64", "play_path_32", "play_path")
            }
                .firstNotNullOfOrNull { key -> json.optString(key).takeIf { isPlainAudioUrl(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }?.let { return it }

        track.playUrl?.takeIf { isPlainAudioUrl(it) }?.let { return it }
        throw baseInfoError
    }

    private suspend fun resolveFromBaseInfo(track: Track): String {
        val now = System.currentTimeMillis()
        // device=web 且不带 xm-sign：网页播放器同款。带签名会 ret=1001，
        // device=www2 给的是另一套加密，公开的网页端密钥解不开。
        val json = getJson(
            "$BASE/mobile-playpage/track/v3/baseInfo/$now?device=web&trackId=${track.id}&trackQualityLevel=1",
            referer = "$BASE/sound/${track.id}",
        )
        val ret = json.optInt("ret", -1)
        if (ret != 0) throw humanError(ret, json.optString("msg"), "播放")
        val info = json.optJSONObject("trackInfo")
            ?: throw ApiException("这一集没有可播放地址，可能已下架")
        val list = info.optJSONArray("playUrlList")
        if (list == null || list.length() == 0) {
            throw ApiException(
                if (cookieProvider().isNullOrBlank()) {
                    "这一集需要登录后播放。去「我的」扫码登录再试"
                } else {
                    "这一集没有可播放地址，可能是付费/VIP 内容且当前账号未购买，或已下架"
                }
            )
        }
        val items = buildList {
            for (i in 0 until list.length()) list.optJSONObject(i)?.let { add(it) }
        }
        // 按 type 里的数字码率排序（M4A_128/MP3_64…），未知新类型
        // 也能按码率落位，不再一律排到 24k 后面选错档。
        fun bitrate(item: JSONObject): Int =
            Regex("(\\d+)").find(item.optString("type"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val sorted = when (qualityProvider()) {
            com.lin.xmly.data.AudioQuality.HIGH ->
                items.sortedByDescending { bitrate(it) }
            com.lin.xmly.data.AudioQuality.DATA_SAVER ->
                items.sortedBy { bitrate(it) }
            com.lin.xmly.data.AudioQuality.STANDARD ->
                items.sortedBy { kotlin.math.abs(bitrate(it) - 64) }
        }
        var sawPreview = false
        for (item in sorted) {
            val raw = item.optString("url")
            val plain = if (isPlainAudioUrl(raw)) raw else decryptPlayUrl(raw)
            if (plain == null || !isPlainAudioUrl(plain)) continue
            if (plain.contains("_preview_")) { sawPreview = true; continue }
            return plain
        }
        if (sawPreview || !info.optBoolean("isAuthorized", false)) {
            throw ApiException(
                if (cookieProvider().isNullOrBlank()) {
                    "这一集是付费/VIP 内容，先去「我的」扫码登录再试"
                } else {
                    "这一集只能试听，当前账号未购买或 VIP 未覆盖这一集"
                },
                RET_PREVIEW_ONLY,
            )
        }
        throw ApiException("播放地址解密失败，平台接口可能已变更。稍后再试")
    }

    private fun isPlainAudioUrl(u: String?): Boolean {
        val s = u?.trim().orEmpty()
        if (!s.startsWith("http://") && !s.startsWith("https://")) return false
        val path = s.substringBefore('?').lowercase()
        return path.endsWith(".m4a") || path.endsWith(".mp3") ||
            path.endsWith(".aac") || path.contains("xmcdn.com/")
    }

    companion object {
        const val RET_PREVIEW_ONLY = -1001

        /**
         * 网页播放器对 playUrlList[].url 的解密：Base64url 密文 +
         * AES-128-ECB/PKCS7，密钥为网页端公开常量。只解服务端已按
         * 账号权限下发的地址，不改变授权结果。
         */
        internal fun decryptPlayUrl(ciphertext: String): String? = runCatching {
            val raw = Base64.decode(ciphertext.trim(), Base64.URL_SAFE)
            val key = ByteArray(PLAY_URL_KEY_HEX.length / 2) { i ->
                PLAY_URL_KEY_HEX.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
            String(cipher.doFinal(raw), Charsets.UTF_8).trim()
        }.getOrNull()?.takeIf { it.startsWith("http") }

        /**
         * 封面字段各接口叫法不一（搜索 cover_path、订阅/关注 coverPath、
         * 历史 itemCoverUrl、详情 cover…），且 optString(key, default)
         * 在字段存在但为空串时不会走 default。统一按序取第一个非空值。
         * 首页精选曾因示例数据 coverUrl=null 全是橙色占位（2026-12-26），
         * 现在首页会用 albumDetail 回填真封面，这里负责把字段认全。
         */
        internal fun extractCoverUrl(o: JSONObject): String? = fixUrl(
            firstNonBlank(
                o,
                "cover_path", "coverPath", "cover", "coverUrl", "albumCover",
                "albumCoverPath",
                "albumCoverPath", "trackCoverPath", "itemCoverUrl", "picPath",
                "imgPath", "imageUrl", "largeLogo", "middleLogo", "smallLogo",
            )
        )

        internal fun firstNonBlank(o: JSONObject, vararg keys: String): String? =
            keys.firstNotNullOfOrNull { o.optString(it).trim().ifBlank { null } }

        internal fun fixUrl(u: String?): String? {
            var s = u?.trim().orEmpty()
            if (s.isEmpty()) return null
            s = s.substringBefore("!op_type=").substringBefore("!strip=")
            return when {
                s.startsWith("//") -> "https:$s"
                s.startsWith("http://") -> "https://" + s.removePrefix("http://")
                s.startsWith("http") -> s
                else -> "https://imagev2.xmcdn.com/" + s.trimStart('/')
            }
        }

        private const val PLAY_URL_KEY_HEX = "aaad3e4fd540b0f79dca95606e72bf93"
        private const val BASE = "https://www.ximalaya.com"
        private const val UA_WEB = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        private const val UA_MOBILE = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    }

    // ---- 登录与账号 ----

    suspend fun createQrLogin(): QrLoginSession {
        val json = getJson(
            "https://passport.ximalaya.com/web/qrCode/gen?level=L&source=ximalaya-web",
            referer = "$BASE/",
            sendCookie = false,
        )
        if (json.optInt("ret", -1) != 0 || json.optString("qrId").isBlank() || json.optString("img").isBlank()) {
            throw ApiException("登录二维码生成失败，请稍后重试")
        }
        return QrLoginSession(
            qrId = json.optString("qrId"),
            imageBase64 = json.optString("img"),
            expiresAtMs = System.currentTimeMillis() + 3 * 60 * 1000,
        )
    }

    /** 返回非空 Cookie 表示扫码确认成功；等待扫码/确认时返回 null。 */
    suspend fun checkQrLogin(qrId: String): String? {
        val response = getRaw(
            "https://passport.ximalaya.com/web/qrCode/check/${URLEncoder.encode(qrId, "UTF-8")}/${System.currentTimeMillis()}",
            referer = "$BASE/",
            sendCookie = false,
            followRedirects = false,
        )
        // 成功时可能直接 302 并在 Set-Cookie 下发登录态；跟随重定向会丢 cookie。
        val json = runCatching { parseJson(response.text) }.getOrNull()
        if (json != null && json.optInt("ret", -1) != 0) return null
        val cookies = linkedMapOf<String, String>()
        response.setCookies.forEach { raw ->
            val first = raw.substringBefore(';')
            val eq = first.indexOf('=')
            if (eq > 0) {
                val name = first.substring(0, eq).trim()
                val value = first.substring(eq + 1).trim()
                // 删除 cookie 的空值/过期标记不能拼进登录 Cookie。
                if (value.isNotBlank() && !raw.contains("expires=Thu, 01 Jan 1970", true)) {
                    cookies[name] = value
                }
            }
        }
        if (cookies["1&_token"].isNullOrBlank()) return null
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun currentUser(cookieOverride: String? = null): UserProfile? {
        val cookie = cookieOverride ?: cookieProvider()
        if (cookie.isNullOrBlank()) return null
        val json = getJson("$BASE/revision/main/getCurrentUser", referer = "$BASE/", cookieOverride = cookie)
        if (json.optInt("ret", 0) == 401) return null
        checkRet(json, "同步账号")
        val d = json.optJSONObject("data") ?: return null
        val uid = d.optLong("uid")
        if (uid <= 0) return null
        return UserProfile(
            uid = uid,
            nickname = d.optString("nickname").ifBlank { "喜马拉雅用户" },
            avatarUrl = fixUrl(firstNonBlank(d, "avatar", "avatarUrl", "headPic", "coverPath", "largeLogo")),
            isVip = d.optBoolean("isVip", false),
            vipExpireTime = d.optLong("vipExpireTime"),
        )
    }

    suspend fun mySubscriptions(page: Int = 1, pageSize: Int = 50): List<Album> {
        requireCookie("查看订阅")
        val json = getJson(
            "$BASE/revision/my/getSubscriptionSynthesize?pageNum=$page&pageSize=$pageSize",
            referer = "$BASE/my/subscribed",
        )
        checkRet(json, "同步订阅")
        val arr = json.optJSONObject("data")?.optJSONArray("albumsInfo")
            ?: throw ApiException("订阅同步异常，平台接口可能已变更。稍后再试")
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val anchor = o.optJSONObject("anchor")
                add(
                    Album(
                        id = o.optLong("id", o.optLong("albumId")),
                        title = cleanText(o.optString("title")),
                        coverUrl = extractCoverUrl(o),
                        anchorName = anchor?.optString("anchorNickName")?.ifBlank { null }
                            ?: o.optString("anchorName").ifBlank { null },
                        intro = stripHtml(firstNonBlank(o, "description", "subTitle").orEmpty()),
                        playCount = o.optLong("playCount"),
                        trackCount = o.optInt("trackCount"),
                        isPaid = o.optBoolean("isPaid", false),
                        anchorUid = anchor?.optLong("anchorUid") ?: 0,
                        lastTrackTitle = o.optString("lastUptrackTitle").ifBlank { null },
                    )
                )
            }
        }.filter { it.id > 0 && it.title.isNotBlank() }
    }

    /** 订阅全量：接口分页 50/页，超过 50 本也要同步全（上限 10 页防异常）。 */
    suspend fun myAllSubscriptions(): List<Album> {
        val all = mutableListOf<Album>()
        for (page in 1..10) {
            val batch = mySubscriptions(page = page)
            all += batch
            if (batch.size < 50) break
        }
        return all.distinctBy { it.id }
    }

    suspend fun myLikedTracks(page: Int = 1, pageSize: Int = 50): List<Track> {
        requireCookie("查看喜欢")
        val json = getJson(
            "$BASE/revision/my/getLikeTracks?pageNum=$page&pageSize=$pageSize",
            referer = "$BASE/my/like",
        )
        checkRet(json, "同步喜欢")
        val arr = json.optJSONObject("data")?.optJSONArray("tracksList")
            ?: throw ApiException("喜欢同步异常，平台接口可能已变更。稍后再试")
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val albumId = o.optLong("albumId").takeIf { it > 0 }
                    ?: Regex("/album/(\\d+)").find(o.optString("albumUrl"))?.groupValues?.get(1)?.toLongOrNull()
                    ?: 0
                add(
                    Track(
                        id = o.optLong("trackId", o.optLong("id")),
                        albumId = albumId,
                        title = cleanText(firstNonBlank(o, "trackTitle", "title").orEmpty()),
                        durationSec = o.optInt("length", o.optInt("trackLength")),
                        playCount = o.optLong("trackPlayCount", o.optLong("playCount")),
                        isPaid = o.optBoolean("isPaid", false),
                        coverUrl = extractCoverUrl(o),
                        albumTitle = o.optString("albumName").ifBlank { null },
                        anchorName = o.optString("anchorName").ifBlank { null },
                    )
                )
            }
        }.filter { it.id > 0 && it.title.isNotBlank() }
    }

    suspend fun myAllLikedTracks(): List<Track> {
        val all = mutableListOf<Track>()
        for (page in 1..10) {
            val batch = myLikedTracks(page = page)
            all += batch
            if (batch.size < 50) break
        }
        return all.distinctBy { it.id }
    }

    /**
     * 账号云端收听历史：官方 App 听过的记录在这里读到（只读）。
     * 返回按 今天→昨天→更早、组内最新在前；同一集多次收听只留最新一条。
     */
    suspend fun myCloudHistory(page: Int = 1, pageSize: Int = 30): List<CloudHistoryItem> {
        requireCookie("查看收听历史")
        val json = getJson(
            "$BASE/revision/track/history/listen?includeChannel=false&includeRadio=false" +
                "&pageNum=$page&pageSize=$pageSize",
            referer = "$BASE/my/history",
        )
        if (json.optBoolean("isNeedLogin", false)) {
            throw ApiException("登录已失效。去「我的」重新扫码登录", 401)
        }
        checkRet(json, "同步收听历史")
        val data = json.optJSONObject("data")
            ?: throw ApiException("云端历史为空，稍后再试")
        val groups = listOf("today" to "今天", "yesterday" to "昨天", "earlier" to "更早")
        if (groups.none { data.has(it.first) }) {
            throw ApiException("云端历史异常，平台接口可能已变更。稍后再试")
        }
        val seen = mutableSetOf<Long>()
        return buildList {
            for ((key, label) in groups) {
                val arr = data.optJSONArray(key) ?: continue
                val rows = buildList {
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
                }.sortedByDescending { it.optLong("startedAt") }
                for (o in rows) {
                    if (o.optBoolean("isDeleted", false)) continue
                    if (o.optBoolean("childIsVideo", false)) continue
                    if (o.has("type") && o.optInt("type") != 1) continue
                    val trackId = o.optLong("childId")
                    if (trackId <= 0 || !seen.add(trackId)) continue
                    val albumTitle = cleanText(o.optString("itemTitle"))
                    val cover = extractCoverUrl(o)
                    add(
                        CloudHistoryItem(
                            track = Track(
                                id = trackId,
                                albumId = o.optLong("itemId"),
                                title = cleanText(o.optString("childTitle")),
                                durationSec = o.optInt("length"),
                                playCount = 0,
                                isPaid = o.optBoolean("isPaid", false),
                                coverUrl = cover,
                                albumTitle = albumTitle.ifBlank { null },
                                anchorName = o.optString("userName").ifBlank { null },
                            ),
                            albumTitle = albumTitle,
                            coverUrl = cover,
                            breakSecond = o.optInt("breakSecond").coerceAtLeast(0),
                            startedAtMs = normalizeEpochMs(o.optLong("startedAt")),
                            group = label,
                        )
                    )
                }
            }
        }.filter { it.track.title.isNotBlank() }
    }

    /** startedAt 可能是秒也可能是毫秒；不归一化的话与本机
     *  updatedAtMs 比大小必输，云端进度永远被本机旧记录盖掉。 */
    internal fun normalizeEpochMs(raw: Long): Long = when {
        raw <= 0 -> 0L
        raw < 100_000_000_000L -> raw * 1000L
        else -> raw
    }

    /** 云端历史多取几页，继续收听不只剩最近 30 条。 */
    suspend fun myAllCloudHistory(): List<CloudHistoryItem> {
        val all = mutableListOf<CloudHistoryItem>()
        for (page in 1..3) {
            val batch = myCloudHistory(page = page)
            all += batch
            if (batch.size < 30) break
        }
        return all.distinctBy { it.track.id }
    }

    // ---- 评论（只读，2026-12-26 实测 mobile 端点匿名可读）----

    /** 专辑评论：mobile.ximalaya.com/album-comment-mobile/...，按热度排。 */
    suspend fun albumComments(albumId: Long, page: Int = 1, pageSize: Int = 20): CommentPage {
        val now = System.currentTimeMillis()
        val json = getJson(
            "https://mobile.ximalaya.com/album-comment-mobile/album/comment/list/query/$now" +
                "?albumId=$albumId&pageId=$page&pageSize=$pageSize&order=content-score-desc",
            referer = "$BASE/album/$albumId",
            sendCookie = false,
            userAgent = UA_MOBILE,
        )
        if (json.optInt("ret", -1) != 0) throw humanError(json.optInt("ret"), json.optString("msg"), "加载评论")
        return parseAlbumCommentPage(json, page, pageSize)
    }

    internal fun parseAlbumCommentPage(json: JSONObject, page: Int, pageSize: Int): CommentPage {
        val data = json.optJSONObject("data")
            ?: throw ApiException("评论加载异常，平台接口可能已变更。稍后再试")
        val pagination = data.optJSONObject("comments")
            ?: throw ApiException("评论加载异常，平台接口可能已变更。稍后再试")
        val list = pagination.optJSONArray("list")
            ?: throw ApiException("评论加载异常，平台接口可能已变更。稍后再试")
        val comments = parseComments(list)
        val total = pagination.optInt("totalCount", comments.size)
        val maxPage = pagination.optInt("maxPageId", 0)
        // maxPageId 缺失时用 total/pageSize 推导，不能把还有评论说成到底。
        val hasMore = when {
            maxPage > 0 -> page < maxPage
            total > 0 -> page * pageSize < total
            else -> comments.size >= pageSize
        }
        return CommentPage(comments, total, hasMore)
    }

    /** 单集评论：mobile.ximalaya.com/comment-mobile/v1/track/comment/...。 */
    suspend fun trackComments(trackId: Long, page: Int = 1, pageSize: Int = 20): CommentPage {
        val now = System.currentTimeMillis()
        val json = getJson(
            "https://mobile.ximalaya.com/comment-mobile/v1/track/comment/$now" +
                "?trackId=$trackId&pageId=$page&pageSize=$pageSize" +
                "&hotPageId=1&hotPageSize=0&order=0&showVersion=1&source=2",
            referer = "$BASE/sound/$trackId",
            // 评论只读且匿名可读，不把登录 Cookie 发给评论端点。
            sendCookie = false,
            userAgent = UA_MOBILE,
        )
        if (json.optInt("ret", -1) != 0) throw humanError(json.optInt("ret"), json.optString("msg"), "加载评论")
        return parseTrackCommentPage(json, page, pageSize)
    }

    internal fun parseTrackCommentPage(json: JSONObject, page: Int, pageSize: Int): CommentPage {
        val container = json.optJSONObject("comment")
            ?: throw ApiException("评论加载异常，平台接口可能已变更。稍后再试")
        val list = container.optJSONArray("list")
            ?: throw ApiException("评论加载异常，平台接口可能已变更。稍后再试")
        val comments = parseComments(list)
        val total = container.optInt("totalCount", container.optInt("total", comments.size))
        val maxPage = container.optInt("maxPageId", 0)
        val hasMore = when {
            maxPage > 0 -> page < maxPage
            total > 0 -> page * pageSize < total
            else -> comments.size >= pageSize
        }
        return CommentPage(comments, total, hasMore)
    }

    internal fun parseComments(list: JSONArray): List<CommentItem> = buildList {
        for (i in 0 until list.length()) {
            // id 缺失时给负的合成 id，避免 distinctBy 把多条评论并成一条
            val o = list.optJSONObject(i) ?: continue
            val content = stripHtml(o.optString("content")).orEmpty()
            if (content.isBlank()) continue
            add(
                CommentItem(
                    id = o.optLong("commentId", o.optLong("id")).takeIf { it > 0 }
                        ?: (-(i + 1).toLong() - content.hashCode().toLong().and(0xFFFF)),
                    author = cleanText(firstNonBlank(o, "nickname", "nickName", "userName").orEmpty())
                        .ifBlank { "听友" },
                    avatarUrl = fixUrl(firstNonBlank(o, "smallHeader", "avatarPath", "avatar")),
                    content = content,
                    createdAtMs = o.optLong("createdAt"),
                    likes = o.optInt("likes"),
                    replyCount = o.optInt("replyCount"),
                    region = o.optString("region").ifBlank { null },
                    isHighQuality = o.optBoolean("isHighQuality", false),
                )
            )
        }
    }.distinctBy { it.id }

    suspend fun myFollowing(uid: Long, page: Int = 1, pageSize: Int = 50): List<Anchor> {
        if (uid <= 0) return emptyList()
        val json = getJson(
            "$BASE/revision/user/following?uid=$uid&page=$page&pageSize=$pageSize",
            referer = "$BASE/zhubo/$uid/follow",
        )
        checkRet(json, "同步关注")
        val arr = json.optJSONObject("data")?.optJSONArray("followingsPageInfo")
            ?: throw ApiException("关注同步异常，平台接口可能已变更。稍后再试")
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    Anchor(
                        uid = o.optLong("uid"),
                        nickname = cleanText(firstNonBlank(o, "anchorNickName", "nickname").orEmpty()),
                        coverUrl = extractCoverUrl(o),
                        description = stripHtml(o.optString("description")),
                        albumCount = o.optInt("albumCount"),
                        fansCount = o.optLong("followerCount"),
                    )
                )
            }
        }.filter { it.uid > 0 && it.nickname.isNotBlank() }
    }

    suspend fun myAllFollowing(uid: Long): List<Anchor> {
        val all = mutableListOf<Anchor>()
        for (page in 1..10) {
            val batch = myFollowing(uid, page = page)
            all += batch
            if (batch.size < 50) break
        }
        return all.distinctBy { it.uid }
    }

    // ---- 内部 ----

    internal fun parseShowTracks(arr: JSONArray, fallbackAlbumId: Long): List<Track> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                Track(
                    id = o.optLong("trackId").takeIf { it > 0 } ?: o.optLong("id"),
                    // 字段存在但为 0 时 optLong(key, fallback) 不走 fallback，
                    // albumId=0 会让历史单集补队列直接失效。
                    albumId = o.optLong("albumId").takeIf { it > 0 } ?: fallbackAlbumId,
                    title = cleanText(
                        firstNonBlank(o, "trackName", "trackTitle", "title").orEmpty()
                    ),
                    durationSec = listOf("duration", "length", "trackLength", "durationSec")
                        .firstNotNullOfOrNull { o.optInt(it).takeIf { v -> v > 0 } } ?: 0,
                    playCount = o.optLong("playCount").takeIf { it > 0 }
                        ?: o.optLong("trackPlayCount"),
                    playUrl = o.optString("src", o.optString("playUrl"))
                        .takeIf { isPlainAudioUrl(it) },
                    isPaid = o.optBoolean("isPaid", false),
                    coverUrl = extractCoverUrl(o),
                    albumTitle = o.optString("albumName").ifBlank { null },
                )
            )
        }
    }.filter { it.id > 0 && it.title.isNotBlank() }

    private fun requireCookie(action: String) {
        if (cookieProvider().isNullOrBlank()) throw ApiException("先扫码登录，才能$action", 401)
    }

    private fun checkRet(json: JSONObject, action: String) {
        if (!json.has("ret")) {
            throw ApiException("${action}异常，平台接口可能已变更。稍后再试")
        }
        val ret = json.optInt("ret", -1)
        if (ret != 200) throw humanError(ret, json.optString("msg"), action)
    }

    private fun humanError(ret: Int, msg: String, action: String): ApiException {
        val text = when {
            ret == 401 || msg.contains("未登录") || msg.contains("need login", true) ->
                "登录已失效。去「我的」重新扫码登录"
            ret == 924 || msg.contains("下架") -> "这个内容已下架，换一个试试"
            ret == 927 || msg.contains("地区") || msg.contains("版权方") ->
                "这个内容在当前地区暂时不能播放"
            ret == 1001 || msg.contains("繁忙") -> "平台接口繁忙，稍后再试"
            msg.isNotBlank() && msg != "成功" -> "${action}失败：$msg"
            else -> "${action}失败，请稍后重试"
        }
        return ApiException(text, ret)
    }

    private data class RawResponse(val text: String, val setCookies: List<String>)

    private suspend fun getJson(
        url: String,
        referer: String,
        signed: Boolean = false,
        sendCookie: Boolean = true,
        cookieOverride: String? = null,
        userAgent: String = UA_WEB,
    ): JSONObject = parseJson(getRaw(url, referer, signed, sendCookie, cookieOverride, userAgent).text)

    private fun parseJson(text: String): JSONObject = try {
        JSONObject(text)
    } catch (_: Exception) {
        throw ApiException("平台返回异常，可能被风控或接口已变更。稍后再试")
    }

    private suspend fun getRaw(
        url: String,
        referer: String,
        signed: Boolean = false,
        sendCookie: Boolean = true,
        cookieOverride: String? = null,
        userAgent: String = UA_WEB,
        followRedirects: Boolean = true,
    ): RawResponse = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = followRedirects
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Referer", referer)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            if (signed) setRequestProperty("xm-sign", XmSign.sign())
            if (sendCookie) (cookieOverride ?: cookieProvider())?.let { setRequestProperty("Cookie", it) }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.let { input ->
                // 响应大小封顶：接口异常/风控页不能把整包读进内存。
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var total = 0
                input.use {
                    while (true) {
                        val n = it.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 5 * 1024 * 1024) {
                            throw ApiException("平台返回异常，可能被风控或接口已变更。稍后再试")
                        }
                        out.write(buf, 0, n)
                    }
                }
                String(out.toByteArray(), Charsets.UTF_8)
            } ?: ""
            if (code !in 200..399 || (code in 300..399 && followRedirects)) {
                throw ApiException(
                    when (code) {
                        401, 403 -> "登录已失效或被平台风控。重新扫码登录后再试"
                        404 -> "内容不存在或已下架"
                        429 -> "请求太频繁，被平台限流了。稍后再试"
                        else -> "网络请求失败（HTTP $code），稍后再试"
                    },
                    code,
                )
            }
            val setCookies = conn.headerFields.entries
                .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value }
            RawResponse(text, setCookies)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            DiagnosticsLog.recordError("网络", "请求超时")
            throw ApiException("网络超时，检查网络后重试")
        } catch (e: UnknownHostException) {
            DiagnosticsLog.recordError("网络", "DNS 解析失败")
            throw ApiException("连不上喜马拉雅，检查网络后重试")
        } catch (e: ApiException) {
            DiagnosticsLog.recordError("接口", e.message)
            throw e
        } catch (e: Exception) {
            DiagnosticsLog.recordError("网络", e)
            throw ApiException("网络请求失败，检查网络后重试")
        } finally {
            conn.disconnect()
        }
    }


    private fun cleanText(s: String): String = stripHtml(s).orEmpty()

    internal fun stripHtml(s: String): String? {
        var text = s.replace(Regex("<[^>]+>"), "")
        text = text
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
        // 数字实体 &#12345; / &#x1F600;
        text = Regex("&#(x[0-9a-fA-F]+|\\d+);").replace(text) { m ->
            val raw = m.groupValues[1]
            val code = if (raw.startsWith("x", true)) {
                raw.drop(1).toIntOrNull(16)
            } else raw.toIntOrNull()
            code?.takeIf { it in 1..0x10FFFF }
                ?.let { String(Character.toChars(it)) } ?: m.value
        }
        return text.replace("&amp;", "&").trim().ifBlank { null }
    }
}
