package com.lin.xmly.transcript

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ModelDownloadTest {
    @Test fun resumeOldArchiveAndInterruptedRange() = checkDownload(true)
    @Test fun unsupportedRangesReplacePartialArchive() = checkDownload(false)

    @Test fun ordinaryDownloadRetriesAfterDisconnect() = checkDownload(false, failOnce = true)

    @Test fun wifiPolicyBlocksBeforeOpeningAnyConnection() {
        val dir = Files.createTempDirectory("model-policy").toFile()
        try {
            val target = File(dir, "model.zip")
            target.writeText("keep")
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    fetchModel(target, {}, checkNetwork = { error("Wi-Fi required") })
                }
            }
            assertEquals("keep", target.readText())
            assertEquals(1, dir.listFiles()!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun checkDownload(supportsRange: Boolean, failOnce: Boolean = false) {
        val root = Files.createTempDirectory("model-download").toFile()
        try {
            val bytes = ByteArray(4_000_500) { (it % 251).toByte() }
            val file = File(root, "model.zip")
            file.writeBytes(bytes.copyOf(100))
            File(root, "model.zip.parts").mkdirs()
            File(root, "model.zip.parts/100").writeBytes(bytes.copyOfRange(100, 900))
            val requests = ConcurrentLinkedQueue<String>()
            val url = URL(null, "https://test.invalid/model", object : URLStreamHandler() {
                override fun openConnection(u: URL): URLConnection = object : HttpURLConnection(u) {
                    override fun connect() {}
                    override fun disconnect() {}
                    override fun usingProxy() = false
                    private val range get() = getRequestProperty("Range")
                    override fun getResponseCode(): Int {
                        requests.add(range ?: "full")
                        return if (supportsRange && range != null) 206 else 200
                    }
                    override fun getHeaderField(name: String) = "bytes ${range.substringAfter('=')}/${bytes.size}"
                    override fun getInputStream() = if (range == null) {
                        if (failOnce && requests.count { it == "full" } == 1) bytes.inputStream(0, 300)
                        else bytes.inputStream()
                    } else {
                        val (start, end) = range.substringAfter('=').split('-').map(String::toInt)
                        bytes.inputStream(start, end - start + 1)
                    }
                }
            })
            runBlocking { fetchModel(file, {}, url, bytes.size.toLong()) }
            assertArrayEquals(bytes, file.readBytes())
            if (supportsRange) assertTrue("bytes=900-4000099" in requests)
            else assertEquals(if (failOnce) 2 else 1, requests.count { it == "full" })
        } finally {
            root.deleteRecursively()
        }
    }
}
