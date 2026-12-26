package com.lin.xmly

import com.lin.xmly.data.LaunchReporter
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchReporterTest {
    @Test
    fun payloadFields() {
        val o = JSONObject(
            LaunchReporter.buildPayload(
                installId = "abc-123",
                versionName = "0.6.4",
                versionCode = 15,
                model = "2410DPN6CC",
            )
        )
        assertEquals("abc-123", o.getString("install_id"))
        assertEquals("0.6.4", o.getString("version_name"))
        assertEquals(15, o.getInt("version_code"))
        assertEquals("2410DPN6CC", o.getString("model"))
        // 只报这四项，不带账号/Cookie/历史
        assertEquals(4, o.length())
    }

    @Test
    fun payloadCapsLength() {
        val o = JSONObject(
            LaunchReporter.buildPayload(
                installId = "x".repeat(100),
                versionName = "v".repeat(100),
                versionCode = 1,
                model = "m".repeat(200),
            )
        )
        assertEquals(64, o.getString("install_id").length)
        assertEquals(64, o.getString("version_name").length)
        assertEquals(128, o.getString("model").length)
    }

    @Test
    fun blankInstallIdDoesNotReport() = runBlocking {
        assertFalse(LaunchReporter.report("", "0.6.4", 15, "model"))
        assertFalse(LaunchReporter.report("   ", "0.6.4", 15, "model"))
    }
}
