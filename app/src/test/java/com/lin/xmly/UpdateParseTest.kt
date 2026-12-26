package com.lin.xmly

import com.lin.xmly.update.TingyuUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 在线更新清单解析：字段与 Y cam latest.json 同款，相对 apk_url 补域名。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateParseTest {
    @Test
    fun parseLatestJson() {
        val info = TingyuUpdate.parse(
            """{"version_code":9,"version_name":"0.4.1",
               "apk_url":"/api/v1/tingyu/download/tingyu-9.apk",
               "changelog":"修复封面","force":false,
               "sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size_bytes":3413653,"released_at":1798422433}"""
        )
        assertEquals(9, info.versionCode)
        assertEquals("0.4.1", info.versionName)
        assertEquals(
            "http://47.96.86.180/api/v1/tingyu/download/tingyu-9.apk",
            info.apkUrl,
        )
        assertEquals("修复封面", info.changelog)
        assertFalse(info.force)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", info.sha256)
        assertEquals(3413653L, info.sizeBytes)
    }

    @Test
    fun rejectMismatchedOrTraversalApkUrl() {
        assertThrows(IllegalStateException::class.java) {
            TingyuUpdate.parse(
                """{"version_code":9,"apk_url":"/api/v1/tingyu/download/tingyu-8.apk"}"""
            )
        }
        assertThrows(IllegalStateException::class.java) {
            TingyuUpdate.parse(
                """{"version_code":9,"apk_url":"/api/v1/tingyu/download/../tingyu-9.apk"}"""
            )
        }
        assertThrows(IllegalStateException::class.java) {
            TingyuUpdate.parse(
                """{"version_code":9,"apk_url":"/api/v1/tingyu/download/tingyu-9.apk?x=1"}"""
            )
        }
    }

    @Test
    fun rejectForeignApkUrl() {
        assertThrows(IllegalStateException::class.java) {
            TingyuUpdate.parse(
                """{"version_code":9,"apk_url":"https://example.com/evil.apk"}"""
            )
        }
    }
}
