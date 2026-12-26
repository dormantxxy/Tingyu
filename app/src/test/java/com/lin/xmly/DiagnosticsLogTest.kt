package com.lin.xmly

import com.lin.xmly.data.SettingsStore
import com.lin.xmly.feedback.DiagnosticsLog
import com.lin.xmly.feedback.FeedbackInput
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 诊断日志开关（2026-12-26 lin 要求默认关）：
 * 关时不生成日志、提交不附带；遇 Bug 打开后记录本次复现；
 * 关掉立即停记并删除；旧版本自动生成的残留日志在关状态启动时清掉。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticsLogTest {

    private fun logFile(): File =
        File(RuntimeEnvironment.getApplication().filesDir, "diagnostics.log")

    @Test
    fun defaultOffRecordsNothing() {
        val context = RuntimeEnvironment.getApplication()
        DiagnosticsLog.init(context, enabled = false)
        DiagnosticsLog.record("页面", "首页")
        DiagnosticsLog.recordError("播放", "播放失败")
        assertFalse(DiagnosticsLog.enabled)
        assertEquals("", DiagnosticsLog.recent())
        assertEquals(0, DiagnosticsLog.lineCount())
        assertFalse("开关关着不应生成日志文件", logFile().exists())
        // 反馈输入默认不附带诊断，与开关默认关一致
        assertFalse(FeedbackInput(content = "x").includeDiagnostics)
    }

    @Test
    fun enableRecordsDisableClears() {
        val context = RuntimeEnvironment.getApplication()
        DiagnosticsLog.init(context, enabled = false)
        DiagnosticsLog.setEnabled(true)
        assertTrue(DiagnosticsLog.enabled)
        DiagnosticsLog.recordError("播放", "下一集没反应")
        val recent = DiagnosticsLog.recent()
        assertTrue(recent, recent.contains("诊断日志已开启"))
        assertTrue(recent, recent.contains("下一集没反应"))
        assertTrue(DiagnosticsLog.lineCount() >= 2)

        DiagnosticsLog.setEnabled(false)
        assertFalse(DiagnosticsLog.enabled)
        assertEquals("", DiagnosticsLog.recent())
        assertEquals(0, DiagnosticsLog.lineCount())
        assertFalse("关掉开关应删掉日志文件", logFile().exists())
        // 关后继续记也不生成
        DiagnosticsLog.recordError("播放", "关后错误")
        assertFalse(logFile().exists())
    }

    @Test
    fun initOffDeletesStaleLogFromOldVersion() {
        val context = RuntimeEnvironment.getApplication()
        // 模拟旧版本自动生成的残留日志
        logFile().parentFile?.mkdirs()
        logFile().writeText("12-26 12:00 [页面] 首页\n")
        assertTrue(logFile().exists())
        DiagnosticsLog.init(context, enabled = false)
        assertFalse("关状态启动应清掉旧日志", logFile().exists())
        assertEquals("", DiagnosticsLog.recent())
    }

    @Test
    fun initOnKeepsPreviousSessionLog() {
        val context = RuntimeEnvironment.getApplication()
        DiagnosticsLog.init(context, enabled = false)
        DiagnosticsLog.setEnabled(true)
        DiagnosticsLog.recordError("崩溃", "复现时闪退")
        // 模拟崩溃后冷启动、开关仍开着：上次日志保留可提交
        DiagnosticsLog.init(context, enabled = true)
        assertTrue(DiagnosticsLog.recent().contains("复现时闪退"))
        DiagnosticsLog.setEnabled(false)
    }

    @Test
    fun settingsStoreDefaultsOffAndPersists() {
        val context = RuntimeEnvironment.getApplication()
        val store = SettingsStore(context)
        store.diagnosticsLogEnabled = false
        assertFalse(SettingsStore(context).diagnosticsLogEnabled)
        store.diagnosticsLogEnabled = true
        assertTrue(SettingsStore(context).diagnosticsLogEnabled)
        store.diagnosticsLogEnabled = false
    }
}
