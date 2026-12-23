package io.github.litecast.transfer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FileTransferServerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun acceptsOnlyTokenScopedUploadAndPreservesOriginalBytes() {
        val dir = temporary.newFolder()
        val latch = CountDownLatch(1)
        val bytes = byteArrayOf(0, 1, 2, 3, 4)
        FileTransferServer.start("127.0.0.1", dir, false) { latch.countDown() }.use { server ->
            fun connection(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            fun send(url: String): Int {
                val c = connection(url)
                return try {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setFixedLengthStreamingMode(bytes.size)
                    c.outputStream.use { it.write(bytes) }
                    c.responseCode
                } finally { c.disconnect() }
            }
            val wrong = server.url.substringBefore("/transfer/") + "/transfer/wrong/upload?name=test.jpg"
            assertEquals(404, send(wrong))
            assertFalse(File(dir, "test.jpg").exists())
            assertEquals(200, send(server.url + "/upload?name=..%2Ftest.jpg"))
            assertTrue(latch.await(2, TimeUnit.SECONDS))
            assertArrayEquals(bytes, File(dir, "test.jpg").readBytes())
            assertEquals(415, send(server.url + "/upload?name=test.exe"))
        }
    }

    @Test fun sanitizedNamesCannotEscapeTheReceivingDirectory() {
        assertEquals("photo.jpg", FileTransferServer.safeName("../dir\\photo.jpg"))
        assertEquals("video.mp4", FileTransferServer.safeName("video.mp4"))
    }

    @Test fun videoChunksAndRetry() {
        val dir = temporary.newFolder()
        val data = ByteArray(9*1024*1024+27) { (it%251).toByte() }
        val count = java.util.concurrent.atomic.AtomicInteger()
        FileTransferServer.start("127.0.0.1", dir, true) { count.incrementAndGet() }.use { server ->
            val html=URL(server.url).readText()
            assertTrue(html.contains("video/*"))
            File("test/web.js").writeText(html.substringAfter("<script>").substringBefore("</script>"))
            val step=4*1024*1024
            for (offset in listOf(0,step,step,step*2)) {
                val c=URL(server.url+"/upload?name=Phone.MOV").openConnection() as HttpURLConnection
                c.requestMethod="POST"
                c.doOutput=true
                c.setRequestProperty("X-Upload-Id","abc123")
                c.setRequestProperty("X-Total",data.size.toString())
                c.setRequestProperty("X-Offset",offset.toString())
                val size=minOf(step,data.size-offset)
                c.setFixedLengthStreamingMode(size)
                c.outputStream.use { it.write(data,offset,size) }
                assertEquals(200,c.responseCode)
                c.disconnect()
                if (offset<step*2) assertFalse(File(dir,"Phone.MOV").exists())
            }
            assertArrayEquals(data,File(dir,"Phone.MOV").readBytes())
            assertEquals(1,count.get())
        }
    }
}
