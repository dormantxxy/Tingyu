package com.lin.xmly

import com.lin.xmly.api.XimalayaApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** baseInfo playUrlList[].url 是 AES-128-ECB 加密串，不是明文地址。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayUrlDecryptTest {
    @Test
    fun decryptsWebPlayerCiphertext() {
        // openssl 以网页端密钥加密 "https://a.xmcdn.com/test.m4a?sign=abc" 的向量
        val cipher = "_xqhQMsBNrZHoRqJvkCCjDyH9zBrEoZez4FbzUWeqlZnYRKQeYBAqN5yvaJF4nnb"
        assertEquals(
            "https://a.xmcdn.com/test.m4a?sign=abc",
            XimalayaApi.decryptPlayUrl(cipher),
        )
    }

    @Test
    fun rejectsGarbage() {
        assertNull(XimalayaApi.decryptPlayUrl("not-a-ciphertext!!!"))
        assertNull(XimalayaApi.decryptPlayUrl(""))
    }
}
