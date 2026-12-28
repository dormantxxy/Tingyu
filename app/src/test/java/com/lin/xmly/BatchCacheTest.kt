package com.lin.xmly

import com.lin.xmly.api.ApiException
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.BatchCachePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchCacheTest {
    @Test
    fun unauthorizedSkippedNotCountedAsFailure() {
        assertTrue(BatchCachePolicy.isUnauthorized(
            ApiException("只能试听", XimalayaApi.RET_PREVIEW_ONLY)))
        assertTrue(BatchCachePolicy.isUnauthorized(
            ApiException("付费/VIP 内容且当前账号未购买")))
        assertTrue(BatchCachePolicy.isUnauthorized(
            ApiException("这一集需要登录后播放")))
        assertFalse(BatchCachePolicy.isUnauthorized(
            IllegalStateException("缓存失败：服务器返回的不是音频")))
        assertFalse(BatchCachePolicy.isUnauthorized(null))
    }
}
