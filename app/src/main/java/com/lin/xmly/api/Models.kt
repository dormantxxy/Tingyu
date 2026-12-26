package com.lin.xmly.api

/** 领域模型：接口层解析后只暴露这些，UI 不碰原始 JSON。 */
data class Album(
    val id: Long,
    val title: String,
    val coverUrl: String?,
    val anchorName: String?,
    val intro: String?,
    val playCount: Long,
    val trackCount: Int,
    val isPaid: Boolean,
    val anchorUid: Long = 0,
    val lastTrackTitle: String? = null,
)

/** 官网真分类（/revision/category/v2/allCategory），频道栏按 orderNum 排。 */
data class Category(
    val id: Long,
    val title: String,
    val name: String,
    val orderNum: Int = 0,
)

data class Track(
    val id: Long,
    val albumId: Long,
    val title: String,
    val durationSec: Int,
    val playCount: Long,
    /** 播放地址会过期，点播时现解析；列表里通常为空。 */
    val playUrl: String? = null,
    val isPaid: Boolean = false,
    val coverUrl: String? = null,
    val albumTitle: String? = null,
    val anchorName: String? = null,
)

data class UserProfile(
    val uid: Long,
    val nickname: String,
    val avatarUrl: String?,
    val isVip: Boolean,
    val vipExpireTime: Long,
)

data class Anchor(
    val uid: Long,
    val nickname: String,
    val coverUrl: String?,
    val description: String?,
    val albumCount: Int,
    val fansCount: Long,
)

/** 账号云端收听历史（官方 App / 网页共用同一份，含云端断点秒数）。 */
data class CloudHistoryItem(
    val track: Track,
    val albumTitle: String,
    val coverUrl: String?,
    /** 上次听到的位置（秒），0 表示从头。 */
    val breakSecond: Int,
    val startedAtMs: Long,
    /** 今天 / 昨天 / 更早 */
    val group: String,
)

data class QrLoginSession(
    val qrId: String,
    /** passport 接口直接返回的 PNG base64（不含 data: 前缀）。 */
    val imageBase64: String,
    val expiresAtMs: Long,
)

/** 专辑评论 / 单集评论统一模型（只读展示）。 */
data class CommentItem(
    val id: Long,
    val author: String,
    val avatarUrl: String?,
    val content: String,
    val createdAtMs: Long,
    val likes: Int,
    val replyCount: Int,
    val region: String? = null,
    val isHighQuality: Boolean = false,
)

data class CommentPage(
    val comments: List<CommentItem>,
    val total: Int,
    val hasMore: Boolean,
)

class ApiException(message: String, val ret: Int? = null) : Exception(message)
