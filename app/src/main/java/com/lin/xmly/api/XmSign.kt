package com.lin.xmly.api

import android.util.Base64
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 网页播放器当前使用的 xm-sign。
 *
 * 旧版 md5("himalaya-" + 时间) 签名已被平台忽略/风控，曲目接口因此
 * 返回空列表。现行格式由随机头、base62 时间戳、CRC32 与 AES-128-CBC
 * 组成；这里按公开接口行为独立实现，只用于用户自己的账号请求。
 */
object XmSign {
    private val random = SecureRandom()
    private const val BASE62 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"

    fun sign(nowMs: Long = System.currentTimeMillis()): String {
        val head = randomHex(8) + randomHex(4) + base62(nowMs).padStart(8, '0') + "0202"
        val crc = CRC32().apply { update(head.toByteArray(Charsets.UTF_8)) }.value
        val plain = head + crc.toString(16).padStart(8, '0')
        val key = "y3hbnr8d4s2ztjbc".toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(key))
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(
            encrypted,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        return "&&${encoded}_2"
    }

    private fun randomHex(length: Int): String {
        val bytes = ByteArray((length + 1) / 2).also(random::nextBytes)
        return bytes.joinToString("") { "%02x".format(it) }.take(length)
    }

    private fun base62(value: Long): String {
        var n = value
        if (n == 0L) return "0"
        val out = StringBuilder()
        while (n > 0) {
            out.append(BASE62[(n % 62).toInt()])
            n /= 62
        }
        return out.reverse().toString()
    }
}
